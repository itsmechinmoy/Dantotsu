package ani.dantotsu.media.anime.player

import eu.kanade.tachiyomi.network.NetworkHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONArray
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/**
 * Translates subtitle text (SRT / VTT / ASS) through Google's public translate endpoint, the same
 * one Dartotsu uses for novels. Timing, cue numbering and ASS styling are left untouched.
 */
object SubtitleTranslator {
    private const val ENDPOINT = "https://translate.googleapis.com/translate_a/single"
    private const val BATCH_CHARS = 2500
    private const val PARALLEL = 6
    private val TAG_REGEX = Regex("""\{[^}]*\}|<[^>]+>""")
    private val TIMING_REGEX = Regex("""\d{1,2}:\d{2}(:\d{2})?[.,]\d{1,3}\s*-->""")

    val languages: List<Pair<String, String>> = listOf(
        "en" to "English", "es" to "Spanish", "fr" to "French", "de" to "German",
        "pt" to "Portuguese", "it" to "Italian", "ru" to "Russian", "ar" to "Arabic",
        "hi" to "Hindi", "bn" to "Bengali", "id" to "Indonesian", "ms" to "Malay",
        "tr" to "Turkish", "vi" to "Vietnamese", "th" to "Thai", "pl" to "Polish",
        "nl" to "Dutch", "uk" to "Ukrainian", "ja" to "Japanese", "ko" to "Korean",
        "zh-CN" to "Chinese (Simplified)", "zh-TW" to "Chinese (Traditional)", "fil" to "Filipino",
    )

    private class Line(val index: Int, val prefix: String, val text: String)

    suspend fun translate(
        content: String,
        format: String,
        to: String,
        onProgress: (Float) -> Unit = {}
    ): String = withContext(Dispatchers.IO) {
        val lines = content.replace("\r\n", "\n").split("\n").toMutableList()
        val targets = collectTargets(lines, format.uppercase())
        if (targets.isEmpty()) return@withContext content

        val unique = targets.map { it.text }.distinct()
        val batches = mutableListOf<List<String>>()
        var current = mutableListOf<String>()
        var size = 0
        for (t in unique) {
            if (current.isNotEmpty() && size + t.length > BATCH_CHARS) {
                batches.add(current); current = mutableListOf(); size = 0
            }
            current.add(t); size += t.length + 1
        }
        if (current.isNotEmpty()) batches.add(current)

        val cache = HashMap<String, String>()
        val gate = Semaphore(PARALLEL)
        var done = 0
        coroutineScope {
            batches.map { batch ->
                async {
                    gate.withPermit {
                        val result = translateBatch(batch, to)
                        synchronized(cache) {
                            batch.forEachIndexed { i, src -> cache[src] = result[i] }
                            done++
                            onProgress(done.toFloat() / batches.size)
                        }
                    }
                }
            }.awaitAll()
        }

        for (t in targets) {
            lines[t.index] = t.prefix + (cache[t.text] ?: t.text)
        }
        lines.joinToString("\n")
    }

    /** Lines that hold spoken text, with whatever precedes the text (ASS fields) kept as a prefix. */
    private fun collectTargets(lines: List<String>, format: String): List<Line> {
        val out = mutableListOf<Line>()
        if (format == "ASS" || format == "SSA") {
            lines.forEachIndexed { i, l ->
                if (!l.startsWith("Dialogue:")) return@forEachIndexed
                var commas = 0
                var cut = -1
                for (p in l.indices) {
                    if (l[p] == ',' && ++commas == 9) { cut = p + 1; break }
                }
                if (cut < 0) return@forEachIndexed
                val body = l.substring(cut)
                // keep leading override tags (positioning like {\\an8}) so the line renders where it did
                val lead = Regex("""^(\{[^}]*\})+""").find(body)?.value.orEmpty()
                val plain = body.substring(lead.length).replace(TAG_REGEX, "").replace("\\N", " ").replace("\\n", " ").trim()
                if (plain.isNotEmpty()) out.add(Line(i, l.substring(0, cut) + lead, plain))
            }
            return out
        }
        var inCue = false
        lines.forEachIndexed { i, l ->
            when {
                TIMING_REGEX.containsMatchIn(l) -> inCue = true
                l.isBlank() -> inCue = false
                inCue -> {
                    val plain = l.replace(TAG_REGEX, "").trim()
                    if (plain.isNotEmpty()) out.add(Line(i, "", plain))
                }
            }
        }
        return out
    }

    private suspend fun translateBatch(texts: List<String>, to: String): List<String> {
        if (texts.size == 1) return listOf(translateOne(texts.first(), to))
        runCatching {
            val parts = translateOne(texts.joinToString("\n"), to).split("\n")
            if (parts.size == texts.size) return parts
        }
        return texts.map { runCatching { translateOne(it, to) }.getOrDefault(it) }
    }

    private suspend fun translateOne(text: String, to: String): String {
        val client = Injekt.get<NetworkHelper>().client
        var failure: Throwable? = null
        repeat(3) { attempt ->
            try {
                val url = ENDPOINT.toHttpUrl().newBuilder()
                    .addQueryParameter("client", "gtx")
                    .addQueryParameter("sl", "auto")
                    .addQueryParameter("tl", to)
                    .addQueryParameter("dt", "t")
                    .addQueryParameter("q", text)
                    .build()
                client.newCall(Request.Builder().url(url).build()).execute().use { res ->
                    if (!res.isSuccessful) error("HTTP ${res.code}")
                    val data = JSONArray(res.body.string().orEmpty()).getJSONArray(0)
                    return buildString {
                        for (i in 0 until data.length()) append(data.getJSONArray(i).optString(0, ""))
                    }
                }
            } catch (e: Exception) {
                failure = e
                delay(400L * (attempt + 1))
            }
        }
        throw failure ?: IllegalStateException("Translation failed")
    }
}
