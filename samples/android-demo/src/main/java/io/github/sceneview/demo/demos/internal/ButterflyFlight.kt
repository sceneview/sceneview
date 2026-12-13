package io.github.sceneview.demo.demos.internal

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * One butterfly's flight in image space: X/Z are in the picture and +Y points into the room.
 * The caller supplies the camera and world-up in that same space. Only the controls are seeded;
 * a replay also needs the same frame times and tracking/camera input.
 */
internal class ButterflyFlight(
    seed: Int,
    private val takeoffDelay: Float,
    val perchX: Float,
    val perchY: Float,
    val perchZ: Float,
) {
    companion object {
        const val ROOM_RADIUS = 1.2f
        const val ROOM_DEPTH = 1f
        const val CAMERA_DISTANCE = 0.35f
        const val MAX_SPEED = 1.8f
        const val FLIGHT_SECONDS = 7.2f
        private const val REST_SECONDS = 5f
        private const val MAX_STEP = 1f / 120f
        private const val CLEARANCE = CAMERA_DISTANCE + 0.005f
        private const val EPSILON = 0.00001f
        private const val PI = 3.1415927f
    }

    private val direction: Float
    private val routeAngle: Float
    private val reach: Float
    private val height: Float

    init {
        val random = Random(seed)
        direction = if (random.nextBoolean()) 1f else -1f
        routeAngle = random.nextFloat() * 2f * PI
        reach = 0.85f + 0.15f * random.nextFloat()
        height = 0.8f + 0.2f * random.nextFloat()
    }

    private var wait = takeoffDelay
    private var progress = -1f
    private var returning = false

    // A uniform cubic B-spline. Tripled endpoint controls give exact perches and zero
    // takeoff/landing velocity. Nonnegative weights keep the curve inside its control hull.
    private val across = floatArrayOf(0f, 0f, 0f, 0.18f, 0.91f, 0.47f, -0.75f, -0.58f, 0f, 0f, 0f)
    private val outward = floatArrayOf(0f, 0f, 0f, 0.28f, 0.64f, 0.88f, 0.73f, 0.36f, 0f, 0f, 0f)
    private val along = floatArrayOf(0f, 0f, 0f, 0.16f, 0.29f, 0.78f, 0.65f, 0.21f, 0f, 0f, 0f)
    private var goalX = perchX
    private var goalY = perchY
    private var goalZ = perchZ

    var x = perchX
        private set
    var y = perchY
        private set
    var z = perchZ
        private set
    val restYaw = wrap(routeAngle)
    var yaw = restYaw
        private set
    var pitch = 0f
        private set
    var bank = 0f
        private set
    var flapSpeed = 0.55f
        private set
    var clearOfCamera = true
        private set
    val isPerched get() = x == perchX && y == perchY && z == perchZ

    fun advance(
        seconds: Float,
        tracking: Boolean,
        cameraX: Float,
        cameraY: Float,
        cameraZ: Float,
        upX: Float = 0f,
        upY: Float = 1f,
        upZ: Float = 0f,
    ) {
        if (!tracking) {
            returning = !isPerched
            progress = -1f
            wait = takeoffDelay
        }
        var remaining = seconds
        while (remaining > EPSILON) {
            val step = min(remaining, MAX_STEP)
            remaining -= step
            if (tracking && progress < 0f && !returning) {
                wait -= step
                if (wait <= 0f) progress = 0f
            }
            if (progress >= 0f) {
                progress = min(progress + step, FLIGHT_SECONDS)
                sampleRoute(progress, upX, upY, upZ)
                if (progress == FLIGHT_SECONDS) {
                    returning = true
                    progress = -1f
                    wait = REST_SECONDS
                }
            } else {
                goalX = perchX
                goalY = perchY
                goalZ = perchZ
            }
            val oldX = x
            val oldY = y
            val oldZ = z
            if (returning || progress >= 0f) {
                steer(step, cameraX, cameraY, cameraZ, upX, upY, upZ)
            }
            if (returning && isPerched) returning = false
            orient(step, x - oldX, y - oldY, z - oldZ)
        }
        // A camera can move into the sphere between frames faster than a butterfly can
        // escape. Hide it during that overlap, then show it once steering has cleared it.
        val distance = length(x - cameraX, y - cameraY, z - cameraZ)
        clearOfCamera = distance >= if (clearOfCamera) CAMERA_DISTANCE else CLEARANCE
    }

    private fun sampleRoute(time: Float, upX: Float, upY: Float, upZ: Float) {
        if (time >= FLIGHT_SECONDS) {
            goalX = perchX
            goalY = perchY
            goalZ = perchZ
            return
        }
        val segment = time * (across.size - 3) / FLIGHT_SECONDS
        val i = segment.toInt().coerceAtMost(across.size - 4)
        val t = segment - i
        val s = 1f - t
        val a = s * s * s / 6f
        val b = (4f - 6f * t * t + 3f * t * t * t) / 6f
        val c = (4f - 6f * s * s + 3f * s * s * s) / 6f
        val d = t * t * t / 6f
        val lateral = spline(across, i, a, b, c, d) * reach * direction
        val rise = spline(outward, i, a, b, c, d) * height
        val forward = spline(along, i, a, b, c, d) * reach

        // On a wall, aim the loop upward in the picture. On a table, vary its azimuth by
        // seed. The steering step still clips against the perch's world height on a tilt.
        val tangentUp = sqrt(upX * upX + upZ * upZ)
        val angle = if (tangentUp < 0.05f && upY > 0f) routeAngle else atan2(upX, upZ)
        val sinAngle = sin(angle)
        val cosAngle = cos(angle)
        goalX = perchX + lateral * cosAngle + forward * sinAngle
        goalY = min(perchY + rise, ROOM_DEPTH)
        goalZ = perchZ - lateral * sinAngle + forward * cosAngle
    }

    private fun spline(values: FloatArray, i: Int, a: Float, b: Float, c: Float, d: Float) =
        values[i] * a + values[i + 1] * b + values[i + 2] * c + values[i + 3] * d

    private fun steer(
        dt: Float, cameraX: Float, cameraY: Float, cameraZ: Float,
        upX: Float, upY: Float, upZ: Float,
    ) {
        var dx = goalX - x
        var dy = goalY - y
        var dz = goalZ - z
        val goalDistance = length(dx, dy, dz)
        val rx = x - cameraX
        val ry = y - cameraY
        val rz = z - cameraZ
        val distance = length(rx, ry, rz)
        var avoiding = false
        if (distance < 0.65f) {
            val nx = if (distance > EPSILON) rx / distance else 0f
            val ny = if (distance > EPSILON) ry / distance else 1f
            val nz = if (distance > EPSILON) rz / distance else 0f
            val radial = dx * nx + dy * ny + dz * nz
            val closest = (-radial / (goalDistance * goalDistance).coerceAtLeast(EPSILON)).coerceIn(0f, 1f)
            val miss = length(rx + dx * closest, ry + dy * closest, rz + dz * closest)
            val steeringDistance = if (goalX == perchX && goalY == perchY && goalZ == perchZ) {
                CAMERA_DISTANCE
            } else {
                0.5f
            }
            if (distance < CAMERA_DISTANCE || (radial < 0f && miss < steeringDistance)) {
                avoiding = true
                // Blend into a tangent as the intended segment approaches the sphere.
                // For a head-on goal, choose a tangent in the image plane.
                val blend = ((0.5f - miss) / (0.5f - CLEARANCE)).coerceIn(0f, 1f)
                dx -= radial * nx * blend
                dy -= radial * ny * blend
                dz -= radial * nz * blend
                if (length(dx, dy, dz) < 0.01f) {
                    dx += (if (abs(ny) > 0.9f) 1f else -nz) * direction * blend
                    dz += nx * direction * blend
                }
                val outwardBias = ((0.43f - distance) * 4f).coerceAtLeast(0f) * blend
                dx += nx * outwardBias
                dy += ny * outwardBias
                dz += nz * outwardBias
            }
        }

        val speedFraction = min(1f, MAX_SPEED * dt / length(dx, dy, dz).coerceAtLeast(EPSILON))
        val reachGoal = !avoiding && speedFraction == 1f
        var nextX = if (reachGoal) goalX else x + dx * speedFraction
        val nextY = (if (reachGoal) goalY else y + dy * speedFraction).coerceIn(perchY, ROOM_DEPTH)
        var nextZ = if (reachGoal) goalZ else z + dz * speedFraction
        val radius = sqrt(nextX * nextX + nextZ * nextZ)
        if (radius > ROOM_RADIUS) {
            nextX *= ROOM_RADIUS / radius
            nextZ *= ROOM_RADIUS / radius
        }

        // The image plane is the lower bound in local Y. The world-height bound also
        // prevents diving under the perch when the image is vertical or tilted.
        dx = nextX - x
        dy = nextY - y
        dz = nextZ - z
        val currentHeight = (x - perchX) * upX + (y - perchY) * upY + (z - perchZ) * upZ
        val heightChange = dx * upX + dy * upY + dz * upZ
        var fraction = if (currentHeight + heightChange < -EPSILON && heightChange < 0f) {
            min(1f, currentHeight.coerceAtLeast(0f) / -heightChange)
        } else {
            1f
        }

        // Clip the whole step at first contact, including when a long frame or a boundary
        // projection would otherwise carry it through the exclusion sphere.
        val stepSquared = dx * dx + dy * dy + dz * dz
        val dot = rx * dx + ry * dy + rz * dz
        val offset = distance * distance - CAMERA_DISTANCE * CAMERA_DISTANCE
        val discriminant = dot * dot - stepSquared * offset
        if (dot < 0f) {
            if (offset >= 0f && discriminant > 0f && stepSquared > 0f) {
                fraction = min(fraction, (offset / (-dot + sqrt(discriminant)) - 0.0001f).coerceAtLeast(0f))
            } else if (offset < 0f) {
                fraction = 0f
            }
        }
        x = if (fraction == 1f) nextX else x + dx * fraction
        y = if (fraction == 1f) nextY else y + dy * fraction
        z = if (fraction == 1f) nextZ else z + dz * fraction
    }

    private fun orient(dt: Float, dx: Float, dy: Float, dz: Float) {
        val planar = sqrt(dx * dx + dz * dz)
        val moving = planar > EPSILON || abs(dy) > EPSILON
        val landingBlend = when {
            isPerched -> 1f
            progress >= 0f -> (progress - FLIGHT_SECONDS + 1f).coerceIn(0f, 1f)
            else -> 0f
        }
        val heading = if (planar > EPSILON) atan2(dx, dz) else yaw
        val turn = wrap(heading + wrap(restYaw - heading) * landingBlend - yaw)
        val targetPitch = if (moving) atan2(dy, planar).coerceIn(-0.55f, 0.55f) else 0f
        val targetBank = if (moving) (turn * -0.38f).coerceIn(-0.33f, 0.33f) else 0f
        yaw = wrap(yaw + turn.coerceIn(-5f * dt, 5f * dt))
        pitch = approach(pitch, targetPitch * (1f - landingBlend), 4f * dt)
        bank = approach(bank, targetBank * (1f - landingBlend), 3f * dt)
        flapSpeed = approach(flapSpeed, if (progress >= 0f || returning) 1.7f else 0.55f, 4f * dt)
    }

    private fun wrap(angle: Float) = (angle + 3f * PI) % (2f * PI) - PI

    private fun approach(value: Float, target: Float, change: Float) =
        value + (target - value).coerceIn(-change, change)

    private fun length(x: Float, y: Float, z: Float) = sqrt(x * x + y * y + z * z)
}
