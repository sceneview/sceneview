package io.github.sceneview.gesture

import android.view.MotionEvent
import io.github.sceneview.node.Node
import kotlin.math.hypot

/** The node a gesture on this one edits: itself, or the first editable node above it. */
internal val Node.editedNode: Node?
    get() = generateSequence(this) { it.parent }.firstOrNull { it.isEditable }

/**
 * Who a touch stream belongs to: an editable node, or the camera. Decided once, while the finger
 * is still where it landed, and kept until the last finger lifts.
 *
 * The hit test runs on every event and a finger crosses nodes on its way, so the node under the
 * finger is not an answer: decided event by event, an orbit froze over a node then jumped, and a
 * sweep fast enough to reach the node before the camera had recognized it moved nothing at all.
 *
 * - A finger that lands on an editable node, or on a node inside it, gives it the stream, even when
 *   a long press is what makes the node editable. So does one that lands just beside and drifts onto
 *   it within the touch slop, while the touch is still a tap.
 * - Past the slop, or once the camera has a gesture under way, the stream is the camera's,
 *   whatever it crosses and whichever fingers go on with it.
 *
 * Without a manipulator there is no camera to give the stream to: the first editable node the
 * finger meets takes it.
 */
internal class TouchStreamOwner {

    /** The touched node whose edit took the stream, `null` while undecided or when it is the camera's. */
    var node: Node? = null
        private set

    /** Whether the stream is the camera's. */
    var isCamera = false
        private set

    private var isLanded = false
    private var landingX = 0f
    private var landingY = 0f
    private var landingNode: Node? = null

    /** A new stream, on `ACTION_DOWN`. */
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
     * [touched] is checked for its master `isEditable` and not for the flag of each axis: a node
     * with every axis locked still absorbs the touch. Locking an axis freezes the node, it does
     * not send the gesture to the camera.
     */
    fun onTouchEvent(event: MotionEvent, touched: Node?, camera: CameraGestureDetector?) {
        if (node != null || isCamera) return
        if (!isLanded) {
            // The camera has not seen this stream yet: a gesture it has under way is what is left
            // of the one before, when that one never got its end.
            isLanded = true
            landingX = event.x
            landingY = event.y
            landingNode = touched
        } else if (camera?.cameraManipulator != null) {
            val travel = hypot(event.x - landingX, event.y - landingY)
            isCamera = camera.isGestureUnderWay ||
                travel > camera.orbitTouchSlop && landingNode?.editedNode == null
        }
        if (!isCamera) node = listOfNotNull(landingNode, touched).firstOrNull { it.editedNode != null }
    }
}
