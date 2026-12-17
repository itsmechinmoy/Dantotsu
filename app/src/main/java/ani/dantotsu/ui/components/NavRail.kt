package ani.dantotsu.ui.components

import android.widget.ImageView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import ani.dantotsu.R
import ani.dantotsu.home.HomePageAdapterHelper
import ani.dantotsu.ui.adaptive.ScreenLayout

/** One of the main screen's tabs, as the side menu shows it. */
data class RailTab(@DrawableRes val icon: Int, @StringRes val label: Int)

/** Whether the side menu has focus, and a way to give it focus from outside, such as from the remote. */
@Stable
class RailState {
    internal val selectedItem = FocusRequester()

    var hasFocus by mutableStateOf(false)
        internal set

    fun requestFocus(): Boolean = runCatching { selectedItem.requestFocus() }.isSuccess
}

/** How far the page sits from the start edge, so the closed pill never covers it. */
fun railContentStart(@Suppress("UNUSED_PARAMETER") layout: ScreenLayout) = PillMargin + ClosedWidth + PillMargin

/**
 * The side menu that takes the floating bottom bar's place on tablets and TVs: a slim pill floating
 * at the start edge with Search, the main screen's [tabs] and the profile. It shows icons only; on a
 * TV it widens with names while it has focus, over the dimmed page.
 */
@Composable
fun NavRail(
    state: RailState,
    tabs: List<RailTab>,
    selected: Int,
    layout: ScreenLayout,
    onSelect: (Int) -> Unit,
    onSearch: () -> Unit,
    onProfile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val open = layout == ScreenLayout.TV && state.hasFocus
    val width by animateDpAsState(if (open) OpenWidth else ClosedWidth, label = "railWidth")
    Box(
        modifier.fillMaxHeight().statusBarsPadding().navigationBarsPadding().padding(start = PillMargin),
        contentAlignment = Alignment.CenterStart,
    ) {
        Column(
            Modifier
                .width(width)
                .shadow(PillElevation, PillShape)
                .clip(PillShape)
                .background(MaterialTheme.colorScheme.surfaceContainer, PillShape)
                .onFocusChanged { state.hasFocus = it.hasFocus }
                .focusGroup()
                .padding(PillPadding),
            verticalArrangement = Arrangement.spacedBy(ItemGap),
        ) {
            RailItem(R.drawable.ic_round_search_24, stringResource(R.string.search), selected = false, open = open, onClick = onSearch)
            Divider()
            tabs.forEachIndexed { index, tab ->
                val isSelected = index == selected
                RailItem(
                    tab.icon, stringResource(tab.label), isSelected, open,
                    onClick = { onSelect(index) },
                    modifier = if (isSelected) Modifier.focusRequester(state.selectedItem) else Modifier,
                )
            }
            Divider()
            ProfileItem(open, onProfile)
        }
    }
}

@Composable
private fun Divider() {
    Box(
        Modifier.padding(horizontal = 14.dp).fillMaxWidth().height(1.dp)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    )
}

@Composable
private fun RailItem(
    @DrawableRes icon: Int,
    label: String,
    selected: Boolean,
    open: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    // primary, not primaryContainer: some themes (Oriax) give the container a different hue from the accent
    val content = if (selected) colors.onPrimary else colors.onSurfaceVariant
    Row(
        modifier
            .fillMaxWidth()
            .height(ItemHeight)
            .clip(CircleShape)
            .background(if (selected) colors.primary else Color.Transparent, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = ItemPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (open) Arrangement.spacedBy(LabelGap) else Arrangement.Center,
    ) {
        Icon(
            painterResource(icon),
            contentDescription = if (open) null else label,
            tint = content,
            modifier = Modifier.size(IconSize),
        )
        if (open) {
            Text(
                label,
                color = content,
                fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
            )
        }
    }
}

/** The account's picture, which opens the same sheet as the picture on Home. */
@Composable
private fun ProfileItem(open: Boolean, onClick: () -> Unit) {
    val label = stringResource(R.string.rail_profile)
    Row(
        Modifier
            .fillMaxWidth()
            .height(ItemHeight)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (open) Arrangement.spacedBy(LabelGap) else Arrangement.Center,
    ) {
        AndroidView(
            factory = { ImageView(it).apply { contentDescription = label } },
            update = { HomePageAdapterHelper.bindServiceAvatar(it) },
            modifier = Modifier.padding(start = if (open) ItemPadding - 4.dp else 0.dp).size(PictureSize).clip(CircleShape),
        )
        if (open) {
            Text(
                label,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
            )
        }
    }
}

// A floating pill like AniMex's and Dartotsu's side bar: 64 dp of round icon buttons, wider with names on TV focus.
private val ClosedWidth = 64.dp
private val OpenWidth = 220.dp
private val PillMargin = 12.dp
private val PillPadding = 8.dp
private val PillElevation = 6.dp
private val PillShape = RoundedCornerShape(32.dp)
private val ItemHeight = 48.dp
private val ItemPadding = 14.dp
private val ItemGap = 6.dp
private val IconSize = 22.dp
private val LabelGap = 14.dp
private val PictureSize = 30.dp
