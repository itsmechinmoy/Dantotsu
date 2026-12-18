package ani.dantotsu.parsers.novel

import ani.dantotsu.FileUrl
import ani.dantotsu.parsers.Book
import ani.dantotsu.parsers.HtmlNovelParser
import ani.dantotsu.parsers.ShowResponse
import ani.dantotsu.util.Logger
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn
import java.lang.reflect.InvocationTargetException

/**
 * Novel source from a Tsundoku-API extension (e.g. the NovelSourcery repo). Those extensions use the
 * same APK/source API as Mihon, flag themselves with `isNovelSource` and serve chapter text through
 * `fetchPageText(Page)`, which our `Source` interface doesn't declare, so it is reached by reflection.
 */
class TsundokuNovelParser(private val source: Source) : HtmlNovelParser() {

    override val name: String get() = source.name
    override val hostUrl: String
        get() = runCatching { source.javaClass.getMethod("getBaseUrl").invoke(source) as? String }.getOrNull().orEmpty()
    override val saveName: String get() = "tsundoku_${source.id}"
    override val volumeRegex = Regex("vol\\.? (\\d+(\\.\\d+)?)|volume (\\d+(\\.\\d+)?)", RegexOption.IGNORE_CASE)

    override suspend fun search(query: String): List<ShowResponse> {
        val catalogue = source as? CatalogueSource ?: return emptyList()
        return try {
            val page = if (query.isBlank()) catalogue.getPopularManga(1)
            else catalogue.getSearchManga(1, query, FilterList())
            page.mangas.map { m ->
                ShowResponse(name = m.title, link = m.url, coverUrl = FileUrl(m.thumbnail_url.orEmpty()))
            }
        } catch (e: Exception) {
            Logger.log("TsundokuNovelParser[$name].search error: ${e.message}")
            emptyList()
        }
    }

    override suspend fun loadBook(link: String, extra: Map<String, String>?): Book {
        return try {
            val manga = SManga.create().apply { url = link; title = extra?.get("title").orEmpty() }
            val update = source.getMangaUpdate(manga, emptyList(), fetchDetails = true, fetchChapters = true)
            val details = update.manga()
            val links = update.chapters().sortedByDescending { it.chapter_number }.let { chapters ->
                // novels list oldest first in the reader
                chapters.reversed()
            }.map { ch ->
                val headers = mutableMapOf("X-Chapter-Name" to ch.name)
                if (ch.date_upload > 0) headers["X-Release-Time"] = ch.date_upload.toString()
                if (ch.chapter_number >= 0f) headers["X-Chapter-Number"] = ch.chapter_number.toString()
                FileUrl(url = ch.url, headers = headers)
            }
            Book(
                name = details.title.ifBlank { name },
                img = FileUrl(details.thumbnail_url.orEmpty()),
                description = details.description,
                links = links
            )
        } catch (e: Exception) {
            Logger.log("TsundokuNovelParser[$name].loadBook error: ${e.message}")
            Book(name = "Error", img = FileUrl(""), description = e.message, links = emptyList())
        }
    }

    override suspend fun loadChapterHtml(chapterPath: String): String {
        return try {
            val chapter = SChapter.create().apply { url = chapterPath; name = "" }
            val pages = source.getPageList(chapter)
            val text = buildString {
                for (page in pages) {
                    append(fetchPageText(page))
                    append('\n')
                }
            }
            if (text.isBlank()) "<html><body><p>No content available for this chapter.</p></body></html>"
            else if (text.contains("<p") || text.contains("<div") || text.contains("<br")) text
            else "<html><body>" + text.split("\n").filter { it.isNotBlank() }
                .joinToString("") { "<p>${it.trim()}</p>" } + "</body></html>"
        } catch (e: Exception) {
            Logger.log("TsundokuNovelParser[$name].loadChapterHtml error: ${e.message}")
            "<html><body><p>Failed to load chapter: ${e.message}</p></body></html>"
        }
    }

    private suspend fun fetchPageText(page: Page): String {
        val method = source.javaClass.methods.firstOrNull {
            it.name == "fetchPageText" && it.parameterTypes.size == 2 && it.parameterTypes[0] == Page::class.java
        } ?: return page.imageUrl.orEmpty()
        return try {
            suspendCoroutineUninterceptedOrReturn<Any?> { cont -> method.invoke(source, page, cont) } as? String ?: ""
        } catch (e: InvocationTargetException) {
            throw e.targetException ?: e
        }
    }

    companion object {
        fun isNovelSource(source: Source): Boolean {
            val cls = source.javaClass
            val getter = cls.methods.firstOrNull { it.parameterTypes.isEmpty() && (it.name == "isNovelSource" || it.name == "getIsNovelSource") }
                ?: return false
            return runCatching { getter.invoke(source) as? Boolean }.getOrNull() == true
        }
    }
}
