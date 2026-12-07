package ani.dantotsu.media.anime.mpv

import ani.dantotsu.others.AniSkip
import kotlin.math.abs

data class PlayerChapter(
    val name: String,
    val startTimeSec: Double,
    val isExternal: Boolean = false,
)

/**
 * Merges extension timestamps, native MPV chapters, and fallback skip services
 * so extension / container metadata always takes priority while services fill gaps.
 */
object ChapterMerger {

    private val OP_NAME_REGEX = Regex("""(?i)^(?:op|opening|intro)$""")
    private val ED_NAME_REGEX = Regex("""(?i)^(?:ed|ending|outro)$""")
    private val RECAP_NAME_REGEX = Regex("""(?i)^recap$""")

    private fun normalizedSkipCategory(skipType: String): String = when (skipType.lowercase()) {
        "op", "mixed-op" -> "op"
        "ed", "mixed-ed" -> "ed"
        "recap" -> "recap"
        else -> skipType.lowercase()
    }

    private fun intervalsOverlap(a: AniSkip.AniSkipInterval, b: AniSkip.AniSkipInterval, tolSec: Double = 1.5): Boolean {
        return a.startTime <= b.endTime + tolSec && b.startTime <= a.endTime + tolSec
    }

    /**
     * Converts clearly labeled container chapters (Intro/OP, Outro/ED, Recap) into
     * skip timestamps using the next chapter (or episode duration) as the end time.
     */
    fun mkvChaptersToSkipStamps(chapters: List<MpvChapter>, durationSec: Double): List<AniSkip.Stamp> {
        if (chapters.isEmpty()) return emptyList()
        val sorted = chapters.sortedBy { it.startTimeSec }
        return sorted.mapIndexedNotNull { idx, ch ->
            val trimmed = ch.title.trim()
            val skipType = when {
                OP_NAME_REGEX.matches(trimmed) -> "op"
                ED_NAME_REGEX.matches(trimmed) -> "ed"
                RECAP_NAME_REGEX.matches(trimmed) -> "recap"
                else -> return@mapIndexedNotNull null
            }
            val nextStart = sorted.getOrNull(idx + 1)?.startTimeSec ?: durationSec
            if (nextStart <= ch.startTimeSec + 1.0) return@mapIndexedNotNull null
            AniSkip.Stamp(
                interval = AniSkip.AniSkipInterval(ch.startTimeSec, nextStart),
                skipType = skipType,
                skipId = "mkv_${ch.index}",
                episodeLength = durationSec,
                displayName = trimmed,
            )
        }
    }

    /**
     * Combines [primary] stamps (extension / MKV) with [fallback] stamps (AniSkip / CSV / IntroDB),
     * keeping all [primary] entries and filling only missing skip categories that do not overlap.
     */
    fun mergeSkipStamps(
        primary: List<AniSkip.Stamp>,
        fallback: List<AniSkip.Stamp>,
    ): List<AniSkip.Stamp> {
        if (primary.isEmpty()) return fallback
        if (fallback.isEmpty()) return primary

        val coveredCategories = primary.map { normalizedSkipCategory(it.skipType) }.toMutableSet()
        val merged = primary.toMutableList()

        for (candidate in fallback) {
            val category = normalizedSkipCategory(candidate.skipType)
            if (category in coveredCategories) continue
            val overlapsExisting = merged.any { intervalsOverlap(it.interval, candidate.interval) }
            if (!overlapsExisting) {
                merged += candidate
                coveredCategories += category
            }
        }
        return merged.sortedBy { it.interval.startTime }
    }

    /**
     * Builds the player's chapter list by combining native MPV chapters with extension / AniSkip
     * timestamps (adapted from Aniyomi's `ChapterUtils.mergeChapters`).
     */
    fun mergePlayerChapters(
        mpvChapters: List<MpvChapter>,
        stamps: List<AniSkip.Stamp>,
        durationSec: Double?,
    ): List<PlayerChapter> {
        val externalChapters = buildExternalChapters(stamps, durationSec)
        val nativeChapters = filterNativeChapters(mpvChapters, externalChapters)
        val filteredExternal = externalChapters.filter { ext ->
            nativeChapters.none { native ->
                !ext.isExternal && abs(ext.startTimeSec - native.startTimeSec) < 1.0
            }
        }

        val combinedBase = (nativeChapters + filteredExternal).sortedBy { it.startTimeSec }
        if (combinedBase.isEmpty()) return emptyList()

        val withZero = if (combinedBase.first().startTimeSec > 0.5) {
            listOf(PlayerChapter(name = "", startTimeSec = 0.0, isExternal = false)) + combinedBase
        } else {
            combinedBase
        }

        return withZero.filterIndexed { idx, chapter ->
            idx == 0 || !(chapter.name.isEmpty() && withZero[idx - 1].name.isEmpty())
        }
    }

    private fun buildExternalChapters(
        stamps: List<AniSkip.Stamp>,
        durationSec: Double?,
    ): List<PlayerChapter> {
        val sortedStamps = stamps.sortedBy { it.interval.startTime }
        return sortedStamps.flatMapIndexed { index, stamp ->
            val startTime = if (index == 0 && stamp.interval.startTime < 1.0) 0.0 else stamp.interval.startTime
            val startEntry = PlayerChapter(
                name = stamp.displayLabel(),
                startTimeSec = startTime,
                isExternal = true,
            )
            val nextStart = sortedStamps.getOrNull(index + 1)?.interval?.startTime
            val isNotLast = durationSec == null || abs(stamp.interval.endTime - durationSec) > 1.0
            val isNotAdjacent = nextStart == null || abs(stamp.interval.endTime - nextStart) > 1.0
            if (isNotLast && isNotAdjacent && stamp.interval.endTime > startTime + 1.0) {
                listOf(startEntry, PlayerChapter(name = "", startTimeSec = stamp.interval.endTime, isExternal = false))
            } else {
                listOf(startEntry)
            }
        }
    }

    private fun filterNativeChapters(
        mpvChapters: List<MpvChapter>,
        externalChapters: List<PlayerChapter>,
    ): List<PlayerChapter> {
        return mpvChapters
            .filter { native ->
                externalChapters.none { ext ->
                    ext.isExternal && abs(ext.startTimeSec - native.startTimeSec) < 1.0
                }
            }
            .sortedBy { it.startTimeSec }
            .mapIndexed { idx, native ->
                PlayerChapter(
                    name = native.title,
                    startTimeSec = if (idx == 0 && native.startTimeSec < 1.0) 0.0 else native.startTimeSec,
                    isExternal = false,
                )
            }
    }

    fun findActiveChapterIndex(chapters: List<PlayerChapter>, positionMs: Long): Int {
        if (chapters.isEmpty()) return -1
        val posSec = positionMs / 1000.0
        var active = 0
        for (i in chapters.indices) {
            if (chapters[i].startTimeSec <= posSec + 0.25) {
                active = i
            } else {
                break
            }
        }
        return active
    }
}
