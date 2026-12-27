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
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.tan

class SpatialAudioStageTest {

    @Test
    fun `turning the scene takes the bell from one ear to the other`() {
        val bell = SpatialAudioStage.pathPosition(SpatialAudioStage.START_ANGLE_RAD)
        val turn = (0 until 360 step 5).map { rightOverLeft(bell, headingDegrees = it.toFloat()) }
        assertTrue("left ear: ${turn.min()} dB", turn.min() < -CLEAR_DECIBELS)
        assertTrue("right ear: ${turn.max()} dB", turn.max() > CLEAR_DECIBELS)
    }

    @Test
    fun `the path goes round the listener's head, closer then farther`() {
        val path = (0 until 72).map { SpatialAudioStage.pathPosition(it / 72f * SpatialAudioStage.TAU) }
        val ears = path.map { rightOverLeft(it, SpatialAudioStage.CAMERA_AZIMUTH_DEGREES) }
        assertTrue("${ears.min()} dB to ${ears.max()} dB", ears.min() < -CLEAR_DECIBELS && ears.max() > CLEAR_DECIBELS)
        for (mode in FalloffMode.entries) {
            val loudness = path.map { decibels(gain(mode, it)) }
            assertTrue("$mode: ${loudness.max() - loudness.min()} dB", loudness.max() - loudness.min() > 3f)
        }
    }

    @Test
    fun `dragging the speaker from edge to edge crosses the ears and goes round the listener`() {
        val heading = SpatialAudioStage.CAMERA_AZIMUTH_DEGREES
        val azimuth = heading / 360f * SpatialAudioStage.TAU
        val right = Position(x = cos(azimuth), z = -sin(azimuth))
        val session = SpatialAudioDragSession().apply { onStartDrag(Position(), Position()) }
        val bells = (-20..20).map { step -> session.follow(right * (step / 20f))!! }

        assertTrue(rightOverLeft(bells.first(), heading) < -CLEAR_DECIBELS)
        assertTrue(rightOverLeft(bells.last(), heading) > CLEAR_DECIBELS)
        for (bell in bells) {
            val radius = hypot(bell.x, bell.z)
            assertTrue("at $radius m", radius in SpatialAudioStage.MIN_DRAG_RADIUS - 1e-4f..SpatialAudioStage.MAX_DRAG_RADIUS + 1e-4f)
        }
        for (mode in FalloffMode.entries) {
            val near = decibels(gain(mode, Position(SpatialAudioStage.MIN_DRAG_RADIUS, SpatialAudioStage.EMITTER_Y, 0f)))
            val far = decibels(gain(mode, bells.last()))
            assertTrue("$mode: ${near - far} dB", near - far > 5f)
        }
    }

    @Test
    fun `a finger across the listener takes the bell round them, without a jump`() {
        val start = SpatialAudioStage.around(PI.toFloat(), SpatialAudioStage.PATH_HALF_X)
        val session = SpatialAudioDragSession().apply { onStartDrag(start, start) }
        val frame = 1f / 60f
        val maxTurn = frame * 1.5f * SpatialAudioStage.TAU
        // Half a second from side to side, two centimeters off the center, then a second of rest.
        var bell = start
        val bells = (0..90).map { step ->
            val x = -SpatialAudioStage.PATH_HALF_X + 2f * SpatialAudioStage.PATH_HALF_X * minOf(step / 30f, 1f)
            bell = SpatialAudioStage.goRound(bell, session.follow(Position(x, SpatialAudioStage.EMITTER_Y, 0.02f))!!, maxTurn)
            bell
        }

        assertTrue(rightOverLeft(bells.first(), 0f) < -CLEAR_DECIBELS)
        assertTrue(rightOverLeft(bells.last(), 0f) > CLEAR_DECIBELS)
        for ((before, after) in bells.zipWithNext()) {
            val step = distance(before, after)
            assertTrue("a step of $step m", step <= maxTurn * SpatialAudioStage.PATH_HALF_X + 0.02f)
            assertTrue(hypot(after.x, after.z) >= SpatialAudioStage.MIN_DRAG_RADIUS - 1e-4f)
        }
    }

    @Test
    fun `a finger resting on the listener leaves the bell where it is`() {
        val start = SpatialAudioStage.around(1f, SpatialAudioStage.MIN_DRAG_RADIUS)
        val session = SpatialAudioDragSession().apply { onStartDrag(start, start) }
        for (step in 0 until 12) {
            val trembling = SpatialAudioStage.around(step / 12f * SpatialAudioStage.TAU, 0.03f)
            assertEquals(0f, distance(start, session.follow(trembling)!!), 1e-4f)
        }
    }

    @Test
    fun `switching the falloff is heard wherever the speaker stands`() {
        for (radius in listOf(SpatialAudioStage.MIN_DRAG_RADIUS, SpatialAudioStage.PATH_HALF_X, SpatialAudioStage.MAX_DRAG_RADIUS)) {
            val bell = Position(radius, SpatialAudioStage.EMITTER_Y, 0f)
            val step = decibels(gain(FalloffMode.Linear, bell) / gain(FalloffMode.Inverse, bell))
            assertTrue("at $radius m: $step dB", step > 4f)
        }
    }

    @Test
    fun `the two ears share the bell and lose none of it`() {
        val ahead = SpatialAudioStage.earShares(Position(0f, SpatialAudioStage.EMITTER_Y, -1f), headingDegrees = 0f)
        assertEquals(ahead.first, ahead.second, 1e-4f)
        val (left, right) = SpatialAudioStage.earShares(Position(1f, SpatialAudioStage.EMITTER_Y, -1f), headingDegrees = 0f)
        assertTrue(right > left)
        assertEquals(1f, left * left + right * right, 1e-4f)
    }

    @Test
    fun `the speaker stays in the frame wherever it is dragged`() {
        for (aspect in FREE_ASPECTS) {
            val away = SpatialAudioStage.cameraDistance(aspect)
            val back = normalize(SpatialAudioStage.cameraHome(away) - SpatialAudioStage.CAMERA_TARGET)
            val right = normalize(cross(Position(0f, 1f, 0f), back))
            val tanY = tan(Math.toRadians(verticalFovDegreesForFocalLength(SpatialAudioStage.FOCAL_LENGTH_MM) / 2.0))
            for (step in 0 until 24) {
                val angle = step / 24f * SpatialAudioStage.TAU
                val center = Position(x = cos(angle), z = sin(angle)) * SpatialAudioStage.MAX_DRAG_RADIUS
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
            rayDirection = Direction(0f, SpatialAudioStage.EMITTER_Y - 1f, -2f),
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
        val speaker = SpatialAudioStage.pathPosition(SpatialAudioStage.START_ANGLE_RAD)
        // Touched on its dome: the ray meets the floor well behind the speaker.
        val under = speaker + Position(-0.1f, 0f, -0.25f)
        session.onStartDrag(speaker, under)

        assertEquals(0f, distance(speaker, session.follow(under)!!), 1e-4f)
        val (angle, reach) = SpatialAudioStage.pathOf(speaker)
        assertEquals(0f, distance(speaker, SpatialAudioStage.pathPosition(angle, reach)), 1e-4f)

        val far = session.follow(under + Position(5f, 0f, 0f))!!
        assertEquals(SpatialAudioStage.MAX_DRAG_RADIUS, hypot(far.x, far.z), 1e-4f)
        assertNull("a finger above the horizon moves nothing", session.follow(null))
    }

    @Test
    fun `the orbit takes a dragged speaker back to its path without a jump`() {
        val dragged = SpatialAudioStage.MAX_DRAG_RADIUS / SpatialAudioStage.PATH_HALF_X
        val nextFrame = SpatialAudioStage.easeToPath(dragged, 1f / 60f)
        assertTrue(nextFrame < dragged && (dragged - nextFrame) * SpatialAudioStage.PATH_HALF_X < 0.01f)
        assertEquals(1f, SpatialAudioStage.easeToPath(dragged, 3f), 1e-3f)
    }

    @Test
    fun `a tap holds the speaker without dragging it`() {
        val session = SpatialAudioDragSession()
        assertTrue(session.onDown(100f, 100f))
        assertTrue(session.holding)
        assertFalse(session.isBeyondTap(105f, 104f, slop = 16f))
        assertTrue(session.isBeyondTap(112f, 116f, slop = 16f))
        assertFalse(session.dragging)
        assertTrue(session.letGo())
        assertFalse(session.holding)
    }

    @Test
    fun `a second finger lets go of the speaker until the next touch`() {
        val session = SpatialAudioDragSession()
        session.onDown(0f, 0f)
        session.onStartDrag(Position(), Position())
        assertTrue(session.dragging)

        assertTrue(session.letGo())
        assertFalse(session.holding || session.dragging)
        assertFalse("the last finger up is not the speaker's", session.letGo())

        assertTrue(session.onDown(0f, 0f))
        assertTrue(session.holding)
        assertFalse(session.dragging)
    }

    private fun gain(mode: FalloffMode, bell: Position): Float =
        AudioFalloff.gainFor(mode.curve, distance(bell, SpatialAudioStage.EARS))

    /** How much louder the right ear hears [bell] than the left one, in decibels. */
    private fun rightOverLeft(bell: Position, headingDegrees: Float): Float {
        val (left, right) = SpatialAudioStage.earShares(bell, headingDegrees)
        return decibels(right / left)
    }

    private fun decibels(ratio: Float): Float = 20f * log10(ratio)

    private companion object {
        /** An obvious step between the ears. One decibel, what a camera in the listener's place gives, is not. */
        const val CLEAR_DECIBELS = 12f

        /** Free area of a phone in portrait, narrow then usual, and of the same phone held sideways. */
        val FREE_ASPECTS = listOf(0.532f, 0.6f, 0.85f, 3f)
    }
}
