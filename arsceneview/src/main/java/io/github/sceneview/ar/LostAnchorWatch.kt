package io.github.sceneview.ar

import com.google.ar.core.TrackingState

/**
 * Decides when a placement's anchor is dead and needs a replacement (#4907).
 *
 * ARCore can hand out an anchor that tracks when it is created, pauses on a following frame and
 * never tracks again, while the camera keeps tracking the room. Nothing brings such an anchor
 * back: the object the user just placed never shows.
 *
 * A replacement stands at the last pose the anchor tracked, which means something only while the
 * camera has tracked without a break since. After a break ARCore may have restarted its world, and
 * the old pose would put the object somewhere else. The anchor then keeps the usual recovery:
 * ARCore brings it back when it recognizes the room, or the placement fails and can be retried.
 */
internal class LostAnchorWatch {
    private var lostSince: Long? = null
    private var sameWorld = true
    private val retry = AnchorRetryPolicy()

    /** Called once per frame. `true` when the anchor must be replaced on this frame. */
    fun shouldReplace(now: Long, cameraTracking: Boolean, anchor: TrackingState): Boolean {
        if (!cameraTracking) {
            onCameraLost()
            return false
        }
        if (anchor == TrackingState.TRACKING) {
            onNewAnchor()
            return false
        }
        if (!sameWorld) return false
        val since = lostSince ?: now.also { lostSince = it }
        // A stopped anchor never resumes. A paused one may, so it gets a moment.
        val lost = anchor == TrackingState.STOPPED || now - since >= GRACE_MS
        return lost && retry.isDue(now)
    }

    /** The camera stopped tracking, or the session paused: poses from before may not hold. */
    fun onCameraLost() {
        sameWorld = false
        lostSince = null
    }

    /** The placement has another anchor, created under a tracking camera. It gets its own grace. */
    fun onNewAnchor() {
        sameWorld = true
        lostSince = null
        retry.reset()
    }

    fun onReplaceFailed(now: Long) = retry.failed(now)

    companion object {
        /** How long an anchor may stay paused under a tracking camera before it is replaced. */
        const val GRACE_MS = 1_000L
    }
}
