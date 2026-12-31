package io.github.sceneview.ar.node

import android.view.MotionEvent
import com.google.android.filament.Engine
import com.google.ar.core.Anchor
import com.google.ar.core.Frame
import com.google.ar.core.InstantPlacementPoint
import com.google.ar.core.Plane
import com.google.ar.core.Pose
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.InstantPlacement
import io.github.sceneview.ar.OwnNodePlacement
import io.github.sceneview.ar.PlacementTrackableKind
import io.github.sceneview.gesture.MoveGestureDetector
import java.util.Collections
import java.util.WeakHashMap

/**
 * Construct a new AR placement Node
 */
open class AnchorNode(
    engine: Engine,
    anchor: Anchor,
    var onTrackingStateChanged: ((TrackingState) -> Unit)? = null,
    onPoseChanged: ((Pose) -> Unit)? = null,
    var onAnchorChanged: ((Anchor) -> Unit)? = null,
    var onUpdated: ((Anchor) -> Unit)? = null
) : PoseNode(engine = engine, pose = anchor.pose, onPoseChanged = onPoseChanged) {

    /**
     * Should the anchor automatically update the anchor new pose
     */
    var updateAnchorPose = true

    private var isAnchorSessionClosed = false

    /** A tap awaiting depth or the short transition to an automatically resolved anchor. */
    internal var instantPlacement: InstantPlacement? = null
        set(value) {
            if (field === value) return
            field?.refinement?.close()
            field = value
            value?.let {
                pose = if (it.refinement.isComplete) it.anchor.pose else it.refinement.heldPose
            }
        }

    /** The [io.github.sceneview.ar.AutoPlacementScene] object that the app draws with this node. */
    internal var ownNodePlacement: OwnNodePlacement? = null

    /**
     * The node world positioned anchor
     *
     * Describes a fixed location and orientation in the real world. To stay at a fixed location in
     * physical space, the numerical description of this position will update as ARCore's
     * understanding of the space improves.
     *
     * The nose uses [Anchor.getPose] to get the current numerical location of this anchor. This
     * location may change any time [Session.update] is called, but will never spontaneously change.
     *
     * mathematically:
     * `point_world = anchor.getPose().transformPoint(point_local);}`
     * `point_world = anchor.getPose().toMatrix() * point_local;`
     *
     * [Anchor]s are hashable and may for example be used as keys in [Map].
     *
     * Anchors incur ongoing processing overhead within ARCore. To release unneeded anchors use
     * [destroy].
     *
     * Reassigning this property detaches the previously held anchor — the node owns the
     * lifecycle of its anchor. An anchor still attached to the [Session] keeps accruing
     * per-frame tracking cost, so a caller that wants to keep the old anchor must retain a
     * reference and re-attach it before this setter runs (#2043). `Anchor.detach()` is
     * idempotent, so the internal move-gesture path (which already detaches in
     * [onMoveBegin]) is safe.
     */
    var anchor: Anchor = anchor
        set(value) {
            if (field == value) return
            // Detach the replaced anchor so it stops accruing ARCore tracking cost.
            if (!isAnchorSessionClosed) field.detach()
            field = value
            instantPlacement = null
            isAnchorSessionClosed = false
            trackingState = value.trackingState
            pose = value.pose
            updateVisibility()
            onAnchorChanged?.invoke(value)
        }

    /**
     * The anchor [TrackingState] of this Node.
     *
     * Updated on each frame
     */
    open var trackingState = anchor.trackingState
        get() = if (isAnchorSessionClosed) TrackingState.STOPPED else anchor.trackingState
        protected set(value) {
            if (field != value) {
                field = value
                updateVisibility()
                onTrackingStateChanged?.invoke(value)
            }
        }

    /**
     * Set the node to be visible only on those tracking states
     */
    var visibleTrackingStates = setOf(TrackingState.TRACKING)
        set(value) {
            field = value
            updateVisibility()
        }

    /**
     * Whether the anchor can be moved by drag gestures.
     *
     * Like every editable flag, it is gated by [isEditable]: a move gesture detaches and
     * re-creates the anchor only when both [isEditable] and this flag are `true`.
     */
    override var isPositionEditable = true
        get() = isEditable && field && !isAnchorSessionClosed

    override var isVisible
        get() = super.isVisible && (trackingState in visibleTrackingStates || isMoving)
        set(value) {
            super.isVisible = value
        }

    /** A drag holds the node, which has no anchor until it ends. */
    internal var isMoving = false
        private set

    /**
     * The finger is up but the dragged node has no anchor yet: the camera was not tracking at
     * release. The node stays frozen at its world pose and [update] retries every frame.
     */
    private var awaitsReleaseAnchor = false

    init {
        updateVisibility()
    }

    override fun update(session: Session, frame: Frame) {
        if (isAnchorSessionClosed) return
        super.update(session, frame)

        if (awaitsReleaseAnchor && anchorAtRelease()) {
            awaitsReleaseAnchor = false
        }
        if (isMoving) return

        // #2270: prefer the per-frame batched updated-anchors set computed once by the AR frame
        // driver (O(1) HashSet lookup, no per-node JNI allocation). Fall back to the per-node
        // JNI query when this node's update runs outside that driver so behaviour is identical.
        val anchorUpdated = anchor in (frameUpdatedAnchors ?: frame.updatedAnchors)
        if (anchorUpdated) {
            trackingState = anchor.trackingState
        }
        if (updateAnchorPose && (anchorUpdated || instantPlacement != null) &&
            trackingState == TrackingState.TRACKING
        ) {
            val placement = instantPlacement
            if (placement != null) {
                // Run every frame, even when ARCore reports no anchor update, so the
                // refinement animation completes after a stationary FULL_TRACKING pose.
                val point = placement.point
                if (point == null || point.trackingState == TrackingState.TRACKING) {
                    val refinement = placement.refinement
                    pose = refinement.update(
                        fullTracking = point == null || point.trackingMethod ==
                            InstantPlacementPoint.TrackingMethod.FULL_TRACKING,
                        anchorPose = anchor.pose,
                        timestampNs = frame.timestamp,
                    )
                    if (refinement.isComplete) instantPlacement = null
                }
            } else if (anchorUpdated) {
                pose = anchor.pose
            }
        }
        if (anchorUpdated) {
            onUpdated?.invoke(anchor)
        }
    }

    open fun detachAnchor() {
        if (isAnchorSessionClosed) return
        instantPlacement = null
        anchor.detach()
    }

    /** Detaches while the session is open; later disposal must not touch the old handle. */
    internal open fun releaseSessionAnchor() {
        if (isAnchorSessionClosed) return
        isAnchorSessionClosed = true
        awaitsReleaseAnchor = false
        isMoving = false
        try {
            // Close the held instant-placement anchor while the session can still detach it.
            instantPlacement = null
            anchor.detach()
        } finally {
            trackingState = TrackingState.STOPPED
            updateVisibility()
        }
    }

    /** Invalidates this node's reference without detaching an anchor owned by another node. */
    internal fun forgetSessionAnchor() {
        if (isAnchorSessionClosed) return
        isAnchorSessionClosed = true
        awaitsReleaseAnchor = false
        isMoving = false
        instantPlacement = null
        trackingState = TrackingState.STOPPED
        updateVisibility()
    }

    override fun onMoveBegin(detector: MoveGestureDetector, e: MotionEvent): Boolean {
        super.onMoveBegin(detector, e)

        if (isPositionEditable) {
            detachAnchor()
            isMoving = true
            awaitsReleaseAnchor = false
            lastMoveTrackable = null
            ownNodePlacement?.onMoveBegin(this)
        }
        return true
    }

    override fun onMoveEnd(detector: MoveGestureDetector, e: MotionEvent) {
        super.onMoveEnd(detector, e)
        // Destroyed during the drag: nobody would release a new anchor.
        if (isDestroyed) return

        if (isPositionEditable) {
            // No anchor can be made this frame? Keep the node frozen and visible where the
            // finger left it rather than on the detached (STOPPED) anchor; update() retries.
            awaitsReleaseAnchor = !anchorAtRelease()
        }
    }

    /**
     * Re-anchors the node at the end of a drag, where the finger left it.
     *
     * On the tracked plane the last move hit landed on when there is one, so the model follows
     * the plane as ARCore refines it; otherwise on a plain world anchor at the node's current
     * pose. Never on an Instant Placement point: an approximate anchor rides the camera until
     * ARCore converges, which is the very drift a release must not reintroduce.
     *
     * @return `true` once the node holds its new anchor.
     */
    private fun anchorAtRelease(): Boolean {
        val plane = (lastMoveTrackable as? Plane)?.let { topPlane(it) }
        val decision = runCatching {
            dragReleaseAnchor(
                lastHitKind = when {
                    plane == null -> null
                    plane.isPoseInPolygon(pose) -> PlacementTrackableKind.PLANE_IN_POLYGON
                    else -> PlacementTrackableKind.PLANE_OUT_OF_POLYGON
                },
                lastHitTracking = plane?.trackingState == TrackingState.TRACKING,
                cameraTracking = cameraTrackingState == TrackingState.TRACKING,
            )
        }.getOrDefault(DragReleaseAnchor.WAIT)
        val newAnchor = when (decision) {
            DragReleaseAnchor.PLANE ->
                runCatching { plane?.createAnchor(pose) }.getOrNull() ?: createAnchor()
            DragReleaseAnchor.WORLD_POSE -> createAnchor()
            DragReleaseAnchor.WAIT -> null
        } ?: return false
        anchor = newAnchor
        isMoving = false
        ownNodePlacement?.onMoveEnd(this, hasMoved = lastMoveTrackable != null, plane)
        lastMoveTrackable = null
        return true
    }

    override fun destroy() {
        // Once only (#4026): `Anchor.detach()` is a native call through its session, and a
        // second destroy() — a parent node tearing down its children after the composable
        // already did — can come after that session was closed.
        if (isDestroyed) return
        val isShared = declaredNodes.remove(this) && declaredNodes.any { it.anchor == anchor }
        val isKept = ownNodePlacement?.onDestroy(this) == true
        if (isShared || isKept) {
            instantPlacement = null
        } else {
            detachAnchor()
        }

        super.destroy()
    }
}

/**
 * The live nodes that come from a composable, see [declared]. Held weakly: a composition can be
 * abandoned before it owns the node it built.
 */
private val declaredNodes: MutableSet<AnchorNode> = Collections.newSetFromMap(WeakHashMap())

/**
 * Marks a node as built by a composable. When two of them hold one anchor, the first to leave
 * does not detach it: the last one does.
 *
 * It happens when a drag ends under `key(anchor)`: `onAnchorChanged` puts the anchor the drag made
 * in the state, a new composable takes it, and the old one leaves holding it too.
 */
internal fun <T : AnchorNode> T.declared(): T = also { declaredNodes += it }

/** A plane ARCore merged into a bigger one hands its anchors to that one. */
private tailrec fun topPlane(plane: Plane): Plane {
    val parent = plane.subsumedBy ?: return plane
    return topPlane(parent)
}

/** What [AnchorNode] re-anchors on when a drag ends. */
internal enum class DragReleaseAnchor {
    /** The tracked plane under the node: the anchor follows the plane as ARCore refines it. */
    PLANE,

    /** A plain world anchor at the node's pose at release: the model stays where it was left. */
    WORLD_POSE,

    /** The camera is not tracking, so no anchor can be made: hold the pose and try next frame. */
    WAIT,
}

/**
 * The anchor a released drag gets — the pure core of `AnchorNode.anchorAtRelease`.
 *
 * There is deliberately no Instant Placement outcome: whatever the drag landed on, an
 * [PlacementTrackableKind.INSTANT_PLACEMENT] hit included, the result is never an approximate
 * anchor that would follow the camera until ARCore reaches full tracking.
 *
 * @param lastHitKind     What the last accepted move hit landed on, `null` when none did.
 * @param lastHitTracking Whether that trackable is still `TRACKING` at release.
 * @param cameraTracking  Whether the camera is `TRACKING`; no anchor can be made otherwise.
 */
internal fun dragReleaseAnchor(
    lastHitKind: PlacementTrackableKind?,
    lastHitTracking: Boolean,
    cameraTracking: Boolean,
): DragReleaseAnchor = when {
    !cameraTracking -> DragReleaseAnchor.WAIT
    lastHitKind == PlacementTrackableKind.PLANE_IN_POLYGON && lastHitTracking -> DragReleaseAnchor.PLANE
    else -> DragReleaseAnchor.WORLD_POSE
}
