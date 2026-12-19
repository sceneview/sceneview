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

    /**
     * Whether the models kept their place on screen from [before] a screenshot to [after] it.
     *
     * The recording moves the camera while the picture is taken. Without this, the model
     * brightness was read beside the model: 0.83 on a wall, 0.01 on a black chair.
     */
    fun modelHeldStill(before: ARReplayObservation, after: ARReplayObservation): Boolean {
        val a = before.coverage?.rect
        val b = after.coverage?.rect
        if (a == null || b == null) return a == null && b == null
        val width = minOf(a.right, b.right) - maxOf(a.left, b.left)
        val height = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
        if (width <= 0f || height <= 0f) return false
        val shared = width * height
        return shared / (a.area + b.area - shared) >= MIN_MODEL_OVERLAP
    }

    /** Shared area over total area of the two model rectangles. */
    const val MIN_MODEL_OVERLAP = 0.6f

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
        val failed = checks.filterNot { it.passed }.map { it.check }.toMutableSet()
        // No visible model means there was no rectangle to sample. This is a dependent
        // failure of missing placement, not evidence that a rendered model was too dark.
        // Still grade it red; only the eligibility for one fresh attempt changes.
        if (o.visibleModels == 0 && o.modelLuminance == null &&
            (ARReplayCheck.ANCHOR in failed || ARReplayCheck.MODEL_COVERAGE in failed)
        ) failed.remove(ARReplayCheck.MODEL_BRIGHTNESS)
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

    /** Scope logcat to the app PID, retaining unknown exceptions as retry blockers. */
    fun hasRuntimeFailure(log: String): Boolean = log.lineSequence().any { line ->
        runtimeFailure.containsMatchIn(line) && !knownStartupNoise.matches(line.trim())
    }

    private val runtimeFailure = Regex(
        "exception|fatal|ANR in|has died|killed|logcat:|permission denied",
        RegexOption.IGNORE_CASE,
    )

    // Exact tag/message pairs from run 48195453439, also present in its passing demos.
    // logcat -v brief includes the PID in parentheses. Never ignore an entire tag: a
    // different exception (or a fatal crash) from these components must still block retry.
    private val knownStartupNoise = Regex(
        """(?:W/BillingClient\s*\(\s*\d+\):\s*(?:There was an exception while unbinding service!|""" +
            """java\.lang\.IllegalArgumentException: Service not registered: com\.android\.billingclient\.api\.\w+@[0-9a-f]+)|""" +
            """E/ARCore-SessionCreateJni\s*\(\s*\d+\):\s*java\.lang\.NoSuchFieldException: """ +
            """No field requiredDisplayCategory in class Landroid/content/pm/ActivityInfo; """ +
            """\(declaration of 'android\.content\.pm\.ActivityInfo' appears in /system/framework/framework\.jar\))""",
    )
}
