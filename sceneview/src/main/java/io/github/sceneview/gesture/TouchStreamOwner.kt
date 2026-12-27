package io.github.sceneview.gesture

import android.view.MotionEvent
import io.github.sceneview.node.Node
import kotlin.math.hypot

/**
 * AR keeps the first hit, even a child that delegates to an editable anchor. A miss belongs
 * to empty space or the object AutoPlacementScene lets the user edit from anywhere.
 *
 * In 3D, a finger can drift onto an editable node within touch slop or make its landing node
 * editable with a long press. Once the camera owns the stream it keeps it across other nodes
 * and changes of fingers. With no manipulator, the first editable node encountered wins.
 */
internal class TouchStreamOwner(private val isAr: Boolean) {
    var node: Node? = null
        private set

    private var isCamera = false
    private var isLanded = false
    private var landingX = 0f
    private var landingY = 0f
    private var landingNode: Node? = null

    /** In AR a missed or destroyed target must never fall through to a node the finger crossed. */
    fun editTarget(touched: Node?): Node? {
        val held = node?.takeUnless { it.isDestroyed }
        if (isAr) return held
        if (isCamera && touched?.isEditable == true) return null
        return held ?: touched
    }

    fun reset() {
        node = null
        isCamera = false
        isLanded = false
        landingNode = null
    }

    /**
     * Decides, if need be, from an [event] of the stream that is about to reach the detectors.
     * The finger lands with the first of them: a [io.github.sceneview.node.ViewNode] may have
     * kept those before it (#4033).
     *
     * In 3D even an editable node with every axis locked keeps the touch from the camera.
     */
    fun onTouchEvent(
        event: MotionEvent,
        touched: Node?,
        camera: CameraGestureDetector?,
        emptySpaceEditTarget: (() -> Node?)?,
    ) {
        if (node != null || isCamera || (isAr && isLanded)) return
        if (!isLanded) {
            // The camera has not seen this stream yet: a gesture it has under way is what is left
            // of the one before, when that one never got its end.
            isLanded = true
            if (isAr) {
                node = touched ?: emptySpaceEditTarget?.invoke()
                return
            }
            landingX = event.x
            landingY = event.y
            landingNode = touched
        } else if (camera?.cameraManipulator != null) {
            val travel = hypot(event.x - landingX, event.y - landingY)
            isCamera = camera.isGestureUnderWay ||
                travel > camera.orbitTouchSlop && landingNode?.isEditable != true
        }
        if (!isCamera) node = landingNode?.takeIf { it.isEditable } ?: touched?.takeIf { it.isEditable }
    }
}
