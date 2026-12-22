package ani.dantotsu.media.user

import ani.dantotsu.ui.components.AppTabIndicator
import ani.dantotsu.ui.theme.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import ani.dantotsu.ui.components.ProgressSpinner
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.viewpager2.widget.ViewPager2
import ani.dantotsu.ui.theme.PoppinsFamily
import ani.dantotsu.ui.tv.keepFocusOnCurrentPage

/** One toolbar button of [ListShell]. */
class ListAction(val icon: Int, val description: String, val alpha: Float = 1f, val onClick: () -> Unit)

/**
 * Shared chrome for the user list and the release calendar: a surface-coloured header with a title and
 * actions, an optional search row, scrollable tabs and a fragment pager below.
 */
@Composable
fun ListShell(
    title: String,
    actions: List<ListAction>,
    tabs: List<String>,
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    adapter: FragmentStateAdapter?,
    loading: Boolean,
    topInset: Boolean,
    extraActions: @Composable () -> Unit = {},
    searchRow: @Composable () -> Unit = {},
) {
    val surface = MaterialTheme.colorScheme.surface
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxWidth().background(surface).then(if (topInset) Modifier.statusBarsPadding() else Modifier)) {
                Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        title, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
                        modifier = Modifier.weight(1f).padding(start = 16.dp),
                    )
                    actions.forEach { a ->
                        Icon(
                            painterResource(a.icon), a.description, tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(40.dp).alpha(a.alpha).clickable(onClick = a.onClick).padding(MaterialTheme.padding.small),
                        )
                    }
                    extraActions()
                    Box(Modifier.size(4.dp))
                }
                searchRow()
                if (tabs.isNotEmpty()) {
                    PrimaryScrollableTabRow(
                        selectedTabIndex = selectedTab.coerceIn(0, tabs.size - 1),
                        containerColor = surface, indicator = { AppTabIndicator(selectedTab.coerceIn(0, tabs.size - 1)) },
                        edgePadding = 16.dp,
                    ) {
                        tabs.forEachIndexed { i, name ->
                            Tab(
                                selected = selectedTab == i,
                                onClick = { onTabSelected(i) },
                                selectedContentColor = MaterialTheme.colorScheme.primary,
                                unselectedContentColor = MaterialTheme.colorScheme.outline,
                                text = {
                                    Text(name.uppercase(), style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp))
                                },
                            )
                        }
                    }
                }
            }
            AndroidView(
                factory = { ctx ->
                    ViewPager2(ctx).apply {
                        keepFocusOnCurrentPage()
                        registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
                            override fun onPageSelected(position: Int) = onTabSelected(position)
                        })
                    }
                },
                update = { pager ->
                    val changed = pager.adapter !== adapter
                    if (changed) pager.adapter = adapter
                    if (adapter != null && (changed || pager.currentItem != selectedTab) && selectedTab in 0 until adapter.itemCount) {
                        pager.setCurrentItem(selectedTab, false)
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (loading) ProgressSpinner(Modifier.align(Alignment.Center))
    }
}
