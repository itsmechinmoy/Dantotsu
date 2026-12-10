package ani.dantotsu.connections.anilist

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnilistRateLimiterTest {

    @Test
    fun isGraphqlMutation_detectsKeywordAfterWhitespaceAndComments() {
        assertTrue(isGraphqlMutation("mutation { SaveMediaListEntry(id: 1) { id } }"))
        assertTrue(isGraphqlMutation("  \n# note\nmutation Foo { x }"))
        assertTrue(isGraphqlMutation("MUTATION{x}"))
        assertTrue(isGraphqlMutation("mutation"))
    }

    @Test
    fun isGraphqlMutation_rejectsQueriesAndLookalikes() {
        assertFalse(isGraphqlMutation("query { Media(id: 1) { id } }"))
        assertFalse(isGraphqlMutation("mutations { x }"))
        assertFalse(isGraphqlMutation("mutation_like { x }"))
        assertFalse(isGraphqlMutation(""))
        assertFalse(isGraphqlMutation("   # only a comment"))
    }

    @Test
    fun normalizeResetEpochMs_secondsAndMillis() {
        assertNull(normalizeResetEpochMs(null))
        assertNull(normalizeResetEpochMs(0L))
        assertNull(normalizeResetEpochMs(-5L))
        assertEquals(1_700_000_000_000L, normalizeResetEpochMs(1_700_000_000L))
        assertEquals(1_700_000_000_000L, normalizeResetEpochMs(1_700_000_000_000L))
    }

    @Test
    fun computeRetryWaitMs_prefersRetryAfter() {
        assertEquals(30_000L, computeRetryWaitMs(0L, retryAfterSeconds = 30, rateLimitResetRaw = null, attempt = 0))
        assertEquals(1_000L, computeRetryWaitMs(0L, retryAfterSeconds = 0, rateLimitResetRaw = null, attempt = 99).coerceAtMost(1_000L))
    }

    @Test
    fun computeRetryWaitMs_usesResetHeaderWhenInFuture() {
        val now = 1_700_000_000_000L
        val reset = (now + 12_000L) / 1000L
        assertEquals(12_000L, computeRetryWaitMs(now, null, reset, 0))
    }

    @Test
    fun computeRetryWaitMs_backsOffExponentiallyAndCaps() {
        assertEquals(15_000L, computeRetryWaitMs(0L, null, null, 0))
        assertEquals(30_000L, computeRetryWaitMs(0L, null, null, 1))
        assertEquals(60_000L, computeRetryWaitMs(0L, null, null, 2))
        assertEquals(60_000L, computeRetryWaitMs(0L, null, null, 9))
        assertEquals(15_000L, computeRetryWaitMs(0L, null, null, -3))
    }

    @Test
    fun estimateGraphqlOperationCount_isAtLeastOne() {
        assertEquals(1, estimateGraphqlOperationCount(""))
        assertEquals(1, estimateGraphqlOperationCount("query { Media(id: 1) { id } }"))
    }

    @Test
    fun estimateGraphqlOperationCount_countsAliasedRootFields() {
        val query = "query { a: Media(id: 1) { id } b: Media(id: 2) { id } c: Page { media { id } } }"
        assertEquals(3, estimateGraphqlOperationCount(query))
    }

    @Test
    fun computePacingDelayMs_respectsMinimumInterval() {
        assertEquals(0L, computePacingDelayMs(1_000L, null, null, 100L, 0L))
        assertEquals(60L, computePacingDelayMs(1_000L, null, null, 100L, 960L))
        assertEquals(0L, computePacingDelayMs(1_000L, null, null, 100L, 500L))
    }

    @Test
    fun computePacingDelayMs_waitsForResetWhenExhausted() {
        assertEquals(10_000L, computePacingDelayMs(0L, 0, 10_000L, 100L, 0L))
        // stale header after the window has rolled over
        assertEquals(0L, computePacingDelayMs(20_000L, 0, 10_000L, 100L, 0L))
    }

    @Test
    fun computePacingDelayMs_plentyOfQuotaUsesBaseInterval() {
        assertEquals(0L, computePacingDelayMs(1_000L, 80, 30_000L, 100L, 0L))
    }

    @Test
    fun execute_returnsSuccessfulResponseWithoutWaiting() = runBlocking {
        val slept = mutableListOf<Long>()
        val limiter = AnilistRateLimiter(sleeper = { slept += it }, nowMs = { 1_000L })
        val response = limiter.execute(isMutation = false) { AnilistHttpResponse(200, "ok") }
        assertEquals(200, response.code)
        assertEquals("ok", response.text)
        assertTrue(slept.isEmpty())
        assertFalse(limiter.isCurrentlyBlocked())
    }

    @Test
    fun execute_retriesReadsAfter429() = runBlocking {
        var calls = 0
        var now = 1_000L
        val limiter = AnilistRateLimiter(
            jitterMs = { 0L },
            nowMs = { now },
            sleeper = { now += it },
        )
        val response = limiter.execute(isMutation = false) {
            calls++
            if (calls == 1) AnilistHttpResponse(429, "slow down", retryAfterSeconds = 2)
            else AnilistHttpResponse(200, "ok")
        }
        assertEquals(200, response.code)
        assertEquals(2, calls)
    }

    @Test
    fun execute_neverRetriesMutations() = runBlocking {
        var calls = 0
        val limiter = AnilistRateLimiter(jitterMs = { 0L }, nowMs = { 1_000L }, sleeper = { })
        val result = runCatching {
            limiter.execute(isMutation = true) {
                calls++
                AnilistHttpResponse(429, "slow down", retryAfterSeconds = 1)
            }
        }
        assertEquals(1, calls)
        val response = result.getOrNull()
        assertTrue(response?.code == 429 || result.exceptionOrNull() is AnilistRateLimitException)
    }

    @Test
    fun reset_clearsBlockedState() {
        val limiter = AnilistRateLimiter(nowMs = { 1_000L })
        limiter.externalBlockedUntilMs = 60_000L
        assertTrue(limiter.isCurrentlyBlocked())
        assertEquals(59L, limiter.remainingSeconds())
        limiter.clearExternalGate()
        assertFalse(limiter.isCurrentlyBlocked())
        assertEquals(0L, limiter.remainingSeconds())
    }
}
