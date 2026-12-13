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
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

/** An elliptical river bend around a mesa. World units are metres. */
internal class CanyonTerrain(private val seed: Int = 1729) {
    fun height(x: Float, z: Float): Float {
        val stretchedZ = z / Z_STRETCH
        val angle = atan2(stretchedZ, x)
        val radius = sqrt(x * x + stretchedZ * stretchedZ)
        val erosion = noise(x * 0.24f, z * 0.24f)
        val grain = noise(x * 0.9f, z * 0.9f)
        val distance = radius - riverRadius(angle) + erosion * 0.85f
        val wall = canyonSmoothstep(2.4f, 6.4f, abs(distance))
        val shelves = 0.55f * canyonSmoothstep(3.1f, 3.8f, abs(distance)) +
            0.7f * canyonSmoothstep(5f, 5.55f, abs(distance))
        val rim = if (distance < 0f) 6.7f else 8.3f
        val relief = 2.4f * noise(x * 0.13f, z * 0.13f) + 1.15f * erosion + 0.48f * grain
        return 0.23f * erosion + 0.12f * grain + wall * (rim + relief) + shelves
    }

    /** Height of the actual triangle being drawn, with the same diagonal as the index buffer. */
    fun surfaceHeight(x: Float, z: Float): Float {
        val column = floor((x + EXTENT) / STEP).toInt().coerceIn(0, CELLS - 1)
        val row = floor((z + EXTENT) / STEP).toInt().coerceIn(0, CELLS - 1)
        val x0 = coordinate(column)
        val z0 = coordinate(row)
        val u = ((x - x0) / STEP).coerceIn(0f, 1f)
        val v = ((z - z0) / STEP).coerceIn(0f, 1f)
        val b = height(x0 + STEP, z0)
        val c = height(x0, z0 + STEP)
        return if (u + v <= 1f) {
            (1f - u - v) * height(x0, z0) + u * b + v * c
        } else {
            (u + v - 1f) * height(x0 + STEP, z0 + STEP) + (1f - v) * b + (1f - u) * c
        }
    }

    private fun noise(x: Float, z: Float): Float {
        val i = floor(x).toInt()
        val j = floor(z).toInt()
        val u = canyonSmoothstep(0f, 1f, x - i)
        val v = canyonSmoothstep(0f, 1f, z - j)
        return mix(mix(hash(i, j), hash(i + 1, j), u), mix(hash(i, j + 1), hash(i + 1, j + 1), u), v)
    }

    private fun hash(x: Int, z: Int): Float {
        var bits = seed xor (x * 0x1f123bb5) xor (z * 0x5f356495)
        bits = (bits xor (bits ushr 16)) * 0x045d9f3b
        bits = (bits xor (bits ushr 16)) * 0x045d9f3b
        return ((bits xor (bits ushr 16)) ushr 8) / 8388608f - 1f
    }

    companion object {
        const val CELLS = 128
        const val TRIANGLE_COUNT = CELLS * CELLS * 2
        private const val EXTENT = 46f
        private const val STEP = 2f * EXTENT / CELLS
        private const val Z_STRETCH = 0.76f

        fun coordinate(index: Int) = -EXTENT + index * STEP

        private fun riverRadius(angle: Float) =
            23f + 3.8f * sin(2f * angle + 0.3f) + 2.15f * sin(3f * angle - 0.4f)

        fun riverPoint(angle: Float, offset: Float): Position {
            val radius = riverRadius(angle) + offset
            return Position(radius * cos(angle), 0f, Z_STRETCH * radius * sin(angle))
        }
    }
}

/** A cyclic Catmull–Rom spline shared by the aircraft, the chase camera and the drawn route. */
internal class CanyonFlight(terrain: CanyonTerrain) : CameraTimeline {
    override val durationSeconds = 12f
    override val loop = true

    // Radial offsets weave across the bed. The high beats crest above the inner rim, then dive.
    private val beats = listOf(
        -0.9f to 1.45f, 0.9f to 1.15f, 0.6f to 1.05f, -1.05f to 1.4f,
        0.85f to 1.2f, 0.9f to 1.1f, -0.95f to 1.65f, -0.45f to 5.5f,
        -0.8f to 10.8f, 0.5f to 6.2f, 0.8f to 1.5f, -0.6f to 1.15f,
    )
    val keyframes = beats.mapIndexed { index, (offset, clearance) ->
        val point = CanyonTerrain.riverPoint(-0.65f + (2 * PI * index / beats.size).toFloat(), offset)
        Position(point.x, terrain.height(point.x, point.z) + clearance, point.z)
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

    override fun poseAt(seconds: Float): CameraPose = sample(seconds).camera

    fun sample(seconds: Float): CanyonFlightFrame {
        val time = wrap(seconds)
        val position = positionAt(time)
        // Symmetric time windows smooth the acceleration at each keyframe without any frame history.
        val before = positionAt(time - 0.18f)
        val after = positionAt(time + 0.18f)
        val direction = normalize(after - before)
        val horizontal = normalize(Position(direction.x, 0f, direction.z))
        val right = cross(horizontal, UP)
        val acceleration = dot((after - position) - (position - before), right) / (0.18f * 0.18f)
        val bank = (acceleration * 0.018f).coerceIn(-0.31f, 0.31f)
        val eye = position - horizontal * 1.65f + UP * 0.74f
        val lookAhead = positionAt(time + 0.065f) - position
        val target = position + lookAhead * 0.45f + UP * 0.13f
        val camera = CameraPose.lookingAt(eye, target, bankedUp(normalize(target - eye), bank))
        val drone = CameraPose.lookingAt(
            position, position + direction - UP * 0.10f, bankedUp(direction, bank * 1.65f),
        )
        val speed = length(after - before) / 0.36f
        val focalLength = 21.5 - 2.5 * canyonSmoothstep(7f, 16f, speed)
        return CanyonFlightFrame(camera, drone, focalLength, bank)
    }

    /** Signed travel time to a point on the route, including across the loop seam. */
    fun leadTime(seconds: Float, routeSeconds: Float): Float =
        wrap(routeSeconds - seconds + durationSeconds / 2f) - durationSeconds / 2f

    private fun wrap(seconds: Float): Float =
        if (seconds.isFinite()) seconds.mod(durationSeconds) else 0f

    private fun bankedUp(forward: Position, roll: Float): Position {
        val right = normalize(cross(forward, UP))
        return cross(right, forward) * cos(roll) + right * sin(roll)
    }

    private companion object {
        val UP = Position(0f, 1f, 0f)
    }
}

internal data class CanyonFlightFrame(
    val camera: CameraPose,
    val drone: CameraPose,
    val focalLength: Double,
    val bank: Float,
)

internal fun canyonSmoothstep(from: Float, to: Float, value: Float): Float {
    val t = ((value - from) / (to - from)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

private fun mix(a: Float, b: Float, fraction: Float) = a + (b - a) * fraction
