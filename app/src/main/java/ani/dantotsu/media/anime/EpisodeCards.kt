package ani.dantotsu.media.anime

import ani.dantotsu.settings.pullUp
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.draw.shadow
import ani.dantotsu.ui.components.ProgressSpinner
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.IntrinsicSize
import android.widget.ImageView
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import ani.dantotsu.R
import ani.dantotsu.loadImage
import ani.dantotsu.ui.theme.PoppinsFamily
import kotlinx.coroutines.delay

enum class DownloadUi { HIDDEN, IDLE, RUNNING, DONE }

/** Everything one episode / chapter cell needs to draw; built per bind by the adapters. */
class EpisodeCardState(
    val number: String,
    val title: String,
    val thumbnail: Any?,
    val date: String? = null,
    val rating: String? = null,
    val filler: Boolean = false,
    val viewed: Boolean = false,
    val progress: Float? = null,
    val hasSub: Boolean = false,
    val hasDub: Boolean = false,
    val desc: String? = null,
    val downloadStatus: String? = null,
    val download: DownloadUi = DownloadUi.HIDDEN,
)

/** An episode thumbnail loaded through the app's Glide setup (accepts a GlideUrl with headers). */
@Composable
fun ThumbnailImage(model: Any?, modifier: Modifier) {
    AndroidView(
        factory = { ctx -> ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP } },
        update = {
            if (model is String?) it.loadImage(model)
            else com.bumptech.glide.Glide.with(it).load(model).override(400, 0).into(it)
        },
        modifier = modifier,
    )
}

/** `@color/filler` differs between the light and dark themes. */
private val FillerColor
    @Composable get() = colorResource(R.color.filler)
private val CoverWhite = Color(0xFFEEEEEE)
private val RatingBackground = Color(0xB3000000)
private val Bold = FontWeight.Bold

private fun bold(size: Int, lineHeight: Int? = null, italic: Boolean = false) = TextStyle(
    fontFamily = PoppinsFamily, fontWeight = Bold, fontSize = size.sp,
    lineHeight = lineHeight?.sp ?: androidx.compose.ui.unit.TextUnit.Unspecified,
    fontStyle = if (italic) androidx.compose.ui.text.font.FontStyle.Italic else androidx.compose.ui.text.font.FontStyle.Normal,
)

@Composable
private fun ProgressLine(progress: Float?, modifier: Modifier, emptyColor: Color = Color(0x80FFFFFF)) {
    if (progress == null) return
    Row(modifier.fillMaxWidth().height(2.dp)) {
        if (progress > 0f) Box(Modifier.weight(progress).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
        if (progress < 1f) Box(Modifier.weight(1f - progress).fillMaxHeight().background(emptyColor))
    }
}

@Composable
private fun RatingChip(text: String, modifier: Modifier) {
    Text(
        text, color = Color.White, style = bold(10),
        modifier = modifier.background(RatingBackground, RoundedCornerShape(6.dp)).padding(horizontal = 4.dp, vertical = 2.dp),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun EpisodeListCard(
    s: EpisodeCardState,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    onDownloadClick: () -> Unit,
    onDownloadLongClick: () -> Unit,
    index: Int = -1,
    count: Int = 0,
) {
    var expanded by remember(s.number) { mutableStateOf(false) }
    val grouped = ani.dantotsu.ui.components.groupedRowShape(index, count)
    Box(
        Modifier.fillMaxWidth()
            .then(if (grouped != null) Modifier.padding(ani.dantotsu.ui.components.groupedRowPadding(index, count)) else Modifier.padding(8.dp))
            .clip(grouped ?: RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        if (s.filler) Box(Modifier.matchParentSize().background(FillerColor))
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
                EpisodeThumbnail(s)
                EpisodeInfo(s, Modifier.weight(1f))
                DownloadButton(s.download, onDownloadClick, onDownloadLongClick)
            }
            if (!s.downloadStatus.isNullOrEmpty()) {
                Text(
                    s.downloadStatus, color = MaterialTheme.colorScheme.onBackground, maxLines = 5, overflow = TextOverflow.Ellipsis,
                    style = bold(14, 15), modifier = Modifier.fillMaxWidth().padding(16.dp),
                )
            }
            if (!s.desc.isNullOrBlank()) {
                Text(
                    s.desc, color = MaterialTheme.colorScheme.onBackground,
                    maxLines = if (expanded) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = PoppinsFamily, fontSize = 14.sp, lineHeight = 16.sp),
                    modifier = Modifier.fillMaxWidth().alpha(0.58f).clickable { expanded = !expanded }.padding(16.dp),
                )
            }
        }
        if (s.viewed) Box(Modifier.matchParentSize().alpha(0.33f).background(MaterialTheme.colorScheme.background))
    }
}

/** The episode card's thumbnail: black, 164 x 109 image, number tab, progress line, eye and rating. */
@Composable
private fun EpisodeThumbnail(s: EpisodeCardState) {
    // thumbnail card: black, 164 x 109 image, number tab, progress line, eye and rating
    Box(Modifier.fillMaxHeight().heightIn(min = 109.dp).width(164.dp).clip(RoundedCornerShape(16.dp)).background(Color.Black)) {
        ProgressSpinner(Modifier.align(Alignment.Center).size(32.dp))
        ThumbnailImage(s.thumbnail, Modifier.align(Alignment.Center).size(width = 164.dp, height = 109.dp))
        Box(
            Modifier.offset(x = (-10).dp, y = (-18).dp).clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.onBackground),
        ) {
            Text(
                s.number, color = MaterialTheme.colorScheme.background, style = bold(20),
                modifier = Modifier.padding(start = 16.dp, top = 19.dp, end = 8.dp),
            )
        }
        ProgressLine(s.progress, Modifier.align(Alignment.BottomStart))
        if (s.viewed) {
            Icon(
                painterResource(R.drawable.ic_round_remove_red_eye_24), null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.BottomStart).padding(start = 8.dp, bottom = 8.dp),
            )
        }
        s.rating?.let { RatingChip(it, Modifier.align(Alignment.BottomEnd).padding(4.dp)) }
    }
}

/** The episode card's filler mark, title, date and sub/dub icons. */
@Composable
private fun EpisodeInfo(s: EpisodeCardState, modifier: Modifier) {
    Column(
        modifier.heightIn(min = 92.dp).padding(vertical = 8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        if (s.filler) {
            Text(
                stringFiller(), color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center,
                style = bold(14, 15, italic = true), modifier = Modifier.fillMaxWidth(),
            )
        }
        Text(
            s.title, color = MaterialTheme.colorScheme.onBackground, maxLines = 5, overflow = TextOverflow.Ellipsis,
            style = bold(14, 15), modifier = Modifier.fillMaxWidth().padding(start = 4.dp),
        )
        s.date?.let {
            Text(
                it, color = MaterialTheme.colorScheme.onBackground,
                style = TextStyle(fontFamily = PoppinsFamily, fontSize = 11.sp),
                modifier = Modifier.fillMaxWidth().padding(start = 4.dp, top = 2.dp).alpha(0.6f),
            )
        }
        if (s.hasSub || s.hasDub) {
            Row(Modifier.padding(start = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (s.hasSub) Icon(
                    painterResource(R.drawable.ic_sub_cc_outline_24), null,
                    tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(17.dp).alpha(0.78f),
                )
                if (s.hasDub) Icon(
                    painterResource(R.drawable.ic_dub_mic_outline_24), null,
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(start = if (s.hasSub) 6.dp else 0.dp).size(17.dp).alpha(0.78f),
                )
            }
        }
    }
}

@Composable
private fun stringFiller() = androidx.compose.ui.res.stringResource(R.string.filler)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DownloadButton(state: DownloadUi, onClick: () -> Unit, onLongClick: () -> Unit, width: Dp = 48.dp) {
    if (state == DownloadUi.HIDDEN) return
    var showDelete by remember(state) { mutableStateOf(false) }
    LaunchedEffect(state) {
        if (state == DownloadUi.DONE) {
            delay(1000)
            showDelete = true
        }
    }
    val angle = if (state == DownloadUi.RUNNING) {
        val t = rememberInfiniteTransition(label = "dl")
        val a by t.animateFloat(0f, 360f, infiniteRepeatable(tween(1000, easing = LinearEasing), RepeatMode.Restart), label = "spin")
        a
    } else 0f
    val icon = when (state) {
        DownloadUi.RUNNING -> R.drawable.ic_sync
        DownloadUi.DONE -> if (showDelete) R.drawable.ic_round_delete_24 else R.drawable.ic_circle_check
        else -> R.drawable.ic_download_24
    }
    // the old ImageButton: transparent, 48dp tall, tinted colorOnBackground
    Box(
        Modifier.size(width = width, height = 48.dp).combinedClickable(onClick = onClick, onLongClick = onLongClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.rotate(angle))
    }
}


@OptIn(ExperimentalFoundationApi::class)
@Composable
fun EpisodeGridCard(s: EpisodeCardState, onClick: () -> Unit, onLongClick: (() -> Unit)?) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        Modifier.fillMaxWidth().padding(8.dp).height(96.dp)
            .shadow(12.dp, shape).clip(shape).background(MaterialTheme.colorScheme.background)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        ThumbnailImage(s.thumbnail, Modifier.fillMaxSize())
        Box(Modifier.matchParentSize().alpha(0.6f).background(Color.Black))
        if (s.filler) Box(Modifier.matchParentSize().background(FillerColor))
        Text(
            s.number, color = CoverWhite, maxLines = 1, softWrap = false, textAlign = TextAlign.End,
            style = bold(48), overflow = TextOverflow.Visible,
            modifier = Modifier.align(Alignment.BottomEnd).offset(y = 16.dp).padding(end = 8.dp).alpha(0.5f),
        )
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            if (s.filler) {
                Text(stringFiller(), color = CoverWhite, textAlign = TextAlign.Center, style = bold(14, 15, italic = true), modifier = Modifier.fillMaxWidth())
            }
            Text(
                s.title, color = CoverWhite, maxLines = 3, overflow = TextOverflow.Ellipsis,
                style = bold(14, 14), modifier = Modifier.fillMaxWidth().offset(y = (-4).dp),
            )
            s.date?.let {
                Text(it, color = CoverWhite, maxLines = 1, style = bold(10), modifier = Modifier.fillMaxWidth().padding(top = 2.dp).alpha(0.5f))
            }
        }
        ProgressLine(s.progress, Modifier.align(Alignment.BottomStart), emptyColor = Color.Transparent)
        if (s.viewed) {
            Box(Modifier.matchParentSize().alpha(0.33f).background(colorResource(R.color.bg)))
            Icon(
                painterResource(R.drawable.ic_round_remove_red_eye_24), null, tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
            )
        }
        s.rating?.let { RatingChip(it, Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 8.dp)) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun EpisodeCompactCard(s: EpisodeCardState, onClick: () -> Unit, onLongClick: (() -> Unit)?) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        Modifier.fillMaxWidth().padding(8.dp).height(64.dp).clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        ProgressLine(s.progress, Modifier.align(Alignment.BottomStart), emptyColor = Color.Transparent)
        if (s.filler) Box(Modifier.matchParentSize().background(FillerColor))
        Text(s.number, color = MaterialTheme.colorScheme.onBackground, style = bold(16), modifier = Modifier.align(Alignment.Center))
        if (s.viewed) Box(Modifier.matchParentSize().alpha(0.33f).background(MaterialTheme.colorScheme.background))
    }
}

/** A manga / novel chapter row, as the old item_chapter_list: number, eye, download, date • scanlator, progress title. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChapterListCard(
    number: String,
    status: String?,
    date: String?,
    scanlator: String?,
    viewed: Boolean,
    download: DownloadUi,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    onDownloadClick: () -> Unit,
    onDownloadLongClick: () -> Unit,
    index: Int = -1,
    count: Int = 0,
    badges: ani.dantotsu.media.manga.ChapterBadges? = null,
    onInfoClick: (() -> Unit)? = null,
) {
    val grouped = ani.dantotsu.ui.components.groupedRowShape(index, count, outer = 20.dp, inner = 4.dp)
    val shape = grouped ?: RoundedCornerShape(12.dp)
    val onBackground = MaterialTheme.colorScheme.onBackground
    Box(
        Modifier.fillMaxWidth()
            .then(if (grouped != null) Modifier.padding(ani.dantotsu.ui.components.groupedRowPadding(index, count)) else Modifier.padding(8.dp))
            .clip(shape).background(MaterialTheme.colorScheme.surfaceVariant)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Column(Modifier.fillMaxWidth().alpha(if (badges?.isLocked == true && !viewed) 0.58f else 1f)) {
            Row(Modifier.fillMaxWidth().height(65.dp), verticalAlignment = Alignment.CenterVertically) {
                ChapterTitleRow(number, badges, onBackground, Modifier.weight(1f))
                ChapterTrailingActions(viewed, badges, onBackground, onInfoClick, download, onDownloadClick, onDownloadLongClick)
            }
            ChapterMetaFooter(date, scanlator, status, badges, onBackground)
        }
        if (viewed) Box(Modifier.matchParentSize().alpha(0.33f).background(MaterialTheme.colorScheme.background))
    }
}

@Composable
private fun ChapterTitleRow(
    number: String,
    badges: ani.dantotsu.media.manga.ChapterBadges?,
    onBackground: Color,
    modifier: Modifier,
) {
    Row(
        modifier = modifier.height(48.dp).padding(start = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (badges?.isLocked == true) {
            Icon(painterResource(R.drawable.ic_round_lock_24), null, tint = onBackground, modifier = Modifier.size(16.dp))
        } else if (badges?.isUnlocked == true) {
            Icon(painterResource(R.drawable.ic_round_lock_open_24), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
        }
        Text(
            number, color = onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis, style = bold(16),
            modifier = Modifier.weight(1f, fill = false),
        )
        if (badges?.hasMusic == true) {
            Icon(painterResource(R.drawable.ic_round_music_note_24), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
        }
    }
}

@Composable
private fun ChapterTrailingActions(
    viewed: Boolean,
    badges: ani.dantotsu.media.manga.ChapterBadges?,
    onBackground: Color,
    onInfoClick: (() -> Unit)?,
    download: DownloadUi,
    onDownloadClick: () -> Unit,
    onDownloadLongClick: () -> Unit,
) {
    if (viewed) {
        Box(Modifier.padding(end = 4.dp).size(width = 24.dp, height = 48.dp), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_round_remove_red_eye_24), null, tint = onBackground)
        }
    }
    val hasDetails = badges != null && (badges.hasNote || badges.isLocked || badges.scheduledText != null || badges.viewsText != null || badges.likesText != null || badges.volume != null)
    if (onInfoClick != null && hasDetails) {
        Box(
            Modifier.size(width = 32.dp, height = 48.dp).clickable(onClick = onInfoClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.ic_round_info_24), null, tint = onBackground.copy(alpha = 0.72f), modifier = Modifier.size(18.dp))
        }
    }
    Box(Modifier.padding(end = 5.dp)) { DownloadButton(download, onDownloadClick, onDownloadLongClick, width = 24.dp) }
}

@Composable
private fun ChapterMetaFooter(
    date: String?,
    scanlator: String?,
    status: String?,
    badges: ani.dantotsu.media.manga.ChapterBadges?,
    onBackground: Color,
) {
    val extras = buildList {
        badges?.volume?.let { add(it) }
        badges?.language?.let { add(it) }
        badges?.scheduledText?.let { add(it) }
        badges?.viewsText?.let { add("👁 $it") }
        badges?.likesText?.let { add("♥ $it") }
    }
    val metaParts = listOfNotNull(
        date?.takeIf { it.isNotEmpty() },
        scanlator?.takeIf { it.isNotEmpty() },
        extras.takeIf { it.isNotEmpty() }?.joinToString(" • "),
    )
    if (metaParts.isNotEmpty()) {
        Row(Modifier.fillMaxWidth().pullUp(20).padding(start = 10.dp, end = 100.dp, bottom = 10.dp)) {
            Text(
                metaParts.joinToString(" \u2022 "),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = onBackground,
                style = bold(12),
                modifier = Modifier.alpha(0.6f),
            )
        }
    }
    if (!status.isNullOrEmpty()) {
        Text(
            status, color = onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis, style = bold(14),
            modifier = Modifier.pullUp(10).padding(start = 10.dp, bottom = 10.dp).alpha(0.66f),
        )
    }
}

/** A manga chapter with a thumbnail: the episode list card, with the metadata chapters actually have. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChapterThumbnailCard(
    state: EpisodeCardState,
    scanlator: String?,
    thumbnailWidth: Int,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    onDownloadClick: () -> Unit,
    onDownloadLongClick: () -> Unit,
    badges: ani.dantotsu.media.manga.ChapterBadges? = null,
    onInfoClick: (() -> Unit)? = null,
) {
    val onBackground = MaterialTheme.colorScheme.onBackground
    Box(
        Modifier.fillMaxWidth().padding(8.dp).clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Column(Modifier.fillMaxWidth().alpha(if (badges?.isLocked == true && !state.viewed) 0.58f else 1f)) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.fillMaxHeight().heightIn(min = 109.dp).width(thumbnailWidth.dp)
                        .clip(RoundedCornerShape(16.dp)).background(Color.Black),
                ) {
                    ThumbnailImage(state.thumbnail, Modifier.align(Alignment.Center).size(width = thumbnailWidth.dp, height = 109.dp))
                    if (state.number.isNotEmpty()) {
                        Box(
                            Modifier.offset(x = (-10).dp, y = (-18).dp).clip(RoundedCornerShape(16.dp)).background(onBackground),
                        ) {
                            Text(
                                state.number, color = MaterialTheme.colorScheme.background, style = bold(20),
                                modifier = Modifier.padding(start = 16.dp, top = 19.dp, end = 8.dp),
                            )
                        }
                    }
                    if (state.viewed) {
                        Icon(
                            painterResource(R.drawable.ic_round_remove_red_eye_24), null, tint = Color.White,
                            modifier = Modifier.align(Alignment.BottomStart).padding(start = 8.dp, bottom = 8.dp),
                        )
                    }
                    if (badges?.isLocked == true) {
                        Icon(
                            painterResource(R.drawable.ic_round_lock_24), null, tint = Color.White,
                            modifier = Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 6.dp).size(16.dp),
                        )
                    } else if (badges?.hasMusic == true) {
                        Icon(
                            painterResource(R.drawable.ic_round_music_note_24), null, tint = Color.White,
                            modifier = Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 6.dp).size(16.dp),
                        )
                    }
                }
                Column(
                    Modifier.weight(1f).heightIn(min = 92.dp).padding(start = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(state.title, color = onBackground, maxLines = 3, overflow = TextOverflow.Ellipsis, style = bold(14, 17))
                    val meta = listOfNotNull(
                        badges?.volume,
                        badges?.language,
                        state.date?.takeIf { it.isNotEmpty() },
                        scanlator?.takeIf { it.isNotEmpty() },
                        badges?.scheduledText,
                    )
                    if (meta.isNotEmpty()) {
                        Text(
                            meta.joinToString(" \u2022 "), color = onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            style = TextStyle(fontFamily = PoppinsFamily, fontSize = 11.sp),
                            modifier = Modifier.padding(top = 4.dp).alpha(0.6f),
                        )
                    }
                    if (!state.downloadStatus.isNullOrEmpty()) {
                        Text(
                            state.downloadStatus, color = onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            style = bold(12), modifier = Modifier.padding(top = 4.dp).alpha(0.66f),
                        )
                    }
                }
                if (onInfoClick != null && (badges?.hasNote == true || badges?.isLocked == true || badges?.scheduledText != null || badges?.viewsText != null || badges?.likesText != null || badges?.volume != null)) {
                    Box(
                        Modifier.size(width = 32.dp, height = 48.dp).clickable(onClick = onInfoClick),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(painterResource(R.drawable.ic_round_info_24), null, tint = onBackground.copy(alpha = 0.72f), modifier = Modifier.size(18.dp))
                    }
                }
                DownloadButton(state.download, onDownloadClick, onDownloadLongClick)
            }
        }
        if (state.viewed) Box(Modifier.matchParentSize().alpha(0.33f).background(MaterialTheme.colorScheme.background))
    }
}
