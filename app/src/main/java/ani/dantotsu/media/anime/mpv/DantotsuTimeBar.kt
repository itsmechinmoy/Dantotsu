package ani.dantotsu.media.anime.mpv

import androidx.compose.animation.core.animateFloat
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.dp
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.ui.components.ViewHandle
import ani.dantotsu.ui.components.handleLayer
import ani.dantotsu.ui.components.shown
import kotlin.math.roundToLong

/**
 * The player's seek bar, with chapter/AniSkip markers, the buffered part and touch scrubbing. The
 * player drives it through the calls the old `DantotsuTimeBar` view had; [PlayerTimeBar] draws it.
 */
@Stable
class DantotsuTimeBar : ViewHandle() {

    interface OnScrubListener {
        fun onScrubStart(timeBar: DantotsuTimeBar, position: Long)
        fun onScrubMove(timeBar: DantotsuTimeBar, position: Long)
        fun onScrubStop(timeBar: DantotsuTimeBar, position: Long, canceled: Boolean)
    }

    internal var duration by mutableLongStateOf(0L)
    internal var position by mutableLongStateOf(0L)
    internal var bufferedPosition by mutableLongStateOf(0L)
    internal var scrubPosition by mutableLongStateOf(0L)
    internal var scrubbing by mutableStateOf(false)
    internal var adGroupTimesMs: LongArray? by mutableStateOf(null)
    internal var playedAdGroups: BooleanArray? by mutableStateOf(null)

    private val listeners = mutableListOf<OnScrubListener>()
    private val windowPosition = IntArray(2)

    fun addListener(listener: OnScrubListener) {
        if (!listeners.contains(listener)) listeners += listener
    }

    fun removeListener(listener: OnScrubListener) {
        listeners -= listener
    }

    fun setForceDisabled(forceDisabled: Boolean) {
        isEnabled = !forceDisabled
    }

    fun setDuration(durationMs: Long) {
        duration = durationMs.coerceAtLeast(0L)
    }

    fun setPosition(positionMs: Long) {
        if (!scrubbing) position = positionMs.coerceAtLeast(0L)
    }

    fun setBufferedPosition(bufferedPositionMs: Long) {
        bufferedPosition = bufferedPositionMs.coerceAtLeast(0L)
    }

    fun setAdGroupTimesMs(extraAdGroupTimesMs: LongArray?, extraPlayedAdGroups: BooleanArray?, extraAdGroupCount: Int) {
        if (extraAdGroupCount <= 0 || extraAdGroupTimesMs == null) {
            adGroupTimesMs = null
            playedAdGroups = null
        } else {
            adGroupTimesMs = extraAdGroupTimesMs.copyOf(extraAdGroupCount)
            playedAdGroups = extraPlayedAdGroups?.copyOf(extraAdGroupCount) ?: BooleanArray(extraAdGroupCount)
        }
    }

    /** Where the bar sits in the window, as `View.getLocationInWindow`. */
    fun getLocationInWindow(out: IntArray) {
        out[0] = windowPosition[0]
        out[1] = windowPosition[1]
    }

    internal fun placedAt(x: Float, y: Float) {
        windowPosition[0] = x.toInt()
        windowPosition[1] = y.toInt()
    }

    /** Left and right seek by the user's seek time while the bar has D-pad focus. */
    internal fun onKeyDown(keyCode: Int): Boolean {
        val direction = when (keyCode) {
            AndroidKeyEvent.KEYCODE_DPAD_LEFT -> -1
            AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> 1
            else -> return false
        }
        if (!isEnabled || duration <= 0L) return false
        val step = PrefManager.getVal<Int>(PrefName.SeekTime) * 1000L
        val target = (position + direction * step).coerceIn(0L, duration)
        position = target
        listeners.toList().forEach { it.onScrubStart(this, target) }
        listeners.toList().forEach { it.onScrubStop(this, target, false) }
        return true
    }

    internal fun scrubStart(target: Long) {
        scrubbing = true
        scrubPosition = target
        listeners.toList().forEach { it.onScrubStart(this, target) }
    }

    internal fun scrubMove(target: Long) {
        if (!scrubbing) return
        scrubPosition = target
        listeners.toList().forEach { it.onScrubMove(this, target) }
    }

    internal fun scrubStop(target: Long, canceled: Boolean) {
        if (!scrubbing) return
        scrubbing = false
        if (!canceled) position = target
        listeners.toList().forEach { it.onScrubStop(this, target, canceled) }
    }
}

private val BarHeight = 2.dp
private val ThumbRadius = 6.dp
private val ThumbRadiusScrub = 9.dp
private val MarkerWidth = 2.dp

/** Draws [bar] 24dp tall: a 2dp track, the buffered and played parts, markers and the thumb. */
@Composable
fun PlayerTimeBar(bar: DantotsuTimeBar, modifier: Modifier = Modifier) {
    if (!bar.shown) return
    val played = MaterialTheme.colorScheme.primary
    val wave = if (ani.dantotsu.ui.theme.LocalExpressive.current) rememberWave(bar) else null
    Canvas(
        modifier
            .fillMaxWidth()
            .height(24.dp)
            .handleLayer(bar)
            .onGloballyPositioned { val at = it.positionInWindow(); bar.placedAt(at.x, at.y) }
            .onKeyEvent {
                it.type == KeyEventType.KeyDown && bar.onKeyDown(it.nativeKeyEvent.keyCode)
            }
            .focusable(enabled = bar.isEnabled)
            .scrubbing(bar),
    ) {
        if (wave != null) drawWavyTimeBar(bar, played, wave.amplitude.value, wave.phase.value)
        else drawTimeBar(bar, played)
    }
}

/** The M3 Expressive wave: how tall it is (0 when paused or scrubbing) and where it has travelled. */
private class WaveState(val amplitude: androidx.compose.runtime.State<Float>, val phase: androidx.compose.runtime.State<Float>)

/**
 * The bar has no play state, so a position that keeps moving counts as playing; the wave flattens
 * a moment after it stops, and while the user scrubs.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun rememberWave(bar: DantotsuTimeBar): WaveState {
    val moving by androidx.compose.runtime.produceState(false, bar.position) {
        value = true
        kotlinx.coroutines.delay(1500)
        value = false
    }
    val amplitude = androidx.compose.animation.core.animateFloatAsState(
        if (moving && !bar.scrubbing) 1f else 0f,
        MaterialTheme.motionScheme.slowEffectsSpec(), label = "amplitude",
    )
    val phase = androidx.compose.animation.core.rememberInfiniteTransition(label = "wave").animateFloat(
        0f, (2 * Math.PI).toFloat(),
        androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.tween(1600, easing = androidx.compose.animation.core.LinearEasing),
        ),
        label = "phase",
    )
    return androidx.compose.runtime.remember(amplitude, phase) { WaveState(amplitude, phase) }
}

/** Where along the bar, between the thumb's padding on either side, [x] points, as a time. */
private fun DantotsuTimeBar.timeAt(x: Float, width: Float, pad: Float): Long {
    val barWidth = (width - pad * 2).coerceAtLeast(1f)
    return (((x - pad) / barWidth).coerceIn(0f, 1f) * duration.toFloat()).roundToLong()
}

/**
 * Touch scrubbing. Like the view, it takes touches only while it can seek, so others reach the
 * player beneath.
 */
private fun Modifier.scrubbing(bar: DantotsuTimeBar): Modifier {
    if (!bar.isEnabled || bar.duration <= 0L) return this
    return pointerInput(bar) {
        awaitEachGesture {
            val down = awaitFirstDown()
            down.consume()
            val pad = ThumbRadiusScrub.toPx()
            fun target(x: Float) = bar.timeAt(x, size.width.toFloat(), pad)
            bar.scrubStart(target(down.position.x))
            var last = down.position.x
            var ended = false
            try {
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    last = change.position.x
                    change.consume()
                    if (!change.pressed) {
                        bar.scrubStop(target(last), canceled = false)
                        ended = true
                        break
                    }
                    bar.scrubMove(target(last))
                }
            } finally {
                if (!ended) bar.scrubStop(target(last), canceled = true)
            }
        }
    }
}

/** The track, the buffered and played parts, the chapter markers and the thumb. */
private fun DrawScope.drawTimeBar(bar: DantotsuTimeBar, played: Color) {
    val pad = ThumbRadiusScrub.toPx()
    val barHeight = BarHeight.toPx()
    val barWidth = (size.width - pad * 2).coerceAtLeast(1f)
    val top = size.height / 2f - barHeight / 2f
    val radius = CornerRadius(barHeight, barHeight)
    fun segment(end: Float, color: Color) =
        drawRoundRect(color, Offset(pad, top), Size(end - pad, barHeight), radius)
    fun xOf(timeMs: Long) = pad + barWidth * (timeMs.toFloat() / bar.duration).coerceIn(0f, 1f)

    segment(pad + barWidth, Color(0x55FFFFFF))
    if (bar.duration <= 0L) {
        drawCircle(played, ThumbRadius.toPx(), Offset(pad, size.height / 2f))
        return
    }
    segment(xOf(bar.bufferedPosition), Color(0x99FFFFFF))
    val playEnd = xOf(if (bar.scrubbing) bar.scrubPosition else bar.position)
    segment(playEnd, played)
    drawMarkers(bar, top, barHeight, ::xOf)
    val thumb = if (bar.scrubbing) ThumbRadiusScrub else ThumbRadius
    drawCircle(played, thumb.toPx(), Offset(playEnd, size.height / 2f))
}

/** The chapter and AniSkip markers, dimmer once played. */
private fun DrawScope.drawMarkers(bar: DantotsuTimeBar, top: Float, barHeight: Float, xOf: (Long) -> Float) {
    val marker = MarkerWidth.toPx()
    bar.adGroupTimesMs?.forEachIndexed { index, timeMs ->
        val x = xOf(timeMs)
        val color = if (bar.playedAdGroups?.getOrNull(index) == true) Color(0x66FFFFFF) else Color(0xA9FFFFFF)
        drawRect(color, Offset(x - marker / 2f, top), Size(marker, barHeight))
    }
}

private val WaveStroke = 4.dp
private val WaveHeight = 3.dp
private val WaveLength = 28.dp
private val TrackGap = 4.dp
private val ThumbWidth = 4.dp
private val ThumbHeight = 20.dp

/**
 * The M3 Expressive bar, as in Material's media player: the played part a travelling wave, a gap,
 * then a thicker rounded track; the thumb a short upright bar.
 */
private fun DrawScope.drawWavyTimeBar(bar: DantotsuTimeBar, played: Color, amplitude: Float, phase: Float) {
    val pad = ThumbRadiusScrub.toPx()
    val stroke = WaveStroke.toPx()
    val barWidth = (size.width - pad * 2).coerceAtLeast(1f)
    val mid = size.height / 2f
    fun xOf(timeMs: Long) = pad + barWidth * (timeMs.toFloat() / bar.duration).coerceIn(0f, 1f)
    fun track(from: Float, to: Float, color: Color) {
        if (to - from < 1f) return
        drawLine(color, Offset(from, mid), Offset(to, mid), stroke, androidx.compose.ui.graphics.StrokeCap.Round)
    }
    val playEnd = if (bar.duration <= 0L) pad else xOf(if (bar.scrubbing) bar.scrubPosition else bar.position)
    val gap = TrackGap.toPx() + ThumbWidth.toPx() / 2f
    val rest = playEnd + gap
    track(rest, pad + barWidth, Color(0x55FFFFFF))
    if (bar.duration > 0L) track(rest, maxOf(rest, xOf(bar.bufferedPosition)), Color(0x99FFFFFF))
    val waveEnd = playEnd - gap
    if (waveEnd > pad) {
        val path = androidx.compose.ui.graphics.Path()
        val height = WaveHeight.toPx() * amplitude
        val length = WaveLength.toPx()
        var x = pad
        path.moveTo(x, mid + height * kotlin.math.sin(phase))
        while (x < waveEnd) {
            x = minOf(x + 2f, waveEnd)
            // The wave grows in over its first length so it leaves the start of the bar flat.
            val ramp = ((x - pad) / length).coerceIn(0f, 1f)
            path.lineTo(x, mid + height * ramp * kotlin.math.sin(2f * Math.PI.toFloat() * (x - pad) / length - phase))
        }
        drawPath(
            path, played,
            style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round),
        )
    }
    if (bar.duration > 0L) drawMarkers(bar, mid - stroke / 2f, stroke, ::xOf)
    val thumbH = (if (bar.scrubbing) ThumbHeight * 1.2f else ThumbHeight).toPx()
    val thumbW = ThumbWidth.toPx()
    drawRoundRect(
        played, Offset(playEnd - thumbW / 2f, mid - thumbH / 2f), Size(thumbW, thumbH),
        CornerRadius(thumbW / 2f, thumbW / 2f),
    )
}
