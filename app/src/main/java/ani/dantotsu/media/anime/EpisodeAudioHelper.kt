package ani.dantotsu.media.anime

import eu.kanade.tachiyomi.animesource.model.SEpisode
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SubDubInfo(
    val hasSub: Boolean = false,
    val hasDub: Boolean = false,
)

/**
 * Pure helper functions for extracting extension episode metadata (Sub/Dub flags,
 * formatted upload dates, and whether an extension title carries a real title beyond
 * a generic episode number placeholder).
 */
object EpisodeAudioHelper {
    private val SUB_REGEX = Regex("""(?i)\bsub(?:bed|s)?\b""")
    private val DUB_REGEX = Regex("""(?i)\bdub(?:bed|s)?\b""")
    private val DUAL_AUDIO_REGEX = Regex("""(?i)\bdual[\s\-_]*audio\b|\bmulti[\s\-_]*audio\b""")
    private val TITLE_AUDIO_TAG_REGEX = Regex("""(?i)[\[(]\s*(sub(?:bed)?|dub(?:bed)?|sub\s*[&/,+]\s*dub|dual[\s\-]*audio)\s*[\])]""")
    private val EPISODE_PREFIX_REGEX = Regex(
        """(?i)^(?:episode|episodio|ep|e)\s*#?\d+(?:\.\d+)?\s*[:.\-–—]+\s*"""
    )
    private val GENERIC_TITLE_REGEX = Regex(
        """(?i)^(?:episode|episodio|ep|e|ova|ona|special|sp)?[\s:.\-#]*\d+(?:\.\d+)?(?:\s*[\[(].*?[\])])?[\s:.\-]*$"""
    )

    fun parseSubDub(
        scanlator: String?,
        title: String? = null,
        memo: JsonObject? = null,
    ): SubDubInfo {
        var hasSub = false
        var hasDub = false

        fun inspectText(text: String?) {
            if (text.isNullOrBlank()) return
            if (DUAL_AUDIO_REGEX.containsMatchIn(text)) {
                hasSub = true
                hasDub = true
                return
            }
            if (SUB_REGEX.containsMatchIn(text)) hasSub = true
            if (DUB_REGEX.containsMatchIn(text)) hasDub = true
        }

        inspectText(scanlator)

        if (memo != null && memo.isNotEmpty()) {
            (memo["sub"] as? JsonPrimitive)?.booleanOrNull?.let { if (it) hasSub = true }
            (memo["dub"] as? JsonPrimitive)?.booleanOrNull?.let { if (it) hasDub = true }
            (memo["audio"] as? JsonPrimitive)?.contentOrNull?.let(::inspectText)
            (memo["variants"] as? JsonArray)?.forEach { elem ->
                (elem as? JsonPrimitive)?.contentOrNull?.let(::inspectText)
            }
        }

        if (!hasSub && !hasDub && !title.isNullOrBlank()) {
            TITLE_AUDIO_TAG_REGEX.findAll(title).forEach { match ->
                inspectText(match.value)
            }
        }

        return SubDubInfo(hasSub = hasSub, hasDub = hasDub)
    }

    fun parseSubDub(sEpisode: SEpisode?): SubDubInfo {
        if (sEpisode == null) return SubDubInfo()
        return parseSubDub(sEpisode.scanlator, sEpisode.name, sEpisode.memo)
    }

    fun formatUploadDate(dateUploadMs: Long): String? {
        if (dateUploadMs <= 0L) return null
        return ani.dantotsu.util.formatEpochMillis(dateUploadMs, "yyyy-MM-dd", Locale.US)
    }

    /**
     * Drops a leading "Episode 10 - " style prefix so only the real title remains.
     * Returns null when nothing meaningful is left (the title was just the number).
     */
    fun stripEpisodePrefix(title: String?): String? {
        val trimmed = title?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val stripped = EPISODE_PREFIX_REGEX.replaceFirst(trimmed, "").trim()
        return stripped.takeIf { it.isNotEmpty() && it.any(Char::isLetter) }
    }

    fun isGenericEpisodeTitle(title: String?, episodeNumber: String): Boolean {
        val trimmed = title?.trim()?.takeIf { it.isNotEmpty() } ?: return true
        if (trimmed.equals(episodeNumber.trim(), ignoreCase = true)) return true
        return GENERIC_TITLE_REGEX.matches(trimmed)
    }
}
