package io.github.sceneview.demo.demos.internal

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * What [PoseContinuity] made of one frame's camera pose.
 *
 * [integrates] says whether the frame may go into the scan at all: its pose, its photo, its depth.
 */
enum class PoseStep(val integrates: Boolean) {
    /** The phone moved as a phone can: integrate. */
    Continuous(true),

    /**
     * A small one-frame shift (centimetres, a few degrees): ARCore correcting its own drift. The
     * pose after it is the better one, and holding the scan back for it would stop it for good.
     */
    Corrected(true),

    /**
     * ARCore teleported the pose in one frame while still reporting TRACKING (a scan of
     * 2026-11-10 jumped 57 cm and 86° at 58.2 s). Nothing is integrated until it comes back.
     */
    Slipped(false),

    /** Still off the trajectory the scan was built on: nothing is integrated. */
    Held(false),

    /** The pose jumped back onto the trajectory the scan was built on: integrate again. */
    Recovered(true),
}

/**
 * The pose continuity guard of a room scan: flags a frame whose pose moved further, or turned
 * more, since the previous frame than a hand-held phone can, while ARCore still says TRACKING.
 *
 * A one-frame jump is read as an offset of the whole world (ARCore's map slipped under the phone).
 * Small ones are drift corrections ([PoseStep.Corrected]) and pass. Large ones stop the scan
 * ([PoseStep.Slipped]) until a later jump undoes them: the offsets composed since the slip come
 * back to identity within [RECOVER_METRES] and [RECOVER_DEGREES], as the walk of 2026-11-10 did at
 * 61.1 s (84° back, 4 cm off where it left). Still off after [STUCK_AFTER_NANOS], [isStuck] says
 * so, and the screen offers to finish or restart.
 *
 * Speeds are measured on the frames' own timestamps. Limits tuned on that walk: the fastest
 * genuine step was 1.46 m/s and 110°/s; the slips were 14.8 to 17 m/s and 970 to 2,580°/s.
 *
 * Pure Kotlin: replayed on recorded sessions by the unit tests.
 */
class PoseContinuity {
    private var last: DebugPose? = null
    private var lastNanos = 0L

    /**
     * A slip under way: the last pose integrated before it ([anchor]), when it began, and the
     * world's [offset] since then.
     */
    private class Slip(val anchor: DebugPose, val sinceNanos: Long, var offset: DebugPose)

    private var slip: Slip? = null

    /** Whether the scan is held off a slipped pose. */
    val isSlipped: Boolean get() = slip != null

    /** Whether the scan has been held for [STUCK_AFTER_NANOS] or more, as of the last frame. */
    val isStuck: Boolean get() = slip?.let { lastNanos - it.sinceNanos >= STUCK_AFTER_NANOS } ?: false

    /** How many frames were let through as drift corrections, and how many slips stopped the scan. */
    var corrections = 0
        private set
    var slips = 0
        private set

    /** Starts over, for a new capture. */
    fun reset() {
        last = null
        lastNanos = 0L
        slip = null
        corrections = 0
        slips = 0
    }

    /**
     * Holds the capture off every pose that follows, as a slip would (#5132): a session that a
     * fatal failure closed leaves its world behind, and the next session's poses share nothing
     * with it. A first pose that happens to land on the old trajectory recovers; otherwise the
     * scan offers to finish or restart after [STUCK_AFTER_NANOS]. Nothing to hold before any pose.
     */
    fun holdForNewWorld() {
        val previous = last ?: return
        if (slip != null) return
        slip = Slip(previous, lastNanos, IDENTITY)
        slips++
    }

    /** Reads the pose of the frame taken at [nanos]: whether it may be integrated, and why. */
    fun step(nanos: Long, pose: DebugPose): PoseStep {
        val previous = last
        if (previous == null) {
            last = pose
            lastNanos = nanos
            return PoseStep.Continuous
        }
        // The same frame handed twice: what was said of it still holds.
        if (nanos <= lastNanos) return if (isSlipped) PoseStep.Held else PoseStep.Continuous
        val dt = max(nanos - lastNanos, MIN_DT_NANOS) / NANOS_PER_SECOND
        val metres = (previous.position - pose.position).length()
        val degrees = angleDegrees(previous, pose)
        val jump = metres / dt > MAX_METRES_PER_SECOND || degrees / dt > MAX_DEGREES_PER_SECOND
        val gap = nanos - lastNanos > GAP_NANOS
        last = pose
        lastNanos = nanos

        val held = slip
        if (held == null) {
            return when {
                !jump -> PoseStep.Continuous
                metres < SLIP_METRES && degrees < SLIP_DEGREES -> {
                    corrections++
                    PoseStep.Corrected
                }
                else -> {
                    slip = Slip(previous, nanos, offsetBetween(previous, pose))
                    slips++
                    PoseStep.Slipped
                }
            }
        }
        // Held: a jump, or a frame after a gap in tracking (ARCore relocalising), may undo the slip.
        if (!jump && !gap) return PoseStep.Held
        val composed = compose(offsetBetween(previous, pose), held.offset)
        val anchor = held.anchor
        val metresOff = (composed.transform(anchor.x, anchor.y, anchor.z) - anchor.position).length()
        if (angleOf(composed.qw) < RECOVER_DEGREES && metresOff < RECOVER_METRES) {
            slip = null
            return PoseStep.Recovered
        }
        if (!jump) return PoseStep.Held
        held.offset = composed
        return PoseStep.Slipped
    }

    companion object {
        /** Faster than this between two frames is not a hand-held phone (genuine peak: 1.46 m/s). */
        const val MAX_METRES_PER_SECOND = 2.5f

        /** Nor is turning faster than this (genuine peak: 110°/s). */
        const val MAX_DEGREES_PER_SECOND = 360f

        /** A jump under both of these is a drift correction; at or over either, a slip. */
        const val SLIP_METRES = 0.3f
        const val SLIP_DEGREES = 10f

        /** How close to the pre-slip trajectory the pose must come back to integrate again. */
        const val RECOVER_METRES = 0.2f
        const val RECOVER_DEGREES = 10f

        /** Held this long, the scan offers to finish or restart. */
        const val STUCK_AFTER_NANOS = 4_000_000_000L

        /** No two frames are closer than this for the speed: 60 Hz. */
        private const val MIN_DT_NANOS = 16_666_667L

        /** A pause in the poses this long (tracking lost then found) may be ARCore relocalising. */
        private const val GAP_NANOS = 250_000_000L

        private const val NANOS_PER_SECOND = 1e9f

        /** A world that has not moved. */
        private val IDENTITY = DebugPose(0f, 0f, 0f)

        /** The angle between the two poses' orientations, in degrees. */
        fun angleDegrees(a: DebugPose, b: DebugPose): Float {
            val na = norm(a)
            val nb = norm(b)
            if (na == 0f || nb == 0f) return 0f
            val dot = (a.qx * b.qx + a.qy * b.qy + a.qz * b.qz + a.qw * b.qw) / (na * nb)
            return angleOf(dot)
        }

        private fun norm(p: DebugPose) = sqrt(p.qx * p.qx + p.qy * p.qy + p.qz * p.qz + p.qw * p.qw)

        private fun angleOf(cosHalf: Float): Float =
            Math.toDegrees(2.0 * acos(min(1f, abs(cosHalf)).toDouble())).toFloat()

        /** The world's offset, a rigid transform, taking pose [from] onto pose [to]: `to = O · from`. */
        private fun offsetBetween(from: DebugPose, to: DebugPose): DebugPose {
            val turn = turned(to, from.copy(qx = -from.qx, qy = -from.qy, qz = -from.qz))
            val r = turn.rotate(from.x, from.y, from.z)
            return turn.copy(x = to.x - r.x, y = to.y - r.y, z = to.z - r.z)
        }

        /** The offset [second] applied after the offset [first]. */
        private fun compose(second: DebugPose, first: DebugPose): DebugPose {
            val at = second.transform(first.x, first.y, first.z)
            return turned(second, first).copy(x = at.x, y = at.y, z = at.z)
        }

        /** The rotation of [b], then that of [a], as a pose at the origin. */
        private fun turned(a: DebugPose, b: DebugPose) = DebugPose(
            0f, 0f, 0f,
            a.qw * b.qx + a.qx * b.qw + a.qy * b.qz - a.qz * b.qy,
            a.qw * b.qy - a.qx * b.qz + a.qy * b.qw + a.qz * b.qx,
            a.qw * b.qz + a.qx * b.qy - a.qy * b.qx + a.qz * b.qw,
            a.qw * b.qw - a.qx * b.qx - a.qy * b.qy - a.qz * b.qz,
        )
    }
}
