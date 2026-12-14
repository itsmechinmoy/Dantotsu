package ani.dantotsu.settings

import android.app.Application
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import ani.dantotsu.R
import ani.dantotsu.download.DownloadsManager
import ani.dantotsu.download.anime.AnimeDownloaderService
import ani.dantotsu.download.anime.AnimeServiceDataSingleton
import ani.dantotsu.download.manga.MangaDownloaderService
import ani.dantotsu.download.manga.MangaServiceDataSingleton
import ani.dantotsu.download.novel.NovelDownloaderService
import ani.dantotsu.download.novel.NovelServiceDataSingleton
import ani.dantotsu.media.MediaType
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.util.SizeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/**
 * Polls the three downloader services and the downloads folder for the queue screen, and owns the
 * cancel / clear actions, so the screen state survives rotation.
 */
class DownloadQueueViewModel(private val app: Application) : AndroidViewModel(app) {
    private var updateJob: Job? = null
    var selectedTabPosition by mutableStateOf(0) // 0: Anime, 1: Manga, 2: Novel
    val folderSizeCache = mutableMapOf<String, Long>()
    val coverPathCache = mutableMapOf<String, String?>()
    var items by mutableStateOf<List<DownloadsListItem>>(emptyList())
    var statusText by mutableStateOf("")
    var tabCounts by mutableStateOf(listOf(0, 0, 0))
    var autoDelete by mutableStateOf(PrefManager.getCustomVal("auto_delete_downloads", false))

    fun updateAutoDelete(value: Boolean) {
        autoDelete = value
        PrefManager.setCustomVal("auto_delete_downloads", value)
    }

    /** Switches tab and re-measures the downloaded titles for it. */
    fun selectTab(index: Int) {
        selectedTabPosition = index
        folderSizeCache.clear()
        coverPathCache.clear()
        updateDownloadedMediaSizes(getSelectedMediaType())
        startUpdating()
    }

    /** Re-measures folders and starts polling; call when the screen becomes visible. */
    fun onScreenVisible() {
        folderSizeCache.clear()
        coverPathCache.clear()
        updateDownloadedMediaSizes(getSelectedMediaType())
        startUpdating()
    }

    fun deleteMedia(title: String, type: MediaType) {
        Injekt.get<DownloadsManager>().removeMedia(title, type)
        folderSizeCache.remove(title)
        updateDownloadedMediaSizes(getSelectedMediaType())
        startUpdating()
    }

    fun getSelectedMediaType(): MediaType {
        return when (selectedTabPosition) {
            0 -> MediaType.ANIME
            1 -> MediaType.MANGA
            else -> MediaType.NOVEL
        }
    }

    fun startUpdating() {
        stopUpdating()
        updateJob = viewModelScope.launch {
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
                    app.getString(R.string.download_queue_desc)
                }
                delay(1000)
            }
        }
    }

    fun stopUpdating() {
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
            listItems.add(DownloadsListItem.Header(app.getString(R.string.download_queue_header)))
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
            val headerTitle = app.getString(R.string.download_insights_header) + " ($totalStr • $totalTitles titles)"
            listItems.add(DownloadsListItem.Header(headerTitle))
            listItems.addAll(mediaItems)
        }

        return listItems
    }

    fun updateDownloadedMediaSizes(type: MediaType) {
        viewModelScope.launch(Dispatchers.IO) {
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
            val folder = DownloadsManager.getSubDirectory(app, type, false, title, null)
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
                val folder = DownloadsManager.getSubDirectory(app, itemType, false, itemTitle, null)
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

    fun cancelTask(item: QueueItem) {
        when (item) {
            is QueueItem.Anime -> {
                val intent = Intent(AnimeDownloaderService.ACTION_CANCEL_DOWNLOAD).apply {
                    putExtra(AnimeDownloaderService.EXTRA_TASK_NAME, item.uniqueId)
                }
                app.sendBroadcast(intent)
            }
            is QueueItem.Manga -> {
                val intent = Intent(MangaDownloaderService.ACTION_CANCEL_DOWNLOAD).apply {
                    putExtra(MangaDownloaderService.EXTRA_CHAPTER, item.uniqueId)
                }
                app.sendBroadcast(intent)
            }
            is QueueItem.Novel -> {
                val intent = Intent(NovelDownloaderService.ACTION_CANCEL_DOWNLOAD).apply {
                    putExtra(NovelDownloaderService.EXTRA_CHAPTER, item.uniqueId)
                }
                app.sendBroadcast(intent)
            }
        }
        startUpdating()
    }

    fun clearAllQueues() {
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
            app.sendBroadcast(intent)
        }

        val mangaActive = MangaServiceDataSingleton.currentTasks.toList()
        for (task in mangaActive) {
            val intent = Intent(MangaDownloaderService.ACTION_CANCEL_DOWNLOAD).apply {
                putExtra(MangaDownloaderService.EXTRA_CHAPTER, task.chapter)
            }
            app.sendBroadcast(intent)
        }

        val novelActive = NovelServiceDataSingleton.currentTasks.toList()
        for (task in novelActive) {
            val intent = Intent(NovelDownloaderService.ACTION_CANCEL_DOWNLOAD).apply {
                putExtra(NovelDownloaderService.EXTRA_CHAPTER, task.chapter)
            }
            app.sendBroadcast(intent)
        }

        startUpdating()
    }

    override fun onCleared() {
        stopUpdating()
    }
}
