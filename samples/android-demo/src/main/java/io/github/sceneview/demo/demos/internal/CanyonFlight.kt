@file:OptIn(io.github.sceneview.ExperimentalSceneViewApi::class)

package io.github.sceneview.demo.demos.internal

import dev.romainguy.kotlin.math.Quaternion
import dev.romainguy.kotlin.math.cross
import dev.romainguy.kotlin.math.dot
import dev.romainguy.kotlin.math.length
import dev.romainguy.kotlin.math.normalize
import io.github.sceneview.camera.CameraPose
import io.github.sceneview.camera.CameraTimeline
import io.github.sceneview.math.Position
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Transform
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * Twelve keyframes, one a second, joined by a cyclic Catmull–Rom spline: skim the river, bank
 * between stratified sandstone walls, shoot up over the rim, roll, and drop back in. The drone,
 * the chase camera, the gates, and the drawn route all read this one timeline.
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

    private class CachedFrame(val seconds: Float, val frame: CanyonFlightFrame)

    @Volatile
    private var cachedSample: CachedFrame? = null

    fun positionAt(seconds: Float): Position {
        val phase = wrap(seconds) / keyframeSeconds
        val segment = floor(phase).toInt()
        val t = phase - segment
        val count = keyframes.size
        val a = keyframes[(segment - 1).mod(count)]
        val b = keyframes[segment % count]
        val c = keyframes[(segment + 1) % count]
        val d = keyframes[(segment + 2) % count]
        val h = 0.5f * t
        // Scalar Catmull–Rom evaluation avoids ~18 temporary Float3 allocations per call.
        val x = b.x + ((c.x - a.x) + ((a.x * 2f - b.x * 5f + c.x * 4f - d.x) +
            (b.x * 3f - c.x * 3f + d.x - a.x) * t) * t) * h
        val y = b.y + ((c.y - a.y) + ((a.y * 2f - b.y * 5f + c.y * 4f - d.y) +
            (b.y * 3f - c.y * 3f + d.y - a.y) * t) * t) * h
        val z = b.z + ((c.z - a.z) + ((a.z * 2f - b.z * 5f + c.z * 4f - d.z) +
            (b.z * 3f - c.z * 3f + d.z - a.z) * t) * t) * h
        return Position(x, y, z)
    }

    /** The unit direction of travel. */
    fun directionAt(seconds: Float): Position =
        normalize(positionAt(seconds + TANGENT_WINDOW) - positionAt(seconds - TANGENT_WINDOW))

    override fun poseAt(seconds: Float): CameraPose = sample(seconds).camera

    fun sample(seconds: Float): CanyonFlightFrame {
        val time = wrap(seconds)
        cachedSample?.let { if (it.seconds == time) return it.frame }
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
        val focalLength = 13.4 - 1.8 * canyonSmoothstep(10f, 19f, speed)
        return CanyonFlightFrame(camera, drone, focalLength, bank).also {
            cachedSample = CachedFrame(time, it)
        }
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

/** Tube half-thickness of the outer ring in normalized gate-mesh coordinates. */
internal const val CANYON_GATE_TUBE_RADIUS = 0.032f

/** Vertical offset along the spline up vector applied to every racing gate. */
internal const val CANYON_GATE_LIFT = 0.18f

/** Radial pulse gain added to [CANYON_GATE_RADIUS] as the drone passes a gate. */
internal const val CANYON_GATE_FLARE_GAIN = 0.055f

/** Minimum clearance kept above the river surface (`y = 0`) at peak gate flare and any spin. */
internal const val CANYON_GATE_WATER_CLEARANCE = 0.03f

/** Precomputed keyframe gate pose along a [CanyonFlight]. */
internal data class CanyonGatePose(
    val index: Int,
    val time: Float,
    val center: Position,
    val baseRotation: Quaternion,
)

internal fun canyonGatePoses(flight: CanyonFlight): List<CanyonGatePose> =
    flight.keyframes.mapIndexed { index, point ->
        val time = index * flight.keyframeSeconds
        val forward = flight.directionAt(time)
        val right = normalize(cross(forward, Position(y = 1f)))
        val up = cross(right, forward)
        val lifted = point + up * CANYON_GATE_LIFT
        // Keep low skimming gates close to the water without any rotated, flared ring vertex dipping below y = 0.
        val center = Position(lifted.x, maxOf(lifted.y, canyonGateMinCenterY(up, forward)), lifted.z)
        val baseRotation = CameraPose.lookingAt(center, center + forward, up).quaternion
        CanyonGatePose(index, time, center, baseRotation)
    }

internal fun canyonGateTransform(pose: CanyonGatePose, lead: Float, seconds: Float): Transform {
    val flare = canyonGateFlare(lead)
    val halfSpin = canyonGateHalfSpin(seconds, pose.index)
    val rotation = pose.baseRotation * Quaternion(0f, 0f, sin(halfSpin), cos(halfSpin))
    val radius = CANYON_GATE_RADIUS * (1f + CANYON_GATE_FLARE_GAIN * flare)
    return Transform(position = pose.center, quaternion = rotation, scale = Scale(radius))
}

private fun canyonGateMinCenterY(up: Position, forward: Position): Float {
    val maxScale = CANYON_GATE_RADIUS * (1f + CANYON_GATE_FLARE_GAIN)
    val radialExtent = 1f + CANYON_GATE_TUBE_RADIUS
    return maxScale * (radialExtent * abs(up.y) + CANYON_GATE_TUBE_RADIUS * abs(forward.y)) +
        CANYON_GATE_WATER_CLEARANCE
}

/** Exact Mavic 3 motor hub coordinates in model-local space (`dji_mavic_3_v2.glb`). */
internal val CANYON_ROTOR_HUBS = listOf(
    Position(-0.130f, 0.056f, -0.085f),
    Position(0.130f, 0.056f, -0.085f),
    Position(-0.103f, 0.052f, 0.108f),
    Position(0.103f, 0.052f, 0.108f),
)

/** Mavic 3 swept blade disc radius in metres. */
internal const val CANYON_ROTOR_RADIUS = 0.096f

internal data class CanyonFlightFrame(
    val camera: CameraPose,
    val drone: CameraPose,
    val focalLength: Double,
    val bank: Float,
)

/**
 * Projected river-surface headlight pool pose (`y = 0.018f`) and height [presence] (`0..1`) for
 * Dusk flight. `image_texture.mat` keeps baked texel alpha, so [presence] scales the pool footprint
 * smoothly to zero as the drone climbs over the canyon rim.
 */
internal data class CanyonHeadlightPoolSample(
    val position: Position,
    val yawRadians: Float,
    val scale: Scale,
    val presence: Float,
) {
    fun transform(): Transform = Transform(
        position = position,
        quaternion = Quaternion(0f, sin(yawRadians * 0.5f), 0f, cos(yawRadians * 0.5f)),
        scale = scale,
    )
}

/**
 * Computes the world-space water headlight pool ahead of the drone on `y = 0.018f` as a pure
 * function of flight [seconds], shrinking to zero [presence] as the drone climbs over the rim.
 */
internal fun canyonHeadlightPoolSample(flight: CanyonFlight, seconds: Float): CanyonHeadlightPoolSample {
    val altitude = flight.positionAt(seconds).y
    val presence = canyonSmoothstep(4.2f, 1.4f, altitude)
    val aheadPos = flight.positionAt(seconds + 0.28f)
    val dir = flight.directionAt(seconds + 0.22f)
    val yaw = atan2(-dir.x, -dir.z)
    val spread = (0.85f + 0.25f * canyonSmoothstep(0.8f, 3.4f, altitude)) * presence
    return CanyonHeadlightPoolSample(
        position = Position(aheadPos.x, 0.018f, aheadPos.z),
        yawRadians = yaw,
        scale = Scale(spread, 1f, spread),
        presence = presence,
    )
}
