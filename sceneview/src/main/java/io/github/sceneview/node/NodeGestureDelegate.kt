package io.github.sceneview.node

import android.view.GestureDetector
import android.view.GestureDetector.OnContextClickListener
import android.view.GestureDetector.OnDoubleTapListener
import android.view.MotionEvent
import dev.romainguy.kotlin.math.Float2
import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.Quaternion
import dev.romainguy.kotlin.math.degrees
import io.github.sceneview.collision.HitResult
import io.github.sceneview.gesture.MoveGestureDetector
import io.github.sceneview.gesture.NodeEditingKind
import io.github.sceneview.gesture.NodeEditingListener
import io.github.sceneview.gesture.RotateGestureDetector
import io.github.sceneview.gesture.ScaleGestureDetector
import io.github.sceneview.gesture.evaluateScaleEdit
import io.github.sceneview.gesture.quaternionYawDegrees
import io.github.sceneview.math.Position
import kotlin.math.pow
import kotlin.reflect.KProperty1

/**
 * Handles all gesture detection and callback logic for a [Node].
 *
 * This delegate implements all Android gesture listener interfaces and manages the
 * per-node gesture callback lambdas. It is responsible for:
 * - Touch event forwarding via [onTouchEvent]
 * - Standard gesture detection (tap, double-tap, fling, long-press, scroll)
 * - Move/rotate/scale editing gestures with parent delegation
 * - Editing state tracking via [editingTransforms]
 *
 * @param node The owning [Node] whose transforms and collision system are used.
 */
class NodeGestureDelegate(
    internal val node: Node
) : GestureDetector.OnGestureListener,
    OnDoubleTapListener,
    OnContextClickListener,
    MoveGestureDetector.OnMoveListener,
    RotateGestureDetector.OnRotateListener,
    ScaleGestureDetector.OnScaleListener {

    // ── Callback lambdas ──────────────────────────────────────────────────────────────────────────

    /** Called on raw touch events. Return `true` to consume the event. */
    var onTouch: ((e: MotionEvent, hitResult: HitResult) -> Boolean)? = null
    /** Called when a touch-down event is detected. */
    var onDown: ((e: MotionEvent) -> Boolean)? = null
    /** Called when a touch-down event has occurred but no tap or scroll yet. */
    var onShowPress: ((e: MotionEvent) -> Unit)? = null
    /** Called when a single tap up (finger lifted) is detected. */
    var onSingleTapUp: ((e: MotionEvent) -> Boolean)? = null
    /** Called during a scroll gesture with the scroll distance. */
    var onScroll: ((e1: MotionEvent?, e2: MotionEvent, distance: Float2) -> Boolean)? = null
    /** Called when a long-press gesture is detected. */
    var onLongPress: ((e: MotionEvent) -> Unit)? = null
    /** Called when a fling gesture is detected with the fling velocity. */
    var onFling: ((e1: MotionEvent?, e2: MotionEvent, velocity: Float2) -> Boolean)? = null
    /** Called when a single tap is confirmed (no second tap followed). */
    var onSingleTapConfirmed: ((e: MotionEvent) -> Boolean)? = null
    /** Called when a double-tap gesture is detected. */
    var onDoubleTap: ((e: MotionEvent) -> Boolean)? = null
    /** Called for events within a double-tap gesture (down, move, up). */
    var onDoubleTapEvent: ((e: MotionEvent) -> Boolean)? = null
    /** Called when a context click (e.g. mouse right-click) is detected. */
    var onContextClick: ((e: MotionEvent) -> Boolean)? = null
    /** Called when a move (drag) editing gesture begins. */
    var onMoveBegin: ((detector: MoveGestureDetector, e: MotionEvent) -> Boolean)? = null
    /** Called during a move editing gesture with the new world position. */
    var onMove: ((detector: MoveGestureDetector, e: MotionEvent, worldPosition: Position) -> Boolean)? =
        null
    /** Called when a move editing gesture ends. */
    var onMoveEnd: ((detector: MoveGestureDetector, e: MotionEvent) -> Unit)? = null
    /** Called when a rotation editing gesture begins. */
    var onRotateBegin: ((detector: RotateGestureDetector, e: MotionEvent) -> Boolean)? = null
    /** Called during a rotation editing gesture with the rotation delta. */
    var onRotate: ((detector: RotateGestureDetector, e: MotionEvent, rotationDelta: Quaternion) -> Boolean)? =
        null
    /** Called when a rotation editing gesture ends. */
    var onRotateEnd: ((detector: RotateGestureDetector, e: MotionEvent) -> Unit)? = null
    /** Called when a pinch-to-scale editing gesture begins. */
    var onScaleBegin: ((detector: ScaleGestureDetector, e: MotionEvent) -> Boolean)? = null
    /** Called during a pinch-to-scale editing gesture with the scale factor. */
    var onScale: ((detector: ScaleGestureDetector, e: MotionEvent, scaleFactor: Float) -> Boolean)? =
        null
    /** Called when a pinch-to-scale editing gesture ends. */
    var onScaleEnd: ((detector: ScaleGestureDetector, e: MotionEvent) -> Unit)? = null

    /** Called whenever the set of actively-edited transform properties changes. */
    var onEditingChanged: ((editingTransforms: Set<KProperty1<Node, Any>?>) -> Unit)? = null

    /**
     * Multi-consumer observers of editing gestures — see [NodeEditingListener].
     *
     * Unlike the single-slot lambdas above, any number of listeners can be attached
     * without clobbering each other or the app's own callbacks. Managed through
     * [Node.addEditingListener] / [Node.removeEditingListener]; iterated on a snapshot
     * copy so a listener may remove itself from its own callback.
     */
    internal val editingListeners = mutableListOf<NodeEditingListener>()

    internal inline fun notifyEditingListeners(block: NodeEditingListener.() -> Unit) {
        if (editingListeners.isNotEmpty()) editingListeners.toList().forEach(block)
    }

    /**
     * The gesture kinds this delegate actually claimed at `Begin`.
     *
     * `Begin` bubbles to the parent both when the transform flag is off AND when the
     * node's own callback lambda vetoes, but the flag alone cannot tell the two apart at
     * `End` — an editable node whose lambda vetoed would end a gesture the parent is
     * running, leaving the parent with a `Begin` that never gets its `End`. Routing
     * `End` on what was claimed keeps the two sides symmetric.
     */
    private val claimedKinds = mutableSetOf<NodeEditingKind>()

    /**
     * The parent a `Begin` this delegate did not claim was bubbled to, when that parent
     * accepted it. A `Node` subclass may accept by overriding `onMoveBegin` (or rotate/scale)
     * without going through its own delegate — `AutoPlacementScene`'s anchor does — so
     * [claimedKinds] alone would lose that owner, and with it the edit's inertia.
     */
    private val bubbledOwners = mutableMapOf<NodeEditingKind, Node>()

    /** The node in this chain that accepted [kind], if the corresponding edit is still open. */
    internal fun claimedNode(kind: NodeEditingKind): Node? =
        if (kind in claimedKinds) {
            node
        } else {
            bubbledOwners[kind]?.let { it.gestureDelegate.claimedNode(kind) ?: it }
        }

    /**
     * Opens [kind] on this node when it [claimed] the gesture, or lets the parent decide.
     * [bubble] calls the parent's own method, so that an override of it runs.
     */
    private inline fun beginEdit(
        kind: NodeEditingKind,
        claimed: Boolean,
        bubble: (parent: Node) -> Boolean
    ): Boolean {
        if (claimed) {
            claimedKinds += kind
            notifyEditingListeners { onEditingBegin(node, kind) }
            return true
        }
        val owner = node.parent?.takeIf(bubble)
        if (owner != null) bubbledOwners[kind] = owner else bubbledOwners -= kind
        return owner != null
    }

    /** Closes [kind] where [beginEdit] opened it: on this node, or up the parent chain. */
    private inline fun endEdit(
        kind: NodeEditingKind,
        edited: KProperty1<Node, Any>,
        bubble: (parent: Node) -> Unit
    ) {
        if (claimedKinds.remove(kind)) {
            editingTransforms = editingTransforms - edited
            notifyEditingListeners { onEditingEnd(node, kind) }
        } else {
            // The parent that took the Begin: a node replaced since then has no parent any more.
            (bubbledOwners.remove(kind) ?: node.parent)?.let(bubble)
        }
    }

    /** The set of [Node] transform properties currently being edited by a gesture. */
    var editingTransforms = setOf<KProperty1<Node, Any>>()
        set(value) {
            if (field != value) {
                field = value
                onEditingChanged?.invoke(value)
            }
        }

    // ---- Touch event ----

    fun onTouchEvent(e: MotionEvent, hitResult: HitResult) =
        onTouch?.invoke(e, hitResult) ?: false

    // ---- GestureDetector.OnGestureListener ----

    override fun onDown(e: MotionEvent) = onDown?.invoke(e) ?: false

    override fun onShowPress(e: MotionEvent) {
        onShowPress?.invoke(e)
    }

    override fun onSingleTapUp(e: MotionEvent) = onSingleTapUp?.invoke(e) ?: false

    override fun onScroll(
        e1: MotionEvent?,
        e2: MotionEvent,
        distanceX: Float,
        distanceY: Float
    ) = onScroll?.invoke(e1, e2, Float2(distanceX, distanceY)) ?: false

    override fun onLongPress(e: MotionEvent) {
        onLongPress?.invoke(e)
    }

    override fun onFling(
        e1: MotionEvent?,
        e2: MotionEvent,
        velocityX: Float,
        velocityY: Float
    ) = onFling?.invoke(e1, e2, Float2(velocityX, velocityY)) ?: false

    // ---- OnDoubleTapListener ----

    override fun onSingleTapConfirmed(e: MotionEvent) = onSingleTapConfirmed?.invoke(e) ?: false
    override fun onDoubleTap(e: MotionEvent) = onDoubleTap?.invoke(e) ?: false
    override fun onDoubleTapEvent(e: MotionEvent) = onDoubleTapEvent?.invoke(e) ?: false

    // ---- OnContextClickListener ----

    override fun onContextClick(e: MotionEvent) = onContextClick?.invoke(e) ?: false

    // ---- MoveGestureDetector.OnMoveListener ----

    override fun onMoveBegin(detector: MoveGestureDetector, e: MotionEvent): Boolean {
        val claimed = node.isPositionEditable && onMoveBegin?.invoke(detector, e) != false
        if (claimed) editingTransforms = editingTransforms + Node::position
        return beginEdit(NodeEditingKind.Move, claimed) { it.onMoveBegin(detector, e) }
    }

    override fun onMove(detector: MoveGestureDetector, e: MotionEvent): Boolean {
        return if (node.isPositionEditable) {
            // Find the hit test location in the parent to place the child at the
            // corresponding location
            node.collisionSystem?.hitTest(e)?.firstOrNull { it.node == node.parent }?.let {
                // Dispatch through the node so an overridden Node.onMove(detector, e,
                // worldPosition) actually runs (sceneview/sceneview#3739) — calling this
                // delegate's own 3-arg onMove directly would bypass it.
                node.onMove(detector, e, it.getWorldPosition())
            } ?: false
        } else {
            // Delegate to parent via its virtual method to preserve polymorphic overrides
            node.parent?.onMove(detector, e) ?: false
        }
    }

    fun onMove(
        detector: MoveGestureDetector,
        e: MotionEvent,
        worldPosition: Position
    ): Boolean {
        if (onMove?.invoke(detector, e, worldPosition) == false) return false
        node.worldPosition = worldPosition
        notifyEditingListeners { onPositionEdited(node, worldPosition) }
        return true
    }

    override fun onMoveEnd(detector: MoveGestureDetector, e: MotionEvent) {
        endEdit(NodeEditingKind.Move, Node::position) { it.onMoveEnd(detector, e) }
    }

    // ---- RotateGestureDetector.OnRotateListener ----

    override fun onRotateBegin(detector: RotateGestureDetector, e: MotionEvent): Boolean {
        val claimed = node.isRotationEditable && onRotateBegin?.invoke(detector, e) != false
        if (claimed) editingTransforms = editingTransforms + Node::quaternion
        return beginEdit(NodeEditingKind.Rotate, claimed) { it.onRotateBegin(detector, e) }
    }

    override fun onRotate(detector: RotateGestureDetector, e: MotionEvent): Boolean {
        return if (node.isRotationEditable) {
            val deltaRadians = detector.currentAngle - detector.lastAngle
            onRotate(
                detector, e,
                // Y_AXIS is a shared read-only constant: Quaternion.fromAxisAngle only reads it
                // (it returns a fresh Quaternion), so it is never retained or mutated — safe to
                // hoist out of this per-rotate-event path (#2328 SV9).
                rotationDelta = Quaternion.fromAxisAngle(Y_AXIS, degrees(-deltaRadians))
            )
        } else {
            node.parent?.onRotate(detector, e) ?: false
        }
    }

    fun onRotate(
        detector: RotateGestureDetector,
        e: MotionEvent,
        rotationDelta: Quaternion
    ): Boolean {
        if (onRotate?.invoke(detector, e, rotationDelta) == false) return false
        node.quaternion *= rotationDelta
        notifyEditingListeners {
            onRotationEdited(node, quaternionYawDegrees(rotationDelta))
        }
        return true
    }

    override fun onRotateEnd(detector: RotateGestureDetector, e: MotionEvent) {
        endEdit(NodeEditingKind.Rotate, Node::quaternion) { it.onRotateEnd(detector, e) }
    }

    // ---- ScaleGestureDetector.OnScaleListener ----

    /** What the fingers did past [Node.editableScaleRange], for the node to wait until they are back. */
    private var refusedScale = 1f

    override fun onScaleBegin(detector: ScaleGestureDetector, e: MotionEvent): Boolean {
        refusedScale = 1f
        // Note: `editingTransforms` only gains Node::scale on the first onScale delta,
        // but feedback UIs want the badge up as soon as the pinch is recognized.
        val claimed = node.isScaleEditable && onScaleBegin?.invoke(detector, e) != false
        return beginEdit(NodeEditingKind.Scale, claimed) { it.onScaleBegin(detector, e) }
    }

    override fun onScale(detector: ScaleGestureDetector, e: MotionEvent): Boolean {
        return if (node.isScaleEditable) {
            editingTransforms = editingTransforms + Node::scale
            // Dispatch through the node so an overridden Node.onScale(detector, e, scaleFactor)
            // actually runs (sceneview/sceneview#3739) — calling this delegate's own 3-arg
            // onScale directly would bypass it.
            node.onScale(detector, e, detector.scaleFactor)
        } else {
            node.parent?.onScale(detector, e) ?: false
        }
    }

    fun onScale(detector: ScaleGestureDetector, e: MotionEvent, scaleFactor: Float): Boolean {
        if (onScale?.invoke(detector, e, scaleFactor) == false) return false
        // A power, not a share of the step: the size depends on where the fingers are, not on how
        // many events brought them there.
        val factor = refusedScale * scaleFactor.pow(node.scaleGestureSensitivity)
        val edit = evaluateScaleEdit(node.scale, factor, node.editableScaleRange)
        if (edit.applied) node.scale = edit.scale
        refusedScale = if (edit.applied) 1f else factor
        // Rejected updates are reported too: the range gate silently freezes the node
        // and feedback UIs need `edit.limit` to show why.
        notifyEditingListeners { onScaleEdited(node, edit) }
        return edit.applied
    }

    override fun onScaleEnd(detector: ScaleGestureDetector, e: MotionEvent) {
        endEdit(NodeEditingKind.Scale, Node::scale) { it.onScaleEnd(detector, e) }
    }

    private companion object {
        /**
         * The local +Y axis used for two-finger twists. Hoisted
         * to a shared read-only constant so [onRotate] no longer allocates a fresh `Float3` on
         * every rotate event (#2328 SV9). It is treated as read-only — [Quaternion.fromAxisAngle]
         * only reads the axis (it returns a fresh [Quaternion]) and no code path here mutates it,
         * so sharing one instance is safe.
         */
        private val Y_AXIS = Float3(y = 1.0f)
    }
}
