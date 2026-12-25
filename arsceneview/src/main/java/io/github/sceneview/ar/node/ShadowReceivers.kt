package io.github.sceneview.ar.node

import com.google.ar.core.Anchor
import com.google.ar.core.Plane
import com.google.ar.core.Trackable
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.scene.PlaneSurface
import io.github.sceneview.ar.scene.ShadowFloors
import io.github.sceneview.ar.scene.ShadowPriority

/** All the declarative shadow catchers in one AR scene, sampled together before presentation. */
internal class ShadowReceivers {
    private class Receiver(
        val plane: () -> Plane?,
        val visible: () -> Boolean,
        val measure: () -> PlaneSurface,
        val shade: (PlaneSurface?) -> Unit,
    ) {
        var priority: ShadowPriority? = null
        var hasTrackingAnchor = false

        // Always the original reading. A paused or newly uncovered plane must never inherit
        // the enlarged rectangle that it used to draw on behalf of the group.
        var surface: PlaneSurface? = null
    }

    private val receivers = ArrayList<Receiver>()
    private val floors = ShadowFloors<Receiver>()
    private val providers = ArrayList<ShadowReceivers.() -> Unit>()
    private val supports = HashMap<Plane, ShadowPriority>()
    private var dirty = true
    private var lastUpdate = 0L

    val hasReceivers get() = receivers.isNotEmpty()

    /** Original tap supports, including placements whose content does not use an AnchorNode. */
    var tapPlanes: Map<Anchor, Plane> = emptyMap()

    fun register(
        plane: () -> Plane?,
        visible: () -> Boolean,
        measure: () -> PlaneSurface,
        shade: (PlaneSurface?) -> Unit,
    ): () -> Unit {
        val receiver = Receiver(plane, visible, measure, shade)
        receivers.add(receiver)
        dirty = true
        return {
            receivers.remove(receiver)
            if (receivers.isEmpty()) floors.clear()
            dirty = true
        }
    }

    /** Read the accepted hit and the current anchor at render time, including between recompositions. */
    fun registerSupport(read: ShadowReceivers.() -> Unit): () -> Unit {
        providers.add(read)
        return { providers.remove(read) }
    }

    fun moving(hit: Trackable?, origin: Plane? = null) {
        // Detachment precedes the first successful hit. Until then the model has not moved.
        val support = hit ?: origin
        if (support is Plane) prefer(support, ShadowPriority.MOVING)
    }

    fun placed(plane: Plane?, anchor: Anchor) {
        if (plane != null && anchor.trackingState == TrackingState.TRACKING) {
            prefer(plane, ShadowPriority.PLACED)
        }
    }

    private fun prefer(plane: Plane, priority: ShadowPriority) {
        val survivor = topPlane(plane)
        if (priority > (supports[survivor] ?: ShadowPriority.TRACKED)) supports[survivor] = priority
    }

    fun update(timestamp: Long, anchorsChanged: Boolean) {
        if (!hasReceivers) return
        val refresh = dirty || timestamp - lastUpdate !in 0 until UPDATE_INTERVAL_NANOS
        supports.clear()
        for ((anchor, plane) in tapPlanes) placed(plane, anchor)
        for (i in providers.indices) providers[i](this)
        // Custom scenes can attach anchors directly. A subsumed plane may still report the
        // anchor even when its survivor does not. Never query a closed session's trackable.
        for (i in receivers.indices) {
            val receiver = receivers[i]
            val plane = receiver.plane() ?: continue
            if (refresh || anchorsChanged) {
                val trackable: Trackable = plane
                receiver.hasTrackingAnchor = trackable.anchors.any { it.trackingState == TrackingState.TRACKING }
            }
            if (receiver.hasTrackingAnchor) prefer(plane, ShadowPriority.ANCHORED)
        }

        // ARCore reports only a delta. Sample *all* receivers, including on their first frame
        // and when visibility changes without a plane update (e.g. zero intensity).
        for (i in receivers.indices) {
            val receiver = receivers[i]
            val plane = receiver.plane()
            val priority = when {
                plane == null || !receiver.visible() -> null
                plane.trackingState == TrackingState.TRACKING -> supports[plane] ?: ShadowPriority.TRACKED
                receiver.surface != null -> ShadowPriority.PAUSED
                else -> null
            }
            if (receiver.priority != priority) {
                receiver.priority = priority
                dirty = true
            }
        }
        supports.clear()
        // Only geometry refinement can wait. A handoff or a new support takes effect this frame.
        if (!dirty && !refresh) return
        val planes = LinkedHashMap<Receiver, PlaneSurface>(receivers.size)
        for (receiver in receivers) {
            val priority = receiver.priority ?: continue
            if (priority != ShadowPriority.PAUSED) receiver.surface = receiver.measure()
            planes[receiver] = checkNotNull(receiver.surface)
        }
        val shared = floors.share(planes) { checkNotNull(it.priority) }
        for (receiver in receivers) receiver.shade(shared[receiver])
        lastUpdate = timestamp
        dirty = false
    }

    private companion object {
        const val UPDATE_INTERVAL_NANOS = 100_000_000L
    }
}

/** Resolve the support even when its original receiver has already left composition. */
internal tailrec fun topPlane(plane: Plane): Plane {
    val parent = plane.subsumedBy ?: return plane
    return topPlane(parent)
}
