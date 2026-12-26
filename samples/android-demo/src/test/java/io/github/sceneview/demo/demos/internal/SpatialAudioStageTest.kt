package io.github.sceneview.demo.demos.internal

import dev.romainguy.kotlin.math.cross
import dev.romainguy.kotlin.math.distance
import dev.romainguy.kotlin.math.dot
import dev.romainguy.kotlin.math.normalize
import io.github.sceneview.audio.AudioFalloff
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.verticalFovDegreesForFocalLength
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.tan

class SpatialAudioStageTest {

    @Test
    fun `switching the falloff is heard from where the screen opens`() {
        for (aspect in FREE_ASPECTS) {
            val heardFrom = SpatialAudioStage.cameraDistance(aspect)
            val inverse = AudioFalloff.gainFor(FalloffMode.Inverse.curve, heardFrom)
            val linear = AudioFalloff.gainFor(FalloffMode.Linear.curve, heardFrom)
            assertTrue("aspect $aspect: $inverse against $linear", linear - inverse > 0.2f)
        }
    }

    @Test
    fun `going round the scene brings the bell nearer and farther`() {
        // What the camera's target buys: aimed at the speaker, both numbers would be the same.
        val speaker = SpatialAudioStage.orbitPosition(SpatialAudioStage.QA_ORBIT_ANGLE_RAD)
        val eye = SpatialAudioStage.cameraHome(SpatialAudioStage.cameraDistance(FREE_ASPECTS.first()))
        val across = Position(-eye.x, eye.y, -eye.z)
        assertTrue(distance(across, speaker) - distance(eye, speaker) > 0.3f)
    }

    @Test
    fun `the speaker stays in the frame wherever it is dragged`() {
        for (aspect in FREE_ASPECTS) {
            val away = SpatialAudioStage.cameraDistance(aspect)
            val back = normalize(SpatialAudioStage.cameraHome(away) - SpatialAudioStage.CAMERA_TARGET)
            val right = normalize(cross(Position(0f, 1f, 0f), back))
            val tanY = tan(Math.toRadians(verticalFovDegreesForFocalLength(SpatialAudioStage.FOCAL_LENGTH_MM) / 2.0))
            for (step in 0 until 24) {
                val center = SpatialAudioStage.orbitPosition(
                    angleRad = step / 24f * SpatialAudioStage.TAU,
                    radius = SpatialAudioStage.MAX_DRAG_RADIUS,
                )
                val depth = away - dot(center, back)
                val reach = (abs(dot(center, right)) + SpatialAudioStage.SPEAKER_RADIUS) / (depth * tanY * aspect)
                assertTrue("aspect $aspect, step $step: at ${reach * 100}% of the half-width", reach < 1.0)
            }
        }
    }

    @Test
    fun `a ray finds the floor from any side and gives up above the horizon`() {
        val center = SpatialAudioStage.projectRayToStageFloor(
            rayOrigin = Position(0f, 1f, 2f),
            rayDirection = Direction(0f, -0.5f, -1f),
        )
        assertEquals(Position(0f, SpatialAudioStage.EMITTER_Y, 0f), center)

        // Camera rotated 90 degrees (+X looking down -X): a ray leaning toward -Z lands at -Z.
        val side = SpatialAudioStage.projectRayToStageFloor(
            rayOrigin = Position(2f, 1f, 0f),
            rayDirection = Direction(-0.9f, -0.5f, -0.25f),
        )
        assertTrue(side!!.z < -0.2f)

        assertNull(
            SpatialAudioStage.projectRayToStageFloor(
                rayOrigin = Position(0f, 1f, 2f),
                rayDirection = Direction(0f, 0.2f, -1f),
            )
        )
    }

    @Test
    fun `a grabbed speaker does not jump to the finger, then follows it to the edge`() {
        val session = SpatialAudioDragSession()
        val speaker = SpatialAudioStage.orbitPosition(SpatialAudioStage.QA_ORBIT_ANGLE_RAD)
        // Touched on its dome: the ray meets the floor well behind the speaker.
        val under = speaker + Position(-0.1f, 0f, -0.25f)
        session.onStartDrag(speaker, under)

        val (angle, radius) = session.follow(under)!!
        assertEquals(0f, distance(speaker, SpatialAudioStage.orbitPosition(angle, radius)), 1e-4f)

        val (_, far) = session.follow(under + Position(5f, 0f, 0f))!!
        assertEquals(SpatialAudioStage.MAX_DRAG_RADIUS, far, 1e-5f)
        assertNull("a finger above the horizon moves nothing", session.follow(null))
    }

    @Test
    fun `the orbit takes a dragged speaker back to its circle without a jump`() {
        val dragged = SpatialAudioStage.MAX_DRAG_RADIUS
        val nextFrame = SpatialAudioStage.easeToOrbit(dragged, 1f / 60f)
        assertTrue(nextFrame < dragged && dragged - nextFrame < 0.01f)
        assertEquals(SpatialAudioStage.ORBIT_RADIUS, SpatialAudioStage.easeToOrbit(dragged, 3f), 1e-3f)
    }

    @Test
    fun `multi-touch drag session cancels cleanly on second finger and recovers on next drag`() {
        val session = SpatialAudioDragSession()
        assertTrue(session.onStartDrag(Position(), Position()))
        assertTrue(session.canMove(pointerCount = 1))

        assertTrue(session.onSecondaryOrCancel())
        assertFalse(session.canMove(pointerCount = 2))
        assertFalse(session.canMove(pointerCount = 1))
        assertFalse(session.onPrimaryUp())

        // Second consecutive drag works normally.
        assertTrue(session.onStartDrag(Position(), Position()))
        assertTrue(session.canMove(pointerCount = 1))
        assertTrue(session.onPrimaryUp())
        assertFalse(session.dragging)
    }

    private companion object {
        /** Free area of a phone in portrait, narrow then usual, and of the same phone held sideways. */
        val FREE_ASPECTS = listOf(0.532f, 0.6f, 0.85f, 3f)
    }
}
