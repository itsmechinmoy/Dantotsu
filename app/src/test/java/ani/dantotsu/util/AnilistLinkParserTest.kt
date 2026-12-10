package ani.dantotsu.util

import ani.dantotsu.util.AnilistLinkParser.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnilistLinkParserTest {
    @Test
    fun extractsAnimeAndMangaLinksInTextOrder() {
        val text = "read https://anilist.co/manga/30002/Berserk then https://anilist.co/anime/5114/FMA"
        val links = AnilistLinkParser.extractAnilistLinks(text)
        assertEquals(listOf(30002, 5114), links.map { it.id })
        assertEquals(listOf(MediaType.MANGA, MediaType.ANIME), links.map { it.type })
        assertEquals(text.indexOf("https://anilist.co/manga"), links[0].startIndex)
    }

    @Test
    fun ignoresOtherHostsAndNonMediaPaths() {
        assertTrue(AnilistLinkParser.extractAnilistLinks("https://example.com/anime/5 https://anilist.co/user/9").isEmpty())
    }

    @Test
    fun removeDropsBareUrlsAndKeepsCustomLinkText() {
        val html = "hello https://anilist.co/anime/1/x <a href=\"https://anilist.co/manga/2\">my text</a> bye"
        val out = AnilistLinkParser.removeAnilistUrlsFromHtml(html)
        assertFalse(out.contains("anilist.co"))
        assertTrue(out.contains("my text"))
        assertTrue(out.startsWith("hello"))
    }

    @Test
    fun removeDropsAutoLinkedAnchorsEntirely() {
        val url = "https://anilist.co/anime/7"
        val out = AnilistLinkParser.removeAnilistUrlsFromHtml("a <a href=\"$url\">$url</a> b")
        assertEquals("a b", out)
    }

    @Test
    fun removeCollapsesExcessBreaksAndPunctuationGaps() {
        assertEquals("a<br><br>b", AnilistLinkParser.removeAnilistUrlsFromHtml("a<br><br><br><br>b"))
        assertEquals("wow!", AnilistLinkParser.removeAnilistUrlsFromHtml("wow !"))
    }

    @Test
    fun replaceSubstitutesTitlesAndDropsUnknownIds() {
        val out = AnilistLinkParser.replaceAnilistUrlsInHtml(
            "x https://anilist.co/anime/1 y https://anilist.co/manga/2 z",
            mapOf(1 to "One"),
        )
        assertTrue(out.contains("<u><b>One</b></u>"))
        assertFalse(out.contains("anilist.co"))
        assertFalse(out.contains("2"))
    }
}
