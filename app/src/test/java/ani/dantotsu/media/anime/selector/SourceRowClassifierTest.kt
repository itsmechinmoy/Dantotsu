package ani.dantotsu.media.anime.selector

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SourceRowClassifierTest {

    @Test
    fun classifyTransport_magnetAndTorrent() {
        assertEquals(
            SourceTransport.TORRENT,
            SourceRowClassifier.classifyTransport("magnet:?xt=urn:btih:abc", false, "")
        )
        assertEquals(
            SourceTransport.TORRENT,
            SourceRowClassifier.classifyTransport("https://x.org/file.torrent?id=1", false, "")
        )
    }

    @Test
    fun classifyTransport_byFormatName() {
        assertEquals(SourceTransport.HLS, SourceRowClassifier.classifyTransport("https://x/a", false, "m3u8"))
        assertEquals(SourceTransport.DASH, SourceRowClassifier.classifyTransport("https://x/a", false, "DASH"))
        assertEquals(
            SourceTransport.DIRECT_HTTP,
            SourceRowClassifier.classifyTransport("https://x/a.mkv", true, "CONTAINER")
        )
        assertEquals(
            SourceTransport.OTHER,
            SourceRowClassifier.classifyTransport("file:///a.mkv", true, "CONTAINER")
        )
    }

    @Test
    fun classifyTransport_byExtensionIgnoringQueryAndFragment() {
        assertEquals(
            SourceTransport.HLS,
            SourceRowClassifier.classifyTransport("https://x/master.m3u8?token=1#frag", false, "")
        )
        assertEquals(SourceTransport.DASH, SourceRowClassifier.classifyTransport("https://x/a.mpd", false, ""))
        assertEquals(SourceTransport.OTHER, SourceRowClassifier.classifyTransport("https://x/a.bin", false, ""))
    }

    @Test
    fun canonicalUrlPath_dropsQueryAndFragment() {
        assertEquals("https://x/a.m3u8", SourceRowClassifier.canonicalUrlPath("https://x/a.m3u8?a=1#b"))
        assertEquals("https://x/a", SourceRowClassifier.canonicalUrlPath("https://x/a#frag"))
    }

    @Test
    fun parseResolution_variants() {
        assertEquals("1080p", SourceRowClassifier.parseResolution("Show - 01 [1080p].mkv"))
        assertEquals("2160p", SourceRowClassifier.parseResolution("Show 4k remux"))
        assertEquals("1080p", SourceRowClassifier.parseResolution("Show 1920x1080"))
        assertNull(SourceRowClassifier.parseResolution("no resolution here"))
    }

    @Test
    fun resolutionDisplayAlias_fourKOnly() {
        assertEquals("4K", SourceRowClassifier.resolutionDisplayAlias("2160p"))
        assertEquals("720p", SourceRowClassifier.resolutionDisplayAlias("720p"))
        assertNull(SourceRowClassifier.resolutionDisplayAlias(null))
    }

    @Test
    fun normaliseCodec_aliases() {
        assertEquals("AVC", SourceRowClassifier.normaliseCodec("x264"))
        assertEquals("AVC", SourceRowClassifier.normaliseCodec("H.264"))
        assertEquals("HEVC", SourceRowClassifier.normaliseCodec("x265"))
        assertEquals("HEVC", SourceRowClassifier.normaliseCodec("hevc"))
        assertEquals("AV1", SourceRowClassifier.normaliseCodec("av1"))
        assertNull(SourceRowClassifier.normaliseCodec("mystery"))
    }

    @Test
    fun normaliseBitDepth_aliases() {
        assertEquals("10-bit", SourceRowClassifier.normaliseBitDepth("10bit"))
        assertEquals("10-bit", SourceRowClassifier.normaliseBitDepth("Hi10P"))
        assertEquals("8-bit", SourceRowClassifier.normaliseBitDepth("8 bits"))
        assertNull(SourceRowClassifier.normaliseBitDepth("12bit"))
    }

    @Test
    fun detectSourceClass_findsKnownClasses() {
        assertEquals("WEB-DL", SourceRowClassifier.detectSourceClass("Show.S01E01.1080p.WEB-DL.x264"))
        assertEquals("BLURAY", SourceRowClassifier.detectSourceClass("Show 1080p BluRay"))
        assertEquals("HDTV", SourceRowClassifier.detectSourceClass("Show HDTV 720p"))
        assertNull(SourceRowClassifier.detectSourceClass("Abducted by aliens"))
    }
}
