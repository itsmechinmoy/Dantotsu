package ani.dantotsu.parsers

import android.app.Application
import ani.dantotsu.download.DownloadCompat.Companion.loadChaptersCompat
import ani.dantotsu.download.DownloadCompat.Companion.loadImagesCompat
import ani.dantotsu.download.DownloadsManager
import ani.dantotsu.download.DownloadsManager.Companion.getSubDirectory
import ani.dantotsu.media.MediaNameAdapter
import ani.dantotsu.media.MediaType
import ani.dantotsu.util.Logger
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import me.xdrop.fuzzywuzzy.FuzzySearch
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class OfflineMangaParser : MangaParser() {
    private val downloadManager = Injekt.get<DownloadsManager>()
    private val context = Injekt.get<Application>()

    override val hostUrl: String = "Offline"
    override val name: String = "Offline"
    override val saveName: String = "Offline"
    override suspend fun loadChapters(
        mangaLink: String,
        extra: Map<String, String>?,
        sManga: SManga
    ): List<MangaChapter> {
        val directory = getSubDirectory(context, MediaType.MANGA, false, mangaLink)
        //get all of the folder names and add them to the list
        val chapters = mutableListOf<MangaChapter>()
        if (directory?.exists() == true) {
            val scanlatorsByChapter = downloadManager.mangaDownloadedTypes
                .asSequence()
                .filter { it.titleName == mangaLink }
                .groupBy { it.chapterName }
                .mapValues { (_, items) -> items.firstOrNull()?.scanlator?.trim()?.takeIf { it.isNotBlank() } }
            val fileNames = directory.listFiles().filter { it.isDirectory }.map { it.name }
            fileNames.forEach {
                val scanlator = scanlatorsByChapter[it] ?: "Unknown"
                val chapter = MangaChapter(
                    it!!,
                    "$mangaLink/$it",
                    it,
                    null,
                    scanlator,
                    SChapter.create()
                )
                chapters.add(chapter)
            }
        }
        chapters.addAll(loadChaptersCompat(mangaLink, extra, sManga))
        return chapters.sortedBy { MediaNameAdapter.findChapterNumber(it.number) }
    }

    override suspend fun loadImages(chapterLink: String, sChapter: SChapter): List<MangaImage> {
        val title = chapterLink.split("/").first()
        val chapter = chapterLink.split("/").last()
        val directory = getSubDirectory(context, MediaType.MANGA, false, title, chapter)
        val images = mutableListOf<MangaImage>()
        val imageNumberRegex = Regex("""(\d+)\.jpg$""")
        if (directory?.exists() == true) {
            directory.listFiles().firstOrNull { it.isFile && it.name?.endsWith(".cbz", ignoreCase = true) == true }
                ?.let { cbz -> extractCbzPages(cbz, title, chapter) }
                ?.takeIf { it.isNotEmpty() }
                ?.let { return it }
            directory.listFiles().forEach {
                if (it.isFile) {
                    val image = MangaImage(it.uri.toString(), false, null)
                    images.add(image)
                }
            }
            for (image in images) {
                Logger.log("imageNumber: ${image.url.url}")
            }
        }
        return if (images.isNotEmpty()) {
            images.sortBy { image ->
                val matchResult = imageNumberRegex.find(image.url.url)
                matchResult?.groups?.get(1)?.value?.toIntOrNull() ?: Int.MAX_VALUE
            }
            images
        } else {
            loadImagesCompat(chapterLink, sChapter)
        }
    }

    /** Extracts a CBZ to the cache (once) and returns its pages in order as file:// images. */
    private fun extractCbzPages(
        cbz: androidx.documentfile.provider.DocumentFile,
        title: String,
        chapter: String
    ): List<MangaImage> {
        val cacheDir = java.io.File(context.cacheDir, "cbz/${(title + "/" + chapter).hashCode()}")
        val marker = java.io.File(cacheDir, ".done")
        if (!marker.exists()) {
            cacheDir.deleteRecursively()
            cacheDir.mkdirs()
            runCatching {
                context.contentResolver.openInputStream(cbz.uri)?.use { input ->
                    java.util.zip.ZipInputStream(input.buffered()).use { zip ->
                        generateSequence { zip.nextEntry }.filter { !it.isDirectory }.forEach { entry ->
                            val name = entry.name.substringAfterLast('/')
                            java.io.File(cacheDir, name).outputStream().use { zip.copyTo(it) }
                        }
                    }
                }
                marker.createNewFile()
            }.onFailure { Logger.log(it) }
        }
        return cacheDir.listFiles { f -> f.isFile && f.name != ".done" }
            ?.sortedWith(compareBy({ Regex("""\d+""").find(it.name)?.value?.toIntOrNull() ?: Int.MAX_VALUE }, { it.name }))
            ?.map { MangaImage(android.net.Uri.fromFile(it).toString(), false, null) }
            .orEmpty()
    }

    override suspend fun autoSearch(mediaObj: ani.dantotsu.media.Media): ShowResponse? {
        val titles = downloadManager.mangaDownloadedTypes.map { it.titleName }.distinct()
        if (titles.isEmpty()) return null
        return super.autoSearch(mediaObj)
    }

    override suspend fun search(query: String): List<ShowResponse> {
        val titles = downloadManager.mangaDownloadedTypes.map { it.titleName }.distinct()
        if (titles.isEmpty()) return emptyList()
        val returnTitlesPair: MutableList<Pair<String, Int>> = mutableListOf()
        for (title in titles) {
            val score = FuzzySearch.ratio(title.lowercase(), query.lowercase())
            if (score > 80) {
                returnTitlesPair.add(Pair(title, score))
            }
        }
        val returnTitles = returnTitlesPair.sortedByDescending { it.second }.map { it.first }
        val returnList: MutableList<ShowResponse> = mutableListOf()
        for (title in returnTitles) {
            returnList.add(ShowResponse(title, title, title))
        }
        return returnList
    }

}
