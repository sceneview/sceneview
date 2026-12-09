package io.github.sceneview.demo.ar

import io.github.sceneview.ar.replay.ARReplayCheck
import io.github.sceneview.ar.replay.ARReplayObservation
import io.github.sceneview.ar.replay.ProjectedCoverage
import io.github.sceneview.ar.replay.ScreenRect
import io.github.sceneview.ar.replay.evaluateReplay
import org.junit.Assert.*
import org.junit.Test

class ReplayHarnessPolicyTest {
    private val checks = setOf(
        ARReplayCheck.REPLAYED, ARReplayCheck.PLANE, ARReplayCheck.ANCHOR,
        ARReplayCheck.SCENE_BRIGHTNESS,
    )
    private val missingAnchor = ARReplayObservation(82, firstPlaneFrame = 20, sceneLuminance = 0.3f)

    @Test fun slowReplayIsNotGradedAtTheOldWallClockCutoff() {
        // The reported failures: live replay and a plane, but no usable placement yet.
        for (frames in listOf(22, 70, 82, 105, 168)) {
            assertNull(ReplayHarnessPolicy.observationEnd(25_000, missingAnchor.copy(frames = frames), checks))
        }
        assertNull(ReplayHarnessPolicy.observationEnd(299_000, ARReplayObservation(299), checks))
        assertEquals("plane-deadline", ReplayHarnessPolicy.observationEnd(300_000, ARReplayObservation(300), checks))
    }

    @Test fun planeAtDeadlineStillGetsFramesToPlaceAndRender() {
        val plane = ARReplayObservation(300, firstPlaneFrame = 300)
        assertNull(ReplayHarnessPolicy.observationEnd(300_000, plane, checks))
        assertEquals("settled", ReplayHarnessPolicy.observationEnd(302_000, plane.copy(frames = 302, trackedAnchors = 1), checks))
        assertEquals("frame-budget", ReplayHarnessPolicy.observationEnd(330_000, plane.copy(frames = 330), checks))
        val late = plane.copy(frames = 301, firstPlaneFrame = 301, trackedAnchors = 1)
        assertEquals("plane-deadline", ReplayHarnessPolicy.observationEnd(301_000, late, checks))
        assertFalse(evaluateReplay(late, checks).first { it.check == ARReplayCheck.PLANE }.passed)
    }

    @Test fun stalledReplayAndFastSuccessAreBounded() {
        assertNull(ReplayHarnessPolicy.observationEnd(6_999, ARReplayObservation(500), checks))
        assertEquals("wall-timeout", ReplayHarnessPolicy.observationEnd(360_000, ARReplayObservation(0), checks))
        assertNull(ReplayHarnessPolicy.observationEnd(6_999, missingAnchor.copy(trackedAnchors = 1), checks))
        assertEquals("settled", ReplayHarnessPolicy.observationEnd(7_000, missingAnchor.copy(trackedAnchors = 1), checks))
    }

    @Test fun onlySustainedTrackingFailuresRetry() {
        assertTrue(retry(missingAnchor))
        assertTrue(retry(missingAnchor.copy(firstPlaneFrame = null)))
        assertTrue(retry(missingAnchor.copy(frames = 30)))
        for (frames in listOf(0, 5, 22, 29)) assertFalse(retry(missingAnchor.copy(frames = frames)))
        for (verdict in listOf("crashed", "skipped", "replayed", "alive", "flaky-retried")) {
            assertFalse(retry(missingAnchor, verdict = verdict))
        }
        assertFalse(retry(missingAnchor, reason = "entry button never went away"))
        assertFalse(retry(missingAnchor, runtimeFailure = true))
        assertFalse(retry(missingAnchor, hideModels = true))
        assertFalse(retry(missingAnchor.copy(trackedAnchors = 1)))
    }

    @Test fun brightnessFailureNeverRetriesEvenWithoutAModelToMeasure() {
        assertFalse(retry(missingAnchor.copy(sceneLuminance = 0.01f)))
        assertFalse(retry(missingAnchor, checks = checks + ARReplayCheck.MODEL_BRIGHTNESS))
        assertFalse(retry(missingAnchor.copy(modelLuminance = 0.01f), checks = checks + ARReplayCheck.MODEL_BRIGHTNESS))
    }

    @Test fun missingCoverageCanRetryButGiantModelsCannot() {
        val withModel = checks + ARReplayCheck.MODEL_COVERAGE
        assertTrue(retry(missingAnchor, checks = withModel))
        for (fraction in listOf(0.001f, 1f, Float.NaN)) {
            assertFalse(retry(missingAnchor.copy(visibleModels = 1, coverage = ProjectedCoverage(fraction, ScreenRect.FULL)), checks = withModel))
        }
        assertFalse(retry(missingAnchor.copy(visibleModels = 1, coverage = ProjectedCoverage(0.1f, ScreenRect.CENTRE, true)), checks = withModel))
    }

    @Test fun appExceptionsAndLogcatErrorsBlockRetry() {
        for (log in listOf("java.lang.IllegalStateException", "Fatal signal 11", "FATAL EXCEPTION: main", "logcat: permission denied")) {
            assertTrue(ReplayHarnessPolicy.hasRuntimeFailure(log))
        }
        assertFalse(ReplayHarnessPolicy.hasRuntimeFailure("I/ARCore: tracking plane"))
    }

    private fun retry(
        o: ARReplayObservation,
        verdict: String = "failed",
        reason: String? = null,
        runtimeFailure: Boolean = false,
        hideModels: Boolean = false,
        checks: Set<ARReplayCheck> = this.checks,
    ) = ReplayHarnessPolicy.canRetry(verdict, o, evaluateReplay(o, checks), reason, runtimeFailure, hideModels)
}
