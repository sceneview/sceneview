package io.github.sceneview.ar

import com.google.ar.core.TrackingState.PAUSED
import com.google.ar.core.TrackingState.STOPPED
import com.google.ar.core.TrackingState.TRACKING
import io.github.sceneview.ar.LostAnchorWatch.Verdict.LEAVE
import io.github.sceneview.ar.LostAnchorWatch.Verdict.REPLACE
import io.github.sceneview.ar.LostAnchorWatch.Verdict.WAIT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LostAnchorWatchTest {
    private val watch = LostAnchorWatch()

    @Test
    fun `an anchor that dies right after the placement is replaced after a second`() {
        watch.check(0L, TRACKING)
        assertEquals(WAIT, watch.check(100L, PAUSED))
        assertEquals(WAIT, watch.check(1_099L, PAUSED))
        assertEquals(REPLACE, watch.check(1_100L, PAUSED))
    }

    @Test
    fun `a short pause is not a loss`() {
        watch.check(0L, TRACKING)
        watch.check(100L, PAUSED)
        watch.check(900L, TRACKING)
        assertEquals(WAIT, watch.check(1_000L, PAUSED))
        assertEquals(WAIT, watch.check(1_999L, PAUSED))
        assertEquals(REPLACE, watch.check(2_000L, PAUSED))
    }

    @Test
    fun `an anchor that held is left to ARCore, which can resume it`() {
        watch.check(0L, TRACKING)
        watch.check(LostAnchorWatch.HOLD_MS, TRACKING)
        assertEquals(LEAVE, watch.check(3_100L, PAUSED))
        assertEquals(LEAVE, watch.check(9_000L, PAUSED))
    }

    @Test
    fun `a stopped anchor is replaced at once, however long it held`() {
        watch.check(0L, TRACKING)
        watch.check(60_000L, TRACKING)
        assertEquals(REPLACE, watch.check(60_016L, STOPPED))
    }

    @Test
    fun `an anchor that stops after a long pause is not put back at an old pose`() {
        watch.check(0L, TRACKING)
        watch.check(LostAnchorWatch.HOLD_MS, TRACKING)
        watch.check(4_000L, PAUSED)
        assertEquals(LEAVE, watch.check(60_000L, STOPPED))
    }

    @Test
    fun `an anchor lost across a camera break is left to ARCore`() {
        watch.check(0L, TRACKING)
        watch.onCameraLost()
        assertEquals(LEAVE, watch.check(200L, PAUSED))
        assertEquals(LEAVE, watch.check(5_000L, PAUSED))
        // The anchor tracks again: its pose belongs to this world.
        watch.check(5_100L, TRACKING)
        assertEquals(REPLACE, watch.check(5_200L, STOPPED))
    }

    @Test
    fun `an anchor that stops across a camera break is never restored at the old pose`() {
        watch.check(0L, TRACKING)
        watch.onCameraLost()
        assertEquals(LEAVE, watch.check(5_000L, STOPPED))
    }

    @Test
    fun `three dead anchors in a row leave the user the recovery card`() {
        var now = 0L
        repeat(LostAnchorWatch.MAX_REPLACEMENTS) {
            watch.check(now, TRACKING)
            assertEquals(WAIT, watch.check(now + 100L, PAUSED))
            assertEquals(REPLACE, watch.check(now + 1_100L, PAUSED))
            watch.onReplaced()
            now += 1_200L
        }
        watch.check(now, TRACKING)
        assertEquals(LEAVE, watch.check(now + 100L, PAUSED))
        assertEquals(LEAVE, watch.check(now + 1_100L, PAUSED))
    }

    @Test
    fun `a replacement that holds clears the count`() {
        repeat(LostAnchorWatch.MAX_REPLACEMENTS) { watch.onReplaced() }
        watch.check(0L, TRACKING)
        watch.check(LostAnchorWatch.HOLD_MS, TRACKING)
        assertEquals(REPLACE, watch.check(4_000L, STOPPED))
    }

    @Test
    fun `a refused replacement is tried again, until recovery gives up`() {
        watch.check(0L, PAUSED)
        assertEquals(REPLACE, watch.check(1_000L, PAUSED))
        assertTrue(watch.onReplaceFailed(1_000L))
        assertEquals(LEAVE, watch.check(1_099L, PAUSED))
        assertEquals(REPLACE, watch.check(1_100L, PAUSED))
        assertFalse(watch.onReplaceFailed(1_100L))
        assertEquals(LEAVE, watch.check(AutoPlacementState.RECOVERY_TIMEOUT_MS, PAUSED))
    }

    @Test
    fun `an anchor that came back by itself reports its next refusal`() {
        watch.check(0L, PAUSED)
        assertEquals(REPLACE, watch.check(1_000L, PAUSED))
        assertTrue(watch.onReplaceFailed(1_000L))
        watch.check(1_050L, TRACKING)
        watch.check(1_100L, PAUSED)
        assertEquals(REPLACE, watch.check(2_100L, PAUSED))
        assertTrue(watch.onReplaceFailed(2_100L))
        assertEquals(REPLACE, watch.check(2_200L, PAUSED))
    }

    @Test
    fun `a resumed anchor that stops is replaced without the previous pause's backoff`() {
        watch.check(100L, PAUSED)
        for (now in listOf(1_100L, 1_200L, 1_400L, 1_800L)) {
            assertEquals(REPLACE, watch.check(now, PAUSED))
            watch.onReplaceFailed(now)
        }
        watch.check(1_820L, TRACKING)
        assertEquals(REPLACE, watch.check(1_840L, STOPPED))
    }
}
