package ani.dantotsu.media.anime

import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Color
import ani.dantotsu.ui.theme.padding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.media.anime.mpv.AudioTrack
import ani.dantotsu.media.anime.mpv.VideoTrack
import ani.dantotsu.ui.components.ComposeBottomSheetFragment
import ani.dantotsu.ui.components.SheetSurface
import ani.dantotsu.ui.theme.PoppinsFamily
import java.util.Locale

/** Audio (and, when several exist, video) track picker for the fullscreen player. */
class TrackGroupDialogFragment(
    private var instance: MpvPlayerActivity,
    private var audioTracks: List<AudioTrack>,
    private var overrideTrackNames: List<Pair<String, String>>? = null,
    private var videoTracks: List<VideoTrack> = emptyList()
) : ComposeBottomSheetFragment() {

    override val opensOverImmersiveScreen = true

    private sealed interface TrackRow {
        data class Audio(val index: Int, val track: AudioTrack) : TrackRow
        data class Video(val track: VideoTrack) : TrackRow
    }

    @Composable
    override fun Content() {
        val title = if (videoTracks.size > 1 && audioTracks.size <= 1) {
            "Video & Audio Tracks"
        } else {
            stringResource(R.string.audio_tracks)
        }
        val rows = buildList {
            audioTracks.forEachIndexed { idx, track -> add(TrackRow.Audio(idx, track)) }
            if (videoTracks.size > 1) videoTracks.forEach { add(TrackRow.Video(it)) }
        }
        val unknownTrack = { arg: String -> getString(R.string.unknown_track, arg) }
        val disabled = stringResource(R.string.disabled_track)

        SheetSurface(handle = false) {
            androidx.compose.foundation.layout.Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    title,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 20.sp),
                    modifier = Modifier.fillMaxWidth().padding(MaterialTheme.padding.medium),
                )
                rows.forEach { row ->
                    when (row) {
                        is TrackRow.Audio -> {
                            val label = audioLabel(row.index, row.track, unknownTrack, disabled)
                            TrackItem(label, row.track.isSelected) {
                                dismiss()
                                instance.selectAudioTrack(row.track.id)
                            }
                        }
                        is TrackRow.Video -> {
                            val resPart = row.track.resolution?.let { " ($it)" }.orEmpty()
                            TrackItem("[Video] ${row.track.name}$resPart", row.track.isSelected) {
                                dismiss()
                                instance.selectVideoTrack(row.track.id)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun audioLabel(position: Int, track: AudioTrack, unknown: (String) -> String, disabled: String): String {
        val overridePair = overrideTrackNames?.getOrNull(
            position - (audioTracks.size - (overrideTrackNames?.size ?: 0))
        )
        if (overridePair != null) return "[${overridePair.second}] ${overridePair.first}"
        return when (val language = track.language?.lowercase()) {
            null -> track.name.ifBlank { unknown("Track $position") }
            "none" -> disabled
            else -> {
                val locale = try {
                    if (language.contains("-")) {
                        val parts = language.split("-")
                        Locale(parts[0], parts[1])
                    } else {
                        Locale(language)
                    }
                } catch (_: Exception) {
                    null
                }
                locale?.let {
                    if (track.name.isNotBlank() && track.name != "Track ${track.id}") {
                        "[${it.language}] ${track.name}"
                    } else {
                        "[${it.language}] ${it.displayName}"
                    }
                } ?: track.name.ifBlank { unknown(language) }
            }
        }
    }

    @Composable
    private fun TrackItem(label: String, selected: Boolean, onClick: () -> Unit) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Color(0xFF424242) else Color.White,
            // item_subtitle_text: a CardView with no foreground, so a press showed nothing
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).height(48.dp)
                .clickable(interactionSource = null, indication = null, onClick = onClick),
        ) {
            // 8dp content padding, plus the text's 8dp start margin
            Box(Modifier.padding(start = 16.dp, end = 8.dp), contentAlignment = Alignment.CenterStart) {
                Text(
                    if (selected) "✔ $label" else label,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
                )
            }
        }
    }
}
