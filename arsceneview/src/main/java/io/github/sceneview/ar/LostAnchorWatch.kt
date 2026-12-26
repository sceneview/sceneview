package io.github.sceneview.ar

import com.google.ar.core.TrackingState

/**
 * Decides when a placement's anchor is dead and needs a replacement (#4907).
 *
 * ARCore can hand out an anchor that tracks when it is created, pauses within a second or so and
 * never tracks again, while the camera keeps tracking the room. The object the user just placed
 * then never shows. Such an anchor is replaced, at the last pose it tracked. So is one ARCore
 * reports as stopped, however long it held, since a stopped anchor never resumes (unless the app
 * detached it, see [AutoPlacementResult.replaceLostAnchor], or it was already lost for
 * [AutoPlacementState.RECOVERY_TIMEOUT_MS]).
 *
 * Every other loss is left to ARCore and to the usual recovery:
 * - an anchor that has held for [HOLD_MS] and pauses can resume where it was, for example when the
 *   user walks back into the room;
 * - after a break in the camera's tracking ARCore may have restarted its world, and the old pose
 *   would put the object somewhere else;
 * - after [MAX_REPLACEMENTS] anchors in a row that did not hold, another one will not either, and
 *   the user needs the recovery card more than an object that blinks.
 */
internal class LostAnchorWatch {
    enum class Verdict {
        /** The anchor tracks. */
        TRACKING,

        /** Paused for less than [GRACE_MS]: too early to tell the user anything. */
        WAIT,

        /** Replace the anchor on this frame. */
        REPLACE,

        /** Not this class's case: ARCore resumes the anchor, or the placement fails. */
        LEAVE,
    }

    private var trackedSince: Long? = null
    private var held = false
    private var lostSince: Long? = null
    private var sameWorld = true
    private var replacements = 0
    private var refused = false
    private val retry = AnchorRetryPolicy()

    /** Called on every frame whose camera tracks. */
    fun check(now: Long, anchor: TrackingState): Verdict {
        if (anchor == TrackingState.TRACKING) {
            sameWorld = true
            lostSince = null
            // It came back by itself: the refusals and the backoff belonged to the loss before.
            refused = false
            retry.reset()
            if (now - (trackedSince ?: now.also { trackedSince = it }) >= HOLD_MS) {
                held = true
                replacements = 0
            }
            return Verdict.TRACKING
        }
        val stopped = anchor == TrackingState.STOPPED
        val lost = now - (lostSince ?: now.also { lostSince = it })
        if (!sameWorld || replacements >= MAX_REPLACEMENTS || (held && !stopped)) return Verdict.LEAVE
        return when {
            lost >= AutoPlacementState.RECOVERY_TIMEOUT_MS -> Verdict.LEAVE
            !stopped && lost < GRACE_MS -> Verdict.WAIT
            retry.isDue(now) -> Verdict.REPLACE
            else -> Verdict.LEAVE
        }
    }

    /** The camera stopped tracking, or the session paused: poses from before may not hold. */
    fun onCameraLost() {
        sameWorld = false
        lostSince = null
    }

    /** The placement has another anchor, created under a tracking camera. */
    fun onNewAnchor() {
        trackedSince = null
        held = false
        sameWorld = true
        lostSince = null
        refused = false
        retry.reset()
    }

    /** The new anchor stands in for a dead one. */
    fun onReplaced() {
        onNewAnchor()
        replacements++
    }

    /** Returns `true` the first time ARCore refuses to replace this anchor. */
    fun onReplaceFailed(now: Long): Boolean {
        retry.failed(now)
        return !refused.also { refused = true }
    }

    companion object {
        /** How long an anchor may stay paused before it counts as dead. */
        const val GRACE_MS = 1_000L

        /** An anchor still tracking this long after its creation is a sound one. */
        const val HOLD_MS = 3_000L

        const val MAX_REPLACEMENTS = 3
    }
}
