package ani.dantotsu.media

import ani.dantotsu.media.MediaNameAdapter.SubDubType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaNameAdapterTest {

    @Test
    fun findEpisodeNumber_plainNumber() {
        assertEquals(12f, MediaNameAdapter.findEpisodeNumber("12")!!, 0f)
        assertEquals(7.5f, MediaNameAdapter.findEpisodeNumber(" 7.5 ")!!, 0f)
    }

    @Test
    fun findEpisodeNumber_labelled() {
        assertEquals(3f, MediaNameAdapter.findEpisodeNumber("Episode 3")!!, 0f)
        assertEquals(10f, MediaNameAdapter.findEpisodeNumber("Ep. 10 - The Hunt")!!, 0f)
    }

    @Test
    fun findEpisodeNumber_blankIsNull() {
        assertNull(MediaNameAdapter.findEpisodeNumber(""))
        assertNull(MediaNameAdapter.findEpisodeNumber("   "))
    }

    @Test
    fun findEpisodeNumber_ignoresQualityAndTags() {
        assertEquals(5f, MediaNameAdapter.findEpisodeNumber("[Group] Show - 5 [1080p]")!!, 0f)
    }

    @Test
    fun findChapterNumber_labelled() {
        assertEquals(12f, MediaNameAdapter.findChapterNumber("Chapter 12")!!, 0f)
        assertEquals(4.5f, MediaNameAdapter.findChapterNumber("Ch. 4.5")!!, 0f)
    }

    @Test
    fun findChapterNumber_bareNumber() {
        assertEquals(8f, MediaNameAdapter.findChapterNumber("8")!!, 0f)
    }

    @Test
    fun findChapterNumber_noNumber() {
        assertNull(MediaNameAdapter.findChapterNumber("Prologue"))
    }

    @Test
    fun findSeasonNumber_labelledAndBare() {
        assertEquals(2, MediaNameAdapter.findSeasonNumber("Season 2"))
        assertEquals(3, MediaNameAdapter.findSeasonNumber("S3"))
        assertEquals(4, MediaNameAdapter.findSeasonNumber("4"))
        assertNull(MediaNameAdapter.findSeasonNumber("Specials"))
    }

    @Test
    fun getSubDub_detectsType() {
        assertEquals(SubDubType.SUB, MediaNameAdapter.getSubDub("Sub"))
        assertEquals(SubDubType.DUB, MediaNameAdapter.getSubDub("dubbed"))
        assertEquals(SubDubType.NULL, MediaNameAdapter.getSubDub("mixed"))
        assertEquals(SubDubType.NULL, MediaNameAdapter.getSubDub("English"))
    }

    @Test
    fun setSubDub_switchesTypeAndKeepsCase() {
        assertEquals("dub", MediaNameAdapter.setSubDub("sub", SubDubType.DUB))
        assertEquals("Dub", MediaNameAdapter.setSubDub("Sub", SubDubType.DUB))
        assertEquals("subs", MediaNameAdapter.setSubDub("dubs", SubDubType.SUB))
        assertNull(MediaNameAdapter.setSubDub("English", SubDubType.DUB))
    }

    @Test
    fun removeEpisodeNumber_keepsTitleWhenLettersRemain() {
        assertEquals("The Hunt", MediaNameAdapter.removeEpisodeNumber("Episode 3 The Hunt"))
    }

    @Test
    fun removeEpisodeNumber_keepsOriginalWhenNothingElseLeft() {
        assertEquals("Episode 3", MediaNameAdapter.removeEpisodeNumber("Episode 3"))
    }

    @Test
    fun removeEpisodeNumberCompletely_dropsLabelledNumber() {
        assertEquals("The Hunt", MediaNameAdapter.removeEpisodeNumberCompletely("Episode 3 The Hunt"))
    }
}
