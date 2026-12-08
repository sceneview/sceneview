package io.github.sceneview.demo

import io.github.sceneview.math.Position
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Pins the Recenter flight-origin fix (#3622): tapping Recenter used to rebuild
 * [EntranceCameraManipulator], discarding wherever the user had orbited to and replaying the
 * cold-open's synthetic swung-off-axis start every time. [EntranceCameraManipulator.beginRecenterFlight]
 * captures the pose [getTransform] is reporting right before the caller resets `progress`, so the
 * flight interpolates from the pose the user actually left the camera at to the resting one —
 * never from a pose the user never saw.
 */
class EntranceCameraManipulatorRecenterTest {

    private val target = Position(0f, 0f, 0f)
    private val restingEye = Position(0f, 0f, 2f)

    /** As if the user had dragged the camera round to the far side and zoomed out. */
    private val orbitedEye = Position(3f, 1.5f, -2f)

    private fun assertPositionEquals(expected: Position, actual: Position, tolerance: Float = 1e-4f) {
        assertEquals(expected.x, actual.x, tolerance)
        assertEquals(expected.y, actual.y, tolerance)
        assertEquals(expected.z, actual.z, tolerance)
    }

    /**
     * Builds a manipulator standing in for "the camera is currently at [orbitedEye]": progress
     * pinned at 1 (its own entrance long since settled) and `eye` set to the orbited pose, the
     * same way a completed flight or an active [fallback] hand-off would report it through
     * [EntranceCameraManipulator.getTransform] on the real screen.
     */
    private fun orbitedManipulator(liveEye: () -> Position, progress: () -> Float) =
        EntranceCameraManipulator(eye = liveEye, target = { target }, progress = progress)

    @Test
    fun `recenter flight starts exactly at the pose the user was orbiting from`() {
        var eye = orbitedEye
        var progress = 1f
        val manipulator = orbitedManipulator({ eye }, { progress })
        assertPositionEquals(orbitedEye, manipulator.getTransform().position)

        // The dock's Recenter action: capture the current pose, THEN the caller resets progress.
        manipulator.beginRecenterFlight()
        eye = restingEye
        progress = 0f

        assertPositionEquals(orbitedEye, manipulator.getTransform().position)
    }

    @Test
    fun `recenter flight ends exactly at the resting pose`() {
        var eye = orbitedEye
        var progress = 1f
        val manipulator = orbitedManipulator({ eye }, { progress })
        manipulator.beginRecenterFlight()
        eye = restingEye
        // The caller's effect resets the progress, then flies it back to 1.
        progress = 0f
        manipulator.getTransform()

        progress = 1f
        assertPositionEquals(restingEye, manipulator.getTransform().position)
    }

    @Test
    fun `recenter flight interpolates linearly between the captured and resting poses`() {
        var eye = orbitedEye
        var progress = 1f
        val manipulator = orbitedManipulator({ eye }, { progress })
        manipulator.beginRecenterFlight()
        eye = restingEye

        progress = 0.4f
        val mid = manipulator.getTransform().position
        val expected = Position(
            x = orbitedEye.x + (restingEye.x - orbitedEye.x) * 0.4f,
            y = orbitedEye.y + (restingEye.y - orbitedEye.y) * 0.4f,
            z = orbitedEye.z + (restingEye.z - orbitedEye.z) * 0.4f,
        )
        assertPositionEquals(expected, mid)
    }

    @Test
    fun `before the caller resets the progress the camera holds the pose the user left`() {
        var eye = orbitedEye
        var progress = 1f
        val manipulator = orbitedManipulator({ eye }, { progress })

        manipulator.beginRecenterFlight()
        eye = restingEye
        // The frames between the tap and the effect that resets the progress still read the last
        // flight's 1: they used to draw the resting pose, then the flight jumped back out.
        assertPositionEquals(orbitedEye, manipulator.getTransform().position)
        assertPositionEquals(orbitedEye, manipulator.getTransform().position)

        progress = 0f
        assertPositionEquals(orbitedEye, manipulator.getTransform().position)
        progress = 0.5f
        val half = manipulator.getTransform().position
        assertEquals((orbitedEye.x + restingEye.x) / 2f, half.x, 1e-4f)
    }

    @Test
    fun `recenter while the model loads holds the pose until a flight starts`() {
        var eye = orbitedEye
        var progress = 1f
        val manipulator = orbitedManipulator({ eye }, { progress })

        // No bounds yet: the caller starts no flight, so the progress never moves.
        manipulator.beginRecenterFlight()
        eye = restingEye
        repeat(10) { assertPositionEquals(orbitedEye, manipulator.getTransform().position) }
    }

    @Test
    fun `recenter mid-entrance holds until the progress is reset`() {
        var eye = restingEye
        var progress = 0.5f
        val manipulator = orbitedManipulator({ eye }, { progress })
        val shown = manipulator.getTransform().position

        manipulator.beginRecenterFlight()
        // The entrance flight is still running a frame or two before it is cancelled.
        progress = 0.6f
        assertPositionEquals(shown, manipulator.getTransform().position)
        progress = 0f
        assertPositionEquals(shown, manipulator.getTransform().position)
        progress = 1f
        assertPositionEquals(restingEye, manipulator.getTransform().position)
    }

    @Test
    fun `recenter at rest from zero holds until the flight leaves zero`() {
        var eye = orbitedEye
        var progress = 0f
        val manipulator = orbitedManipulator({ eye }, { progress })
        val shown = manipulator.getTransform().position

        manipulator.beginRecenterFlight()
        eye = restingEye
        assertPositionEquals(shown, manipulator.getTransform().position)
        progress = 1f
        assertPositionEquals(restingEye, manipulator.getTransform().position)
    }

    @Test
    fun `without the hold - QA mode - recenter lands on the resting pose at once`() {
        var eye = orbitedEye
        val manipulator = orbitedManipulator({ eye }, { 1f })

        manipulator.beginRecenterFlight(holdUntilFlight = false)
        eye = restingEye
        assertPositionEquals(restingEye, manipulator.getTransform().position)
    }

    @Test
    fun `a new model drops the hold`() {
        var eye = orbitedEye
        val manipulator = orbitedManipulator({ eye }, { 1f })

        manipulator.beginRecenterFlight()
        manipulator.startOver()
        eye = restingEye
        assertPositionEquals(restingEye, manipulator.getTransform().position)
    }
    @Test
    fun `home close up reset never holds constant entrance progress and follows live framing`() {
        var eye = restingEye
        var pivot = target
        var distance: Float? = 1f
        val source = EntranceCameraManipulator(
            eye = { eye }, target = { pivot }, progress = { 1f },
            distanceOverride = { distance },
        )
        val camera = io.github.sceneview.demo.ui.viewer.ViewerDoubleTapCamera(
            source = { source }, homeEye = { eye }, homeTarget = { pivot },
            distanceOverride = { distance }, onDistanceChange = { distance = it },
            animationsEnabled = { true },
        )
        assertPositionEquals(Position(0f, 0f, 1f), camera.getTransform().position)
        // Same dock ordering as ModelViewerDemo: capture source, clear distance, then recenter.
        source.beginRecenterFlight(io.github.sceneview.demo.ui.viewer.holdViewerRecenter(true, false))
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
