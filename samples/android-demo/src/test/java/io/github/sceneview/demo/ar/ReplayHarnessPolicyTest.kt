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

    @Test fun aModelTheCameraLeftBehindWasStillOnScreen() {
        val coverage = setOf(ARReplayCheck.MODEL_COVERAGE)
        fun passes(current: ARReplayObservation, before: ARReplayObservation) =
            evaluateReplay(ReplayHarnessPolicy.withLastSeenModel(current, before), coverage).all { it.passed }
        val seen = missingAnchor.copy(
            visibleModels = 1, coverage = ProjectedCoverage(0.04f, ScreenRect(0.4f, 0.4f, 0.6f, 0.6f)),
        )
        val left = seen.copy(coverage = ProjectedCoverage.NONE)
        assertTrue(passes(left, seen))
        val sliver = seen.copy(coverage = ProjectedCoverage(0.001f, ScreenRect(0f, 0.4f, 0.01f, 0.5f)))
        assertTrue("half out", passes(sliver, seen))
        assertFalse("never on screen", passes(left, left))
        assertFalse("removed", passes(left.copy(visibleModels = 0), seen))
        val giant = seen.copy(coverage = ProjectedCoverage(1f, ScreenRect.FULL, cameraInside = true))
        assertFalse("giant", passes(giant, seen))
        assertFalse("still giant once behind the camera", passes(left, giant))
    }

    @Test fun measuredBrightnessFailureNeverRetries() {
        assertFalse(retry(missingAnchor.copy(sceneLuminance = 0.01f)))
        assertFalse(retry(missingAnchor.copy(modelLuminance = 0.01f), checks = checks + ARReplayCheck.MODEL_BRIGHTNESS))
    }

    @Test fun peopleFailureCanRetryWithoutInventingModelBrightness() {
        val placementChecks = checks + setOf(ARReplayCheck.MODEL_COVERAGE, ARReplayCheck.MODEL_BRIGHTNESS)
        val people = missingAnchor.copy(frames = 334, firstPlaneFrame = 9, coverage = ProjectedCoverage.NONE)
        val results = evaluateReplay(people, placementChecks)
        assertEquals(setOf(ARReplayCheck.ANCHOR, ARReplayCheck.MODEL_COVERAGE, ARReplayCheck.MODEL_BRIGHTNESS),
            results.filterNot { it.passed }.map { it.check }.toSet())
        assertTrue(retry(people, checks = placementChecks))
        assertFalse(retry(people, checks = placementChecks, runtimeFailure = true))
        assertFalse(retry(people, checks = placementChecks, hideModels = true))
        assertFalse(retry(people.copy(sceneLuminance = 0.01f), checks = placementChecks))
        assertFalse(retry(people.copy(modelLuminance = 0.01f), checks = placementChecks))
        assertFalse(retry(people.copy(visibleModels = 1), checks = placementChecks))
        // Missing brightness alone is never a tracking failure.
        assertFalse(retry(people.copy(trackedAnchors = 1), checks = checks + ARReplayCheck.MODEL_BRIGHTNESS))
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

    @Test fun onlyTheObservedBenignStartupMessagesAreIgnored() {
        val startup = """
            W/BillingClient( 7290): There was an exception while unbinding service!
            W/BillingClient( 7290): java.lang.IllegalArgumentException: Service not registered: com.android.billingclient.api.zzbw@8daa5b5
            E/ARCore-SessionCreateJni( 7290): java.lang.NoSuchFieldException: No field requiredDisplayCategory in class Landroid/content/pm/ActivityInfo; (declaration of 'android.content.pm.ActivityInfo' appears in /system/framework/framework.jar)
        """.trimIndent()
        assertFalse(ReplayHarnessPolicy.hasRuntimeFailure(startup))
        for (error in listOf(
            "E/AndroidRuntime( 7290): FATAL EXCEPTION: main",
            "W/BillingClient( 7290): java.lang.IllegalStateException: broken client",
            "E/ARCore-SessionCreateJni( 7290): java.lang.NoSuchFieldException: another field",
            "E/SceneView( 7290): onSessionUpdated threw java.lang.IllegalArgumentException",
            "W/OtherComponent( 7290): There was an exception while unbinding service!",
            "W/BillingClient( 7290): There was an exception while unbinding service! FATAL EXCEPTION",
        )) assertTrue(error, ReplayHarnessPolicy.hasRuntimeFailure("$startup\n$error"))
    }

    @Test fun aSlowMethodOfAnExceptionClassIsNotACrash() {
        val slow = """
            W/eneview.demo.q( 7028): Verification of void androidx.compose.runtime.ForgottenCoroutineScopeException.<init>() took 143.786ms (62.59 bytecodes/s) (1472B approximate peak alloc)
            I/eneview.demo.q( 7028): Compiler allocated 5112KB to compile void com.example.FatalErrorScreenKt.FatalErrorScreen(java.lang.String, int)
        """.trimIndent()
        assertFalse(ReplayHarnessPolicy.hasRuntimeFailure(slow))
        for (error in listOf(
            "E/AndroidRuntime( 7028): androidx.compose.runtime.ForgottenCoroutineScopeException",
            "E/AndroidRuntime( 7028): FATAL EXCEPTION: main",
            "W/System.err( 7028): java.lang.VerifyError: Verification of void a.B.c() failed: java.lang.RuntimeException",
            "W/eneview.demo.q( 7028): Verification of void a.B.c() took 143.786ms, then java.lang.IllegalStateException",
            "A/libc( 7028): Fatal signal 11 (SIGSEGV), code 1 (SEGV_MAPERR)",
        )) assertTrue(error, ReplayHarnessPolicy.hasRuntimeFailure("$slow\n$error"))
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
