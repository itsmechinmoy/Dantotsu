package ani.dantotsu.media.anime

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.BottomSheetDialogFragment
import ani.dantotsu.R
import ani.dantotsu.databinding.BottomSheetTrackGroupsBinding
import ani.dantotsu.databinding.ItemSubtitleTextBinding
import ani.dantotsu.media.anime.mpv.AudioTrack
import ani.dantotsu.media.anime.mpv.VideoTrack
import java.util.Locale

class TrackGroupDialogFragment(
    private var instance: MpvPlayerActivity,
    private var audioTracks: List<AudioTrack>,
    private var overrideTrackNames: List<Pair<String, String>>? = null,
    private var videoTracks: List<VideoTrack> = emptyList()
) : BottomSheetDialogFragment() {
    private var _binding: BottomSheetTrackGroupsBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetTrackGroupsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.selectionTitle.text = if (videoTracks.size > 1 && audioTracks.size <= 1) {
            "Video & Audio Tracks"
        } else {
            getString(R.string.audio_tracks)
        }
        binding.subtitlesRecycler.layoutManager = LinearLayoutManager(requireContext())
        binding.subtitlesRecycler.adapter = TrackGroupAdapter()
    }

    private sealed interface TrackRow {
        data class Audio(val index: Int, val track: AudioTrack) : TrackRow
        data class Video(val track: VideoTrack) : TrackRow
    }

    inner class TrackGroupAdapter : RecyclerView.Adapter<TrackGroupAdapter.StreamViewHolder>() {
        private val rows: List<TrackRow> = buildList {
            audioTracks.forEachIndexed { idx, track -> add(TrackRow.Audio(idx, track)) }
            if (videoTracks.size > 1) {
                videoTracks.forEach { track -> add(TrackRow.Video(track)) }
            }
        }

        inner class StreamViewHolder(val binding: ItemSubtitleTextBinding) :
            RecyclerView.ViewHolder(binding.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): StreamViewHolder =
            StreamViewHolder(
                ItemSubtitleTextBinding.inflate(
                    LayoutInflater.from(parent.context),
                    parent,
                    false
                )
            )

        @SuppressLint("SetTextI18n")
        override fun onBindViewHolder(holder: StreamViewHolder, position: Int) {
            val binding = holder.binding
            when (val row = rows[position]) {
                is TrackRow.Audio -> bindAudioTrack(binding, row.index, row.track)
                is TrackRow.Video -> bindVideoTrack(binding, row.track)
            }
        }

        @SuppressLint("SetTextI18n")
        private fun bindAudioTrack(binding: ItemSubtitleTextBinding, position: Int, track: AudioTrack) {
            val overridePair = overrideTrackNames?.getOrNull(
                position - (audioTracks.size - (overrideTrackNames?.size ?: 0))
            )

            val displayText = if (overridePair != null) {
                "[${overridePair.second}] ${overridePair.first}"
            } else {
                when (val language = track.language?.lowercase()) {
                    null -> track.name.ifBlank { getString(R.string.unknown_track, "Track $position") }
                    "none" -> getString(R.string.disabled_track)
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
                        } ?: track.name.ifBlank { getString(R.string.unknown_track, language) }
                    }
                }
            }

            binding.subtitleTitle.text = if (track.isSelected) "✔ $displayText" else displayText
            binding.root.setOnClickListener {
                dismiss()
                instance.selectAudioTrack(track.id)
            }
        }

        @SuppressLint("SetTextI18n")
        private fun bindVideoTrack(binding: ItemSubtitleTextBinding, track: VideoTrack) {
            val resPart = track.resolution?.let { " ($it)" }.orEmpty()
            val label = "[Video] ${track.name}$resPart"
            binding.subtitleTitle.text = if (track.isSelected) "✔ $label" else label
            binding.root.setOnClickListener {
                dismiss()
                instance.selectVideoTrack(track.id)
            }
        }

        override fun getItemCount(): Int = rows.size
    }

    override fun onDestroyView() {
        _binding?.subtitlesRecycler?.adapter = null
        _binding = null
        super.onDestroyView()
    }
}
