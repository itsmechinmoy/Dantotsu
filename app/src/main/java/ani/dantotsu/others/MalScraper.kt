package ani.dantotsu.others

import ani.dantotsu.client
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.media.Media
import ani.dantotsu.util.Logger
import kotlinx.coroutines.withTimeout

object MalScraper {
    private val headers = mapOf(
        "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
    )

    suspend fun loadMedia(media: Media) {
        val malId = media.idMAL ?: return

        scrapeMalDirectly(media, malId)
        fallbackToJikan(media, malId)
    }

    private suspend fun scrapeMalDirectly(media: Media, malId: Int) {
        try {
            withTimeout(5000) {
                if (media.anime != null) {
                    val res = client.get("https://myanimelist.net/anime/$malId", headers).document
                    scrapeAnimeDoc(media, res)
                } else {
                    val res = client.get("https://myanimelist.net/manga/$malId", headers).document
                    scrapeMangaDoc(media, res)
                }
            }
        } catch (e: Exception) {
            Logger.log("MalScraper: Direct scrape failed for malId $malId: ${e.message}")
        }
    }

    private fun scrapeAnimeDoc(media: Media, res: org.jsoup.nodes.Document) {
        val a = res.select(".title-english").text()
        media.nameMAL = if (a.isNotEmpty()) a else res.select(".title-name").text()
        media.typeMAL = res.select("div.spaceit_pad > a").firstOrNull()?.text()

        val ops = parseSongs(res, ".opnening", "theme-songs-op")
        if (ops.isNotEmpty()) {
            media.anime?.op = ops
        }

        val eds = parseSongs(res, ".ending", "theme-songs-ed")
        if (eds.isNotEmpty()) {
            media.anime?.ed = eds
        }
    }

    private fun scrapeMangaDoc(media: Media, res: org.jsoup.nodes.Document) {
        val b = res.select(".title-english").text()
        val a = res.select(".h1-title").text().removeSuffix(b)
        media.nameMAL = a
        media.typeMAL = res.select("div.spaceit_pad > a").firstOrNull()?.text()
    }

    private val streamingNoiseRegex = Regex(
        """\b(Spotify|Apple\s*Music|Amazon\s*Music|YouTube\s*Music|YouTube)\b""",
        RegexOption.IGNORE_CASE
    )

    private fun parseSongs(res: org.jsoup.nodes.Document, desktopSelector: String, mobileHeaderClass: String): ArrayList<String> {
        val songs = arrayListOf<String>()
        var rows = res.select("$desktopSelector table tr")
        if (rows.isEmpty()) rows = res.select("$desktopSelector tr")
        if (rows.isEmpty()) rows = res.select("#songs span.$mobileHeaderClass ~ div.di-b table tr")
        if (rows.isEmpty()) rows = res.select("#songs span.$mobileHeaderClass ~ table tr")

        rows.forEach { row ->
            val cleaned = streamingNoiseRegex.replace(row.text(), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
            val hasRealSongText = cleaned.any { it.isLetterOrDigit() } &&
                cleaned.length > 2 &&
                !cleaned.contains("Help improve our database", ignoreCase = true) &&
                !cleaned.contains("No opening themes have been added", ignoreCase = true) &&
                !cleaned.contains("No ending themes have been added", ignoreCase = true) &&
                !cleaned.equals("Openings", ignoreCase = true) &&
                !cleaned.equals("Endings", ignoreCase = true)
            if (hasRealSongText && (cleaned.contains("\"") || cleaned.contains(" by ", ignoreCase = true))) {
                songs.add(cleaned)
            }
        }
        return songs
    }

    private suspend fun fallbackToJikan(media: Media, malId: Int) {
        // 2. Fallback to Jikan API (which uses multi-mirror fallback: Jikan, midnightignite, tenrai)
        try {
            if (media.anime != null && media.anime.op.isEmpty() && media.anime.ed.isEmpty()) {
                val jikanData = MAL.jikan.getAnimeById(malId)
                if (jikanData != null) {
                    if (media.nameMAL.isNullOrBlank()) {
                        media.nameMAL = jikanData.titleEnglish ?: jikanData.title
                    }
                    if (media.typeMAL.isNullOrBlank()) {
                        media.typeMAL = jikanData.type
                    }
                    jikanData.theme?.openings?.let { ops ->
                        if (ops.isNotEmpty()) media.anime.op = ArrayList(ops)
                    }
                    jikanData.theme?.endings?.let { eds ->
                        if (eds.isNotEmpty()) media.anime.ed = ArrayList(eds)
                    }
                }
            } else if (media.manga != null && (media.nameMAL.isNullOrBlank() || media.typeMAL.isNullOrBlank())) {
                val jikanData = MAL.jikan.getMangaById(malId)
                if (jikanData != null) {
                    if (media.nameMAL.isNullOrBlank()) {
                        media.nameMAL = jikanData.titleEnglish ?: jikanData.title
                    }
                    if (media.typeMAL.isNullOrBlank()) {
                        media.typeMAL = jikanData.type
                    }
                }
            }
        } catch (e: Exception) {
            Logger.log("MalScraper: Jikan fallback failed for malId $malId: ${e.message}")
        }
    }

}
