package io.github.sceneview.demo.demos

import io.github.sceneview.demo.demos.internal.Presented
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ViewerHomeTimeoutAndLightingTest {
    @Test fun `Home offers retry at 12 seconds and recovers on a late frame`() = runTest {
        var timedOut = false
        val timer = launch { timedOut = awaitHomeTimeout(visible = true, ready = false) }
        advanceTimeBy(11_999)
        runCurrent()
        assertEquals(HomeStage.Loading, resolveHomeStage(ready = false, failed = false, timedOut))
        advanceTimeBy(1)
        runCurrent()
        assertTrue(timer.isCompleted)
        assertEquals(HomeStage.Error, resolveHomeStage(ready = false, failed = false, timedOut))
        assertEquals(HomeStage.Ready, resolveHomeStage(ready = true, failed = false, timedOut))
    }

    @Test fun `hidden or ready Home starts no timer and a cancelled wait cannot trigger retry`() = runTest {
        assertFalse(awaitHomeTimeout(visible = false, ready = false))
        assertFalse(awaitHomeTimeout(visible = true, ready = true))
        assertEquals(0L, currentTime)
        var timedOut = false
        val timer = launch { timedOut = awaitHomeTimeout(visible = true, ready = false) }
        advanceTimeBy(6_000)
        timer.cancel()
        advanceTimeBy(12_000)
        assertFalse(timedOut)
    }

    @Test fun `only a completed first HDR request permits capture with neutral lighting`() {
        val pending = resolveViewerLighting(null, "garden", failed = false, neutral = "neutral")
        assertFalse(pending.firstLoadComplete)
        assertFalse(pending.canCapture)
        val fallback = resolveViewerLighting(null, "garden", failed = true, neutral = "neutral")
        assertEquals("neutral", fallback.environment)
        assertTrue(fallback.firstLoadComplete)
        assertTrue(fallback.canCapture)
    }

    @Test fun `a pending replacement waits for its own pixels and a failed one keeps the last HDR`() {
        val previous = Presented("studio", "studio HDR")
        assertTrue(resolveViewerLighting(previous, "studio", false, "neutral").canCapture)
        assertFalse(resolveViewerLighting(previous, "garden", false, "neutral").canCapture)
        val kept = resolveViewerLighting(previous, "garden", true, "neutral")
        assertEquals("studio HDR", kept.environment)
        assertTrue(kept.canCapture)
    }
}
