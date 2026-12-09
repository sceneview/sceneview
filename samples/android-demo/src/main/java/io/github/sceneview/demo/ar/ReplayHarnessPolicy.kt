package io.github.sceneview.demo.ar

import io.github.sceneview.ar.replay.ARReplayCheck
import io.github.sceneview.ar.replay.ARReplayCheckResult
import io.github.sceneview.ar.replay.ARReplayObservation
import io.github.sceneview.ar.replay.ARReplayThresholds

/** Test-bench policy only; never changes the SDK's grading thresholds or placement rules. */
internal object ReplayHarnessPolicy {
    const val MIN_WINDOW_MILLIS = 7_000L
    // At ~1 fps, the plane deadline needs 300 s, plus frames to commit/render placement.
    const val MAX_WINDOW_MILLIS = 360_000L
    const val PLACEMENT_GRACE_FRAMES = 30
    // Retry needs sustained replay, not merely the five-frame liveness check.
    const val MIN_RETRY_FRAMES = 30

    fun observationEnd(
        elapsedMillis: Long,
        o: ARReplayObservation,
        checks: Set<ARReplayCheck>,
    ): String? {
        if (elapsedMillis < MIN_WINDOW_MILLIS) return null
        val thresholds = ARReplayThresholds()
        val spatialChecks = checks - setOf(
            ARReplayCheck.SCENE_BRIGHTNESS, ARReplayCheck.MODEL_BRIGHTNESS,
        )
        val settled = o.frames >= thresholds.minFrames &&
            io.github.sceneview.ar.replay.evaluateReplay(o, spatialChecks).all { it.passed }
        if (settled) return "settled"
        // A plane first seen after the existing deadline cannot recover this attempt.
        val firstPlaneFrame = o.firstPlaneFrame
        if (ARReplayCheck.PLANE in checks && o.frames >= thresholds.planeWithinFrames &&
            (firstPlaneFrame == null || firstPlaneFrame > thresholds.planeWithinFrames)
        ) return "plane-deadline"
        if (o.frames >= thresholds.planeWithinFrames + PLACEMENT_GRACE_FRAMES) return "frame-budget"
        if (elapsedMillis >= MAX_WINDOW_MILLIS) return "wall-timeout"
        return null
    }

    fun canRetry(
        verdict: String,
        o: ARReplayObservation,
        checks: List<ARReplayCheckResult>,
        reason: String?,
        runtimeFailure: Boolean,
        hideModels: Boolean,
    ): Boolean {
        if (verdict != "failed" || o.frames < MIN_RETRY_FRAMES || reason != null ||
            runtimeFailure || hideModels
        ) return false
        val failed = checks.filterNot { it.passed }.map { it.check }.toSet()
        if (failed.isEmpty() || !setOf(
                ARReplayCheck.PLANE, ARReplayCheck.ANCHOR, ARReplayCheck.MODEL_COVERAGE,
            ).containsAll(failed)
        ) return false
        // A visible model at the wrong scale is a product defect, not missing tracking.
        if (ARReplayCheck.MODEL_COVERAGE in failed) {
            val coverage = o.coverage
            if (coverage?.cameraInside == true ||
                (coverage != null && (!coverage.fraction.isFinite() || coverage.fraction > 0f))
            ) return false
        }
        return true
    }

    /** Scope logcat to the app PID: apexd/zygote boot kills are not app failures. */
    fun hasRuntimeFailure(log: String): Boolean = Regex(
        "exception|fatal|ANR in|has died|killed|logcat:|permission denied",
        RegexOption.IGNORE_CASE,
    ).containsMatchIn(log)
}
