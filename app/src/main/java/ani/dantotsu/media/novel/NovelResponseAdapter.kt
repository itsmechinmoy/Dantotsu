package ani.dantotsu.media.novel

import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.media.anime.ChapterListCard
import ani.dantotsu.media.anime.DownloadUi
import ani.dantotsu.media.anime.EpisodeCardState
import ani.dantotsu.media.anime.EpisodeCompactCard
import ani.dantotsu.ui.components.ComposeItemHolder
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.theme.PoppinsFamily
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.lifecycle.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.getThemeColor
import ani.dantotsu.loadImage
import ani.dantotsu.parsers.ShowResponse
import ani.dantotsu.setAnimation
import ani.dantotsu.snackString
import ani.dantotsu.util.Logger
import ani.dantotsu.util.customAlertDialog

class NovelResponseAdapter(
    val fragment: NovelReadFragment,
    val downloadTriggerCallback: DownloadTriggerCallback,
    val downloadedCheckCallback: DownloadedCheckCallback
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    val list: MutableList<ShowResponse> = mutableListOf()

    // 0 = List, 1 = Compact, 2 = Cover (default)
    private var type: Int = 2

    private fun showMultiDeleteDialog(context: android.content.Context, position: Int) {
        context.customAlertDialog().apply {
            setTitle("Multi Chapter Deleter")
            setMessage("Enter the number of chapters to delete")
            val input = android.widget.NumberPicker(ani.dantotsu.currContext()).apply {
                minValue = 1
                maxValue = itemCount - position
                value = 1
            }
            setCustomView(input)
            setPosButton(R.string.ok) {
                context.customAlertDialog().apply {
                    setTitle("Delete Chapters")
                    setMessage("Are you sure you want to delete the next ${input.value} chapters?")
                    setPosButton(R.string.yes) { deleteNChaptersFrom(position, input.value) }
                    setNegButton(R.string.no)
                }.show()
            }
            setNegButton(R.string.cancel)
            show()
        }
    }

    private fun showMultiDownloadDialog(context: android.content.Context, position: Int) {
        context.customAlertDialog().apply {
            setTitle("Multi Chapter Downloader")
            setMessage("Enter the number of chapters to download")
            val input = android.widget.NumberPicker(ani.dantotsu.currContext()).apply {
                minValue = 1
                maxValue = itemCount - position
                value = 1
            }
            setCustomView(input)
            setPosButton("OK") { downloadNChaptersFrom(position, input.value) }
            setNegButton("Cancel")
            show()
        }
    }

    private fun isLocal() = fragment.media.format == "LOCAL" || fragment.media.format == "LOCAL_NOVEL"

    private fun isDownloadedNovel(novel: ShowResponse) =
        downloadedCheckCallback.downloadedCheck(novel) || downloadedChapters.contains(novel.link)

    private fun singleDownloadClick(context: android.content.Context, novel: ShowResponse) {
        if (activeDownloads.contains(novel.link)) return
        if (isDownloadedNovel(novel)) {
            context.customAlertDialog().apply {
                setTitle("Delete Chapter")
                setMessage("Are you sure you want to delete ${novel.name}?")
                setPosButton(R.string.delete) {
                    fragment.deleteDownload(novel)
                    deleteDownload(novel.link)
                }
                setNegButton(R.string.cancel)
                show()
            }
        } else {
            downloadTriggerCallback.downloadTrigger(
                ani.dantotsu.media.novel.NovelDownloadPackage(novel.link, novel.coverUrl.url, novel.name, novel.link)
            )
        }
    }

    private fun multiLongClick(context: android.content.Context, position: Int) {
        if (position !in 0 until list.size) return
        val current = list[position]
        if (activeDownloads.contains(current.link) || isDownloadedNovel(current)) {
            showMultiDeleteDialog(context, position)
        } else {
            showMultiDownloadDialog(context, position)
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder =
        ComposeItemHolder.create(parent, matchWidth = true)

    override fun getItemViewType(position: Int): Int = type

    override fun getItemCount(): Int = list.size

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        setAnimation(holder.itemView.context, holder.itemView)
        val novel = list[position]
        val h = holder as ComposeItemHolder
        val context = fragment.requireContext()
        val click = { fragment.onNovelClick(novel) }
        val deleteDialog = {
            context.customAlertDialog().apply {
                setTitle("Delete ${novel.name}?")
                setMessage("Are you sure you want to delete ${novel.name}?")
                setPosButton(R.string.yes) {
                    downloadedCheckCallback.deleteDownload(novel)
                    deleteDownload(novel.link)
                    snackString("Deleted ${novel.name}")
                }
                setNegButton(R.string.no)
                show()
            }
            Unit
        }
        h.show {
            when (type) {
                0 -> {
                    val download = when {
                        isLocal() -> DownloadUi.HIDDEN
                        activeDownloads.contains(novel.link) -> DownloadUi.RUNNING
                        isDownloadedNovel(novel) -> DownloadUi.DONE
                        else -> DownloadUi.IDLE
                    }
                    ChapterListCard(
                        number = novel.name, status = null,
                        date = novel.extra?.get("releaseTime"), scanlator = novel.extra?.get("sourceName")?.takeIf { it.isNotBlank() },
                        viewed = false, download = download,
                        onClick = click, onLongClick = deleteDialog,
                        onDownloadClick = { singleDownloadClick(context, novel) },
                        onDownloadLongClick = { multiLongClick(context, h.bindingAdapterPosition) },
                    )
                }
                1 -> {
                    val chapterNumStr = novel.extra?.get("chapterNumber") ?: novel.name
                    val parsed = ani.dantotsu.media.MediaNameAdapter.findChapterNumber(chapterNumStr)
                    val label = if (parsed != null) {
                        if (parsed == parsed.toLong().toFloat()) parsed.toLong().toString() else parsed.toString()
                    } else (position + 1).toString()
                    EpisodeCompactCard(EpisodeCardState(number = label, title = "", thumbnail = null), click, deleteDialog)
                }
                else -> {
                    val status = if (isLocal()) "" else if (downloadedCheckCallback.downloadedCheck(novel)) "Downloaded" else novel.extra?.get("0") ?: ""
                    NovelCoverCard(novel, status, novel.extra?.get("1") ?: "", novel.extra?.get("2"), click, deleteDialog)
                }
            }
        }
    }

    fun updateType(newType: Int) {
        if (type != newType) {
            type = newType
            notifyDataSetChanged()
        }
    }

    private val activeDownloads = mutableSetOf<String>()
    
    fun isDownloading(link: String): Boolean = activeDownloads.contains(link)

    private val downloadedChapters = mutableSetOf<String>()

    fun startDownload(link: String) {
        activeDownloads.add(link)
        val position = list.indexOfFirst { it.link == link }
        if (position != -1) {
            list[position].extra?.remove("0")
            list[position].extra?.set("0", "Downloading: 0%")
            notifyItemChanged(position)
        }

    }

    fun stopDownload(link: String) {
        activeDownloads.remove(link)
        downloadedChapters.add(link)
        val position = list.indexOfFirst { it.link == link }
        if (position != -1) {
            list[position].extra?.remove("0")
            list[position].extra?.set("0", "Downloaded")
            notifyItemChanged(position)
        }
    }

    fun deleteDownload(link: String) {
        activeDownloads.remove(link)
        downloadedChapters.remove(link)
        val position = list.indexOfFirst { it.link == link }
        if (position != -1) {
            list[position].extra?.remove("0")
            notifyItemChanged(position)
        }
    }
    
    fun downloadNChaptersFrom(position: Int, n: Int) {
        if (position < 0 || position >= list.size) return
        for (i in 0 until n) {
            if (position + i < list.size) {
                val novel = list[position + i]
                if (activeDownloads.contains(novel.link)) {
                    continue
                } else if (downloadedCheckCallback.downloadedCheck(novel) || downloadedChapters.contains(novel.link)) {
                    continue
                } else {
                    downloadTriggerCallback.downloadTrigger(
                        ani.dantotsu.media.novel.NovelDownloadPackage(novel.link, novel.coverUrl.url, novel.name, novel.link)
                    )
                    startDownload(novel.link)
                }
            }
        }
    }

    fun deleteNChaptersFrom(position: Int, n: Int) {
        if (position < 0 || position >= list.size) return
        for (i in 0 until n) {
            if (position + i < list.size) {
                val novel = list[position + i]
                if (activeDownloads.contains(novel.link)) {
                    // Ignore active downloads
                } else if (downloadedCheckCallback.downloadedCheck(novel) || downloadedChapters.contains(novel.link)) {
                    fragment.deleteDownload(novel)
                    deleteDownload(novel.link)
                }
            }
        }
    }

    fun purgeDownload(link: String) {
        activeDownloads.remove(link)
        downloadedChapters.remove(link)
        val position = list.indexOfFirst { it.link == link }
        if (position != -1) {
            list[position].extra?.remove("0")
            list[position].extra?.set("0", "Failed")
            notifyItemChanged(position)
        }
    }

    fun updateDownloadProgress(link: String, progress: Int) {
        if (!activeDownloads.contains(link)) {
            activeDownloads.add(link)
        }
        val position = list.indexOfFirst { it.link == link }
        if (position != -1) {
            list[position].extra?.remove("0")
            list[position].extra?.set("0", "Downloading: $progress%")
            Logger.log("updateDownloadProgress: $progress, position: $position")
            notifyItemChanged(position)
        }
    }

    fun submitList(it: List<ShowResponse>) {
        val old = list.size
        list.addAll(it)
        notifyItemRangeInserted(old, it.size)
    }

    fun clear() {
        val size = list.size
        list.clear()
        notifyItemRangeRemoved(0, size)
    }
}

data class NovelDownloadPackage(
    val link: String,
    val coverUrl: String,
    val novelName: String,
    val originalLink: String
)
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NovelCoverCard(
    novel: ShowResponse, status: String, secondary: String, desc: String?,
    onClick: () -> Unit, onLongClick: () -> Unit,
) {
    val statusColor = when {
        status.contains("Downloading") -> Color(0xFF33B5E5)
        status.contains("Downloaded") -> Color(0xFF99CC00)
        else -> MaterialTheme.colorScheme.onSurface
    }
    var expanded by remember(novel.link) { mutableStateOf(false) }
    val onSurface = MaterialTheme.colorScheme.onSurface
    val bold = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp, lineHeight = 15.sp)
    val dim = TextStyle(fontFamily = ani.dantotsu.ui.theme.PoppinsFamily, fontSize = 14.sp, lineHeight = 16.sp)
    Column(
        Modifier.fillMaxWidth().padding(Dp(8f)).clip(RoundedCornerShape(Dp(16f)))
            .background(colorResource(R.color.nav_bg))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            // the cover fills the row's full height on a black card
            NetworkImage(
                novel.coverUrl.url,
                Modifier.width(Dp(108f)).fillMaxHeight().clip(RoundedCornerShape(Dp(16f))).background(Color.Black),
            )
            Column(
                Modifier.weight(1f).padding(Dp(8f)).heightIn(min = Dp(144f)),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(novel.name, color = onSurface, maxLines = 5, overflow = TextOverflow.Ellipsis, style = bold)
                if (status.isNotEmpty()) Text(status, color = statusColor, style = bold.copy(fontStyle = FontStyle.Italic))
                if (secondary.isNotEmpty()) Text(secondary, color = onSurface, maxLines = 3, overflow = TextOverflow.Ellipsis, style = dim, modifier = Modifier.alpha(0.58f))
            }
        }
        if (!desc.isNullOrBlank()) Text(
            desc, color = onSurface, style = dim,
            maxLines = if (expanded) 100 else 3, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clickable { expanded = !expanded }.padding(Dp(16f)).alpha(0.58f),
        )
    }
}
