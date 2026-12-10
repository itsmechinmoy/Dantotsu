package ani.dantotsu.util

import ani.dantotsu.util.AniMarkdown.Companion.getBasicAniHTML
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AniMarkdownTest {
    @Test
    fun markdownImageBecomesImgTag() {
        assertEquals("""<img src="http://x/a.png" alt="alt">""", getBasicAniHTML("![alt](http://x/a.png)"))
    }

    @Test
    fun anilistImgSyntaxBecomesImgTag() {
        assertTrue(getBasicAniHTML("img220(http://x/a.png)").contains("""<img src="http://x/a.png" alt="Image">"""))
    }

    @Test
    fun nestedImageLinkKeepsBothUrls() {
        val out = getBasicAniHTML("[![a](http://i/p.png)](http://l/t)")
        assertEquals("""<a href="http://l/t"><img src="http://i/p.png" alt="a"></a>""", out)
    }

    @Test
    fun plainLinkAndWebm() {
        assertEquals("""<a href="http://x">text</a>""", getBasicAniHTML("[text](http://x)"))
        assertTrue(getBasicAniHTML("webm(http://x/v.webm)").contains("""<video src="http://x/v.webm""""))
    }

    @Test
    fun spoilersGetLabelEscapedAndWrapped() {
        assertEquals("""<span class="markdown-spoiler">secret</span>""", getBasicAniHTML("~!secret!~"))
        assertTrue(getBasicAniHTML("~!{label}x!~").startsWith("""<span class="markdown-spoiler""""))
    }

    @Test
    fun centerAndNewlines() {
        assertEquals("<align center>hi</align>", getBasicAniHTML("~~~hi~~~"))
        assertEquals("a<br>b", getBasicAniHTML("a\nb"))
    }

    @Test
    fun entitiesAreDecodedAndCodeTicksStripped() {
        assertEquals("a & b < c", getBasicAniHTML("a &amp; b &lt; c"))
        assertFalse(getBasicAniHTML("`code`").contains("`"))
    }

    @Test
    fun boldUnderscoresBecomeStrong() {
        assertTrue(getBasicAniHTML("__bold__").contains("<strong>bold</strong>"))
    }
}
