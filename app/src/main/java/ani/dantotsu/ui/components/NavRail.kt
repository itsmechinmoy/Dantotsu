package ani.dantotsu.ui.components

import android.widget.ImageView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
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

/** How far the page sits from the start edge, so the closed menu never covers it. */
fun railContentStart(layout: ScreenLayout) = if (layout == ScreenLayout.TABLET) TabletWidth else ClosedWidth

/**
 * The side menu that takes the floating bottom bar's place on tablets and TVs: Search, the main
 * screen's [tabs], and the profile. A tablet shows it open with names. A TV shows icons only and
 * opens it with names while it has focus, over the dimmed page.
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
    val open = layout == ScreenLayout.TABLET || state.hasFocus
    val width by animateDpAsState(
        when {
            layout == ScreenLayout.TABLET -> TabletWidth
            open -> OpenWidth
            else -> ClosedWidth
        },
        label = "railWidth",
    )
    Column(
        modifier
            .width(width)
            .fillMaxHeight()
            .background(railBackground(layout, open))
            .onFocusChanged { state.hasFocus = it.hasFocus }
            .focusGroup()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = RailPadding, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(ItemGap),
    ) {
        RailItem(R.drawable.ic_round_search_24, stringResource(R.string.search), selected = false, open = open, onClick = onSearch)
        Spacer(Modifier.height(SectionGap))
        tabs.forEachIndexed { index, tab ->
            val isSelected = index == selected
            RailItem(
                tab.icon, stringResource(tab.label), isSelected, open,
                onClick = { onSelect(index) },
                modifier = if (isSelected) Modifier.focusRequester(state.selectedItem) else Modifier,
            )
        }
        Spacer(Modifier.weight(1f))
        ProfileItem(open, onProfile)
    }
}

@Composable
private fun railBackground(layout: ScreenLayout, open: Boolean): Brush {
    val colors = MaterialTheme.colorScheme
    return when {
        layout == ScreenLayout.TABLET -> Brush.horizontalGradient(listOf(colors.surfaceContainerLow, colors.surfaceContainerLow))
        // the closed menu fades into the page, so the page's art shows through on the TV
        open -> Brush.horizontalGradient(listOf(colors.background, colors.background.copy(alpha = 0.96f)))
        else -> Brush.horizontalGradient(listOf(colors.background.copy(alpha = 0.9f), Color.Transparent))
    }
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
    val shape = RoundedCornerShape(ItemHeight / 2)
    val content = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant
    Row(
        modifier
            .fillMaxWidth()
            .height(ItemHeight)
            .clip(shape)
            .background(if (selected) colors.primaryContainer else Color.Transparent, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = ItemPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LabelGap),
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
            .clip(CircleShape)
            .background(Color.Transparent, CircleShape)
            .clickable(onClick = onClick)
            .padding(PicturePadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LabelGap),
    ) {
        AndroidView(
            factory = { ImageView(it).apply { contentDescription = label } },
            update = { HomePageAdapterHelper.bindServiceAvatar(it) },
            modifier = Modifier.size(PictureSize).clip(CircleShape),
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

// Sizes from Saikou Neo's TV rail: 72 dp closed, 240 dp open, 44 dp items with 20 dp icons.
private val ClosedWidth = 72.dp
private val OpenWidth = 240.dp
private val TabletWidth = 220.dp
private val RailPadding = 14.dp
private val ItemHeight = 44.dp
private val ItemPadding = 12.dp
private val ItemGap = 8.dp
private val SectionGap = 16.dp
private val IconSize = 20.dp
private val LabelGap = 14.dp
private val PictureSize = 36.dp
private val PicturePadding = 4.dp
