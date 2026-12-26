package io.github.sceneview.demo

import io.github.sceneview.demo.ui.viewer.ViewerOpeningMove
import io.github.sceneview.gesture.CameraGestureDetector.CameraManipulator
import io.github.sceneview.math.Position
import io.github.sceneview.math.Transform

/**
 * The Model Viewer's authored camera: flies **in** to its resting pose when the model arrives
 * ([ViewerOpeningMove]), then stands on it. At `progress() == 1` the eye is exactly [eye]. The
 * model never moves, so its lights and reflections land where the resting frame shows them.
 *
 * It takes no gesture: the screen puts it behind a
 * [ViewerDoubleTapCamera][io.github.sceneview.demo.ui.viewer.ViewerDoubleTapCamera], which owns
 * them. The caller pins `progress` at `1f` in [DemoSettings.qaMode] and with motion off.
 */
class EntranceCameraManipulator(
    private val eye: () -> Position,
    private val target: () -> Position,
    internal val progress: () -> Float,
    // The Model Viewer still names these three; the camera that wraps this one owns zoom and floor.
    @Suppress("unused", "UNUSED_PARAMETER") fitDistance: () -> Float = { 1f },
    @Suppress("unused", "UNUSED_PARAMETER") minEyeHeight: () -> Float? = { null },
    @Suppress("unused", "UNUSED_PARAMETER") minEyeElevationDegrees: Float = 0f,
) : CameraManipulator {
    /**
     * Where the flight starts: the pose on screen when the model changed, or `null` for the
     * opening move's own start.
     */
    internal var flightStartEye: Position? = null

    /** A new model on stage: the next flight is the opening move again. */
    fun startOver() {
        flightStartEye = null
    }

    override fun getTransform(): Transform = lookingAt(currentEye(), target())

    private fun currentEye(): Position {
        val rest = eye()
        val p = progress().coerceIn(0f, 1f)
        if (p >= 1f) return rest
        val start = flightStartEye ?: return ViewerOpeningMove.eye(rest, target(), p)
        return rest + (start - rest) * (1f - p)
    }

    override fun setViewport(width: Int, height: Int) = Unit
    override fun grabBegin(x: Int, y: Int, strafe: Boolean) = Unit
    override fun grabUpdate(x: Int, y: Int) = Unit
    override fun grabEnd() = Unit
    override fun scrollBegin(x: Int, y: Int, separation: Float) = Unit
    override fun scrollUpdate(x: Int, y: Int, prevSeparation: Float, currSeparation: Float) = Unit
    override fun scrollEnd() = Unit
    override fun update(deltaTime: Float) = Unit
}
