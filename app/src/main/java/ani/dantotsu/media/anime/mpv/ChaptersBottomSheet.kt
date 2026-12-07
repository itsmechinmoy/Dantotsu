package ani.dantotsu.media.anime.mpv

import android.graphics.Typeface
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.BottomSheetDialogFragment
import ani.dantotsu.databinding.BottomSheetChaptersBinding
import ani.dantotsu.databinding.ItemPlayerChapterBinding
import java.util.Locale

/**
 * Bottom sheet displaying merged MPV / extension / AniSkip chapters and seeking on selection.
 */
class ChaptersBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetChaptersBinding? = null
    private val binding get() = _binding!!

    private var chapters: List<PlayerChapter> = emptyList()
    private var activeIndex: Int = -1
    private var onChapterSelected: ((PlayerChapter) -> Unit)? = null
    private var onDismissed: (() -> Unit)? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetChaptersBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.chaptersRecyclerView.layoutManager = LinearLayoutManager(requireContext())
        binding.chaptersRecyclerView.adapter = ChapterAdapter(chapters, activeIndex) { chapter ->
            onChapterSelected?.invoke(chapter)
            dismiss()
        }
        if (activeIndex in chapters.indices) {
            binding.chaptersRecyclerView.scrollToPosition(activeIndex)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
        onDismissed?.invoke()
    }

    private class ChapterAdapter(
        private val items: List<PlayerChapter>,
        private val activeIndex: Int,
        private val onClick: (PlayerChapter) -> Unit,
    ) : RecyclerView.Adapter<ChapterAdapter.Holder>() {

        class Holder(val binding: ItemPlayerChapterBinding) : RecyclerView.ViewHolder(binding.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val binding = ItemPlayerChapterBinding.inflate(
                LayoutInflater.from(parent.context),
                parent,
                false
            )
            return Holder(binding)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val item = items[position]
            val selected = position == activeIndex
            val label = if (item.name.isBlank()) {
                "#${position + 1}:"
            } else {
                "#${position + 1}: ${item.name}"
            }
            holder.binding.chapterTitleText.text = label
            holder.binding.chapterTimeText.text = formatChapterTime(item.startTimeSec)

            val style = if (selected) Typeface.BOLD_ITALIC else Typeface.NORMAL
            holder.binding.chapterTitleText.setTypeface(holder.binding.chapterTitleText.typeface, style)
            holder.binding.chapterTimeText.setTypeface(holder.binding.chapterTimeText.typeface, style)
            holder.binding.chapterTitleText.alpha = if (selected) 1f else 0.88f
            holder.binding.chapterTimeText.alpha = if (selected) 1f else 0.88f

            holder.binding.root.setOnClickListener { onClick(item) }
        }
    }

    companion object {
        fun formatChapterTime(secondsDouble: Double): String {
            val totalSeconds = secondsDouble.toLong().coerceAtLeast(0L)
            val hours = totalSeconds / 3600L
            val minutes = (totalSeconds % 3600L) / 60L
            val seconds = totalSeconds % 60L
            return if (hours > 0L) {
                String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
            } else {
                String.format(Locale.US, "%02d:%02d", minutes, seconds)
            }
        }

        fun newInstance(
            chapters: List<PlayerChapter>,
            activeIndex: Int,
            onSelected: (PlayerChapter) -> Unit,
            onDismissed: () -> Unit = {},
        ): ChaptersBottomSheet {
            return ChaptersBottomSheet().apply {
                this.chapters = chapters
                this.activeIndex = activeIndex
                this.onChapterSelected = onSelected
                this.onDismissed = onDismissed
            }
        }
    }
}
