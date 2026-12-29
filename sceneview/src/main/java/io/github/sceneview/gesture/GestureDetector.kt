package io.github.sceneview.gesture

import android.content.Context
import android.os.Build
import android.util.TypedValue
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.annotation.RestrictTo
import dev.romainguy.kotlin.math.Float2
import io.github.sceneview.collision.CollisionSystem
import io.github.sceneview.collision.HeldAim
import io.github.sceneview.collision.HitResult
import io.github.sceneview.isValid
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.Node
import io.github.sceneview.node.notifyEditingPressed
import io.github.sceneview.node.notifyEditingReleased

/**
 * Detects various gestures and events using the supplied {@link MotionEvent}s.
 *
 * The gesture listener callback will notify users when a particular motion event has occurred.
 * This class should only be used with [MotionEvent]s reported via touch (don't use for trackball
 * events).
 *
 * Responds to Android touch events with listeners.
 */
open class GestureDetector(context: Context, var listener: OnGestureListener?) {
    interface OnGestureListener {
        fun onDown(e: MotionEvent, node: Node?)
        fun onShowPress(e: MotionEvent, node: Node?)
        fun onSingleTapUp(e: MotionEvent, node: Node?)
        fun onScroll(e1: MotionEvent?, e2: MotionEvent, node: Node?, distance: Float2)
        fun onLongPress(e: MotionEvent, node: Node?)
        fun onFling(e1: MotionEvent?, e2: MotionEvent, node: Node?, velocity: Float2)
        fun onSingleTapConfirmed(e: MotionEvent, node: Node?)
        fun onDoubleTap(e: MotionEvent, node: Node?)
        fun onDoubleTapEvent(e: MotionEvent, node: Node?)
        fun onContextClick(e: MotionEvent, node: Node?)
        fun onMoveBegin(detector: MoveGestureDetector, e: MotionEvent, node: Node?)
        fun onMove(detector: MoveGestureDetector, e: MotionEvent, node: Node?)
        fun onMoveEnd(detector: MoveGestureDetector, e: MotionEvent, node: Node?)
        fun onRotateBegin(detector: RotateGestureDetector, e: MotionEvent, node: Node?)
        fun onRotate(detector: RotateGestureDetector, e: MotionEvent, node: Node?)
        fun onRotateEnd(detector: RotateGestureDetector, e: MotionEvent, node: Node?)
        fun onScaleBegin(detector: ScaleGestureDetector, e: MotionEvent, node: Node?)
        fun onScale(detector: ScaleGestureDetector, e: MotionEvent, node: Node?)
        fun onScaleEnd(detector: ScaleGestureDetector, e: MotionEvent, node: Node?)
    }

    open class SimpleOnGestureListener : OnGestureListener {
        override fun onDown(e: MotionEvent, node: Node?) {}
        override fun onShowPress(e: MotionEvent, node: Node?) {}
        override fun onSingleTapUp(e: MotionEvent, node: Node?) {}
        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, node: Node?, distance: Float2) {}
        override fun onLongPress(e: MotionEvent, node: Node?) {}
        override fun onFling(e1: MotionEvent?, e2: MotionEvent, node: Node?, velocity: Float2) {}
        override fun onSingleTapConfirmed(e: MotionEvent, node: Node?) {}
        override fun onDoubleTap(e: MotionEvent, node: Node?) {}
        override fun onDoubleTapEvent(e: MotionEvent, node: Node?) {}
        override fun onContextClick(e: MotionEvent, node: Node?) {}
        override fun onMoveBegin(detector: MoveGestureDetector, e: MotionEvent, node: Node?) {}
        override fun onMove(detector: MoveGestureDetector, e: MotionEvent, node: Node?) {}
        override fun onMoveEnd(detector: MoveGestureDetector, e: MotionEvent, node: Node?) {}
        override fun onRotateBegin(detector: RotateGestureDetector, e: MotionEvent, node: Node?) {}
        override fun onRotate(detector: RotateGestureDetector, e: MotionEvent, node: Node?) {}
        override fun onRotateEnd(detector: RotateGestureDetector, e: MotionEvent, node: Node?) {}
        override fun onScaleBegin(detector: ScaleGestureDetector, e: MotionEvent, node: Node?) {}
        override fun onScale(detector: ScaleGestureDetector, e: MotionEvent, node: Node?) {}
        override fun onScaleEnd(detector: ScaleGestureDetector, e: MotionEvent, node: Node?) {}
    }

    var touchedNode: Node? = null

    /**
     * SDK-internal double-tap hook, invoked just **before** [listener]'s `onDoubleTap`.
     *
     * `SceneView` wires this to the camera gesture detector so the built-in double-tap-to-zoom
     * (#3608) rides the one double-tap recogniser the scene already has. Keeping it separate from
     * [listener] is the whole point: a consumer that supplies its own `onGestureListener` replaces
     * [listener] wholesale, and the camera must not lose its zoom because of it. Both run, in this
     * order, on every double-tap.
     */
    internal var onDoubleTapCamera: ((MotionEvent) -> Unit)? = null

    private var lastTouchEvent: MotionEvent? = null

    /**
     * The node a drag, twist or pinch edits when it begins on empty space, `null` to leave such a
     * gesture to [listener] alone. `AutoPlacementScene` points it at the placed object, so one
     * finger drags it and two fingers turn and scale it from anywhere on screen, as AR Quick Look
     * and model-viewer do. Taps keep their empty-space meaning.
     *
     * Library plumbing between the gesture detector and the AR placement scene.
     */
    @get:RestrictTo(RestrictTo.Scope.LIBRARY_GROUP_PREFIX)
    @set:RestrictTo(RestrictTo.Scope.LIBRARY_GROUP_PREFIX)
    var emptySpaceEditTarget: (() -> Node?)? = null

    /**
     * Where the part a finger lands on is looked for, for [ModelNode.onPartTap][io.github.sceneview.node.ModelNode.onPartTap].
     *
     * Library plumbing between the gesture detector and the scenes.
     */
    @get:RestrictTo(RestrictTo.Scope.LIBRARY_GROUP_PREFIX)
    @set:RestrictTo(RestrictTo.Scope.LIBRARY_GROUP_PREFIX)
    var collisionSystem: CollisionSystem? = null

    /** Set by both scenes. A standalone detector has no stream owner. */
    internal var streamOwner: TouchStreamOwner? = null

    private fun editTarget(): Node? {
        val owner = streamOwner ?: return touchedNode ?: emptySpaceEditTarget?.invoke()
        return owner.editTarget(touchedNode)
    }

    /** Drag / twist / pinch coasting after release — see [NodeEditingInertia]. */
    private val editingInertia = NodeEditingInertia { listener }

    /**
     * `true` while a node edit is still coasting after the finger lifted. The render loop keeps
     * ticking (and calling [advanceInertia]) for as long as this holds.
     *
     * Library plumbing between the gesture detector and the scene render loops.
     */
    @get:RestrictTo(RestrictTo.Scope.LIBRARY_GROUP_PREFIX)
    val isCoasting: Boolean get() = editingInertia.isCoasting

    /**
     * Where a drag coasts once the finger lifts — `ARSceneView` sets one so the coast travels in
     * world space; screen space when `null`. See [MoveCoastSpace].
     *
     * Library plumbing between the gesture detector and the scene render loops.
     */
    @get:RestrictTo(RestrictTo.Scope.LIBRARY_GROUP_PREFIX)
    @set:RestrictTo(RestrictTo.Scope.LIBRARY_GROUP_PREFIX)
    var moveCoastSpace: MoveCoastSpace?
        get() = editingInertia.space
        set(value) {
            editingInertia.space = value
        }

    /**
     * Advances every node edit still coasting by one frame of [deltaSeconds]. Called once per
     * frame by `SceneView` / `ARSceneView`; a no-op when nothing coasts.
     */
    @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP_PREFIX)
    fun advanceInertia(deltaSeconds: Float) {
        if (editingInertia.isCoasting) editingInertia.advance(deltaSeconds)
    }

    /** The scene and the gesture listener share a confirmation but can pick different colliders. */
    internal var onSceneTap: ((down: MotionEvent) -> (hit: HitResult?, isCurrent: () -> Boolean) -> Unit)? = null

    // A standalone detector has no lifecycle. Both scenes open a new session on each resume.
    // Never compare a touch with the clock: in a Compose test, touches carry a time of their own.
    internal class TapSession(val cameraRun: () -> Any? = { Unit })
    internal var tapSession: TapSession? = TapSession()

    // Picked as the finger lands: a model that moves has moved on by the time the tap is confirmed.
    internal class PendingSingleTap(
        val down: MotionEvent,
        val node: Node?,
        val sceneHit: HitResult?,
        val sceneTap: ((HitResult?, () -> Boolean) -> Unit)?,
        val part: HeldAim?,
        val collisionSystem: CollisionSystem?,
        val isCurrent: () -> Boolean,
    ) {
        val sceneHitSystem = sceneHit?.nodeOrNull?.collisionSystem
    }

    /** Capture before raw touch, node and gesture callbacks can change the scene. */
    internal fun captureTap(event: MotionEvent, hit: HitResult?, sceneHit: HitResult?): PendingSingleTap {
        val session = tapSession
        val run = session?.cameraRun?.invoke()
        // A Compose hotspot gets its click without sending a DOWN through this detector.
        // Check for that newer choice both at confirmation and after the triangles arrive.
        val hotspot = collisionSystem?.lastHotspotClick
        val down = MotionEvent.obtain(event)
        return PendingSingleTap(
            down, hit?.nodeOrNull,
            sceneHit?.let { HitResult().apply { set(it) } }, if (run != null) onSceneTap?.invoke(down) else null,
            if (run != null) collisionSystem?.tappedPart(event) else null,
            collisionSystem,
        ) {
            run != null && session === tapSession && run === session.cameraRun() &&
                hotspot === collisionSystem?.lastHotspotClick
        }
    }

    private var currentDown: PendingSingleTap? = null
    private var pendingSingleTap: PendingSingleTap? = null

    // A tap still held when the next one comes is dropped: two answers at once would undo each other.
    private var lastTap = 0

    private fun clearPendingSingleTap() {
        pendingSingleTap?.down?.recycle()
        pendingSingleTap = null
    }

    private fun dispatchSingleTapConfirmed(e: MotionEvent, pending: PendingSingleTap?) {
        val node = if (pending != null) pending.node else touchedNode
        node?.onSingleTapConfirmed(e)
        listener?.onSingleTapConfirmed(e, node)
        val isCurrent = pending?.isCurrent ?: return
        if (!isCurrent()) return
        // Android can confirm on UP after a held tap. Always use DOWN, even in that case.
        // A node removed during the timeout must never turn into a tap on the plane behind it.
        val hit = pending.sceneHit
        if (hit == null || hit.node.canReceiveTap(pending.sceneHitSystem)) {
            pending.sceneTap?.invoke(hit, isCurrent)
        }
        val tap = ++lastTap
        pending.part?.whenKnown { partHit ->
            // Reading triangles can finish after a pause, even if confirmation came before it.
            val node = partHit.part.node
            if (tap == lastTap && isCurrent() && node.collisionSystem === pending.collisionSystem) {
                node.onPartTap?.invoke(partHit)
            }
        }
    }

    // [system] is the one it was in at DOWN. A node taken out of the scene since has none.
    private fun Node.canReceiveTap(system: CollisionSystem?) = collisionSystem === system && !isDestroyed && engine.isValid && isVisible && isTouchable &&
        isHittable && (this !is ModelNode || !isModelDestroyed)

    private fun confirmPendingSingleTap() {
        val pending = pendingSingleTap ?: return
        pendingSingleTap = null
        try {
            dispatchSingleTapConfirmed(pending.down, pending)
        } finally {
            pending.down.recycle()
        }
    }

    private val gestureDetector = android.view.GestureDetector(context,
        object : android.view.GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = super.onDown(e).also {
                touchedNode?.onDown(e)
                listener?.onDown(e, touchedNode)
            }

            override fun onShowPress(e: MotionEvent) = super.onShowPress(e).also {
                touchedNode?.onShowPress(e)
                listener?.onShowPress(e, touchedNode)
            }

            override fun onSingleTapUp(e: MotionEvent) = super.onSingleTapUp(e).also {
                clearPendingSingleTap()
                pendingSingleTap = currentDown
                currentDown = null
                touchedNode?.onSingleTapUp(e)
                listener?.onSingleTapUp(e, touchedNode)
            }

            override fun onScroll(
                e1: MotionEvent?,
                e2: MotionEvent,
                distanceX: Float,
                distanceY: Float
            ) = super.onScroll(e1, e2, distanceX, distanceY).also {
                touchedNode?.onScroll(e1, e2, distanceX, distanceY)
                listener?.onScroll(e1, e2, touchedNode, Float2(distanceX, distanceY))
            }

            override fun onLongPress(e: MotionEvent) = super.onLongPress(e).also {
                touchedNode?.onLongPress(e)
                listener?.onLongPress(e, touchedNode)
            }

            override fun onFling(
                e1: MotionEvent?,
                e2: MotionEvent,
                velocityX: Float,
                velocityY: Float
            ) = super.onFling(e1, e2, velocityX, velocityY).also {
                touchedNode?.onFling(e1, e2, velocityX, velocityY)
                listener?.onFling(e1, e2, touchedNode, Float2(velocityX, velocityY))
            }

            override fun onSingleTapConfirmed(e: MotionEvent) = super.onSingleTapConfirmed(e).also {
                val pending = pendingSingleTap
                pendingSingleTap = null
                try {
                    dispatchSingleTapConfirmed(e, pending)
                } finally {
                    pending?.down?.recycle()
                }
            }

            override fun onDoubleTap(e: MotionEvent) = super.onDoubleTap(e).also {
                clearPendingSingleTap()
                onDoubleTapCamera?.invoke(lastTouchEvent ?: e)
                touchedNode?.onDoubleTap(e)
                listener?.onDoubleTap(e, touchedNode)
            }

            override fun onDoubleTapEvent(e: MotionEvent) = super.onDoubleTapEvent(e).also {
                touchedNode?.onDoubleTapEvent(e)
                listener?.onDoubleTapEvent(e, touchedNode)
            }

            override fun onContextClick(e: MotionEvent) = super.onContextClick(e).also {
                touchedNode?.onContextClick(e)
                listener?.onContextClick(e, touchedNode)
            }
        }
    )

    private val moveGestureDetector = MoveGestureDetector(context,
        object : MoveGestureDetector.SimpleOnMoveListener {
            // Pin the whole gesture to the node it began on. The node and an explicit
            // in-progress flag are stored separately (not `e to touchedNode`): dispatch must
            // keep firing at the listener when the gesture began on empty space (node == null),
            // and retaining the begin MotionEvent is both useless and unsafe — the framework
            // recycles it. The old code destructured the stored begin Pair with a binding named
            // `e`, SHADOWING the live `e` parameter — every onMove delivered the finger-DOWN
            // event, so AR drag re-hit-tested the same start pixel and nodes never moved (#2629).
            var moveBeginNode: Node? = null
            var moveInProgress = false

            override fun onMoveBegin(detector: MoveGestureDetector, e: MotionEvent) =
                super.onMoveBegin(detector, e).also {
                    val target = editTarget()
                    moveBeginNode = target
                    moveInProgress = true
                    // Finish any coast first: its deferred `…End` must not close the new edit.
                    editingInertia.onMoveBegin(e)
                    val accepted = target?.onMoveBegin(detector, e) == true
                    // An overridden begin handler accepts without its delegate: own it then.
                    editingInertia.moveOwner = (
                        target?.gestureDelegate?.claimedNode(NodeEditingKind.Move) ?: target
                        ).takeIf { accepted }
                    listener?.onMoveBegin(detector, e, target)
                }

            override fun onMove(detector: MoveGestureDetector, e: MotionEvent) =
                super.onMove(detector, e).also {
                    if (moveInProgress && moveBeginNode?.isDestroyed != true) {
                        editingInertia.onMoveSample(e)
                        moveBeginNode?.onMove(detector, e)
                        listener?.onMove(detector, e, moveBeginNode)
                    }
                }

            override fun onMoveEnd(detector: MoveGestureDetector, e: MotionEvent) =
                super.onMoveEnd(detector, e).also {
                    // A coasting drag ends later, once the node is at rest.
                    if (moveInProgress &&
                        !editingInertia.onMoveEnd(detector, e, moveBeginNode)
                    ) {
                        moveBeginNode?.onMoveEnd(detector, e)
                        listener?.onMoveEnd(detector, e, moveBeginNode)
                    }
                    moveBeginNode = null
                    moveInProgress = false
                }
        }
    )

    private val rotateGestureDetector = RotateGestureDetector(context,
        object : RotateGestureDetector.SimpleOnRotateListener {
            // Same live-event contract as the move listener above (#2629).
            var rotateBeginNode: Node? = null
            var rotateInProgress = false

            override fun onRotateBegin(detector: RotateGestureDetector, e: MotionEvent) =
                super.onRotateBegin(detector, e).also {
                    val target = editTarget()
                    rotateBeginNode = target
                    rotateInProgress = true
                    // Finish any coast first: its deferred `…End` must not close the new edit.
                    editingInertia.onRotateBegin(e)
                    val accepted = target?.onRotateBegin(detector, e) == true
                    // An overridden begin handler accepts without its delegate: own it then.
                    editingInertia.rotateOwner = (
                        target?.gestureDelegate?.claimedNode(NodeEditingKind.Rotate) ?: target
                        ).takeIf { accepted }
                    listener?.onRotateBegin(detector, e, target)
                }

            override fun onRotate(detector: RotateGestureDetector, e: MotionEvent) =
                super.onRotate(detector, e).also {
                    if (rotateInProgress && rotateBeginNode?.isDestroyed != true) {
                        editingInertia.onRotateSample(detector, e)
                        rotateBeginNode?.onRotate(detector, e)
                        listener?.onRotate(detector, e, rotateBeginNode)
                    }
                }

            override fun onRotateEnd(detector: RotateGestureDetector, e: MotionEvent) {
                if (rotateInProgress &&
                    !editingInertia.onRotateEnd(detector, e, rotateBeginNode)
                ) {
                    rotateBeginNode?.onRotateEnd(detector, e)
                    listener?.onRotateEnd(detector, e, rotateBeginNode)
                }
                rotateBeginNode = null
                rotateInProgress = false
            }
        })

    private val scaleGestureDetector = PinchDetector(context,
        object : ScaleGestureDetector.SimpleOnScaleListener {
            // Same live-event contract as the move listener above (#2629).
            var scaleBeginNode: Node? = null
            var scaleInProgress = false

            override fun onScaleBegin(detector: ScaleGestureDetector, e: MotionEvent) =
                super.onScaleBegin(detector, e).also {
                    val target = editTarget()
                    scaleBeginNode = target
                    scaleInProgress = true
                    // Finish any coast first: its deferred `…End` must not close the new edit.
                    editingInertia.onScaleBegin()
                    val accepted = target?.onScaleBegin(detector, e) == true
                    // An overridden begin handler accepts without its delegate: own it then.
                    editingInertia.scaleOwner = (
                        target?.gestureDelegate?.claimedNode(NodeEditingKind.Scale) ?: target
                        ).takeIf { accepted }
                    listener?.onScaleBegin(detector, e, target)
                }

            // `true`: the step is taken, the next one starts from here. `false` would hand over the
            // whole pinch again at every event, multiplied into what the last one did.
            override fun onScale(detector: ScaleGestureDetector, e: MotionEvent): Boolean {
                if (scaleInProgress && scaleBeginNode?.isDestroyed != true) {
                    editingInertia.onScaleSample(detector, e)
                    scaleBeginNode?.onScale(detector, e)
                    listener?.onScale(detector, e, scaleBeginNode)
                }
                return true
            }

            override fun onScaleEnd(detector: ScaleGestureDetector, e: MotionEvent) {
                if (scaleInProgress &&
                    !editingInertia.onScaleEnd(detector, e, scaleBeginNode)
                ) {
                    scaleBeginNode?.onScaleEnd(detector, e)
                    listener?.onScaleEnd(detector, e, scaleBeginNode)
                }
                scaleBeginNode = null
                scaleInProgress = false
            }
        }
    )

    /**
     * Begins a pinch where the fingers pass Android's thresholds. Android begins it where they are
     * when it recognizes it: on a busy screen most of the pinch is behind them.
     */
    private class PinchDetector(context: Context, listener: OnScaleListener) :
        ScaleGestureDetector(context, listener) {
        /** What Android's own detector waits for: a change of the span, and fingers far enough apart. */
        private val spanSlop = 2f * ViewConfiguration.get(context).scaledTouchSlop
        private val minSpan = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ViewConfiguration.get(context).scaledMinimumScalingSpan.toFloat()
        } else {
            TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_MM, 27f, context.resources.displayMetrics)
        }
        private var landingSpan = 0f
        private var isFirstStep = false

        override fun onTouchEvent(event: MotionEvent): Boolean {
            val wasInProgress = isInProgress
            isFirstStep = !wasInProgress && event.pointerCount > 1
            return super.onTouchEvent(event).also {
                isFirstStep = false
                if (event.actionMasked != MotionEvent.ACTION_MOVE || wasInProgress && !isInProgress) {
                    landingSpan = currentSpan
                }
            }
        }

        override fun getScaleFactor(): Float {
            // Without a landing, the app kept the event of the second finger: no way to catch up.
            // Under the minimum, it began with a double tap, which Android measures in another way.
            if (!isFirstStep || !isInProgress || landingSpan == 0f || currentSpan < minSpan) {
                return super.getScaleFactor()
            }
            val isSpreading = currentSpan > landingSpan
            return currentSpan / if (isSpreading) maxOf(landingSpan + spanSlop, minSpan) else landingSpan - spanSlop
        }
    }

    /**
     * The editable node currently held down, so its press can be released on UP/CANCEL
     * even when the finger has since travelled off it.
     */
    private var pressedNode: Node? = null

    fun onTouchEvent(event: MotionEvent, hitResult: HitResult?) =
        onTouchEvent(event, hitResult, if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            captureTap(event, hitResult, hitResult.takeIf { onSceneTap != null })
        } else null)

    internal fun onTouchEvent(event: MotionEvent, hitResult: HitResult?, tap: PendingSingleTap?) {
        lastTouchEvent = event
        touchedNode = hitResult?.node

        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            // A finger on the screen stops whatever is still coasting from the last edit.
            editingInertia.stopAll()
            currentDown?.down?.recycle()
            currentDown = tap
        }

        // Press/release is dispatched ahead of gesture recognition: the sub-detectors only
        // report a Begin once their threshold is crossed, which is far too late for
        // on-model feedback to acknowledge the touch (#3357).
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // Editing gestures bubble to the first editable ancestor (see
                // NodeGestureDelegate's parent delegation), so the press does too.
                val node = hitResult?.node?.editedNode
                if (node !== pressedNode) {
                    pressedNode?.gestureDelegate?.notifyEditingReleased()
                    pressedNode = node
                    node?.gestureDelegate?.notifyEditingPressed()
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                pressedNode?.gestureDelegate?.notifyEditingReleased()
                pressedNode = null
            }
        }

        gestureDetector.onTouchEvent(event)
        moveGestureDetector.onTouchEvent(event)
        rotateGestureDetector.onTouchEvent(event)
        scaleGestureDetector.onTouchEvent(event)
        // An edit the previous stream left open has just been ended by this DOWN: it is not a
        // release, nothing coasts under the new finger.
        if (event.actionMasked == MotionEvent.ACTION_DOWN) editingInertia.stopAll()

        if (event.actionMasked == MotionEvent.ACTION_UP ||
            event.actionMasked == MotionEvent.ACTION_CANCEL
        ) {
            currentDown?.down?.recycle()
            currentDown = null
            if (event.actionMasked == MotionEvent.ACTION_CANCEL) clearPendingSingleTap()
        }
    }

    /**
     * Starts recognition on a stream that is already a drag: one a node captured on its `DOWN` and
     * handed back past the touch slop (#4033). [down] is the `DOWN` the scene never saw, replayed
     * at the current pointer.
     *
     * The move / rotate / scale detectors and the editing press take it as a plain `DOWN`. The
     * platform tap detector must not: fed a `DOWN` here it would report a tap on the release of a
     * short drag (the pointer barely travels from the replayed point), an immediate long press
     * (the stream's original down time is already past the timeout) and, right after an earlier
     * tap, a double tap that zooms the camera. Before cancelling the detector, any legitimate tap
     * still awaiting confirmation is delivered: hand-back proves this drag cannot be its second
     * tap. The second `CANCEL` then drops the tap region and long-press / tap timers armed by the
     * replayed `DOWN`, while keeping that `DOWN` as the origin of `onScroll` / `onFling`.
     */
    internal fun onHandedBackDown(down: MotionEvent, hitResult: HitResult?) {
        confirmPendingSingleTap()
        val cancel = MotionEvent.obtain(down)
        try {
            cancel.action = MotionEvent.ACTION_CANCEL
            gestureDetector.onTouchEvent(cancel)
            onTouchEvent(down, hitResult)
            gestureDetector.onTouchEvent(cancel)
        } finally {
            cancel.recycle()
        }
    }
}
