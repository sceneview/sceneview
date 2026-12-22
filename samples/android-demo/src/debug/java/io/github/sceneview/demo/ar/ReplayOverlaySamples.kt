package io.github.sceneview.demo.ar

import android.view.PixelCopy

/** One overlay, graded by copy request time even when the callback arrives after resume. */
internal class ReplayOverlaySamples(val index: Int, private val initialFresh: Int) {
    data class Sample(val time: Long, val fresh: Int, val status: Int, val luma: Double?)
    enum class Step { CONTINUE, LAUNCH, DONE }

    var baseline = 0
        private set
    var under = 0
        private set
    var after = 0
        private set
    var firstAfterMs: Long? = null
        private set
    var maxGapMs = 0L
        private set
    private var lastValidAt: Long? = null
    var skipped = 0
        private set
    var blackUnder = 0
        private set
    var blackAfter = 0
        private set
    var blackLate = 0
        private set
    var freshAfter = 0
        private set
    var firstFreshMs: Long? = null
        private set
    val cameraRecovered get() = firstFreshMs != null
    var pausedMs = 0L
        private set

    fun record(sample: Sample, pause: Long, resume: Long, freshAtResume: Int): Step {
        val timeout = sample.status == PixelCopy.ERROR_TIMEOUT
        check(timeout || sample.status == PixelCopy.SUCCESS) { "PixelCopy status=${sample.status}" }

        // Until launch resets the lifecycle timestamps they belong to the previous overlay.
        if (baseline == 2 && resume != 0L && sample.time >= resume) {
            val elapsed = sample.time - resume
            if (!cameraRecovered && elapsed < CAMERA_MS) {
                // Include the recovery sample in the diagnostic count, outside the surface grade.
                if (elapsed >= AFTER_MS && !timeout && checkNotNull(sample.luma) < BLACK_LUMA) blackLate++
                // The camera counter is read before PixelCopy and independent of its status.
                if (sample.fresh > freshAtResume) firstFreshMs = elapsed
            }
            if (elapsed >= AFTER_MS) {
                pausedMs = resume - pause
                // Close the surface window even if the camera needs more time to recover.
                maxGapMs = maxOf(maxGapMs, resume + AFTER_MS - (lastValidAt ?: resume))
                return if (cameraRecovered || elapsed >= CAMERA_MS) Step.DONE else Step.CONTINUE
            }
        }
        if (timeout) {
            skipped++
            return Step.CONTINUE
        }

        val black = checkNotNull(sample.luma) < BLACK_LUMA
        if (baseline < 2) {
            baseline = if (black || sample.fresh <= initialFresh) 0 else baseline + 1
            if (baseline == 2) return Step.LAUNCH
        } else if (pause != 0L && sample.time >= pause && (resume == 0L || sample.time < resume)) {
            lastValidAt = sample.time
            under++
            if (black) blackUnder++
        } else if (resume != 0L && sample.time >= resume) {
            if (after == 0) firstAfterMs = sample.time - resume
            // The first gap spans resume, starting at the last valid copy under the overlay.
            maxGapMs = maxOf(maxGapMs, sample.time - (lastValidAt ?: resume))
            lastValidAt = sample.time
            freshAfter = sample.fresh - freshAtResume
            after++
            if (black) blackAfter++
        }
        return Step.CONTINUE
    }

    // Grade all rows together so even an early failure leaves ten timing measurements.
    val failure: String?
        get() = when {
            blackUnder + blackAfter > 0 -> "black under=$blackUnder after=$blackAfter"
            under < MIN_UNDER || after < MIN_AFTER -> "samples under=$under/$MIN_UNDER after=$after/$MIN_AFTER"
            !cameraRecovered -> "no fresh camera frame within $CAMERA_MS ms of resume"
            else -> null
        }

    companion object {
        const val AFTER_MS = 3_000L
        // Run 49759450548 saw as few as 4 under and 7 after, even without timeouts.
        const val MIN_UNDER = 2
        const val MIN_AFTER = 4
        // Four guest overlays had only one fresh frame at 3 s. The zero-frame row in
        // run 49759450548 ended early after five copies due to a PixelCopy timeout.
        // Allow a second observation window only for camera progress.
        const val CAMERA_MS = 2 * AFTER_MS
        // Rec. 709 luma in [0,1]. Allow ~5 levels of 8-bit noise around the black clear
        // colour, well below an ordinary dim image in the lit indoor recording.
        const val BLACK_LUMA = 0.02
    }
}
