package ani.dantotsu.media

import androidx.compose.foundation.lazy.grid.itemsIndexed
import ani.dantotsu.ui.components.startWithSharedImage
import ani.dantotsu.ui.components.TransitionImage
import androidx.compose.foundation.lazy.rememberLazyListState
import ani.dantotsu.ui.components.fadingEdges
import androidx.compose.foundation.basicMarquee
import androidx.compose.ui.draw.clipToBounds
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.navBarHeight
import ani.dantotsu.statusBarHeight
import ani.dantotsu.loadImage
import ani.dantotsu.ui.components.uniqueKeys
import com.flaviofaria.kenburnsview.KenBurnsView
import android.widget.ImageView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import ani.dantotsu.ui.theme.padding
import android.content.Intent
import android.widget.TextView
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import ani.dantotsu.ui.components.ProgressSpinner
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.FragmentActivity
import ani.dantotsu.R
import ani.dantotsu.copyToClipboard
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.theme.PoppinsFamily
import io.noties.markwon.Markwon
import java.io.Serializable

/**
 * Shared chrome for the character and staff screens: blurred banner with the cover overlapping it,
 * a title row with favourite and share, a close button, and a grid body supplied by [content].
 */
@Composable
fun PersonScreen(
    title: String?,
    banner: String?,
    cover: String?,
    isFav: Boolean,
    showFav: Boolean,
    loading: Boolean,
    onClose: () -> Unit,
    onFav: () -> Unit,
    onShare: () -> Unit,
    onShareLong: () -> Unit,
    onCoverLong: () -> Unit,
    content: LazyGridScope.() -> Unit,
) {
    val onBackground = MaterialTheme.colorScheme.onBackground
    // old activity_character: span = screenWidth / 124, grid inset 12dp + 16dp, cover scaling away by 65% collapse
    val columns = (LocalConfiguration.current.screenWidthDp / 124).coerceAtLeast(1)
    val density = LocalDensity.current
    val statusBar = with(density) { statusBarHeight.toDp() }
    val navBar = with(density) { navBarHeight.toDp() }
    val bannerPx = with(density) { (400.dp + statusBar).toPx() }
    val gridState = rememberLazyGridState()
    val coverScale by remember {
        derivedStateOf {
            val percent = if (gridState.firstVisibleItemIndex > 0) 100f else gridState.firstVisibleItemScrollOffset * 100 / bannerPx
            ((65 - percent) / 65).coerceIn(0f, 1f)
        }
    }
    val animated = remember { PrefManager.getVal<Boolean>(PrefName.BannerAnimations) }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            state = gridState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 28.dp, end = 28.dp, bottom = 64.dp + navBar),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.bleed(28.dp)) {
                    Box(Modifier.fillMaxWidth().height(400.dp + statusBar)) {
                        AndroidView(
                            factory = { ctx ->
                                (if (animated) KenBurnsView(ctx) else ImageView(ctx)).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
                            },
                            update = { view ->
                                if (banner != null && view.tag != banner) {
                                    view.tag = banner
                                    view.loadImage(banner)
                                }
                            },
                            modifier = Modifier.fillMaxSize().clipToBounds(),
                        )
                        Box(
                            Modifier.fillMaxSize().background(
                                Brush.verticalGradient(listOf(colorResource(R.color.nav_bg_inv), MaterialTheme.colorScheme.background))
                            )
                        )
                        if (coverScale > 0f) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                shadowElevation = 16.dp,
                                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 32.dp)
                                    .graphicsLayer { scaleX = coverScale; scaleY = coverScale }
                                    .combinedClickableLong(onCoverLong),
                            ) {
                                TransitionImage(cover, "characterCover", Modifier.size(width = 172.dp, height = 256.dp))
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            title ?: "", color = onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
                            modifier = Modifier.weight(1f).padding(start = 24.dp).basicMarquee(iterations = Int.MAX_VALUE),
                        )
                        if (showFav) {
                            Icon(
                                painterResource(if (isFav) R.drawable.ic_round_favorite_24 else R.drawable.ic_round_favorite_border_24),
                                null, tint = colorResource(R.color.bg_opp),
                                modifier = Modifier.size(48.dp).clickable { onFav() }.padding(MaterialTheme.padding.small),
                            )
                        }
                        Icon(
                            painterResource(R.drawable.ic_round_share_24), null, tint = colorResource(R.color.bg_opp),
                            modifier = Modifier.size(48.dp).combinedClickableShare(onShare, onShareLong).padding(MaterialTheme.padding.small),
                        )
                    }
                }
            }
            if (loading) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.fillMaxWidth().padding(MaterialTheme.padding.large), contentAlignment = Alignment.Center) { ProgressSpinner() }
                }
            }
            content()
        }
        Surface(
            shape = CircleShape, color = MaterialTheme.colorScheme.background, shadowElevation = 2.dp,
            modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(MaterialTheme.padding.medium).size(32.dp).clickable { onClose() },
        ) {
            Icon(painterResource(R.drawable.ic_round_close_24), null, tint = onBackground, modifier = Modifier.padding(MaterialTheme.padding.extraSmall))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.combinedClickableLong(onLong: () -> Unit): Modifier =
    this.combinedClickable(onClick = {}, onLongClick = onLong)

@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.combinedClickableShare(onClick: () -> Unit, onLong: () -> Unit): Modifier =
    this.combinedClickable(onClick = onClick, onLongClick = onLong)

/** Draws past the grid's side padding by [side] on each edge. */
fun Modifier.bleed(side: Dp): Modifier = layout { measurable, constraints ->
    val width = constraints.maxWidth + side.roundToPx() * 2
    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-side.roundToPx(), 0) }
}

/** A markdown block rendered with Markwon, as used for character and staff descriptions. */
@Composable
fun MarkdownText(markwon: Markwon, markdown: String, modifier: Modifier = Modifier, alpha: Float = 1f) {
    val color = MaterialTheme.colorScheme.onBackground.toArgb()
    AndroidView(
        factory = { ctx -> TextView(ctx).apply { setTextIsSelectable(true) } },
        update = {
            it.setTextColor(color)
            it.alpha = alpha
            markwon.setMarkdown(it, markdown)
        },
        modifier = modifier,
    )
}

/** item_title: the centred year heading above a studio's or staff member's works. */
@Composable
fun YearTitle(text: String) {
    Text(
        text, color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center,
        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp),
        modifier = Modifier.fillMaxWidth().padding(32.dp),
    )
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text, color = MaterialTheme.colorScheme.onBackground,
        style = ani.dantotsu.ui.components.emphasized(TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp)),
        modifier = modifier.padding(MaterialTheme.padding.small),
    )
}

/** A character or staff poster (102x154) with the name and role below, as in horizontal credit rows. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PersonCard(image: String?, name: String?, role: String?, target: Class<*>, extraKey: String, extra: Serializable, copyName: Boolean = true) {
    val context = LocalContext.current
    var view: ImageView? = null
    Column(
        Modifier.width(110.dp).padding(horizontal = 4.dp).combinedClickable(
            onClick = { startWithSharedImage(context, Intent(context, target).putExtra(extraKey, extra), view) },
            onLongClick = { if (copyName) copyToClipboard(name ?: "") },
        )
    ) {
        Surface(Modifier.padding(6.dp).size(width = 102.dp, height = 154.dp), shape = RoundedCornerShape(16.dp), shadowElevation = 4.dp) {
            TransitionImage(image, "characterCover", Modifier.fillMaxSize()) { view = it }
        }
        Text(
            name ?: "", color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = TextStyle(fontFamily = PoppinsFamily, fontSize = 14.sp),
            modifier = Modifier.padding(horizontal = 6.dp),
        )
        if (!role.isNullOrBlank() && role != "null") {
            Text(
                role.uppercase(), color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
                style = TextStyle(fontFamily = PoppinsFamily, fontSize = 12.sp, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp).alpha(0.58f),
            )
        }
    }
}

/** Renders each media as a [MediaCompactCard] centred in its grid cell. */
fun LazyGridScope.mediaCards(list: List<Media>, activity: FragmentActivity) {
    val keys = list.uniqueKeys { it.id }
    itemsIndexed(list, key = { i, _ -> keys[i] }) { _, media ->
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) { MediaCompactCard(media, activity) }
    }
}

@Composable
fun <T> HorizontalRow(list: List<T>, padding: Dp = 0.dp, itemContent: @Composable (T) -> Unit) {
    val state = rememberLazyListState()
    LazyRow(Modifier.fadingEdges(state, horizontal = true), state, androidx.compose.foundation.layout.PaddingValues(horizontal = padding)) {
        items(list) { itemContent(it) }
    }
}
