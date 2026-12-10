package ani.dantotsu.media.anime.player

import ani.dantotsu.ui.theme.padding
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.view.View
import androidx.annotation.DrawableRes
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaNameAdapter
import ani.dantotsu.media.anime.Episode
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily
import java.util.Locale

class CastScreenView(
    private val activity: AppCompatActivity,
    private val view: ComposeView,
    private val castManager: PlayerCastManager,
    private val onPlayPauseClick: () -> Unit,
    private val onPreviousClick: () -> Unit,
    private val onNextClick: () -> Unit,
    private val onSeekTo: (positionMs: Long) -> Unit,
    private val onPlaylistClick: () -> Unit,
    private val onSpeedClick: () -> Unit,
    private val onSubtitlesClick: () -> Unit,
    private val onAudioClick: () -> Unit,
    private val onQualityClick: () -> Unit,
    private val onCustomSkipClick: () -> Unit,
    private val onSkipIntroClick: () -> Unit
) {

    private var isUserSeeking = false
    private var currentDurationMs = 0L

    private var title by mutableStateOf("Anime Title")
    private var subtitle by mutableStateOf("Episode 1")
    private var coverUrl by mutableStateOf<String?>(null)
    private var deviceName by mutableStateOf("Cast Device")
    private var playing by mutableStateOf(false)
    private var buffering by mutableStateOf(false)
    private var progress by mutableFloatStateOf(0f)
    private var timeCurrent by mutableStateOf("00:00")
    private var timeDuration by mutableStateOf("00:00")
    private var skipIntroVisible by mutableStateOf(false)
    private var skipIntroText by mutableStateOf("Skip Intro")
    private var volume by mutableFloatStateOf(0f)

    init {
        view.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        view.setContent { DantotsuTheme { Screen() } }
    }

    @Composable
    private fun IconAction(@DrawableRes icon: Int, size: Int, onClick: () -> Unit) {
        Box(Modifier.size(size.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), null, tint = Color.White)
        }
    }

    @Composable
    private fun Screen() {
        Column(
            Modifier.fillMaxSize().background(Color(0xFF141416)).clickable(enabled = true, onClick = {}).systemBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                IconAction(R.drawable.ic_round_arrow_back_ios_new_24, 48) { activity.onBackPressedDispatcher.onBackPressed() }
                Row(Modifier.weight(1f).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_round_cast_24), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                    Text(
                        deviceName, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp),
                        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
                    )
                }
                IconAction(R.drawable.ic_round_close_24, 48) { castManager.disconnect() }
            }
            Spacer(Modifier.weight(1f))
            Box(
                Modifier.size(width = 140.dp, height = 200.dp).clip(RoundedCornerShape(14.dp))
                    .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(14.dp)),
            ) {
                if (coverUrl.isNullOrBlank()) {
                    Icon(painterResource(R.drawable.ic_dantotsu_round), null, tint = Color.Unspecified, modifier = Modifier.fillMaxSize())
                } else {
                    NetworkImage(coverUrl, Modifier.fillMaxSize())
                }
            }
            Column(Modifier.padding(horizontal = 24.dp, vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    title, color = Color.White, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp),
                )
                Text(
                    subtitle, color = Color(0xB3FFFFFF), textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = PoppinsFamily, fontSize = 14.sp),
                )
            }
            Spacer(Modifier.weight(1f))
            Column(
                Modifier.fillMaxWidth().padding(MaterialTheme.padding.medium).clip(RoundedCornerShape(24.dp)).background(Color(0x14FFFFFF)).padding(MaterialTheme.padding.medium),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (skipIntroVisible) {
                    Button(onClick = onSkipIntroClick, modifier = Modifier.height(38.dp)) { Text(skipIntroText, fontSize = 12.sp) }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconAction(R.drawable.ic_round_skip_previous_24, 48) { onPreviousClick() }
                    IconAction(R.drawable.ic_round_fast_rewind_24, 48) { onSeekTo((castManager.currentPositionMs - 10_000L).coerceAtLeast(0L)) }
                    Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                        if (buffering) {
                            CircularProgressIndicator(Modifier.size(36.dp), color = Color.White)
                        } else {
                            IconAction(if (playing) R.drawable.ic_round_pause_24 else R.drawable.ic_round_play_arrow_24, 64) { onPlayPauseClick() }
                        }
                    }
                    IconAction(R.drawable.ic_round_fast_forward_24, 48) {
                        onSeekTo(
                            if (currentDurationMs > 0) (castManager.currentPositionMs + 10_000L).coerceAtMost(currentDurationMs)
                            else castManager.currentPositionMs + 10_000L
                        )
                    }
                    IconAction(R.drawable.ic_round_skip_next_24, 48) { onNextClick() }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(timeCurrent, color = Color.White, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.width(54.dp))
                    Slider(
                        value = progress, valueRange = 0f..100f, modifier = Modifier.weight(1f),
                        onValueChange = {
                            isUserSeeking = true
                            progress = it
                            if (currentDurationMs > 0) timeCurrent = formatTime((it / 100f * currentDurationMs).toLong())
                        },
                        onValueChangeFinished = {
                            onSeekTo((progress / 100f * currentDurationMs).toLong())
                            isUserSeeking = false
                        },
                    )
                    Text(timeDuration, color = Color.White, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.width(54.dp))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    IconAction(R.drawable.ic_round_video_library_24, 44) { onPlaylistClick() }
                    IconAction(R.drawable.ic_round_slow_motion_video_24, 44) { onSpeedClick() }
                    IconAction(R.drawable.ic_round_subtitles_24, 44) { onSubtitlesClick() }
                    IconAction(R.drawable.ic_round_audiotrack_24, 44) { onAudioClick() }
                    IconAction(R.drawable.ic_round_high_quality_24, 44) { onQualityClick() }
                    IconAction(R.drawable.ic_round_accessible_forward_24, 44) { onCustomSkipClick() }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_round_volume_up_24), null, tint = Color.White, modifier = Modifier.size(22.dp))
                    Slider(
                        value = volume, valueRange = 0f..100f, modifier = Modifier.weight(1f).padding(start = 8.dp),
                        onValueChange = { volume = it; castManager.setRemoteVolume(it / 100f) },
                    )
                }
            }
        }
    }

    fun updateMediaInfo(media: Media, episode: Episode?) {
        title = media.userPreferredName
        val epTitle = episode?.let { ep ->
            val cleaned = MediaNameAdapter.removeEpisodeNumberCompletely(ep.title ?: "")
            "Episode ${ep.number}${if (cleaned.isNotBlank() && cleaned != "null") ": $cleaned" else ""}"
        } ?: "Episode 1"
        subtitle = epTitle
        coverUrl = media.cover ?: media.banner
    }

    fun updateDeviceName(deviceName: String?) {
        this.deviceName = deviceName ?: "Cast Device"
    }

    fun updatePlaybackState(isPlaying: Boolean, isBuffering: Boolean) {
        buffering = isBuffering
        if (!isBuffering) playing = isPlaying
    }

    fun updateProgress(currentPositionMs: Long, durationMs: Long) {
        this.currentDurationMs = durationMs
        if (!isUserSeeking && durationMs > 0) {
            progress = (currentPositionMs.toFloat() / durationMs.toFloat() * 100f).coerceIn(0f, 100f)
            timeCurrent = formatTime(currentPositionMs)
            timeDuration = formatTime(durationMs)
        }
    }

    fun updateSkipIntroButton(visible: Boolean, text: String? = null) {
        skipIntroVisible = visible
        if (text != null) skipIntroText = text
    }

    fun updateVolume(volumeFraction: Float) {
        volume = (volumeFraction * 100f).coerceIn(0f, 100f)
    }

    fun show(animate: Boolean = true) {
        if (view.visibility == View.VISIBLE) return
        if (animate) {
            view.alpha = 0f
            view.visibility = View.VISIBLE
            view.animate().alpha(1f).setDuration(250).setListener(null).start()
        } else {
            view.alpha = 1f
            view.visibility = View.VISIBLE
        }
    }

    fun hide(animate: Boolean = true) {
        if (view.visibility != View.VISIBLE) return
        if (animate) {
            view.animate()
                .alpha(0f)
                .setDuration(200)
                .setListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        view.visibility = View.GONE
                    }
                })
                .start()
        } else {
            view.visibility = View.GONE
        }
    }

    val isVisible: Boolean
        get() = view.visibility == View.VISIBLE

    private fun formatTime(millis: Long): String {
        val totalSeconds = (millis / 1000).coerceAtLeast(0)
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        val hours = minutes / 60
        return if (hours > 0) {
            val remMinutes = minutes % 60
            String.format(Locale.ROOT, "%d:%02d:%02d", hours, remMinutes, seconds)
        } else {
            String.format(Locale.ROOT, "%02d:%02d", minutes, seconds)
        }
    }
}
