package io.github.sceneview.ar

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Pins the lifecycle gate of `ARSceneView`'s render loop (#5330).
 *
 * While the host was paused the loop spun on `if (!resumed) { delay(16); continue }`: no frame was
 * rendered, yet the main thread woke ~60 times a second for as long as the app stayed in the
 * background (~11 % CPU on a Pixel 3a, then a process kill for excessive CPU). The loop must
 * **park** on [awaitHostResumed] instead.
 *
 * The discriminator is the virtual clock, as in `FrameRatePolicyTest`: [runCurrent] only runs the
 * tasks due at the current virtual time, never a delayed one. A parked loop is resumed by the
 * `isResumed` write itself and passes the gate under [runCurrent] at that very instant; a polling
 * loop sits in a `delay` scheduled in the future and cannot.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ARRenderLoopLifecycleTest {

    /** What the test loop recorded. */
    private class LoopProbe {
        var frames = 0
        var parks = 0
        var lastGateExitAt = -1L
    }

    /**
     * The production loop's shape: the lifecycle gate, then one frame. `delay(VSYNC_MS)` stands in
     * for `withFrameNanos`, which suspends until the next vsync.
     */
    private fun TestScope.launchRenderLoop(isResumed: StateFlow<Boolean>, probe: LoopProbe) = launch {
        while (true) {
            if (awaitHostResumed(isResumed)) probe.parks++
            probe.lastGateExitAt = currentTime
            delay(VSYNC_MS)
            probe.frames++
        }
    }

    @Test
    fun `a resumed host passes the gate without suspending`() = runTest {
        val isResumed = MutableStateFlow(true)
        var parked: Boolean? = null

        launch { parked = awaitHostResumed(isResumed) }
        runCurrent()

        assertEquals(
            "the per-frame hot path must return at once, and report that it did not wait",
            false,
            parked
        )
    }

    @Test
    fun `a paused host renders nothing and schedules nothing for ten virtual minutes`() = runTest {
        val isResumed = MutableStateFlow(false)
        val probe = LoopProbe()
        val loop = launchRenderLoop(isResumed, probe)

        advanceTimeBy(TEN_MINUTES_MS)
        runCurrent()

        assertEquals("no frame while paused", 0, probe.frames)
        assertEquals("the gate never let the loop through while paused", -1L, probe.lastGateExitAt)
        assertTrue("the loop stays suspended on the gate, not finished", loop.isActive)

        loop.cancel()
    }

    @Test
    fun `resume passes the gate on the flag write itself, not on a poll tick`() = runTest {
        val isResumed = MutableStateFlow(false)
        val probe = LoopProbe()
        val loop = launchRenderLoop(isResumed, probe)
        advanceTimeBy(TEN_MINUTES_MS)
        runCurrent()

        isResumed.value = true
        runCurrent()

        assertEquals(
            "the gate must open at the virtual time of ON_RESUME. If this reads -1 the gate has " +
                "regressed to a delay() poll: runCurrent() cannot run a delayed continuation",
            TEN_MINUTES_MS,
            probe.lastGateExitAt
        )
        assertEquals("the wait is reported, so the loop can reset its frame delta", 1, probe.parks)

        advanceTimeBy(VSYNC_MS)
        runCurrent()
        assertEquals("the first vsync after resume renders a frame", 1, probe.frames)

        loop.cancel()
    }

    @Test
    fun `pausing again parks the loop again`() = runTest {
        val isResumed = MutableStateFlow(true)
        val probe = LoopProbe()
        val loop = launchRenderLoop(isResumed, probe)
        advanceTimeBy(VSYNC_MS * 10)
        runCurrent()
        val framesWhileResumed = probe.frames
        assertTrue("frames render while resumed", framesWhileResumed > 0)
        assertEquals("a resumed host never parks", 0, probe.parks)

        val pausedAt = currentTime
        isResumed.value = false
        advanceTimeBy(TEN_MINUTES_MS)
        runCurrent()

        assertTrue(
            "at most the frame already waiting on its vsync completes after ON_PAUSE",
            probe.frames <= framesWhileResumed + 1
        )
        assertTrue("nothing passed the gate during the pause", probe.lastGateExitAt <= pausedAt)

        isResumed.value = true
        runCurrent()
        assertEquals(1, probe.parks)
        assertEquals(currentTime, probe.lastGateExitAt)
        assertFalse("still running", loop.isCompleted)

        loop.cancel()
    }

    @Test
    fun `the AR render loop parks on the gate and never polls the lifecycle`() {
        val source = File("src/main/java/io/github/sceneview/ar/ARSceneView.kt").readText()
        val loop = source.substringAfter("LaunchedEffect(engine, renderer, view, scene, cameraStream) {")
            .substringBefore("withFrameNanos { frameTimeNanos ->")

        assertTrue(
            "the loop must wait for ON_RESUME on awaitHostResumed (#5330)",
            loop.contains("awaitHostResumed(isResumed)")
        )
        assertFalse(
            "a delay() before the frame is a poll: it wakes the main thread while paused (#5330)",
            loop.contains("delay(")
        )
    }

    private companion object {
        const val VSYNC_MS = 16L
        const val TEN_MINUTES_MS = 10 * 60 * 1_000L
    }
}
