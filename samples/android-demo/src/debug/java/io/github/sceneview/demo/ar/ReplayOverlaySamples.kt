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
        // Until launch resets the lifecycle timestamps they belong to the previous overlay.
        val paused = baseline == 2 && pause != 0L && sample.time >= pause &&
            (resume == 0L || sample.time < resume)
        val skip = sample.status == PixelCopy.ERROR_TIMEOUT ||
            (paused && sample.status == PixelCopy.ERROR_SOURCE_NO_DATA)
        check(skip || sample.status == PixelCopy.SUCCESS) { "PixelCopy status=${sample.status}" }

        // Even a timeout can mark the end of the window. Never wait for a later good frame.
        if (baseline == 2 && resume != 0L && sample.time - resume >= AFTER_MS) {
            pausedMs = resume - pause
            return Step.DONE
        }
        if (skip) {
            skipped++
            return Step.CONTINUE
        }

        val black = checkNotNull(sample.luma) < BLACK_LUMA
        if (baseline < 2) {
            baseline = if (black || sample.fresh <= initialFresh) 0 else baseline + 1
            if (baseline == 2) return Step.LAUNCH
        } else if (paused) {
            under++
            if (black) blackUnder++
        } else if (resume != 0L && sample.time >= resume) {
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
        check(freshAfter > 0) { "No fresh camera frame after resume within $AFTER_MS ms" }
    }

    companion object {
        const val AFTER_MS = 3_000L
        // Three valid copies per nominal second rule out a lone lucky frame while allowing
        // slow guest rendering. The overlay lasts at least 1 s, the resume window exactly 3 s.
        const val MIN_UNDER = 3
        const val MIN_AFTER = 9
        // Rec. 709 luma in [0,1]. Allow ~5 levels of 8-bit noise around the black clear
        // colour, well below an ordinary dim image in the lit indoor recording.
        const val BLACK_LUMA = 0.02
    }
}
