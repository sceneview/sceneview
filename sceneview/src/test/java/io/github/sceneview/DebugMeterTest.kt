package io.github.sceneview

import io.github.sceneview.utils.DebugMeter
import io.github.sceneview.utils.DebugStats
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalSceneViewApi::class)
class DebugMeterTest {
    @Test
    fun `the first readings are the mean of the frames so far, not zero`() = runTest {
        val meter = DebugMeter()
        val samples = mutableListOf<DebugStats>()
        backgroundScope.launch { meter.collect({ 1 }, { currentTime }) { samples += it } }
        repeat(9) {
            meter.presented(currentTime * 1_000_000L, currentTime)
            advanceTimeBy(100)
        }
        assertEquals(10f, samples.last().fps, 0.001f)
        assertFalse(samples.last().isIdle)
    }

    @Test
    fun `presentations wake the overlay, it samples at four Hz and stops even counting nodes at idle`() = runTest {
        val meter = DebugMeter()
        val samples = mutableListOf<DebugStats>()
        var count = 3
        var reads = 0
        backgroundScope.launch {
            meter.collect({ reads++; count }, { currentTime }) { samples += it }
        }
        advanceTimeBy(60_000)
        assertEquals(1, reads)
        assertTrue(samples.single().isIdle)
        repeat(51) {
            meter.presented(currentTime * 1_000_000L, currentTime)
            advanceTimeBy(20)
        }
        assertEquals(6, reads) // initial idle, first frame, then four intervals
        assertEquals(50f, samples.last().fps, 0.001f)
        assertEquals(20f, samples.last().frameTimeMs, 0.001f)
        assertEquals(3, samples.last().nodeCount)
        assertFalse(samples.last().isIdle)

        advanceTimeBy(1_500)
        assertTrue(samples.last().isIdle)
        val parked = reads
        advanceTimeBy(60_000)
        assertEquals(parked, reads)
        count = 0
        meter.presented(currentTime * 1_000_000L, currentTime)
        runCurrent()
        assertFalse(samples.last().isIdle)
        assertEquals(0f, samples.last().frameTimeMs, 0f)
        assertEquals(0, samples.last().nodeCount)
    }
}
