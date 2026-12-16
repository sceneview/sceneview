package io.github.sceneview.demo.ar

import android.view.PixelCopy
import io.github.sceneview.demo.ar.ReplayOverlaySamples.Sample
import io.github.sceneview.demo.ar.ReplayOverlaySamples.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ReplayOverlaySamplesTest {
    private val row = ReplayOverlaySamples(index = 4, initialFresh = 70)

    private fun copy(time: Long, status: Int = PixelCopy.SUCCESS, fresh: Int = 73, luma: Double = 0.3) =
        row.record(
            Sample(time, fresh, status, luma.takeIf { status == PixelCopy.SUCCESS }),
            pause = 1000, resume = 2000, freshAtResume = 72,
        )

    private fun launch(withTimeout: Boolean = false) {
        // The previous resume is still visible until the second baseline sample triggers launch.
        fun baseline(time: Long, status: Int) = row.record(
            Sample(time, 71, status, 0.3.takeIf { status == PixelCopy.SUCCESS }),
            pause = -5000, resume = -4000, freshAtResume = 60,
        )
        assertEquals(Step.CONTINUE, baseline(800, PixelCopy.SUCCESS))
        if (withTimeout) assertEquals(Step.CONTINUE, baseline(850, PixelCopy.ERROR_TIMEOUT))
        assertEquals(Step.LAUNCH, baseline(900, PixelCopy.SUCCESS))
    }

    @Test
    fun baselineTimeoutDoesNotTriggerLaunchOrEndTheNextOverlay() {
        launch(withTimeout = true)
        assertEquals(1, row.skipped)
        assertEquals(0, row.under + row.after)
    }

    @Test
    fun isolatedTimeoutsDoNotReadPixelsOrCountAsValidFrames() {
        launch()
        copy(1000)
        copy(1200, PixelCopy.ERROR_TIMEOUT)
        copy(1400)
        copy(2000, PixelCopy.ERROR_TIMEOUT)
        copy(2100)
        copy(2433, PixelCopy.ERROR_TIMEOUT)
        repeat(8) { copy(2500L + 333 * it) }
        assertEquals(Step.DONE, copy(5000, PixelCopy.ERROR_TIMEOUT))
        row.checkCoverage()
        assertEquals(3, row.skipped)
        assertEquals(2, row.under)
        assertEquals(9, row.after)
        assertEquals(100L, row.firstAfterMs)
        assertEquals(400L, row.maxGapMs)
        assertEquals(0, row.blackUnder + row.blackAfter)
        assertEquals(1000L, row.pausedMs)
    }

    @Test
    fun skippedCopiesCannotReplaceMissingSamplesUnderTheOverlay() {
        launch()
        copy(1000)
        copy(1500, PixelCopy.ERROR_TIMEOUT)
        repeat(9) { copy(2000L + it) }
        assertThrows(IllegalStateException::class.java) { row.checkCoverage() }
    }

    @Test
    fun aLateSuccessCannotReplaceAMissingSampleAfterResume() {
        launch()
        repeat(3) { copy(1000L + it) }
        repeat(3) { copy(2000L + it) }
        copy(4999, PixelCopy.ERROR_TIMEOUT)
        assertEquals(Step.DONE, copy(5000))
        assertThrows(IllegalStateException::class.java) { row.checkCoverage() }
    }

    @Test
    fun minimumCountsAndGapsJustBelowHalfASecondPass() {
        launch()
        copy(1000)
        copy(1500)
        repeat(4) { copy(2499L + 499 * it) }
        assertEquals(499L, row.firstAfterMs)
        assertEquals(499L, row.maxGapMs)
        row.checkCoverage()
    }

    @Test
    fun enoughLateCopiesCannotHideBlackAtResume() {
        launch()
        copy(1000)
        copy(1500)
        copy(2000, PixelCopy.ERROR_TIMEOUT)
        repeat(9) { copy(2500L + 300 * it) }
        assertEquals(500L, row.firstAfterMs)
        assertThrows(IllegalStateException::class.java) { row.checkCoverage() }
    }

    @Test
    fun aTimeoutCannotSplitAHalfSecondGapBetweenValidCopies() {
        launch()
        copy(1000)
        copy(1500)
        copy(2000)
        copy(2333, PixelCopy.ERROR_TIMEOUT)
        repeat(8) { copy(2500L + 333 * it) }
        assertEquals(0L, row.firstAfterMs)
        assertEquals(500L, row.maxGapMs)
        assertThrows(IllegalStateException::class.java) { row.checkCoverage() }
    }

    @Test
    fun aTimeoutWithAFreshFrameCannotProveCameraRecovery() {
        launch()
        repeat(3) { copy(1000L + it) }
        repeat(9) { copy(2000L + it, fresh = 72) }
        copy(4999, PixelCopy.ERROR_TIMEOUT, fresh = 73)
        assertThrows(IllegalStateException::class.java) { row.checkCoverage() }
    }

    @Test
    fun blackSamplesSurviveTimeoutsOnBothSidesOfResume() {
        launch()
        copy(1998, luma = 0.0)
        copy(1999, PixelCopy.ERROR_TIMEOUT)
        copy(2000, luma = 0.0)
        copy(2001, PixelCopy.ERROR_TIMEOUT)
        assertEquals(1, row.blackUnder)
        assertEquals(1, row.blackAfter)
    }

    @Test
    fun noDataFailsInEveryPhaseAndInvalidSurfaceStillFails() {
        assertThrows(IllegalStateException::class.java) { copy(800, PixelCopy.ERROR_SOURCE_NO_DATA) }
        launch()
        assertThrows(IllegalStateException::class.java) { copy(1400, PixelCopy.ERROR_SOURCE_NO_DATA) }
        assertEquals(0, row.skipped)
        assertThrows(IllegalStateException::class.java) { copy(1500, PixelCopy.ERROR_SOURCE_INVALID) }
        assertThrows(IllegalStateException::class.java) { copy(2000, PixelCopy.ERROR_SOURCE_NO_DATA) }
    }
}
