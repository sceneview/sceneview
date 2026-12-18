package io.github.sceneview.demo.ar

import android.view.PixelCopy
import io.github.sceneview.demo.ar.ReplayOverlaySamples.Sample
import io.github.sceneview.demo.ar.ReplayOverlaySamples.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class ReplayOverlaySamplesTest {
    private val row = ReplayOverlaySamples(index = 4, initialFresh = 70)

    private fun copy(
        time: Long,
        status: Int = PixelCopy.SUCCESS,
        fresh: Int = if (time < 2000) 72 else 73,
        luma: Double = 0.3,
    ) = row.record(
        Sample(time, fresh, status, luma.takeIf { status == PixelCopy.SUCCESS }),
        pause = 1000, resume = 2000, freshAtResume = 72,
    )

    private fun launch(withTimeout: Boolean = false) {
        // The previous resume is still visible until the second baseline sample triggers launch.
        fun baseline(time: Long, status: Int) = row.record(
            Sample(time, 71, status, 0.3.takeIf { status == PixelCopy.SUCCESS }),
            pause = -5000, resume = -4000, freshAtResume = 60,
        )
        assertEquals(Step.CONTINUE, baseline(100, PixelCopy.SUCCESS))
        if (withTimeout) assertEquals(Step.CONTINUE, baseline(300, PixelCopy.ERROR_TIMEOUT))
        assertEquals(Step.LAUNCH, baseline(900, PixelCopy.SUCCESS))
    }

    @Test
    fun baselineTimeoutDoesNotTriggerLaunchOrEndTheNextOverlay() {
        launch(withTimeout = true)
        assertEquals(1, row.skipped)
        assertEquals(0, row.under + row.after)
    }

    @Test
    fun api30TimeoutDelaysTheNextRequestWithoutFailingCoverage() {
        launch()
        copy(1000)
        copy(1800)
        copy(2000, PixelCopy.ERROR_TIMEOUT)
        copy(2533)
        copy(2866, PixelCopy.ERROR_TIMEOUT)
        copy(3400)
        copy(3990)
        copy(4600)
        assertEquals(Step.DONE, copy(5000, PixelCopy.ERROR_TIMEOUT))
        assertEquals(2, row.skipped)
        assertEquals(2, row.under)
        assertEquals(4, row.after)
        assertEquals(533L, row.firstAfterMs)
        assertEquals(0L, row.firstFreshMs)
        assertEquals(867L, row.maxGapMs)
        assertEquals(0, row.blackUnder + row.blackAfter)
        assertEquals(1000L, row.pausedMs)
        assertNull(row.failure)
    }

    @Test
    fun healthyGuestTimingsPassWithoutAnyTimeout() {
        launch()
        repeat(11) { copy(1000L + 90 * it) }
        copy(2450)
        repeat(9) { copy(3317L + 200 * it) }
        assertEquals(Step.DONE, copy(5100, luma = 0.0))
        assertEquals(0, row.blackLate)
        assertEquals(450L, row.firstFreshMs)
        assertEquals(450L, row.firstAfterMs)
        assertEquals(867L, row.maxGapMs)
        assertEquals(0, row.skipped)
        assertNull(row.failure)
    }

    @Test
    fun longestGapCanSpanResume() {
        launch()
        copy(1000)
        copy(1400)
        copy(1700, PixelCopy.ERROR_TIMEOUT)
        repeat(8) { copy(2450L + 333 * it) }
        assertEquals(Step.DONE, copy(5000))
        assertEquals(450L, row.firstAfterMs)
        assertEquals(1050L, row.maxGapMs)
        assertNull(row.failure)
    }

    @Test
    fun longestGapEndsAtWindowBoundaryEvenWhenNextRequestIsLate() {
        launch()
        copy(1000)
        copy(1800)
        repeat(4) { copy(2100L + 400 * it) }
        copy(3600, PixelCopy.ERROR_TIMEOUT)
        assertEquals(Step.DONE, copy(5200))
        assertEquals(1700L, row.maxGapMs)
        assertNull(row.failure)
    }

    @Test
    fun skippedCopiesCannotReplaceMissingSamplesUnderTheOverlay() {
        launch()
        copy(1000)
        copy(1500, PixelCopy.ERROR_TIMEOUT)
        repeat(9) { copy(2100L + 333 * it) }
        assertEquals(Step.DONE, copy(5000))
        assertNotNull(row.failure)
    }

    @Test
    fun aLateSuccessCannotReplaceAMissingSampleAfterResume() {
        launch()
        copy(1000)
        copy(1500)
        repeat(3) { copy(2000L + 700 * it) }
        copy(4800, PixelCopy.ERROR_TIMEOUT)
        assertEquals(Step.DONE, copy(5400))
        assertEquals(3, row.after)
        assertNotNull(row.failure)
    }

    private fun staleCameraAtThreeSeconds() {
        launch()
        copy(1000)
        copy(1800)
        repeat(4) { copy(2200L + 750 * it, fresh = 72) }
        assertEquals(Step.CONTINUE, copy(5000, fresh = 72, luma = 0.0))
        assertEquals(1, row.blackLate)
        assertNull(row.firstFreshMs)
    }

    @Test
    fun cameraCanRecoverWithoutExtendingSurfaceMeasurements() {
        staleCameraAtThreeSeconds()
        assertEquals(Step.CONTINUE, copy(5600, PixelCopy.ERROR_TIMEOUT, fresh = 72))
        assertEquals(Step.DONE, copy(6500, fresh = 73, luma = 0.0))
        assertEquals(4500L, row.firstFreshMs)
        assertEquals(2, row.blackLate)
        assertEquals(0, row.freshAfter)
        assertEquals(0, row.blackAfter)
        assertEquals(4, row.after)
        assertEquals(750L, row.maxGapMs)
        assertNull(row.failure)
    }

    @Test
    fun cameraProbeAdvancesIndependentlyOfPixelCopyStatus() {
        staleCameraAtThreeSeconds()
        assertEquals(Step.DONE, copy(7999, PixelCopy.ERROR_TIMEOUT, fresh = 73))
        assertEquals(5999L, row.firstFreshMs)
        assertEquals(1, row.blackLate)
        assertEquals(0, row.freshAfter)
        assertEquals(4, row.after)
        assertNull(row.failure)
    }

    @Test
    fun cameraStillStaleAfterTwoWindowsFails() {
        staleCameraAtThreeSeconds()
        assertEquals(Step.CONTINUE, copy(7600, fresh = 72))
        assertEquals(Step.DONE, copy(8000, fresh = 73, luma = 0.0))
        assertNull(row.firstFreshMs)
        assertEquals(1, row.blackLate)
        assertEquals(0, row.freshAfter)
        assertNotNull(row.failure)
    }

    @Test
    fun blackSamplesSurviveTimeoutsOnBothSidesOfResume() {
        launch()
        copy(1000)
        copy(1300, luma = 0.0)
        copy(1500, PixelCopy.ERROR_TIMEOUT)
        copy(2100, luma = 0.0)
        copy(2400, PixelCopy.ERROR_TIMEOUT)
        repeat(3) { copy(3000L + 600 * it) }
        assertEquals(Step.DONE, copy(5000))
        assertEquals(1, row.blackUnder)
        assertEquals(1, row.blackAfter)
        assertNotNull(row.failure)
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
