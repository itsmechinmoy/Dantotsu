package ani.dantotsu.media.anime.player

import com.google.android.material.slider.Slider
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.graphics.toArgb
import androidx.compose.runtime.rememberUpdatedState
import android.content.res.ColorStateList
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Card
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.platform.LocalConfiguration
import android.content.res.Configuration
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

    private fun poppins(weight: FontWeight, size: Int) = TextStyle(fontFamily = PoppinsFamily, fontWeight = weight, fontSize = size.sp)

    /** layout_cast_screen, portrait and landscape. */
    @Composable
    private fun Screen() {
        val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
        val root = Modifier.fillMaxSize().background(Color(0xFF141416)).clickable(onClick = {}).systemBarsPadding()
        if (landscape) LandscapeScreen(root) else PortraitScreen(root)
    }

    @Composable
    private fun PortraitScreen(modifier: Modifier) {
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                BackButton()
                DeviceName(Modifier.weight(1f).padding(horizontal = 8.dp), 22, 16)
                IconAction(R.drawable.ic_round_close_24, 48) { castManager.disconnect() }
            }
            Column(Modifier.weight(1f).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Cover(Modifier.padding(top = 16.dp).size(width = 140.dp, height = 200.dp))
                Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Title(2, 18, Modifier)
                    Subtitle(14, Modifier.padding(top = 2.dp))
                }
            }
            Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (skipIntroVisible) SkipIntro(38, Modifier.align(Alignment.End).padding(bottom = 8.dp))
                PlaybackRow(sideGap = 12, playSize = 64, playMargin = 16, playPadding = 14)
                SeekRow(Modifier.padding(top = 8.dp))
                ActionsRow(8, Modifier.padding(top = 4.dp))
                VolumeRow(Modifier.padding(top = 6.dp).padding(horizontal = 8.dp).padding(start = 4.dp))
            }
        }
    }

    @Composable
    private fun LandscapeScreen(modifier: Modifier) {
        Row(modifier) {
            Column(Modifier.fillMaxWidth(0.38f).fillMaxHeight().padding(start = 16.dp, top = 8.dp, bottom = 16.dp)) {
                BackButton()
                Column(Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.weight(1f).padding(bottom = 12.dp), contentAlignment = Alignment.Center) {
                        Cover(Modifier.aspectRatio(2f / 3f, matchHeightConstraintsFirst = true))
                    }
                    Title(1, 15, Modifier.padding(bottom = 2.dp))
                    Subtitle(13, Modifier)
                }
            }
            Column(Modifier.weight(1f).fillMaxHeight().padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 16.dp)) {
                Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                    DeviceName(Modifier.weight(1f), 20, 15)
                    IconAction(R.drawable.ic_round_close_24, 44) { castManager.disconnect() }
                }
                if (skipIntroVisible) SkipIntro(36, Modifier.align(Alignment.End).padding(top = 2.dp))
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    PlaybackRow(sideGap = 16, playSize = 58, playMargin = 20, playPadding = 0)
                }
                SeekRow(Modifier)
                ActionsRow(16, Modifier.padding(top = 2.dp))
                VolumeRow(Modifier.padding(top = 4.dp).padding(horizontal = 16.dp))
            }
        }
    }

    @Composable
    private fun BackButton() =
        IconAction(R.drawable.ic_round_arrow_back_ios_new_24, 48) { activity.onBackPressedDispatcher.onBackPressed() }

    @Composable
    private fun DeviceName(modifier: Modifier, icon: Int, size: Int) {
        Row(modifier, horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_round_cast_24), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 8.dp).size(icon.dp))
            Text(deviceName, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, style = poppins(FontWeight.SemiBold, size))
        }
    }

    @Composable
    private fun Cover(modifier: Modifier) {
        Card(
            modifier = modifier,
            shape = RoundedCornerShape(14.dp),
            elevation = CardDefaults.cardElevation(8.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF222226)),
            border = BorderStroke(
                1.dp,
                Color(if (LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE) 0x20FFFFFF else 0x22FFFFFF),
            ),
        ) {
            if (coverUrl.isNullOrBlank()) {
                Icon(painterResource(R.drawable.ic_dantotsu_round), null, tint = Color.Unspecified, modifier = Modifier.fillMaxSize())
            } else {
                NetworkImage(coverUrl, Modifier.fillMaxSize())
            }
        }
    }

    @Composable
    private fun Title(lines: Int, size: Int, modifier: Modifier) {
        Text(title, color = Color.White, textAlign = TextAlign.Center, maxLines = lines, overflow = TextOverflow.Ellipsis, style = poppins(FontWeight.Bold, size), modifier = modifier)
    }

    @Composable
    private fun Subtitle(size: Int, modifier: Modifier) {
        Text(subtitle, color = Color(0xB3FFFFFF), textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis, style = poppins(FontWeight.Normal, size), modifier = modifier)
    }

    @Composable
    private fun SkipIntro(height: Int, modifier: Modifier) {
        OutlinedButton(
            onClick = onSkipIntroClick,
            shape = RoundedCornerShape((height / 2).dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
            contentPadding = PaddingValues(horizontal = 24.dp),
            modifier = modifier.height(height.dp),
        ) { Text(skipIntroText, color = MaterialTheme.colorScheme.primary, style = poppins(FontWeight.SemiBold, 12)) }
    }

    @Composable
    private fun PlaybackRow(sideGap: Int, playSize: Int, playMargin: Int, playPadding: Int) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            IconAction(R.drawable.ic_round_skip_previous_24, 48) { onPreviousClick() }
            Spacer(Modifier.width(sideGap.dp))
            IconAction(R.drawable.ic_round_fast_rewind_24, 48) { onSeekTo((castManager.currentPositionMs - 10_000L).coerceAtLeast(0L)) }
            Box(Modifier.padding(horizontal = playMargin.dp).size(playSize.dp).clip(CircleShape).clickable { onPlayPauseClick() }, contentAlignment = Alignment.Center) {
                if (buffering) {
                    CircularProgressIndicator(Modifier.size(if (playPadding > 0) 36.dp else 34.dp))
                } else {
                    Icon(
                        painterResource(if (playing) R.drawable.ic_round_pause_24 else R.drawable.ic_round_play_arrow_24), null,
                        tint = Color.White,
                        modifier = if (playPadding > 0) Modifier.fillMaxSize().padding(playPadding.dp) else Modifier,
                    )
                }
            }
            IconAction(R.drawable.ic_round_fast_forward_24, 48) {
                onSeekTo(
                    if (currentDurationMs > 0) (castManager.currentPositionMs + 10_000L).coerceAtMost(currentDurationMs)
                    else castManager.currentPositionMs + 10_000L
                )
            }
            Spacer(Modifier.width(sideGap.dp))
            IconAction(R.drawable.ic_round_skip_next_24, 48) { onNextClick() }
        }
    }

    @Composable
    private fun SeekRow(modifier: Modifier) {
        Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(timeCurrent, color = Color.White, style = poppins(FontWeight.SemiBold, 13), textAlign = TextAlign.Center, modifier = Modifier.width(54.dp))
            ThinSlider(
                value = progress, thumb = 14, track = 4, inactive = Color(0x40FFFFFF), modifier = Modifier.weight(1f),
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
            Text(timeDuration, color = Color(0xB3FFFFFF), style = poppins(FontWeight.SemiBold, 13), textAlign = TextAlign.Center, modifier = Modifier.width(54.dp))
        }
    }

    @Composable
    private fun ActionsRow(gap: Int, modifier: Modifier) {
        Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap.dp, Alignment.CenterHorizontally)) {
            IconAction(R.drawable.ic_round_video_library_24, 44) { onPlaylistClick() }
            IconAction(R.drawable.ic_round_slow_motion_video_24, 44) { onSpeedClick() }
            IconAction(R.drawable.ic_round_subtitles_24, 44) { onSubtitlesClick() }
            IconAction(R.drawable.ic_round_audiotrack_24, 44) { onAudioClick() }
            IconAction(R.drawable.ic_round_high_quality_24, 44) { onQualityClick() }
            IconAction(R.drawable.ic_round_accessible_forward_24, 44) { onCustomSkipClick() }
        }
    }

    @Composable
    private fun VolumeRow(modifier: Modifier) {
        Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_round_volume_up_24), null, tint = Color.White, modifier = Modifier.size(22.dp))
            ThinSlider(
                value = volume, thumb = 12, track = 3, inactive = Color(0x30FFFFFF), modifier = Modifier.weight(1f).padding(start = 8.dp),
                onValueChange = { volume = it; castManager.setRemoteVolume(it / 100f) },
            )
        }
    }

    /** The XML's Material slider, with its track height, thumb radius and colours. */
    @Composable
    private fun ThinSlider(
        value: Float, thumb: Int, track: Int, inactive: Color, modifier: Modifier,
        onValueChange: (Float) -> Unit, onValueChangeFinished: () -> Unit = {},
    ) {
        val primary = ColorStateList.valueOf(MaterialTheme.colorScheme.primary.toArgb())
        val latestChange by rememberUpdatedState(onValueChange)
        val latestFinished by rememberUpdatedState(onValueChangeFinished)
        AndroidView(
            modifier = modifier,
            factory = { context ->
                Slider(context).apply {
                    valueFrom = 0f
                    valueTo = 100f
                    val density = resources.displayMetrics.density
                    thumbRadius = (thumb * density / 2).toInt()
                    trackHeight = (track * density).toInt()
                    thumbTintList = primary
                    trackActiveTintList = primary
                    trackInactiveTintList = ColorStateList.valueOf(inactive.toArgb())
                    addOnChangeListener { _, changed, fromUser -> if (fromUser) latestChange(changed) }
                    addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
                        override fun onStartTrackingTouch(slider: Slider) {}
                        override fun onStopTrackingTouch(slider: Slider) = latestFinished()
                    })
                }
            },
            update = { it.value = value.coerceIn(0f, 100f) },
        )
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
