package ani.dantotsu.media.comments

import ani.dantotsu.ui.components.ComposeItemHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.Stable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import ani.dantotsu.ui.components.ProgressSpinner
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.ui.components.nestedScrollToViews
import ani.dantotsu.ui.theme.PoppinsFamily

/** How the episode/chapter badge in the comments toolbar is drawn. */
enum class BadgeStyle { FILTERED, AUTO, IDLE }

/** What the comments screen shows; the fragment mutates it as it loads. */
@Stable
class CommentsUi(val list: RecyclerView) {
    var offline by mutableStateOf(false)
    var loading by mutableStateOf(false)
    var bottomRefresh by mutableStateOf(false)
    var refreshing by mutableStateOf(false)
    var badge by mutableStateOf<String?>(null)
    var badgeStyle by mutableStateOf(BadgeStyle.IDLE)
    var onRefresh: () -> Unit = {}
    var onSort: (String) -> Unit = {}
    var onRules: () -> Unit = {}
    var onFilter: () -> Unit = {}
    var onBadge: () -> Unit = {}
    var onBadgeLong: () -> Unit = {}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommentsScreen(ui: CommentsUi) {
    ani.dantotsu.ui.components.AppPullToRefreshBox(
        isRefreshing = ui.refreshing,
        onRefresh = ui.onRefresh,
        modifier = Modifier.fillMaxSize().nestedScrollToViews().background(MaterialTheme.colorScheme.background),
    ) {
        // As in the XML: the list (with the toolbar as its first row) stays put while comments load,
        // and the spinner sits over it, so the progress badge is there and tappable throughout.
        Box(Modifier.fillMaxSize().clipToBounds()) {
            if (ui.offline) {
                Text(
                    "You need to have an internet connection to use comments",
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp),
                    modifier = Modifier.fillMaxWidth().padding(top = 64.dp),
                )
            } else {
                AndroidView({ ui.list.also { (it.parent as? android.view.ViewGroup)?.removeView(it); it.clipChildren = true; it.clipToPadding = true } }, Modifier.fillMaxSize())
                if (ui.loading) ProgressSpinner(Modifier.align(Alignment.TopCenter).padding(top = 64.dp))
                if (ui.bottomRefresh) {
                    ProgressSpinner(Modifier.align(Alignment.BottomCenter).padding(bottom = 32.dp))
                }
            }
        }
    }
}

/** The toolbar as a one-row adapter, so that it scrolls away with the comments. */
fun commentsHeaderAdapter(ui: CommentsUi): RecyclerView.Adapter<ComposeItemHolder> =
    object : RecyclerView.Adapter<ComposeItemHolder>() {
        override fun getItemCount() = 1
        override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int) = ComposeItemHolder.create(parent)
        override fun onBindViewHolder(holder: ComposeItemHolder, position: Int) = holder.show { Toolbar(ui) }
    }

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Toolbar(ui: CommentsUi) {
    val onBackground = MaterialTheme.colorScheme.onBackground
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f))
        ui.badge?.let { text ->
            val shape = RoundedCornerShape(16.dp)
            val badgeModifier = when (ui.badgeStyle) {
                BadgeStyle.FILTERED -> Modifier.background(MaterialTheme.colorScheme.primary, shape)
                BadgeStyle.AUTO -> Modifier.border(BorderStroke(1.dp, onBackground), shape)
                BadgeStyle.IDLE -> Modifier.alpha(0.33f).border(BorderStroke(1.dp, onBackground), shape)
            }
            Text(
                text,
                color = if (ui.badgeStyle == BadgeStyle.FILTERED) MaterialTheme.colorScheme.onPrimary else onBackground,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp),
                modifier = Modifier.padding(end = 4.dp).then(badgeModifier)
                    .combinedClickable(onClick = { ui.onBadge() }, onLongClick = { ui.onBadgeLong() })
                    .padding(horizontal = 10.dp, vertical = 3.dp),
            )
        }
        ToolbarIcon(R.drawable.ic_round_info_24, onBackground, ui.onRules)
        ToolbarIcon(R.drawable.ic_round_filter_alt_24, onBackground, ui.onFilter)
        SortMenu(onBackground, ui.onSort)
    }
}

@Composable
private fun ToolbarIcon(icon: Int, tint: Color, onClick: () -> Unit) {
    Icon(painterResource(icon), null, tint = tint, modifier = Modifier.padding(end = 12.dp).size(24.dp).clickable(onClick = onClick))
}

@Composable
private fun SortMenu(tint: Color, onSort: (String) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Box {
        ToolbarIcon(R.drawable.ic_round_sort_24, tint) { open = true }
        ani.dantotsu.ui.components.AppDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            listOf(
                R.string.newest to "newest",
                R.string.oldest to "oldest",
                R.string.highest_rated to "highest_rated",
                R.string.lowest_rated to "lowest_rated",
            ).forEach { (label, order) ->
                DropdownMenuItem(text = { Text(stringResource(label)) }, onClick = { open = false; onSort(order) })
            }
        }
    }
}
