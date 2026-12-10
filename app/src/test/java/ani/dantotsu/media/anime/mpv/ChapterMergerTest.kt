package ani.dantotsu.media.anime.mpv

import ani.dantotsu.others.AniSkip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChapterMergerTest {

    private fun stamp(type: String, start: Double, end: Double, id: String = "$type-$start") =
        AniSkip.Stamp(AniSkip.AniSkipInterval(start, end), type, id, 1440.0)

    @Test
    fun mkvChaptersToSkipStamps_emptyList() {
        assertTrue(ChapterMerger.mkvChaptersToSkipStamps(emptyList(), 1400.0).isEmpty())
    }

    @Test
    fun mkvChaptersToSkipStamps_labelledChaptersBecomeStamps() {
        val chapters = listOf(
            MpvChapter(0, "Intro", 0.0),
            MpvChapter(1, "Episode", 90.0),
            MpvChapter(2, "ED", 1300.0),
        )
        val stamps = ChapterMerger.mkvChaptersToSkipStamps(chapters, 1400.0)

        assertEquals(listOf("op", "ed"), stamps.map { it.skipType })
        assertEquals(90.0, stamps[0].interval.endTime, 0.0)
        assertEquals(1400.0, stamps[1].interval.endTime, 0.0)
        assertEquals("mkv_0", stamps[0].skipId)
    }

    @Test
    fun mkvChaptersToSkipStamps_dropsTooShortChapters() {
        val chapters = listOf(MpvChapter(0, "OP", 10.0), MpvChapter(1, "Part A", 10.5))
        assertTrue(ChapterMerger.mkvChaptersToSkipStamps(chapters, 1400.0).isEmpty())
    }

    @Test
    fun mergeSkipStamps_emptySidesReturnTheOther() {
        val a = listOf(stamp("op", 10.0, 90.0))
        assertEquals(a, ChapterMerger.mergeSkipStamps(a, emptyList()))
        assertEquals(a, ChapterMerger.mergeSkipStamps(emptyList(), a))
    }

    @Test
    fun mergeSkipStamps_primaryWinsPerCategory() {
        val primary = listOf(stamp("op", 10.0, 90.0, "ext"))
        val fallback = listOf(stamp("op", 12.0, 95.0, "service"), stamp("ed", 1300.0, 1400.0, "service-ed"))
        val merged = ChapterMerger.mergeSkipStamps(primary, fallback)

        assertEquals(listOf("ext", "service-ed"), merged.map { it.skipId })
    }

    @Test
    fun mergeSkipStamps_mixedCategoriesCountAsTheirBase() {
        val primary = listOf(stamp("mixed-op", 10.0, 90.0, "ext"))
        val fallback = listOf(stamp("op", 500.0, 560.0, "service"))
        assertEquals(listOf("ext"), ChapterMerger.mergeSkipStamps(primary, fallback).map { it.skipId })
    }

    @Test
    fun mergeSkipStamps_skipsOverlappingFallback() {
        val primary = listOf(stamp("op", 10.0, 90.0, "ext"))
        val fallback = listOf(stamp("recap", 85.0, 120.0, "overlap"))
        assertEquals(listOf("ext"), ChapterMerger.mergeSkipStamps(primary, fallback).map { it.skipId })
    }

    @Test
    fun findActiveChapterIndex_emptyIsMinusOne() {
        assertEquals(-1, ChapterMerger.findActiveChapterIndex(emptyList(), 5_000))
    }

    @Test
    fun findActiveChapterIndex_picksLastStartedChapter() {
        val chapters = listOf(
            PlayerChapter("", 0.0),
            PlayerChapter("OP", 60.0, true),
            PlayerChapter("", 150.0),
        )
        assertEquals(0, ChapterMerger.findActiveChapterIndex(chapters, 30_000))
        assertEquals(1, ChapterMerger.findActiveChapterIndex(chapters, 60_000))
        assertEquals(1, ChapterMerger.findActiveChapterIndex(chapters, 59_800))
        assertEquals(2, ChapterMerger.findActiveChapterIndex(chapters, 200_000))
    }

    @Test
    fun mergePlayerChapters_noInputsIsEmpty() {
        assertTrue(ChapterMerger.mergePlayerChapters(emptyList(), emptyList(), 1400.0).isEmpty())
    }

    @Test
    fun mergePlayerChapters_prependsZeroChapterAndAddsExternalEnd() {
        val merged = ChapterMerger.mergePlayerChapters(
            emptyList(),
            listOf(stamp("op", 60.0, 150.0)),
            1400.0,
        )
        assertEquals(listOf(0.0, 60.0, 150.0), merged.map { it.startTimeSec })
        assertTrue(merged[1].isExternal)
        assertEquals("", merged[0].name)
    }

    @Test
    fun mergePlayerChapters_nativeChapterNearExternalIsDropped() {
        val merged = ChapterMerger.mergePlayerChapters(
            listOf(MpvChapter(0, "Opening", 60.3)),
            listOf(stamp("op", 60.0, 150.0)),
            1400.0,
        )
        assertTrue(merged.none { it.name == "Opening" && !it.isExternal })
        assertEquals(1, merged.count { it.isExternal })
    }
}
