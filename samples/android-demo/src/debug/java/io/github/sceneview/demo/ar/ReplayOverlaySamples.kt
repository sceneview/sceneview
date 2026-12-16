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
    private var lastAfterMs: Long? = null
    var skipped = 0
        private set
    var blackUnder = 0
        private set
    var blackAfter = 0
        private set
    var freshAfter = 0
        private set
    var pausedMs = 0L
        private set

    fun record(sample: Sample, pause: Long, resume: Long, freshAtResume: Int): Step {
        val timeout = sample.status == PixelCopy.ERROR_TIMEOUT
        check(timeout || sample.status == PixelCopy.SUCCESS) { "PixelCopy status=${sample.status}" }

        // Until launch resets the lifecycle timestamps they belong to the previous overlay.
        // Even a timeout can mark the end of the window. Never wait for a later good frame.
        if (baseline == 2 && resume != 0L && sample.time - resume >= AFTER_MS) {
            pausedMs = resume - pause
            return Step.DONE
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
            under++
            if (black) blackUnder++
        } else if (resume != 0L && sample.time >= resume) {
            val elapsed = sample.time - resume
            val previous = lastAfterMs
            if (previous == null) {
                firstAfterMs = elapsed
            } else {
                maxGapMs = maxOf(maxGapMs, elapsed - previous)
            }
            lastAfterMs = elapsed
            freshAfter = sample.fresh - freshAtResume
            after++
            if (black) blackAfter++
        }
        return Step.CONTINUE
    }

    fun checkCoverage() {
        check(under >= MIN_UNDER && after >= MIN_AFTER) {
            "Insufficient surface samples: under=$under/$MIN_UNDER after=$after/$MIN_AFTER skipped=$skipped"
        }
        check(checkNotNull(firstAfterMs) <= MAX_FIRST_AFTER_MS && maxGapMs <= MAX_GAP_MS) {
            "Insufficient resume coverage: first=$firstAfterMs/$MAX_FIRST_AFTER_MS ms " +
                "max gap=$maxGapMs/$MAX_GAP_MS ms skipped=$skipped"
        }
        check(freshAfter > 0) { "No fresh camera frame after resume within $AFTER_MS ms" }
    }

    companion object {
        const val AFTER_MS = 3_000L
        // Run 49759450548 saw as few as 4 under and 7 after, even without timeouts.
        const val MIN_UNDER = 2
        const val MIN_AFTER = 4
        // #4493 starts at resume and can last just 500 ms. Keep both the initial delay
        // and every gap strictly shorter. At 3 copies/s (~333 ms), an immediate retry
        // has ~166 ms of slack. Losing a full tick (~667 ms between successes) must fail.
        const val MAX_FIRST_AFTER_MS = 499L
        const val MAX_GAP_MS = 499L
        // Rec. 709 luma in [0,1]. Allow ~5 levels of 8-bit noise around the black clear
        // colour, well below an ordinary dim image in the lit indoor recording.
        const val BLACK_LUMA = 0.02
    }
}
