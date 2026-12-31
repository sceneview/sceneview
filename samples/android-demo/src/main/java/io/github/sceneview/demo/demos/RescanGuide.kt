package io.github.sceneview.demo.demos

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.sceneview.demo.demos.internal.DenseCloud
import io.github.sceneview.demo.demos.internal.RescanPose
import io.github.sceneview.demo.demos.internal.RescanZone
import io.github.sceneview.demo.demos.internal.ScanFixWatch
import io.github.sceneview.demo.demos.internal.ScanReview
import io.github.sceneview.demo.demos.internal.ScanReviewResult

/** Where a part scanned again stands against the scan it completes. */
internal sealed interface RescanStatus {
    /** Lined up: [pose] takes the re-scan into the scan's frame, and [fill] of the part has points. */
    class Lined(val pose: RescanPose, val fill: Float) : RescanStatus
}

/**
 * "Fix now" at the review (Review before you leave): [watch]'s part, filled in by the same capture
 * that missed it. Same session, same ARCore frame: the part is lined up from the first frame
 * ([RescanPose] identity), nothing to line up nor merge, and [follow] only measures the fill —
 * as the review that found the part measured it ([review], [ScanReview.fillOf]).
 */
@Stable
internal class SessionFix(
    val watch: ScanFixWatch,
    private val review: ScanReviewResult? = null,
    private val nanoTime: () -> Long = System::nanoTime,
) {
    val zone: RescanZone get() = watch.zone

    var status: RescanStatus by mutableStateOf(RescanStatus.Lined(SAME_FRAME, watch.baseline))
        private set

    /** The part's fill on [live], the capture as it stands. Off the main thread. */
    fun follow(live: DenseCloud) {
        status = RescanStatus.Lined(SAME_FRAME, ScanReview.fillOf(zone, live, review))
    }

    /** Whether [fill] is enough for the review to come back now: the only time the guide says Covered. */
    fun done(fill: Float): Boolean = watch.done(fill, nanoTime())

    companion object {
        /** The capture's own frame: the part stands where the review found it. */
        val SAME_FRAME = RescanPose(0f, 0f, 0f, 0f)

        /**
         * A fix of [zone], found by [review], [live] the capture as it stands when Fix now is
         * tapped at [nowNanos]: one pass over the drawn surfels, cheap enough for the tap itself.
         */
        fun start(
            zone: RescanZone,
            live: DenseCloud?,
            nowNanos: Long,
            review: ScanReviewResult? = null,
            nanoTime: () -> Long = System::nanoTime,
        ): SessionFix {
            val baseline = live?.takeIf { it.count > 0 }?.let { ScanReview.fillOf(zone, it, review) } ?: 0f
            return SessionFix(ScanFixWatch(zone, baseline, nowNanos), review, nanoTime)
        }
    }
}
