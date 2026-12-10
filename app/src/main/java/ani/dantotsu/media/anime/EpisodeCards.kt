package ani.dantotsu.media.anime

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

@Composable
private fun NumberBadge(number: String, modifier: Modifier) {
    Box(modifier.padding(Dp(6f)).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f), RoundedCornerShape(Dp(8f))).padding(horizontal = Dp(8f), vertical = Dp(2f))) {
        Text(number, color = MaterialTheme.colorScheme.onSurface, style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp), maxLines = 1)
    }
}

@Composable
private fun ProgressLine(progress: Float?, modifier: Modifier) {
    if (progress == null) return
    Row(modifier.fillMaxWidth().height(Dp(2f))) {
        if (progress > 0f) Box(Modifier.weight(progress).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
        if (progress < 1f) Box(Modifier.weight(1f - progress).fillMaxHeight().background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f)))
    }
}

@Composable
private fun Thumb(s: EpisodeCardState, modifier: Modifier) {
    Box(modifier.clip(RoundedCornerShape(Dp(12f)))) {
        ThumbnailImage(s.thumbnail, Modifier.fillMaxSize())
        NumberBadge(s.number, Modifier.align(Alignment.TopStart))
        s.rating?.let {
            Text(it, color = Color.White, fontSize = 10.sp, modifier = Modifier.align(Alignment.TopEnd).padding(Dp(6f)))
        }
        if (s.viewed) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)))
            Icon(painterResource(R.drawable.ic_round_remove_red_eye_24), null, tint = Color.White, modifier = Modifier.align(Alignment.Center).size(Dp(28f)))
        }
        ProgressLine(s.progress, Modifier.align(Alignment.BottomStart))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun EpisodeListCard(
    s: EpisodeCardState,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    onDownloadClick: () -> Unit,
    onDownloadLongClick: () -> Unit,
) {
    var expanded by remember(s.number) { mutableStateOf(false) }
    Box(
        Modifier.fillMaxWidth().padding(horizontal = Dp(8f), vertical = Dp(4f)).clip(RoundedCornerShape(Dp(16f)))
            .background(if (s.filler) Color(0x33FFA000) else MaterialTheme.colorScheme.surfaceContainer)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Row(Modifier.padding(Dp(8f)), verticalAlignment = Alignment.CenterVertically) {
            Thumb(s, Modifier.size(width = Dp(164f), height = Dp(109f)))
            Column(Modifier.weight(1f).padding(horizontal = Dp(10f))) {
                if (s.filler) Text(stringFiller(), color = Color(0xFFFFA000), fontSize = 11.sp)
                Text(
                    s.title, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
                )
                s.date?.let { Text(it, color = MaterialTheme.colorScheme.onSurface, fontSize = 11.sp, modifier = Modifier.alpha(0.58f)) }
                if (s.hasSub || s.hasDub) {
                    Row(Modifier.padding(top = Dp(2f)), horizontalArrangement = Arrangement.spacedBy(Dp(6f))) {
                        if (s.hasSub) Icon(painterResource(R.drawable.ic_sub_cc_outline_24), null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(Dp(17f)))
                        if (s.hasDub) Icon(painterResource(R.drawable.ic_dub_mic_outline_24), null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(Dp(17f)))
                    }
                }
                if (!s.downloadStatus.isNullOrEmpty()) {
                    Text(s.downloadStatus, color = MaterialTheme.colorScheme.primary, fontSize = 11.sp)
                } else if (!s.desc.isNullOrBlank() && s.download != DownloadUi.RUNNING && s.download != DownloadUi.DONE) {
                    Text(
                        s.desc, color = MaterialTheme.colorScheme.onSurface, fontSize = 11.sp,
                        maxLines = if (expanded) 100 else 3, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.alpha(0.7f).clickable { expanded = !expanded },
                    )
                }
            }
            DownloadButton(s.download, onDownloadClick, onDownloadLongClick)
        }
    }
}

@Composable
private fun stringFiller() = androidx.compose.ui.res.stringResource(R.string.filler)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DownloadButton(state: DownloadUi, onClick: () -> Unit, onLongClick: () -> Unit) {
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
    Icon(
        painterResource(icon), null, tint = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.rotate(angle).combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(Dp(8f)),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun EpisodeGridCard(s: EpisodeCardState, onClick: () -> Unit, onLongClick: (() -> Unit)?) {
    Column(
        Modifier.fillMaxWidth().padding(Dp(4f)).clip(RoundedCornerShape(Dp(12f)))
            .background(if (s.filler) Color(0x33FFA000) else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Thumb(s, Modifier.fillMaxWidth().height(Dp(100f)))
        Text(
            s.title, color = MaterialTheme.colorScheme.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis,
            style = TextStyle(fontFamily = PoppinsFamily, fontSize = 13.sp), modifier = Modifier.padding(Dp(4f)),
        )
        s.date?.let { Text(it, color = MaterialTheme.colorScheme.onBackground, fontSize = 10.sp, modifier = Modifier.padding(horizontal = Dp(4f)).alpha(0.58f)) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun EpisodeCompactCard(s: EpisodeCardState, onClick: () -> Unit, onLongClick: (() -> Unit)?) {
    Box(
        Modifier.width(Dp(72f)).padding(Dp(4f)).clip(RoundedCornerShape(Dp(12f)))
            .background(if (s.filler) Color(0x33FFA000) else MaterialTheme.colorScheme.surfaceContainer)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(vertical = Dp(12f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            s.number, color = MaterialTheme.colorScheme.onSurface, maxLines = 1,
            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
            modifier = Modifier.alpha(if (s.viewed) 0.4f else 1f),
        )
        ProgressLine(s.progress, Modifier.align(Alignment.BottomCenter))
    }
}

/** A manga / novel chapter row: number, optional status line, date · scanlator, viewed marker and download button. */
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
) {
    Box(
        Modifier.fillMaxWidth().padding(horizontal = Dp(8f), vertical = Dp(4f)).clip(RoundedCornerShape(Dp(16f)))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Row(Modifier.padding(horizontal = Dp(12f), vertical = Dp(8f)), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).alpha(if (viewed) 0.5f else 1f)) {
                Text(
                    number, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
                )
                if (!status.isNullOrEmpty()) Text(status, color = MaterialTheme.colorScheme.primary, fontSize = 11.sp)
                val sub = listOfNotNull(date?.takeIf { it.isNotEmpty() }, scanlator).joinToString(" · ")
                if (sub.isNotEmpty()) Text(sub, color = MaterialTheme.colorScheme.onSurface, fontSize = 11.sp, modifier = Modifier.alpha(0.58f))
            }
            if (viewed) Icon(painterResource(R.drawable.ic_round_remove_red_eye_24), null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(end = Dp(4f)).size(Dp(20f)))
            DownloadButton(download, onDownloadClick, onDownloadLongClick)
        }
    }
}
