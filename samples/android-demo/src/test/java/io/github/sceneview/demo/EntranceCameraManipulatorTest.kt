package io.github.sceneview.demo

import io.github.sceneview.demo.ui.viewer.ViewerDoubleTapCamera
import io.github.sceneview.demo.ui.viewer.ViewerOpeningMove
import io.github.sceneview.demo.ui.viewer.seedViewerEntrance
import io.github.sceneview.math.Position
import org.junit.Assert.assertEquals
import org.junit.Test

/** The Model Viewer's authored camera: where its flight starts, and that it ends at rest. */
class EntranceCameraManipulatorTest {

    private val target = Position(0f, 0f, 0f)
    private val restingEye = Position(0f, 0f, 2f)

    /** As if the user had dragged the camera round to the far side and zoomed out. */
    private val orbitedEye = Position(3f, 1.5f, -2f)

    private fun assertPositionEquals(expected: Position, actual: Position, tolerance: Float = 1e-4f) {
        assertEquals(expected.x, actual.x, tolerance)
        assertEquals(expected.y, actual.y, tolerance)
        assertEquals(expected.z, actual.z, tolerance)
    }

    @Test
    fun `a first model flies in on the opening move and lands on the resting pose`() {
        var progress = 0f
        val manipulator = EntranceCameraManipulator({ restingEye }, { target }, { progress })
        assertPositionEquals(
            ViewerOpeningMove.eye(restingEye, target, 0f), manipulator.getTransform().position,
        )

        progress = 1f
        assertPositionEquals(restingEye, manipulator.getTransform().position, tolerance = 0f)
    }

    @Test
    fun `a flight from the pose on screen goes straight from it to the resting pose`() {
        var progress = 0f
        val manipulator = EntranceCameraManipulator({ restingEye }, { target }, { progress })
        seedViewerEntrance(manipulator, orbitedEye)
        assertPositionEquals(orbitedEye, manipulator.getTransform().position)

        progress = 0.4f
        assertPositionEquals(
            orbitedEye + (restingEye - orbitedEye) * 0.4f, manipulator.getTransform().position,
        )

        progress = 1f
        assertPositionEquals(restingEye, manipulator.getTransform().position, tolerance = 0f)
    }

    @Test
    fun `a new model starts on the opening move again`() {
        val manipulator = EntranceCameraManipulator({ restingEye }, { target }, { 0f })
        seedViewerEntrance(manipulator, orbitedEye)

        manipulator.startOver()

        assertPositionEquals(
            ViewerOpeningMove.eye(restingEye, target, 0f), manipulator.getTransform().position,
        )
    }

    @Test
    fun `home close up reset never holds constant entrance progress and follows live framing`() {
        var eye = restingEye
        var pivot = target
        var distance: Float? = 1f
        val source = EntranceCameraManipulator(eye = { eye }, target = { pivot }, progress = { 1f })
        val camera = ViewerDoubleTapCamera(
            source = { source }, homeEye = { eye }, homeTarget = { pivot },
            distanceOverride = { distance }, onDistanceChange = { distance = it },
            animationsEnabled = { true },
        )
        assertPositionEquals(Position(0f, 0f, 1f), camera.getTransform().position)
        // Same dock ordering as ModelViewerDemo: clear the distance, then recenter.
        distance = null
        camera.recenter()
        repeat(12) { camera.update(0.05f); camera.getTransform() }
        assertPositionEquals(restingEye, camera.getTransform().position)
        eye = Position(0f, 1f, 3f)
        pivot = Position(0f, 1f, 0f)
        repeat(12) { camera.update(0.05f); camera.getTransform() }
        assertPositionEquals(eye, camera.getTransform().position)
        assertEquals(null, distance)
    }
}
