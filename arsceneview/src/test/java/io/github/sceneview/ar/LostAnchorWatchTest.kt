package io.github.sceneview.ar

import com.google.ar.core.TrackingState.PAUSED
import com.google.ar.core.TrackingState.STOPPED
import com.google.ar.core.TrackingState.TRACKING
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LostAnchorWatchTest {
    private val watch = LostAnchorWatch()

    private fun frame(now: Long, anchor: com.google.ar.core.TrackingState, camera: Boolean = true) =
        watch.shouldReplace(now, camera, anchor)

    @Test
    fun `an anchor that never tracks after its placement is replaced after a second`() {
        assertFalse(frame(0L, PAUSED))
        assertFalse(frame(999L, PAUSED))
        assertTrue(frame(1_000L, PAUSED))
    }

    @Test
    fun `a short pause is not a loss`() {
        frame(0L, TRACKING)
        frame(100L, PAUSED)
        frame(900L, TRACKING)
        assertFalse(frame(1_000L, PAUSED))
        assertFalse(frame(1_999L, PAUSED))
        assertTrue(frame(2_000L, PAUSED))
    }

    @Test
    fun `a stopped anchor is replaced at once`() {
        frame(0L, TRACKING)
        assertTrue(frame(16L, STOPPED))
    }

    @Test
    fun `an anchor lost across a camera break is left to ARCore`() {
        frame(0L, TRACKING)
        frame(100L, PAUSED, camera = false)
        for (now in listOf(200L, 5_000L, 60_000L)) {
            assertFalse(frame(now, PAUSED))
            assertFalse(frame(now, STOPPED))
        }
        // ARCore recognized the room: the anchor's pose belongs to this world again.
        frame(60_100L, TRACKING)
        frame(60_200L, PAUSED)
        assertTrue(frame(61_200L, PAUSED))
    }

    @Test
    fun `a session pause counts as a camera break`() {
        frame(0L, TRACKING)
        watch.onCameraLost()
        assertFalse(frame(5_000L, PAUSED))
        assertFalse(frame(10_000L, PAUSED))
    }

    @Test
    fun `a replacement that dies too gets its own second`() {
        frame(0L, PAUSED)
        assertTrue(frame(1_000L, PAUSED))
        watch.onNewAnchor()
        assertFalse(frame(1_016L, PAUSED))
        assertFalse(frame(2_015L, PAUSED))
        assertTrue(frame(2_016L, PAUSED))
    }

    @Test
    fun `a refused replacement is tried again later`() {
        frame(0L, PAUSED)
        assertTrue(frame(1_000L, PAUSED))
        watch.onReplaceFailed(1_000L)
        assertFalse(frame(1_099L, PAUSED))
        assertTrue(frame(1_100L, PAUSED))
        watch.onReplaceFailed(1_100L)
        assertFalse(frame(1_299L, PAUSED))
        assertTrue(frame(1_300L, PAUSED))
    }
}
