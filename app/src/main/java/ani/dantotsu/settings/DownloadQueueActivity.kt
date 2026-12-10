package ani.dantotsu.settings

import ani.dantotsu.ui.theme.padding
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.download.DownloadsManager
import ani.dantotsu.download.anime.AnimeDownloaderService
import ani.dantotsu.download.anime.AnimeServiceDataSingleton
import ani.dantotsu.download.manga.MangaDownloaderService
import ani.dantotsu.download.manga.MangaServiceDataSingleton
import ani.dantotsu.download.novel.NovelDownloaderService
import ani.dantotsu.download.novel.NovelServiceDataSingleton
import ani.dantotsu.initActivity
import ani.dantotsu.media.MediaType
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.components.ScreenTopBar
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily
import ani.dantotsu.util.SizeFormatter
import ani.dantotsu.util.customAlertDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class DownloadQueueActivity : AppCompatActivity() {

    private var updateJob: Job? = null
    private var selectedTabPosition by mutableStateOf(0) // 0: Anime, 1: Manga, 2: Novel
    private val folderSizeCache = mutableMapOf<String, Long>()
    private val coverPathCache = mutableMapOf<String, String?>()
    private var items by mutableStateOf<List<DownloadsListItem>>(emptyList())
    private var statusText by mutableStateOf("")
    private var tabCounts by mutableStateOf(listOf(0, 0, 0))
    private var autoDelete by mutableStateOf(PrefManager.getCustomVal("auto_delete_downloads", false))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        setContent {
            DantotsuTheme {
                Column(
                    Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).navigationBarsPadding()
                ) {
                    ScreenTopBar(stringResource(R.string.download_queue), onBack = { onBackPressedDispatcher.onBackPressed() }) {
                        Icon(
                            painterResource(R.drawable.ic_round_delete_24), null,
                            tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(40.dp).clickable {
                                customAlertDialog().apply {
                                    setTitle(R.string.clear_queue)
                                    setMessage(R.string.clear_queue_confirm)
                                    setPosButton(R.string.yes) { clearAllQueues() }
                                    setNegButton(R.string.no)
                                    show()
                                }
                            }.padding(MaterialTheme.padding.small),
                        )
                    }
                    Text(
                        statusText, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = TextStyle(fontFamily = PoppinsFamily, fontSize = 14.sp),
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier.fillMaxWidth().padding(MaterialTheme.padding.medium),
                    ) {
                        Row(Modifier.padding(MaterialTheme.padding.medium), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    stringResource(R.string.auto_delete_downloads), color = MaterialTheme.colorScheme.onSurface,
                                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
                                )
                                Text(
                                    stringResource(R.string.auto_delete_downloads_desc), color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = TextStyle(fontFamily = PoppinsFamily, fontSize = 12.sp),
                                )
                            }
                            Switch(autoDelete, onCheckedChange = {
                                autoDelete = it
                                PrefManager.setCustomVal("auto_delete_downloads", it)
                            })
                        }
                    }
                    PrimaryTabRow(selectedTabIndex = selectedTabPosition, containerColor = MaterialTheme.colorScheme.background) {
                        listOf("Anime", "Manga", "Novel").forEachIndexed { i, name ->
                            Tab(
                                selected = selectedTabPosition == i,
                                onClick = {
                                    selectedTabPosition = i
                                    folderSizeCache.clear()
                                    coverPathCache.clear()
                                    updateDownloadedMediaSizes(getSelectedMediaType())
                                    startUpdating()
                                },
                                text = {
                                    Text(
                                        if (tabCounts[i] > 0) "$name (${tabCounts[i]})" else name,
                                        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold),
                                    )
                                },
                            )
                        }
                    }
                    if (items.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                stringResource(R.string.download_not_found), color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
                            )
                        }
                    } else {
                        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(items, key = { it.key() }) { DownloadRow(it) }
                        }
                    }
                }
            }
        }
    }

    private fun DownloadsListItem.key(): String = when (this) {
        is DownloadsListItem.Header -> "h:$title"
        is DownloadsListItem.QueueItemWrapper -> "q:${queueItem.type}:${queueItem.uniqueId}"
        is DownloadsListItem.DownloadedMediaItem -> "m:$type:$title"
    }

    @Composable
    private fun DownloadRow(item: DownloadsListItem) {
        if (item is DownloadsListItem.Header) {
            Text(
                item.title, color = MaterialTheme.colorScheme.primary,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            return
        }
        val title: String
        val subtitle: String
        val progress: Int?
        val showProgress: Boolean
        val actionIcon: Int
        val onAction: () -> Unit
        when (item) {
            is DownloadsListItem.QueueItemWrapper -> {
                title = item.queueItem.title
                subtitle = "${item.queueItem.subTitle} • ${item.queueItem.type}"
                progress = item.progress
                showProgress = item.queueItem.isActive
                actionIcon = R.drawable.ic_circle_cancel
                onAction = { cancelTask(item.queueItem) }
            }
            is DownloadsListItem.DownloadedMediaItem -> {
                title = item.title
                val unit = when (item.type) {
                    MediaType.ANIME -> if (item.count == 1) "episode" else "episodes"
                    else -> if (item.count == 1) "chapter" else "chapters"
                }
                subtitle = "${item.count} $unit • ${SizeFormatter.formatBytes(item.sizeBytes)}"
                progress = null
                showProgress = false
                actionIcon = R.drawable.ic_round_delete_24
                onAction = { showDeleteMediaDialog(item.title, item.type) }
            }
            else -> return
        }
        val cover = coverPathCache[title]
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        ) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (cover != null) {
                    NetworkImage(cover, Modifier.size(width = 60.dp, height = 84.dp).clip(RoundedCornerShape(12.dp)))
                    Box(Modifier.size(12.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        title, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
                    )
                    Text(
                        subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = PoppinsFamily, fontSize = 12.sp),
                    )
                    if (showProgress) {
                        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (progress != null) {
                                LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.weight(1f))
                            } else {
                                LinearProgressIndicator(Modifier.weight(1f))
                            }
                            Text(
                                "${progress ?: 0}%", color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = TextStyle(fontFamily = PoppinsFamily, fontSize = 12.sp),
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }
                    }
                }
                Icon(
                    painterResource(actionIcon), null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(40.dp).clickable(onClick = onAction).padding(MaterialTheme.padding.small),
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        folderSizeCache.clear()
        coverPathCache.clear()
        updateDownloadedMediaSizes(getSelectedMediaType())
        startUpdating()
    }

    override fun onPause() {
        super.onPause()
        stopUpdating()
    }

    private fun getSelectedMediaType(): MediaType {
        return when (selectedTabPosition) {
            0 -> MediaType.ANIME
            1 -> MediaType.MANGA
            else -> MediaType.NOVEL
        }
    }

    private fun startUpdating() {
        stopUpdating()
        updateJob = lifecycleScope.launch {
            while (isActive) {
                refreshUI()
                tabCounts = listOf(
                    AnimeServiceDataSingleton.currentTasks.size + AnimeServiceDataSingleton.downloadQueue.size,
                    MangaServiceDataSingleton.currentTasks.size + MangaServiceDataSingleton.downloadQueue.size,
                    NovelServiceDataSingleton.currentTasks.size + NovelServiceDataSingleton.downloadQueue.size,
                )
                val currentType = getSelectedMediaType()
                val currentTypeActiveList = getActiveQueueTasks(currentType)
                val activeCount = currentTypeActiveList.count { it.isActive }
                val queuedCount = currentTypeActiveList.size - activeCount
                statusText = if (currentTypeActiveList.isNotEmpty() || getDownloadedMediaCount(currentType) > 0) {
                    "Downloading: $activeCount • Queued: $queuedCount"
                } else {
                    getString(R.string.download_queue_desc)
                }
                delay(1000)
            }
        }
    }

    private fun stopUpdating() {
        updateJob?.cancel()
        updateJob = null
    }

    private fun refreshUI() {
        items = getDownloadsListItems(getSelectedMediaType())
    }

    private fun getDownloadedMediaCount(type: MediaType): Int {
        val downloadsManager = Injekt.get<DownloadsManager>()
        return when (type) {
            MediaType.ANIME -> downloadsManager.animeDownloadedTypes.groupBy { it.titleName }.size
            MediaType.MANGA -> downloadsManager.mangaDownloadedTypes.groupBy { it.titleName }.size
            MediaType.NOVEL -> downloadsManager.novelDownloadedTypes.groupBy { it.titleName }.size
        }
    }

    private fun getActiveQueueTasks(type: MediaType): List<QueueItem> {
        val activeList = when (type) {
            MediaType.ANIME -> AnimeServiceDataSingleton.currentTasks.toList().map { QueueItem.Anime(it, true) }
            MediaType.MANGA -> MangaServiceDataSingleton.currentTasks.toList().map { QueueItem.Manga(it, true) }
            MediaType.NOVEL -> NovelServiceDataSingleton.currentTasks.toList().map { QueueItem.Novel(it, true) }
        }
        val queuedList = when (type) {
            MediaType.ANIME -> AnimeServiceDataSingleton.downloadQueue.toList().map { QueueItem.Anime(it, false) }
            MediaType.MANGA -> MangaServiceDataSingleton.downloadQueue.toList().map { QueueItem.Manga(it, false) }
            MediaType.NOVEL -> NovelServiceDataSingleton.downloadQueue.toList().map { QueueItem.Novel(it, false) }
        }

        val queueItems = mutableListOf<QueueItem>()
        queueItems.addAll(activeList)
        for (item in queuedList) {
            if (!queueItems.any { it.uniqueId == item.uniqueId }) {
                queueItems.add(item)
            }
        }
        return queueItems
    }

    private fun getDownloadsListItems(type: MediaType): List<DownloadsListItem> {
        val listItems = mutableListOf<DownloadsListItem>()

        // 1. Active Queue Tasks
        val queueItems = getActiveQueueTasks(type)
        if (queueItems.isNotEmpty()) {
            listItems.add(DownloadsListItem.Header(getString(R.string.download_queue_header)))
            listItems.addAll(queueItems.map { item ->
                val progress = when (item) {
                    is QueueItem.Anime -> AnimeServiceDataSingleton.progress[item.uniqueId]
                    is QueueItem.Manga -> MangaServiceDataSingleton.progress[item.uniqueId]
                    is QueueItem.Novel -> NovelServiceDataSingleton.progress[item.uniqueId]
                }
                DownloadsListItem.QueueItemWrapper(item, progress)
            })
        }

        // 2. Downloaded Media Items (CRUD & Insights)
        val downloadsManager = Injekt.get<DownloadsManager>()
        val downloadedTypes = when (type) {
            MediaType.ANIME -> downloadsManager.animeDownloadedTypes
            MediaType.MANGA -> downloadsManager.mangaDownloadedTypes
            MediaType.NOVEL -> downloadsManager.novelDownloadedTypes
        }
        val grouped = downloadedTypes.groupBy { it.titleName }
        val mediaItems = grouped.map { (title, list) ->
            val sizeBytes = folderSizeCache[title] ?: 0L
            DownloadsListItem.DownloadedMediaItem(
                title = title,
                type = type,
                count = list.size,
                sizeBytes = sizeBytes
            )
        }.sortedBy { it.title }

        if (mediaItems.isNotEmpty()) {
            val totalSizeBytes = mediaItems.sumOf { it.sizeBytes }
            val totalTitles = mediaItems.size
            val totalStr = SizeFormatter.formatBytes(totalSizeBytes)
            val headerTitle = getString(R.string.download_insights_header) + " ($totalStr • $totalTitles titles)"
            listItems.add(DownloadsListItem.Header(headerTitle))
            listItems.addAll(mediaItems)
        }

        return listItems
    }

    private fun updateDownloadedMediaSizes(type: MediaType) {
        lifecycleScope.launch(Dispatchers.IO) {
            val downloadsManager = Injekt.get<DownloadsManager>()
            val downloadedTypes = when (type) {
                MediaType.ANIME -> downloadsManager.animeDownloadedTypes
                MediaType.MANGA -> downloadsManager.mangaDownloadedTypes
                MediaType.NOVEL -> downloadsManager.novelDownloadedTypes
            }
            cacheDownloadedTitles(type, downloadedTypes)
            cacheActiveQueueCovers(type)

            withContext(Dispatchers.Main) {
                refreshUI()
            }
        }
    }

    private fun resolveCoverPath(folder: DocumentFile?, title: String): String? {
        val coverFile = folder?.findFile("cover.jpg")
        return if (coverFile != null && coverFile.exists()) {
            coverFile.uri.toString()
        } else {
            val cachedCover = PrefManager.getCustomVal<String>("local_cover_${title}", "")
            if (cachedCover.isNotEmpty() && cachedCover != "null") cachedCover else null
        }
    }

    private fun cacheDownloadedTitles(type: MediaType, downloadedTypes: List<ani.dantotsu.download.DownloadedType>) {
        val titles = downloadedTypes.map { it.titleName }.distinct()
        for (title in titles) {
            val folder = DownloadsManager.getSubDirectory(this@DownloadQueueActivity, type, false, title, null)
            val size = getFolderSize(folder)
            folderSizeCache[title] = size
            coverPathCache[title] = resolveCoverPath(folder, title)
        }
    }

    private fun cacheActiveQueueCovers(type: MediaType) {
        val activeQueue = getActiveQueueTasks(type)
        for (item in activeQueue) {
            val itemType = item.mediaType
            val itemTitle = item.title
            if (!coverPathCache.containsKey(itemTitle)) {
                val folder = DownloadsManager.getSubDirectory(this@DownloadQueueActivity, itemType, false, itemTitle, null)
                coverPathCache[itemTitle] = resolveCoverPath(folder, itemTitle)
            }
        }
    }

    private fun getFolderSize(directory: DocumentFile?): Long {
        if (directory == null || !directory.exists()) return 0L
        var size = 0L
        for (file in directory.listFiles()) {
            if (file.isDirectory) {
                size += getFolderSize(file)
            } else {
                size += file.length()
            }
        }
        return size
    }

    private fun cancelTask(item: QueueItem) {
        when (item) {
            is QueueItem.Anime -> {
                val intent = Intent(AnimeDownloaderService.ACTION_CANCEL_DOWNLOAD).apply {
                    putExtra(AnimeDownloaderService.EXTRA_TASK_NAME, item.uniqueId)
                }
                sendBroadcast(intent)
            }
            is QueueItem.Manga -> {
                val intent = Intent(MangaDownloaderService.ACTION_CANCEL_DOWNLOAD).apply {
                    putExtra(MangaDownloaderService.EXTRA_CHAPTER, item.uniqueId)
                }
                sendBroadcast(intent)
            }
            is QueueItem.Novel -> {
                val intent = Intent(NovelDownloaderService.ACTION_CANCEL_DOWNLOAD).apply {
                    putExtra(NovelDownloaderService.EXTRA_CHAPTER, item.uniqueId)
                }
                sendBroadcast(intent)
            }
        }
        startUpdating()
    }

    private fun showDeleteMediaDialog(title: String, type: MediaType) {
        customAlertDialog().apply {
            setTitle("Delete Downloads")
            setMessage(getString(R.string.clear_media_confirm, title))
            setPosButton(R.string.yes) {
                val downloadsManager = Injekt.get<DownloadsManager>()
                downloadsManager.removeMedia(title, type)
                folderSizeCache.remove(title)
                updateDownloadedMediaSizes(getSelectedMediaType())
                startUpdating()
            }
            setNegButton(R.string.no)
            show()
        }
    }

    private fun clearAllQueues() {
        // Clear Queues
        AnimeServiceDataSingleton.downloadQueue.clear()
        MangaServiceDataSingleton.downloadQueue.clear()
        NovelServiceDataSingleton.downloadQueue.clear()

        // Cancel running tasks
        val animeActive = AnimeServiceDataSingleton.currentTasks.toList()
        for (task in animeActive) {
            val intent = Intent(AnimeDownloaderService.ACTION_CANCEL_DOWNLOAD).apply {
                putExtra(AnimeDownloaderService.EXTRA_TASK_NAME, task.getTaskName())
            }
            sendBroadcast(intent)
        }

        val mangaActive = MangaServiceDataSingleton.currentTasks.toList()
        for (task in mangaActive) {
            val intent = Intent(MangaDownloaderService.ACTION_CANCEL_DOWNLOAD).apply {
                putExtra(MangaDownloaderService.EXTRA_CHAPTER, task.chapter)
            }
            sendBroadcast(intent)
        }

        val novelActive = NovelServiceDataSingleton.currentTasks.toList()
        for (task in novelActive) {
            val intent = Intent(NovelDownloaderService.ACTION_CANCEL_DOWNLOAD).apply {
                putExtra(NovelDownloaderService.EXTRA_CHAPTER, task.chapter)
            }
            sendBroadcast(intent)
        }

        startUpdating()
    }
}

sealed class QueueItem {
    abstract val title: String
    abstract val subTitle: String
    abstract val type: String
    abstract val uniqueId: String
    abstract val isActive: Boolean
    abstract val mediaType: MediaType

    data class Anime(val task: AnimeDownloaderService.AnimeDownloadTask, override val isActive: Boolean) : QueueItem() {
        override val title: String get() = task.title
        override val subTitle: String get() = task.episode
        override val type: String get() = "Anime"
        override val uniqueId: String get() = task.getTaskName()
        override val mediaType: MediaType get() = MediaType.ANIME
    }

    data class Manga(val task: MangaDownloaderService.DownloadTask, override val isActive: Boolean) : QueueItem() {
        override val title: String get() = task.title
        override val subTitle: String get() = task.chapter
        override val type: String get() = "Manga"
        override val uniqueId: String get() = task.chapter
        override val mediaType: MediaType get() = MediaType.MANGA
    }

    data class Novel(val task: NovelDownloaderService.DownloadTask, override val isActive: Boolean) : QueueItem() {
        override val title: String get() = task.title
        override val subTitle: String get() = task.chapter
        override val type: String get() = "Novel"
        override val uniqueId: String get() = task.chapter
        override val mediaType: MediaType get() = MediaType.NOVEL
    }
}

sealed class DownloadsListItem {
    data class Header(val title: String) : DownloadsListItem()
    data class QueueItemWrapper(val queueItem: QueueItem, val progress: Int?) : DownloadsListItem()
    data class DownloadedMediaItem(
        val title: String,
        val type: MediaType,
        val count: Int,
        val sizeBytes: Long
    ) : DownloadsListItem()
}
