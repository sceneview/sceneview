@file:OptIn(io.github.sceneview.ExperimentalSceneViewApi::class)

package io.github.sceneview.demo.demos.internal

import dev.romainguy.kotlin.math.cross
import dev.romainguy.kotlin.math.dot
import dev.romainguy.kotlin.math.length
import dev.romainguy.kotlin.math.normalize
import io.github.sceneview.camera.CameraPose
import io.github.sceneview.camera.CameraTimeline
import io.github.sceneview.math.Position
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * Twelve keyframes, one a second, joined by a cyclic Catmull–Rom spline: skim the river, dive under
 * the arches, shoot up over the rim, roll, and drop back in. The drone, the chase camera, the gates
 * and the drawn route all read this one timeline.
 */
internal class CanyonFlight : CameraTimeline {
    override val durationSeconds = CANYON_KEYFRAMES.toFloat()
    override val loop = true

    // Metres from the middle of the river, then metres over the water.
    private val beats = listOf(
        -0.5f to 0.95f, 0.5f to 1.0f, 0.6f to 1.6f, -0.6f to 3.2f,
        0.3f to 1.3f, 0.6f to 1.0f, -0.45f to 4.0f, -0.2f to 10.4f,
        0.55f to 12.8f, 0.35f to 6.6f, 0.75f to 1.1f, -0.2f to 0.9f,
    )
    val keyframes = beats.mapIndexed { index, (offset, height) ->
        CanyonTerrain.riverPoint(CanyonTerrain.turn(index.toFloat()), offset, height)
    }
    val keyframeSeconds = durationSeconds / keyframes.size

    fun positionAt(seconds: Float): Position {
        val phase = wrap(seconds) / keyframeSeconds
        val segment = floor(phase).toInt()
        val t = phase - segment
        val a = keyframes[(segment - 1).mod(keyframes.size)]
        val b = keyframes[segment % keyframes.size]
        val c = keyframes[(segment + 1) % keyframes.size]
        val d = keyframes[(segment + 2) % keyframes.size]
        // Uniform Catmull–Rom with wrapped neighbours at the seam.
        return b + ((c - a) + ((a * 2f - b * 5f + c * 4f - d) +
            (b * 3f - c * 3f + d - a) * t) * t) * (0.5f * t)
    }

    /** The unit direction of travel. */
    fun directionAt(seconds: Float): Position =
        normalize(positionAt(seconds + TANGENT_WINDOW) - positionAt(seconds - TANGENT_WINDOW))

    override fun poseAt(seconds: Float): CameraPose = sample(seconds).camera

    fun sample(seconds: Float): CanyonFlightFrame {
        val time = wrap(seconds)
        val position = positionAt(time)
        val direction = directionAt(time)
        val bank = bankAt(time)
        // The camera flies the same line a moment later, so it clears whatever the drone clears,
        // and it falls behind as the drone accelerates.
        val eye = positionAt(time - CHASE_SECONDS) + UP * CHASE_HEIGHT
        val target = positionAt(time + 0.16f) + UP * 0.46f
        val camera = CameraPose.lookingAt(eye, target, bankedUp(normalize(target - eye), bankAt(time - 0.06f, 0.36f) * 0.7f))
        val speed = length(positionAt(time + 0.18f) - positionAt(time - 0.18f)) / 0.36f
        val noseDrop = 0.11f + 0.18f * canyonSmoothstep(10f, 19f, speed)
        val drone = CameraPose.lookingAt(
            position, position + direction - UP * noseDrop, bankedUp(direction, bank + rollAt(time)),
        )
        val focalLength = 17.5 - 3.5 * canyonSmoothstep(10f, 19f, speed)
        return CanyonFlightFrame(camera, drone, focalLength, bank)
    }

    /** World-space rear rotor tips at [seconds], purely from the timeline, for slipstream trails. */
    fun wingtipPositions(
        seconds: Float,
        spanHalf: Float = 0.132f,
        upOffset: Float = 0.048f,
        backOffset: Float = 0.115f,
    ): Pair<Position, Position> {
        val frame = sample(seconds)
        val forward = frame.drone.forward
        val right = frame.drone.right
        val up = cross(right, forward)
        val rear = frame.drone.position - forward * backOffset + up * upOffset
        return (rear - right * spanHalf) to (rear + right * spanHalf)
    }

    /** The lean of a coordinated turn. Symmetric time windows need no frame history. */
    private fun bankAt(seconds: Float, window: Float = 0.24f): Float {
        val before = positionAt(seconds - window)
        val here = positionAt(seconds)
        val after = positionAt(seconds + window)
        val travel = after - before
        val right = cross(normalize(Position(travel.x, 0f, travel.z)), UP)
        val acceleration = dot((after - here) - (here - before), right) / (window * window)
        return (atan(acceleration / GRAVITY) * 0.95f).coerceIn(-MAX_BANK, MAX_BANK)
    }

    /** One full barrel roll as the drone hangs over the rim, before it drops back in. */
    private fun rollAt(time: Float) = 2f * PI.toFloat() * canyonSmoothstep(ROLL_START, ROLL_END, time)

    /** Signed travel time to a point on the route, including across the loop seam. */
    fun leadTime(seconds: Float, routeSeconds: Float): Float =
        wrap(routeSeconds - seconds + durationSeconds / 2f) - durationSeconds / 2f

    private fun wrap(seconds: Float): Float =
        if (seconds.isFinite()) seconds.mod(durationSeconds) else 0f

    private fun bankedUp(forward: Position, roll: Float): Position {
        val right = normalize(cross(forward, UP))
        return cross(right, forward) * cos(roll) + right * sin(roll)
    }

    companion object {
        const val ROLL_START = 7.55f
        const val ROLL_END = 8.65f
        const val MAX_BANK = 1.05f
        private const val CHASE_SECONDS = 0.105f
        private const val CHASE_HEIGHT = 0.36f
        private const val TANGENT_WINDOW = 0.12f
        private const val GRAVITY = 9.81f
        private val UP = Position(0f, 1f, 0f)
    }
}

/** Radius of the gate drawn round each keyframe: the drone and the camera pass inside it. */
internal const val CANYON_GATE_RADIUS = 1.15f

internal data class CanyonFlightFrame(
    val camera: CameraPose,
    val drone: CameraPose,
    val focalLength: Double,
    val bank: Float,
)
