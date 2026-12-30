package ani.dantotsu.media

import ani.dantotsu.ui.components.bouncyPress
import androidx.compose.foundation.layout.defaultMinSize
import android.view.ViewOutlineProvider
import android.graphics.Outline
import android.os.Build
import android.view.View
import androidx.compose.ui.platform.LocalDensity
import ani.dantotsu.ui.theme.padding
import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.ActivityOptionsCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.fragment.app.FragmentActivity
import ani.dantotsu.R
import ani.dantotsu.blurImage
import ani.dantotsu.connections.mapping.IdMapper
import ani.dantotsu.loadCardCover
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.ui.theme.PoppinsFamily
import java.io.Serializable

// ---- shared formatting -------------------------------------------------------------------------

internal fun cardScore(media: Media): String {
    val score = if (media.userScore == 0) media.meanScore ?: 0 else media.userScore
    return (score / 10.0).toString()
}

internal fun cardTotalChapters(media: Media): Int? {
    if (media.manga == null) return null
    val serviceOrMapper = media.manga.totalChapters ?: IdMapper.getCachedChapters(media)
    val extLatest = PrefManager.getNullableCustomVal("Selected-${media.id}", null, Selected::class.java)
        ?.latest
        ?.toInt()
        ?.takeIf { it > 0 }
    val loadedLatest = media.manga.chapters?.values?.maxOfOrNull {
        MediaNameAdapter.findChapterNumber(it.number)?.toInt() ?: 0
    }?.takeIf { it > 0 }
    return listOfNotNull(serviceOrMapper, extLatest, loadedLatest).maxOrNull()
}

internal fun cardAnimeCompact(media: Media): String {
    val anime = media.anime ?: return (cardTotalChapters(media) ?: "~").toString()
    val total = (anime.totalEpisodes ?: "~").toString()
    return if (anime.nextAiringEpisode != null) "${anime.nextAiringEpisode} | $total" else total
}

internal fun cardAnimeLarge(media: Media): String {
    val anime = media.anime ?: return "??"
    val total = (anime.totalEpisodes ?: "??").toString()
    return if (anime.nextAiringEpisode != null) "${anime.nextAiringEpisode} / $total" else total
}

// ---- navigation --------------------------------------------------------------------------------

private fun imageBitmap(imageView: ImageView): Bitmap? {
    val drawable = imageView.drawable ?: return null
    if (drawable is BitmapDrawable) return drawable.bitmap
    val width = if (drawable.intrinsicWidth > 0) drawable.intrinsicWidth else imageView.width
    val height = if (drawable.intrinsicHeight > 0) drawable.intrinsicHeight else imageView.height
    if (width <= 0 || height <= 0) return null
    val bitmap = try {
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    } catch (_: Exception) {
        return null
    }
    val canvas = Canvas(bitmap)
    drawable.setBounds(0, 0, canvas.width, canvas.height)
    drawable.draw(canvas)
    return bitmap
}

private fun smallBitmap(source: Bitmap?, maxDimension: Int): Bitmap? {
    if (source == null) return null
    val w = source.width
    val h = source.height
    val (nw, nh) = if (w > h) maxDimension to (h * (maxDimension.toFloat() / w)).toInt()
    else (w * (maxDimension.toFloat() / h)).toInt() to maxDimension
    return Bitmap.createScaledBitmap(source, nw, nh, true)
}

/** Opens the media details page, sharing the cover as a scene transition when [cover] is given. */
fun openMediaDetails(activity: Activity, media: Media, cover: ImageView?) {
    if (media.isSkeleton) return
    val bitmap = cover?.let { smallBitmap(imageBitmap(it), 100) }
    if (bitmap != null) MediaSingleton.bitmap = bitmap
    ContextCompat.startActivity(
        activity,
        Intent(activity, MediaDetailsActivity::class.java).putExtra("media", media as Serializable),
        if (cover != null) {
            ActivityOptionsCompat.makeSceneTransitionAnimation(
                activity, cover, ViewCompat.getTransitionName(cover) ?: "mediaCover"
            ).toBundle()
        } else null,
    )
}

/** Opens the quick list editor for [media] unless it is already open. */
fun openMediaListEditor(activity: FragmentActivity, media: Media): Boolean {
    if (media.isSkeleton) return false
    if (activity.supportFragmentManager.findFragmentByTag("list") != null) return false
    MediaListDialogSmallFragment.newInstance(media).show(activity.supportFragmentManager, "list")
    return true
}

// ---- pieces ------------------------------------------------------------------------------------

private val SkeletonColor = Color(0xFF2A2C36)

@Composable
internal fun ScoreBadge(media: Media, modifier: Modifier = Modifier) {
    ScoreBadge(scoreText = cardScore(media), isUserScore = media.userScore != 0, modifier = modifier)
}

@Composable
fun ScoreBadge(scoreText: String, isUserScore: Boolean = false, modifier: Modifier = Modifier) {
    val bg = if (isUserScore) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
    Row(
        modifier
            .clip(RoundedCornerShape(topStart = 20.dp))
            .background(bg)
            .padding(start = 8.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            scoreText,
            color = MaterialTheme.colorScheme.onPrimary,
            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp),
            modifier = Modifier.padding(start = 2.dp, top = 2.dp),
        )
        Icon(painterResource(R.drawable.ic_round_star_24), null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(12.dp))
    }
}

@Composable
fun OngoingDot(modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(16.dp)
            .clip(CircleShape)
            .background(Color(0xFF6BF170))
            .border(2.dp, Color(0xFF208358), CircleShape),
    )
}

/**
 * Rounds the view itself. A Compose clip on the parent is lost while a shared-element transition
 * draws the view in the window overlay, which showed square posters until the next screen opened.
 */
internal fun View.roundCorners(radiusDp: Float) {
    val radius = radiusDp * resources.displayMetrics.density
    outlineProvider = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) =
            outline.setRoundRect(0, 0, view.width, view.height, radius)
    }
    clipToOutline = true
}

/** The media cover as an ImageView (needed for the shared-element transition), reporting itself to [onView]. */
@Composable
internal fun CoverImage(media: Media, width: Int, height: Int, modifier: Modifier = Modifier, onView: (ImageView) -> Unit) {
    val density = LocalDensity.current
    val (widthPx, heightPx) = with(density) { width.dp.roundToPx() to height.dp.roundToPx() }
    AndroidView(
        factory = { ctx ->
            ImageView(ctx).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                transitionName = "mediaCover"
                roundCorners(16f)
                onView(this)
            }
        },
        update = { view ->
            // the shared-element transition hides its source view; a reused one must not stay blank
            view.visibility = View.VISIBLE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) view.transitionAlpha = 1f
            if (media.isSkeleton) view.setImageResource(R.drawable.skeleton_cover_placeholder)
            else view.loadCardCover(media, widthPx, heightPx)
        },
        modifier = modifier.size(width = width.dp, height = height.dp),
    )
}

/**
 * Poster card used in grids and rows (102x154 cover, score badge, unread badge, title and progress).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaCompactCard(
    media: Media,
    activity: FragmentActivity,
    modifier: Modifier = Modifier,
    fav: Boolean = false,
    isOtherUser: Boolean = false,
    showCalendarStreams: Boolean = false,
) {
    val skeleton = media.isSkeleton
    var cover: ImageView? = null
    val ongoing = media.status == stringResource(R.string.status_releasing)
    val press = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Column(
        modifier
            .width(114.dp) // item_media_compact: 146dp frame with -16dp side margins
            .bouncyPress(press)
            .combinedClickable(
                interactionSource = press,
                indication = androidx.compose.foundation.LocalIndication.current,
                enabled = !skeleton,
                onClick = { openMediaDetails(activity, media, cover) },
                onLongClick = { if (!isOtherUser) openMediaListEditor(activity, media) },
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.padding(vertical = 6.dp, horizontal = 6.dp)) {
            Surface(shape = RoundedCornerShape(16.dp), shadowElevation = 4.dp) {
                Box {
                    CoverImage(media, 102, 154) { cover = it }
                    if (!skeleton) {
                        ScoreBadge(media, Modifier.align(Alignment.BottomEnd))
                        UnreadBadge(media, Modifier.align(Alignment.TopStart))
                    }
                }
            }
            if (ongoing && !skeleton) OngoingDot(Modifier.align(Alignment.BottomStart))
        }
        if (!skeleton && media.relation != null) RelationRow(media)
        Column(Modifier.width(108.dp).padding(bottom = 10.dp)) {
            if (skeleton) CompactSkeletonText() else CompactCardText(media, fav, showCalendarStreams)
        }
    }
}

@Composable
private fun UnreadBadge(media: Media, modifier: Modifier) {
    val unread = unreadCount(media) ?: return
    Box(
        modifier
            .padding(6.dp)
            .defaultMinSize(minWidth = 20.dp, minHeight = 20.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.primary)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            unread, color = MaterialTheme.colorScheme.onPrimary,
            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 11.sp),
        )
    }
}

@Composable
private fun RelationRow(media: Media) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(bottom = 4.dp).alpha(0.58f),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painterResource(if (media.anime != null) R.drawable.ic_round_movie_filter_24 else R.drawable.ic_round_import_contacts_24),
            null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(18.dp),
        )
        Text(
            "${media.relation}  ".uppercase(),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = if (media.relation!!.contains('\n')) 2 else 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
            style = TextStyle(fontFamily = PoppinsFamily, fontStyle = FontStyle.Italic, fontSize = 12.sp),
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

@Composable
private fun CompactSkeletonText() {
    Box(Modifier.padding(vertical = 4.dp).size(width = 108.dp, height = 12.dp).clip(RoundedCornerShape(6.dp)).background(SkeletonColor))
    Box(Modifier.padding(top = 2.dp).size(width = 54.dp, height = 8.dp).clip(RoundedCornerShape(6.dp)).background(SkeletonColor))
}

@Composable
private fun CompactCardText(media: Media, fav: Boolean, showCalendarStreams: Boolean) {
    Text(
        media.userPreferredName,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        style = TextStyle(fontFamily = PoppinsFamily, fontSize = 14.sp, lineHeight = 17.sp),
        modifier = Modifier.width(108.dp),
    )
    if (!fav) {
        Row {
            Text(
                (media.userProgress ?: "~").toString(),
                color = MaterialTheme.colorScheme.secondary,
                style = TextStyle(fontFamily = PoppinsFamily, fontSize = 14.sp),
            )
            Text(
                " | " + if (media.anime != null) cardAnimeCompact(media) else cardTotalChapters(media)?.toString().orEmpty().ifEmpty { "??" },
                color = MaterialTheme.colorScheme.onSurface,
                style = TextStyle(fontFamily = PoppinsFamily, fontSize = 14.sp),
                modifier = Modifier.alpha(0.58f),
            )
        }
    }
    if (showCalendarStreams) {
        AndroidView(
            factory = { ctx -> LinearLayout(ctx).apply { gravity = android.view.Gravity.CENTER } },
            update = { OfficialStreamsUi.bindCircularStreamLogos(it, media, maxIcons = 4, iconSizeDp = 20) },
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        )
    }
}

private fun unreadCount(media: Media): String? {
    if (!media.cameFromContinue || !PrefManager.getVal<Boolean>(PrefName.ShowUnreadCount)) return null
    val total = if (media.anime != null) media.anime.nextAiringEpisode ?: media.anime.totalEpisodes
    else if (media.manga != null) cardTotalChapters(media) else null
    val progress = media.userProgress ?: 0
    if (total == null || total <= progress) return null
    val diff = total - progress
    return if (diff > 99) "99+" else diff.toString()
}

/** Wide card with blurred banner, cover, title and totals (the list-style layout). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaLargeCard(
    media: Media,
    activity: FragmentActivity,
    modifier: Modifier = Modifier,
    isOtherUser: Boolean = false,
) {
    var cover: ImageView? = null
    val ongoing = media.status == stringResource(R.string.status_releasing)
    val context = LocalContext.current
    val navBg = androidx.compose.ui.res.colorResource(R.color.nav_bg)
    val press = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Surface(
        modifier
            .fillMaxWidth()
            .padding(MaterialTheme.padding.small)
            .bouncyPress(press)
            .combinedClickable(
                interactionSource = press,
                indication = androidx.compose.foundation.LocalIndication.current,
                onClick = { openMediaDetails(activity, media, cover) },
                onLongClick = { if (!isOtherUser) openMediaListEditor(activity, media) },
            ),
        shape = RoundedCornerShape(28.dp),
        color = navBg,
    ) {
        Box {
            AndroidView(
                factory = { ctx -> ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP } },
                update = { blurImage(it, media.banner ?: media.cover) },
                // the blurred image draws past its 152 dp without a clip, as on the subscription cards
                modifier = Modifier.fillMaxWidth().height(152.dp).clipToBounds(),
            )
            AndroidView(
                factory = { ctx -> ImageView(ctx).apply { setImageResource(R.drawable.linear_gradient_nav) } },
                modifier = Modifier.fillMaxWidth().height(153.dp),
            )
            Row(Modifier.padding(MaterialTheme.padding.small)) {
                Box(Modifier.padding(MaterialTheme.padding.small)) {
                    Surface(shape = RoundedCornerShape(16.dp), shadowElevation = 4.dp) {
                        Box {
                            CoverImage(media, 108, 160) { cover = it }
                            ScoreBadge(media, Modifier.align(Alignment.BottomEnd))
                        }
                    }
                    if (ongoing) OngoingDot(Modifier.align(Alignment.BottomStart).alpha(0.8f))
                }
                Column(Modifier.align(Alignment.Bottom).padding(MaterialTheme.padding.small)) {
                    Text(
                        media.userPreferredName,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
                    )
                    val label: String
                    val count: String
                    if (media.anime != null) {
                        val plural = (media.anime.totalEpisodes ?: 0) != 1
                        label = " " + context.getString(if (plural) R.string.episode_plural else R.string.episode_singular)
                        count = cardAnimeLarge(media)
                    } else {
                        val chapters = cardTotalChapters(media)
                        label = " " + context.getString(if ((chapters ?: 0) != 1) R.string.chapter_plural else R.string.chapter_singular)
                        count = (chapters ?: "??").toString()
                    }
                    Row {
                        Text(count, color = MaterialTheme.colorScheme.onSurface, style = TextStyle(fontFamily = PoppinsFamily, fontSize = 14.sp))
                        Text(label, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.alpha(0.66f), style = TextStyle(fontFamily = PoppinsFamily, fontSize = 14.sp))
                    }
                }
            }
        }
    }
}
