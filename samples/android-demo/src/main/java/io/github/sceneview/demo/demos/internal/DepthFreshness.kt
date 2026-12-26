package io.github.sceneview.demo.demos.internal

/**
 * Which of ARCore's raw depth images the dense scan fuses: each estimate once, the first frame it
 * shows up, never its reprojections.
 *
 * ARCore makes about ten estimates a second. Between two, `Frame.acquireRawDepthImage16Bits()`
 * hands back the last one reprojected to the current camera pose, with the **same**
 * `Image.getTimestamp()`: a timestamp that differs is ARCore's documented sign of a new estimate.
 * A reprojection has holes where the camera now sees around an edge, and smears the edges it moves.
 *
 * An estimate is stamped with the camera frame it was computed from, not the one that hands it
 * over: depth from motion lands a frame or more later, so `depth == frame` almost never holds
 * (#4221). A new one is taken up to [MAX_AGE_NANOS] behind the frame; older, it has been
 * reprojected over several frames already, and is dropped like any reprojection.
 *
 * The two clocks of one capture also skew the other way: a Pixel 4a stamps every raw depth 0 to
 * 2 ms **after** its frame (#4729). Up to [MAX_LEAD_NANOS] after it counts as lag 0, still never
 * fused twice; further ahead is [Verdict.AHEAD], a clock the scan cannot trust.
 */
object DepthFreshness {
    /** 100 ms: ARCore's raw-depth period on a Pixel, ~3 camera frames at 30 fps. */
    const val MAX_AGE_NANOS = 100_000_000L

    /**
     * 5 ms: how far after its frame a depth may be stamped and still count as that frame's. The
     * Pixel 4a leads by up to 2 ms; 5 ms leaves headroom for that jitter while staying under a
     * third of a camera frame even at 60 fps (16.7 ms), so a depth stamped a frame ahead is
     * still refused.
     */
    const val MAX_LEAD_NANOS = 5_000_000L

    /**
     * Half a second with no fresh depth: five estimates refused in a row is ARCore's depth running
     * late, not a hiccup — [DepthWindow] then fuses new estimates past the window.
     */
    const val LATE_AFTER_NANOS = 500_000_000L

    /** Two seconds without depth to fuse: twenty missed keyframes, the scan is stuck. */
    const val STARVED_AFTER_NANOS = 2_000_000_000L

    /** Longer than this between two tracked frames, the scan was paused or lost track. */
    const val FRAME_GAP_NANOS = 500_000_000L

    /** What the scan does with one depth image, and why. */
    enum class Verdict {
        /** A new estimate, recent enough: fuse it. */
        FRESH,

        /** Not newer than the depth last fused: the same estimate reprojected, or an older one. */
        ALREADY_FUSED,

        /** A new estimate, but more than [MAX_AGE_NANOS] behind the frame. */
        STALE,

        /** Stamped more than [MAX_LEAD_NANOS] after the frame that hands it over. */
        AHEAD,
    }

    /**
     * The verdict on a depth stamped [depthNanos] acquired from the frame stamped [frameNanos],
     * the last fused depth being [lastFusedNanos] (`null` before the first). A depth up to
     * [MAX_LEAD_NANOS] after its frame counts as lag 0. A frame clock that went back behind the last
     * fused depth by more than that lead (a session restarted into the same scan) forgets it,
     * rather than refusing every depth until the new clock catches up; within the lead it is the
     * same frame handing the same depth again, which stays [Verdict.ALREADY_FUSED].
     */
    fun judge(frameNanos: Long, depthNanos: Long, lastFusedNanos: Long?): Verdict {
        val last = lastFusedNanos?.takeIf { frameNanos + MAX_LEAD_NANOS >= it }
        return when {
            depthNanos - frameNanos > MAX_LEAD_NANOS -> Verdict.AHEAD
            last != null && depthNanos <= last -> Verdict.ALREADY_FUSED
            frameNanos - depthNanos > MAX_AGE_NANOS -> Verdict.STALE
            else -> Verdict.FRESH
        }
    }
}

/**
 * The scan's side of [DepthFreshness] over time: which depth estimate it took last, and how long
 * it has gone without one ([starved]).
 *
 * Its time window is a preference, not a wall: depth from motion can fall behind for good under
 * load, or its clock drift from the camera's, and every new estimate is then
 * [DepthFreshness.Verdict.STALE] or [DepthFreshness.Verdict.AHEAD] (a Pixel 9 room scan fused
 * nothing for two minutes). So once the scan has waited [DepthFreshness.LATE_AFTER_NANOS] with no
 * depth taken, a **new** estimate the window refused — its timestamp differs from the last one
 * taken, ARCore's own test of novelty — is taken anyway, and so is every new one after it until a
 * fresh one comes back ([late]). ARCore hands the estimate reprojected onto the current frame, so
 * it fuses at the current pose like any other; an estimate is still never taken twice.
 */
class DepthWindow {
    /** The timestamp of the last depth estimate taken, `null` before the first. */
    var lastTakenNanos: Long? = null
        private set

    /** Whether the scan is taking estimates the window refused: ARCore's depth runs late. */
    var late: Boolean = false
        private set

    /** Estimates taken past the window so far: a device log's figure. */
    var lateTaken: Int = 0
        private set

    private var lastFrameNanos = 0L
    private var waitingFromNanos = 0L
    private var busyNanos = 0L

    /** Where the last depth was taken from: a photo's step or turn away from it is a new view. */
    private val views = KeyframeGate(maxPhotos = Int.MAX_VALUE)
    private var pose: DebugPose? = null

    /**
     * Notes a tracked frame at [frameNanos], seen from [pose]. After a gap longer than
     * [DepthFreshness.FRAME_GAP_NANOS] — a pause, a lost track: no frame came, so no depth could —
     * the wait for depth starts again, and "No depth" does not flash on resuming.
     */
    fun frame(frameNanos: Long, pose: DebugPose? = null) {
        this.pose = pose
        val gap = lastFrameNanos != 0L && frameNanos - lastFrameNanos > DepthFreshness.FRAME_GAP_NANOS
        lastFrameNanos = frameNanos
        if (waitingFromNanos == 0L || gap) waitingFromNanos = frameNanos
    }

    /**
     * Notes that the frame at [frameNanos] was not asked for its depth: the last one taken is still
     * being fused, or the map is being compacted. A fusion longer than
     * [DepthFreshness.STARVED_AFTER_NANOS] on a big map is this scan's own delay, not ARCore
     * giving no depth (#4963).
     */
    fun busy(frameNanos: Long) {
        busyNanos = frameNanos
    }

    /**
     * Whether the depth stamped [depthNanos], handed over by the frame at [frameNanos], is taken;
     * [verdict] is [DepthFreshness.judge]'s on it against [lastTakenNanos].
     */
    fun take(verdict: DepthFreshness.Verdict, frameNanos: Long, depthNanos: Long): Boolean {
        val taken = when (verdict) {
            DepthFreshness.Verdict.FRESH -> true
            DepthFreshness.Verdict.ALREADY_FUSED -> false
            DepthFreshness.Verdict.STALE, DepthFreshness.Verdict.AHEAD ->
                depthNanos != lastTakenNanos && (late || frameNanos - waitingFromNanos >= DepthFreshness.LATE_AFTER_NANOS)
        }
        if (!taken) return false
        late = verdict != DepthFreshness.Verdict.FRESH
        if (late) lateTaken++
        lastTakenNanos = depthNanos
        waitingFromNanos = frameNanos
        pose?.let(views::accept)
        return true
    }

    /**
     * Whether the scan has gone [DepthFreshness.STARVED_AFTER_NANOS] without a depth estimate to
     * take, at the last frame seen: ARCore gives none, so nothing is fused whatever the phone
     * points at. Not counted from before the last frame the scan was [busy] at.
     */
    val starved: Boolean
        get() = waitingFromNanos != 0L &&
            lastFrameNanos - maxOf(waitingFromNanos, busyNanos) > DepthFreshness.STARVED_AFTER_NANOS

    /**
     * Whether the phone films something it gets no depth of: [starved], and a photo's step or turn
     * ([KeyframeGate]) away from where the last depth was taken. A phone held still loses nothing
     * by it: depth from motion has nothing new to give there.
     */
    val unmeasured: Boolean
        get() = starved && pose?.let(views::wants) != false
}
