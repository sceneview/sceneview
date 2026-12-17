package io.github.sceneview.demo.demos.internal

import io.github.sceneview.gesture.CameraGestureDetector.CameraManipulator

/** Gallery and Inspect give gestures priority over their automated camera moves. */
internal class MaterialsCamera(
    private val orbit: CameraManipulator,
    private val onTakeControl: () -> Unit,
) : CameraManipulator by orbit {
    private var startSpan = 0f
    private var endSpan = 0f
    private var pinchX = 0
    private var pinchY = 0

    override fun grabBegin(x: Int, y: Int, strafe: Boolean) {
        orbit.grabBegin(x, y, strafe)
        onTakeControl()
    }

    override fun doubleTapZoom(x: Int, y: Int, zoomIn: Boolean) {
        orbit.doubleTapZoom(x, y, zoomIn)
        onTakeControl()
    }

    override fun scrollBegin(x: Int, y: Int, separation: Float) {
        // Capture the displayed pose before cancelling the flight that produced it.
        orbit.scrollBegin(x, y, separation)
        onTakeControl()
        startSpan = separation
        endSpan = separation
    }

    override fun scrollUpdate(x: Int, y: Int, prevSeparation: Float, currSeparation: Float) {
        pinchX = x
        pinchY = y
        endSpan = currSeparation
    }

    override fun update(deltaTime: Float) {
        applyPinch()
        orbit.update(deltaTime)
    }

    override fun scrollEnd() {
        applyPinch()
        orbit.scrollEnd()
        orbit.stopInertia()
    }

    private fun applyPinch() {
        if (startSpan == endSpan) return
        // Several touch samples can arrive between renders. With the SDK's default gain,
        // 12 px gives at most exp(12^0.7 / 60) ≈ 1.10x per frame. Discard excess travel
        // so reversing direction or lifting a finger takes effect immediately.
        val delta = (endSpan - startSpan).coerceIn(-MAX_SPAN_STEP_PX, MAX_SPAN_STEP_PX)
        orbit.scrollUpdate(pinchX, pinchY, startSpan, startSpan + delta)
        startSpan = endSpan
    }

    private companion object {
        const val MAX_SPAN_STEP_PX = 12f
    }
}
