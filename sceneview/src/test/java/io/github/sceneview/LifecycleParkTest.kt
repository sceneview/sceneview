package io.github.sceneview

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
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
 * Pins the lifecycle half of `SceneView`'s render loop (#5330): below `RESUMED` the loop parks on
 * [awaitLifecycleResumed] instead of waiting the pause out with `delay(100)`, which woke the main
 * thread 10 times a second for as long as the app stayed in the background.
 *
 * Same discriminator as `FrameRatePolicyTest`: [runCurrent] never runs a delayed continuation, so
 * only a loop resumed by the flag write itself passes the gate at the virtual time of the write.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LifecycleParkTest {

    @Test
    fun returnsImmediatelyWhenResumed() = runTest {
        val isResumed = MutableStateFlow(true)
        var passed = false

        launch {
            awaitLifecycleResumed(isResumed)
            passed = true
        }
        runCurrent()

        assertTrue("the per-frame hot path must not suspend while resumed", passed)
    }

    @Test
    fun parksWhilePausedAndResumesOnTheFlagWrite() = runTest {
        val isResumed = MutableStateFlow(false)
        var frames = 0
        var gateExitAt = -1L

        val loop = launch {
            while (true) {
                awaitLifecycleResumed(isResumed)
                gateExitAt = currentTime
                delay(VSYNC_MS) // stands in for withFrameNanos
                frames++
            }
        }

        advanceTimeBy(TEN_MINUTES_MS)
        runCurrent()
        assertEquals("no frame while paused", 0, frames)
        assertEquals("the gate never opened while paused", -1L, gateExitAt)
        assertTrue("the loop stays suspended on the gate", loop.isActive)

        isResumed.value = true
        runCurrent()
        assertEquals(
            "the gate must open at the virtual time of ON_RESUME. -1 means it regressed to a " +
                "delay() poll: runCurrent() cannot run a delayed continuation",
            TEN_MINUTES_MS,
            gateExitAt
        )

        advanceTimeBy(VSYNC_MS)
        runCurrent()
        assertEquals("the first vsync after resume renders", 1, frames)

        loop.cancel()
    }

    @Test
    fun sceneViewLoopParksOnTheLifecycleInsteadOfPolling() {
        val source = File("src/main/java/io/github/sceneview/SceneView.kt").readText()
        val pausedBranch = source.substringAfter("!isResumed.value -> {").substringBefore("}")

        assertTrue(
            "the paused branch must park on awaitLifecycleResumed (#5330)",
            pausedBranch.contains("awaitLifecycleResumed(isResumed)")
        )
        assertTrue(
            "a paused SurfaceView can stay visible, so settle its hotspots before waiting for resume",
            pausedBranch.substringBefore("awaitLifecycleResumed(isResumed)").contains("sceneRenderer.onPark()")
        )
        assertFalse(
            "a delay() in the paused branch is a poll that wakes the main thread (#5330)",
            pausedBranch.contains("delay(")
        )
    }

    private companion object {
        const val VSYNC_MS = 16L
        const val TEN_MINUTES_MS = 10 * 60 * 1_000L
    }
}
