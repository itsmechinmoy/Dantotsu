package ani.dantotsu.media.anime

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.widget.LinearLayout
import androidx.core.view.isVisible
import androidx.lifecycle.coroutineScope
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.ui.components.ComposeItemHolder
import ani.dantotsu.R
import ani.dantotsu.connections.updateProgress
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaNameAdapter
import ani.dantotsu.setAnimation
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.toPx
import ani.dantotsu.util.customAlertDialog
import ani.dantotsu.util.SizeFormatter
import com.bumptech.glide.Glide
import com.bumptech.glide.load.model.GlideUrl
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import android.widget.NumberPicker
import ani.dantotsu.currContext
import ani.dantotsu.download.anime.AnimeDownloader

fun handleProgress(cont: LinearLayout, bar: View, empty: View, mediaId: Int, ep: String) {
    val cleanNum = MediaNameAdapter.findChapterNumber(ep)?.let {
        if (it % 1 == 0f) it.toInt().toString() else it.toString()
    } ?: MediaNameAdapter.findEpisodeNumber(ep)?.let {
        if (it % 1 == 0f) it.toInt().toString() else it.toString()
    }
    val curr = PrefManager.getNullableCustomVal("${mediaId}_${ep}", null, Long::class.java)
        ?: cleanNum?.let { PrefManager.getNullableCustomVal("${mediaId}_${it}", null, Long::class.java) }
    val max = PrefManager.getNullableCustomVal("${mediaId}_${ep}_max", null, Long::class.java)
        ?: cleanNum?.let { PrefManager.getNullableCustomVal("${mediaId}_${it}_max", null, Long::class.java) }
    if (curr != null && max != null && max > 0L) {
        cont.visibility = View.VISIBLE
        val div = (curr.toFloat() / max.toFloat()).coerceIn(0f, 1f)
        val barParams = bar.layoutParams as LinearLayout.LayoutParams
        barParams.weight = div
        bar.layoutParams = barParams
        val params = empty.layoutParams as LinearLayout.LayoutParams
        params.weight = 1f - div
        empty.layoutParams = params
    } else {
        cont.visibility = View.GONE
    }
}

/** Watched fraction (0..1) saved for an episode, or null when there is no resume point. */
fun episodeProgressFraction(mediaId: Int, ep: String): Float? =
    savedProgress(mediaId, ep)?.let { (curr, max) -> (curr.toFloat() / max.toFloat()).coerceIn(0f, 1f) }

/**
 * Where the player or reader left off in an episode or chapter and its length: milliseconds for an
 * episode, pages for a chapter. Null when nothing is saved.
 */
fun savedProgress(mediaId: Int, ep: String): Pair<Long, Long>? {
    val cleanNum = MediaNameAdapter.findChapterNumber(ep)?.let {
        if (it % 1 == 0f) it.toInt().toString() else it.toString()
    } ?: MediaNameAdapter.findEpisodeNumber(ep)?.let {
        if (it % 1 == 0f) it.toInt().toString() else it.toString()
    }
    val curr = PrefManager.getNullableCustomVal("${mediaId}_${ep}", null, Long::class.java)
        ?: cleanNum?.let { PrefManager.getNullableCustomVal("${mediaId}_${it}", null, Long::class.java) }
    val max = PrefManager.getNullableCustomVal("${mediaId}_${ep}_max", null, Long::class.java)
        ?: cleanNum?.let { PrefManager.getNullableCustomVal("${mediaId}_${it}_max", null, Long::class.java) }
    return if (curr != null && max != null && max > 0L) curr.coerceIn(0L, max) to max else null
}

class EpisodeAdapter(
    private var type: Int,
    private val media: Media,
    private val fragment: AnimeWatchFragment,
    var arr: List<Episode> = arrayListOf(),
    var offlineMode: Boolean
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    val context = fragment.requireContext()

    companion object {
        /** Partial bind: update download status text only (no Glide / animation). */
        private const val PAYLOAD_PROGRESS = "download_progress"
        /** Partial bind: update download chrome (icon/state) without full card rebind. */
        private const val PAYLOAD_DOWNLOAD_STATE = "download_state"
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder =
        ComposeItemHolder.create(parent, matchWidth = true)

    override fun getItemViewType(position: Int): Int = type

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int, payloads: MutableList<Any>) {
        if (position !in arr.indices) return
        setAnimation(holder.itemView.context, holder.itemView)
        bindCard(holder as ComposeItemHolder, position)
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        if (position !in arr.indices) return
        setAnimation(holder.itemView.context, holder.itemView)
        bindCard(holder as ComposeItemHolder, position)
    }

    private fun resolveEpisodeThumbnail(ep: Episode): Any? {
        val thumb = ep.thumb?.let {
            if (it.url.isNotEmpty()) {
                if (it.url.startsWith("content://") || it.url.startsWith("file://")) {
                    it.url
                } else {
                    com.bumptech.glide.load.model.GlideUrl(it.url) { it.headers }
                }
            } else null
        }
        return thumb ?: media.cover
    }

    private fun cardState(ep: Episode): EpisodeCardState {
        val isTorrent = ep.extra?.containsKey("torrentHash") == true || ep.link?.contains("127.0.0.1:8090") == true
        val title = (if (isTorrent) {
            ep.title ?: ep.sEpisode?.name ?: ep.number
        } else if (!ep.title.isNullOrEmpty() && ep.title != "null") {
            ep.title?.let { MediaNameAdapter.removeEpisodeNumber(it) }
        } else {
            ep.number
        }) ?: ""
        val epNum = MediaNameAdapter.findEpisodeNumber(ep.number) ?: ep.number.toFloatOrNull() ?: 9999f
        val viewed = media.userProgress != null && epNum <= media.userProgress!!.toFloat()
        val showRating = PrefManager.getVal<Boolean>(PrefName.ShowEpisodeRating)
        val progress = ep.downloadProgress
        val download = when {
            media.format == "LOCAL" -> DownloadUi.HIDDEN
            AnimeDownloader.isDownloading(media.id, ep.number) -> DownloadUi.RUNNING
            downloadedEpisodes.contains(ep.number) -> DownloadUi.DONE
            else -> DownloadUi.IDLE
        }
        return EpisodeCardState(
            number = ep.number,
            title = if (type == 0 && ep.number == title) "Episode $title" else title,
            thumbnail = resolveEpisodeThumbnail(ep),
            date = ep.date,
            rating = if (showRating && ep.rating != null) "★ ${ep.rating}" else null,
            filler = ep.filler,
            viewed = viewed,
            progress = episodeProgressFraction(media.id, ep.number),
            hasSub = ep.hasSub,
            hasDub = ep.hasDub,
            desc = ep.desc,
            downloadStatus = if (download == DownloadUi.IDLE) null else progress,
            download = download,
        )
    }

    private fun bindCard(holder: ComposeItemHolder, position: Int) {
        val ep = arr[position]
        val s = cardState(ep)
        val click = { fragment.onEpisodeClick(ep.number) }
        val long: (() -> Unit)? = if (!s.viewed && media.userProgress != null) {
            { updateProgress(media, ep.number) }
        } else null
        holder.show {
            when (type) {
                0 -> EpisodeListCard(
                    s, click, long,
                    onDownloadClick = { onDownloadClick(ep.number) },
                    onDownloadLongClick = { onDownloadLongClick(ep.number, holder.bindingAdapterPosition) },
                    index = position, count = arr.size,
                )
                1 -> EpisodeGridCard(s, click, long)
                else -> EpisodeCompactCard(s, click, long)
            }
        }
    }

    private fun onDownloadClick(episodeNumber: String) {
        if (AnimeDownloader.isDownloading(media.id, episodeNumber)) {
            fragment.onAnimeEpisodeStopDownloadClick(episodeNumber)
        } else if (downloadedEpisodes.contains(episodeNumber)) {
            context.customAlertDialog().apply {
                setTitle("Delete Episode")
                setMessage("Are you sure you want to delete Episode $episodeNumber?")
                setPosButton(R.string.yes) { fragment.onAnimeEpisodeRemoveDownloadClick(episodeNumber) }
                setNegButton(R.string.no)
            }.show()
        } else {
            fragment.onAnimeEpisodesDownload(arrayListOf(episodeNumber))
        }
    }

    private fun onDownloadLongClick(episodeNumber: String, pos: Int) {
        if (pos < 0 || pos >= arr.size) return
        if (downloadedEpisodes.contains(episodeNumber)) {
            fragment.requireContext().customAlertDialog().apply {
                setTitle("Multi Episode Deleter")
                setMessage("Enter the number of episodes to delete")
                val input = NumberPicker(currContext())
                input.minValue = 1
                input.maxValue = itemCount - pos
                input.value = 1
                setCustomView(input)
                setPosButton(R.string.ok) {
                    context.customAlertDialog().apply {
                        setTitle("Delete Episodes")
                        setMessage("Are you sure you want to delete Episodes $episodeNumber -> ${arr[pos + input.value - 1].number}?")
                        setPosButton(R.string.yes) { fragment.multiDelete(episodeNumber, input.value) }
                        setNegButton(R.string.no)
                    }.show()
                }
                setNegButton(R.string.cancel)
                show()
            }
        } else {
            fragment.requireContext().customAlertDialog().apply {
                setTitle("Multi Episode Downloader")
                setMessage("Enter the number of episodes to download")
                val input = NumberPicker(currContext())
                input.minValue = 1
                input.maxValue = itemCount - pos
                input.value = 1
                setCustomView(input)
                setPosButton(R.string.ok) { fragment.multiDownload(episodeNumber, input.value) }
                setNegButton(R.string.cancel)
                show()
            }
        }
    }

    override fun getItemCount(): Int = arr.size
    private val downloadedEpisodes = mutableSetOf<String>()

    fun clearAllDownloaded() {
        downloadedEpisodes.clear()
    }

    fun startDownload(episodeNumber: String) {
        if (downloadedEpisodes.contains(episodeNumber) ||
            AnimeDownloader.isDownloading(media.id, episodeNumber))
                return
        AnimeDownloader.startDownload(media.id, episodeNumber)
        val position = arr.indexOfFirst { it.number == episodeNumber }
        if (position != -1) {
            arr[position].downloadProgress = ""
            notifyItemChanged(position, PAYLOAD_DOWNLOAD_STATE)
        }
    }

    fun addToDownloadedEpisodes(episodeNumber: String, size: Double) {
        AnimeDownloader.stopDownload(media.id, episodeNumber)
        downloadedEpisodes.add(episodeNumber)
        val position = arr.indexOfFirst { it.number == episodeNumber }
        if (position != -1) {
            arr[position].downloadProgress = "Downloaded" + ": (${"%.1f".format(size)} MB)"
            notifyItemChanged(position, PAYLOAD_DOWNLOAD_STATE)
        }
    }

    fun deleteDownload(episodeNumber: String) {
        downloadedEpisodes.remove(episodeNumber)
        val position = arr.indexOfFirst { it.number == episodeNumber }
        if (position != -1) {
            arr[position].downloadProgress = null
            notifyItemChanged(position, PAYLOAD_DOWNLOAD_STATE)
        }
    }

    /** User cancel: back to idle (not "Failed"). */
    fun clearDownloadState(episodeNumber: String) {
        AnimeDownloader.stopDownload(media.id, episodeNumber)
        downloadedEpisodes.remove(episodeNumber)
        val position = arr.indexOfFirst { it.number == episodeNumber }
        if (position != -1) {
            arr[position].downloadProgress = null
            notifyItemChanged(position, PAYLOAD_DOWNLOAD_STATE)
        }
    }

    /** Real download failure from the service. */
    fun purgeDownload(episodeNumber: String) {
        AnimeDownloader.stopDownload(media.id, episodeNumber)
        downloadedEpisodes.remove(episodeNumber)
        val position = arr.indexOfFirst { it.number == episodeNumber }
        if (position != -1) {
            arr[position].downloadProgress = "Failed"
            notifyItemChanged(position, PAYLOAD_DOWNLOAD_STATE)
        }
    }

    fun updateDownloadProgress(episodeNumber: String, progress: Int) {
        updateDownloadProgress(episodeNumber, progress, -1L, -1L)
    }

    fun updateDownloadProgress(
        episodeNumber: String,
        progress: Int,
        downloadedBytes: Long,
        estimatedTotalBytes: Long
    ) {
        // Ignore stale progress after cancel (engine may still emit briefly)
        if (!AnimeDownloader.isDownloading(media.id, episodeNumber)) return
        val position = arr.indexOfFirst { it.number == episodeNumber }
        if (position == -1) return
        val text = buildDownloadProgressText(progress, downloadedBytes, estimatedTotalBytes)
        // Skip no-op updates (same label) to avoid any rebind work
        if (arr[position].downloadProgress == text) return
        arr[position].downloadProgress = text
        notifyItemChanged(position, PAYLOAD_PROGRESS)
    }

    private fun buildDownloadProgressText(
        progress: Int,
        downloadedBytes: Long,
        estimatedTotalBytes: Long
    ): String {
        val hasDownloaded = downloadedBytes > 0L
        val hasEstimatedTotal = estimatedTotalBytes > 0L
        return if (hasDownloaded && hasEstimatedTotal) {
            "Downloading: $progress% (${SizeFormatter.formatBytes(downloadedBytes)} / ${SizeFormatter.formatBytes(estimatedTotalBytes)} est.)"
        } else if (hasEstimatedTotal) {
            "Downloading: $progress% (~${SizeFormatter.formatBytes(estimatedTotalBytes)} est.)"
        } else {
            "Downloading: $progress%"
        }
    }


    fun updateType(t: Int) {
        type = t
    }
}
