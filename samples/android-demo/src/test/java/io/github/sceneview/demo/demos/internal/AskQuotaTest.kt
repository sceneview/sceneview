package io.github.sceneview.demo.demos.internal

import org.junit.Assert.*
import org.junit.Test

class AskQuotaTest {
    @Test fun `quota announcement is consumed exactly once across restored state`() {
        val reached = AskQuota().reached(1_000, 120)
        assertTrue(reached.shouldAnnounce(1_000))
        val saved = reached.announced()
        val restored = AskQuota(saved.untilMillis, saved.announcedUntilMillis)
        assertFalse(restored.shouldAnnounce(10_000))
        assertTrue(restored.blocked(10_000))
        assertEquals(111L, restored.remainingSeconds(10_000))
        assertFalse(restored.blocked(121_000))
    }

    @Test fun `duplicate failures neither extend the timer nor repeat the message`() {
        val first = AskQuota().reached(1_000, 60).announced()
        assertEquals(first, first.reached(2_000, 86_400))
        val next = first.reached(62_000, 30)
        assertTrue(next.shouldAnnounce(62_000))
        assertEquals(30L, next.remainingSeconds(62_000))
    }

    @Test fun `missing reset means a short retry cooldown instead of tomorrow`() {
        val quota = AskQuota().reached(0, null)
        assertEquals(60L, quota.remainingSeconds(0))
        assertEquals("00:01:00", askCountdown(60))
        assertEquals("25:01:01", askCountdown(90_061))
        assertEquals(0L, quota.remainingSeconds(70_000))
    }

    @Test fun `Retry-After accepts both HTTP forms and rejects malformed dates`() {
        assertEquals(120L, askRetryAfterSeconds("120", 0))
        assertEquals(60L, askRetryAfterSeconds("Thu, 1 Jan 1970 00:01:00 GMT", 0))
        assertNull(askRetryAfterSeconds("tomorrow", 0))
        assertNull(askRetryAfterSeconds(null, 0))
        assertTrue(isAskQuotaFailure("Ask proxy returned HTTP 429"))
        assertTrue(isAskQuotaFailure("daily_quota_exceeded"))
        assertFalse(isAskQuotaFailure("network unavailable"))
    }
}
