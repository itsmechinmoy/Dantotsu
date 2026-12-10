package ani.dantotsu.connections.anilist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AnilistResponseCacheTest {
    private var now = 1_000L
    private fun cache(max: Int = 80, dir: File? = null) =
        AnilistResponseCache(maxMemoryEntries = max, nowMs = { now }, diskDirProvider = { dir })

    private fun spec(fresh: Long, stale: Long = fresh, media: Int? = null, disk: Boolean = false,
                     cat: AnilistCacheCategory = AnilistCacheCategory.HOME) =
        AnilistCacheSpec(cat, fresh, stale, media, disk)

    @Test
    fun missWhenNothingStored() {
        assertTrue(cache().get("k") is CacheLookup.Miss)
    }

    @Test
    fun freshThenStaleThenMissAsTimeAdvances() {
        val c = cache()
        c.put("k", "v", spec(fresh = 100, stale = 500))
        assertTrue(c.get("k") is CacheLookup.Fresh)
        now += 200
        assertTrue(c.get("k") is CacheLookup.Stale)
        now += 400
        assertTrue(c.get("k") is CacheLookup.Miss)
        assertEquals(0, c.memorySize())
    }

    @Test
    fun zeroTtlIsNeverStored() {
        val c = cache()
        c.put("k", "v", spec(fresh = 0, stale = 0))
        assertEquals(0, c.memorySize())
    }

    @Test
    fun lruEvictsOldestEntry() {
        val c = cache(max = 2)
        c.put("a", "1", spec(1000)); c.put("b", "2", spec(1000)); c.put("c", "3", spec(1000))
        assertTrue(c.get("a") is CacheLookup.Miss)
        assertTrue(c.get("c") is CacheLookup.Fresh)
    }

    @Test
    fun invalidateCategoryOnlyRemovesThatCategory() {
        val c = cache()
        c.put("h", "1", spec(1000, cat = AnilistCacheCategory.HOME))
        c.put("s", "2", spec(1000, cat = AnilistCacheCategory.SEARCH))
        c.invalidateCategory(AnilistCacheCategory.HOME)
        assertTrue(c.get("h") is CacheLookup.Miss)
        assertTrue(c.get("s") is CacheLookup.Fresh)
    }

    @Test
    fun invalidateMediaRemovesEntriesForThatMedia() {
        val c = cache()
        val d = AnilistCacheCategory.MEDIA_DETAILS
        c.put("m1", "1", spec(1000, media = 5, cat = d)); c.put("m2", "2", spec(1000, media = 6, cat = d))
        c.put("home", "3", spec(1000, media = 5))
        c.invalidateMedia(5)
        assertTrue(c.get("m1") is CacheLookup.Miss)
        assertTrue(c.get("m2") is CacheLookup.Fresh)
        assertTrue(c.get("home") is CacheLookup.Fresh)
    }

    @Test
    fun clearAllEmptiesMemory() {
        val c = cache()
        c.put("a", "1", spec(1000))
        c.clearAll()
        assertEquals(0, c.memorySize())
    }

    @Test
    fun diskEntrySurvivesAFreshInstance() {
        val dir = File(System.getProperty("java.io.tmpdir"), "anilist-cache-test-${System.nanoTime()}").also { it.mkdirs() }
        try {
            val s = spec(1000, disk = true, cat = AnilistCacheCategory.STATIC)
            cache(dir = dir).put("k", "payload", s)
            val hit = cache(dir = dir).get("k", AnilistCacheCategory.STATIC, checkDisk = true)
            assertEquals("payload", (hit as CacheLookup.Fresh).value)
        } finally {
            dir.deleteRecursively()
        }
    }
}
