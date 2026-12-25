package io.github.sceneview.demo.demos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveFpsMeterTest {
    private val meter = LiveFpsMeter()
    private var now = 1_000_000_000L

    /** Presents [count] frames [stepNanos] apart and returns the rates measured on the way. */
    private fun frames(count: Int, stepNanos: Long): List<Int> =
        (1..count).mapNotNull { now += stepNanos; meter.onFrame(now) }

    @Test fun `a steady 60 Hz scene reads 60, not 59`() {
        assertEquals(setOf(60), frames(200, 16_666_667L).toSet())
        assertEquals(setOf(30), frames(200, 33_333_333L).drop(1).toSet())
    }

    @Test fun `a pause between two gestures does not lower the rate`() {
        frames(10, 16_666_667L)
        now += 300_000_000L
        assertNull(meter.onFrame(now))
        assertEquals(setOf(60), frames(60, 16_666_667L).toSet())
    }

    @Test fun `the rate goes stale half a second after the last frame`() {
        frames(60, 16_666_667L)
        assertFalse(meter.isStale(now + 400_000_000L))
        assertTrue(meter.isStale(now + 500_000_000L))
    }

    @Test fun `a scene too slow to fill a window goes stale although it still draws`() {
        frames(60, 16_666_667L)
        assertTrue(frames(15, 120_000_000L).isEmpty())
        assertTrue(meter.isStale(now))
    }
}
