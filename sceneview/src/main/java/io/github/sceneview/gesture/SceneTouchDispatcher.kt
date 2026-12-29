package io.github.sceneview.gesture

import android.view.MotionEvent
import androidx.annotation.RestrictTo
import io.github.sceneview.collision.HitResult
import io.github.sceneview.node.Node

/** One per surface listener. AR has no orbit camera. A 3D scene can swap its manipulator at any time. */
internal class SceneTouchDispatcher(
    private val gestures: GestureDetector,
    private val hitTest: (MotionEvent) -> List<HitResult>,
    private val onTouchEvent: (MotionEvent, HitResult?) -> Boolean,
    private val camera: (() -> CameraGestureDetector?)?,
) : (MotionEvent) -> Unit {
    private val owner = TouchStreamOwner(isAr = camera == null)
    private var captured: Node? = null
    private var detecting = false

    init {
        gestures.streamOwner = owner
        gestures.onDoubleTapCamera = { if (owner.node == null) camera?.invoke()?.onDoubleTap(it) }
    }

    override fun invoke(event: MotionEvent) {
        val down = event.actionMasked == MotionEvent.ACTION_DOWN
        val end = event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL
        val hits = hitTest(event)
        val hit = hits.firstOrNull { it.node.isTouchable }
        // Keep invisible touch areas for raw events, node callbacks and gesture listeners.
        // Pick the scene target from the same ray before any of those callbacks can change it.
        val sceneHit = if (down && gestures.onSceneTap != null) {
            hits.firstOrNull { it.node.isTouchable && it.node.isVisible }
        } else null
        val tap = if (down) gestures.captureTap(event, hit, sceneHit) else null
        if (down) {
            // Let a ViewNode release a press whose UP never came (#2845).
            captured?.takeUnless { it === hit?.node }?.onCapturedTouchEvent(event)
            captured = null
            owner.reset()
        }

        // The app and embedded views see the original batch once, with the live hit.
        val taken = onTouchEvent(event, hit)
        val byNode = !taken && (captured?.takeUnless { it === hit?.node }?.onCapturedTouchEvent(event) == true ||
            hit != null && hit.node.onTouchEvent(event, hit))
        if (!taken && !byNode) {
            event.forEachTouchSample(includeHistory = detecting) { sample, current ->
                val sampleHit = if (current) hit else hitTest(sample).firstOrNull { it.node.isTouchable }
                dispatchSample(sample, sampleHit, tap)
            }
            detecting = !end
        } else if (detecting && (down || end)) {
            // The app or a node took the end. Close the edit and cancel pending long presses.
            val cancel = MotionEvent.obtain(event)
            try {
                cancel.action = MotionEvent.ACTION_CANCEL
                gestures.onTouchEvent(cancel, hit)
                camera?.invoke()?.onTouchEvent(cancel)
            } finally {
                cancel.recycle()
            }
            detecting = false
        }
        // An absorbed stream never gave the camera its UP: without this, the next move of a touch
        // whose DOWN the app took would be measured from the landing of the touch before.
        if (down && (taken || byNode)) {
            tap?.down?.recycle()
            camera?.invoke()?.forgetLanding()
        }
        if (down && byNode) captured = hit?.node
        if (end) {
            captured = null
            owner.reset()
        }
    }

    private fun dispatchSample(event: MotionEvent, hit: HitResult?, tap: GestureDetector.PendingSingleTap?) {
        val detector = camera?.invoke()
        // Decide before recognition, including the synchronous double-tap callback (#3608).
        owner.onTouchEvent(event, hit?.node, detector, gestures.emptySpaceEditTarget)
        val absorbed = owner.node != null
        // A touch stops a coasting camera, even on an editable node, and before the callback of a
        // double tap, which may set the camera going again.
        val down = event.actionMasked == MotionEvent.ACTION_DOWN
        if (down) detector?.onTouchEvent(event)
        // A ViewNode may have handed back a drag. Start here, after the samples it kept (#4033).
        replayHandedBackDown(event, captured, hit, gestures, detector, absorbed)
        gestures.onTouchEvent(event, hit, tap)
        if (!down && !absorbed) detector?.onTouchEvent(event)
    }
}

/**
 * The touch listener of `ARSceneView`: the dispatch of `SceneView`, without an orbit camera.
 *
 * Shared by `SceneView` and `ARSceneView`; not part of the public API.
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP_PREFIX)
fun arTouchDispatcher(
    gestures: GestureDetector,
    hitTest: (MotionEvent) -> List<HitResult>,
    onTouchEvent: (MotionEvent, HitResult?) -> Boolean,
): (MotionEvent) -> Unit = SceneTouchDispatcher(gestures, hitTest, onTouchEvent, camera = null)
