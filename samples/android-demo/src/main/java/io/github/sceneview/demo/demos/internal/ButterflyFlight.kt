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
 *
 * The route is a rose: petals that turn round the axis of the picture and cross it again and
 * again, so that whoever holds the phone still keeps seeing butterflies sweep in from the edges,
 * and whoever turns finds them all round. The whole swarm turns the same way.
 */
internal class ButterflyFlight(
    seed: Int,
    private val takeoffDelay: Float,
    val perchX: Float,
    val perchY: Float,
    val perchZ: Float,
) {
    companion object {
        const val ROOM_RADIUS = 1.3f
        const val ROOM_DEPTH = 1.7f
        /** Nearest a flying butterfly comes to the phone: close enough to brush past it. */
        const val CAMERA_DISTANCE = 0.24f
        const val MAX_SPEED = 2.2f
        const val FLIGHT_SECONDS = 9f
        private const val REST_SECONDS = 4.5f
        private const val MAX_STEP = 1f / 120f
        private const val CLEARANCE = CAMERA_DISTANCE + 0.005f
        // A perched butterfly stays in view while someone leans in to look at it.
        private const val HIDE_DISTANCE = 0.12f
        private const val STEER_DISTANCE = 0.55f
        /** How far under its perch a butterfly may dip in front of a wall; never through a table. */
        const val WALL_DIP = 0.4f
        private const val EPSILON = 0.00001f
        private const val PI = 3.1415927f
    }

    private val routeAngle: Float
    private val reach: Float
    private val height: Float
    private val petals: Float
    private val flutter: Float

    init {
        val random = Random(seed)
        // It leaves outward from where it sits on the picture.
        val outward = if (perchX == 0f && perchZ == 0f) 0f else atan2(perchZ, perchX)
        routeAngle = outward + (random.nextFloat() - 0.5f) * 1.2f
        reach = 0.3f + 0.45f * random.nextFloat()
        height = 0.32f + 0.95f * random.nextFloat()
        petals = 2f + 1.5f * random.nextFloat()
        flutter = random.nextFloat() * 2f * PI
    }

    private var wait = takeoffDelay
    private var progress = -1f
    private var returning = false

    private var goalX = perchX
    private var goalY = perchY
    private var goalZ = perchZ

    var x = perchX
        private set
    var y = perchY
        private set
    var z = perchZ
        private set
    val restYaw = wrap(PI / 2f - routeAngle)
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
                sampleRoute(progress)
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
        // A camera can move onto a butterfly faster than it can escape: hide it rather than
        // fill the screen with the inside of a wing.
        val distance = length(x - cameraX, y - cameraY, z - cameraZ)
        clearOfCamera = isPerched || distance >= HIDE_DISTANCE
    }

    private fun sampleRoute(time: Float) {
        if (time >= FLIGHT_SECONDS) {
            goalX = perchX
            goalY = perchY
            goalZ = perchZ
            return
        }
        val u = time / FLIGHT_SECONDS
        // Zero with zero slope at both ends: a soft takeoff, and a landing exactly on the perch.
        val away = smoothstep(u / 0.22f) * (1f - smoothstep((u - 0.76f) / 0.24f))
        val angle = routeAngle + 1.15f * 2f * PI * u
        val radius = reach * away * sin(petals * 2f * PI * u)
        val rise = height * away * (0.72f + 0.28f * sin(u * 4f * PI + flutter))
        // The bob of a butterfly's flight.
        val bob = 0.04f * away
        goalX = perchX + radius * cos(angle) + bob * sin(time * 7.3f + flutter)
        goalY = min(perchY + rise + bob * sin(time * 11.9f + flutter), ROOM_DEPTH)
        goalZ = perchZ + radius * sin(angle) + bob * cos(time * 6.1f + flutter)
    }

    private fun smoothstep(value: Float): Float {
        val t = value.coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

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
        if (distance < STEER_DISTANCE + 0.1f) {
            val nx = if (distance > EPSILON) rx / distance else 0f
            val ny = if (distance > EPSILON) ry / distance else 1f
            val nz = if (distance > EPSILON) rz / distance else 0f
            val radial = dx * nx + dy * ny + dz * nz
            val closest = (-radial * distance / (goalDistance * goalDistance).coerceAtLeast(EPSILON)).coerceIn(0f, 1f)
            val miss = length(rx + dx * closest, ry + dy * closest, rz + dz * closest)
            val steeringDistance = if (goalX == perchX && goalY == perchY && goalZ == perchZ) {
                // Wider than the sphere itself: a grazing line home would be clipped against it
                // on every step, and leave the butterfly hanging beside the phone.
                CLEARANCE + 0.015f
            } else {
                0.4f
            }
            if (distance < CAMERA_DISTANCE || (radial < 0f && miss < steeringDistance)) {
                avoiding = true
                // Blend into a tangent as the intended segment approaches the sphere.
                // For a head-on goal, choose a tangent in the image plane.
                val blend = ((0.4f - miss) / (0.4f - CLEARANCE - 0.02f)).coerceIn(0f, 1f)
                dx -= radial * nx * blend
                dy -= radial * ny * blend
                dz -= radial * nz * blend
                if (length(dx, dy, dz) < 0.01f) {
                    dx += (if (abs(ny) > 0.9f) 1f else -nz) * blend
                    dz += nx * blend
                }
                val outwardBias = ((0.32f - distance) * 4f).coerceAtLeast(0f) * blend
                dx += nx * outwardBias
                dy += ny * outwardBias
                dz += nz * outwardBias
                // Always round the same side, the way the swarm turns: no dead point behind the phone.
                dx -= nz * 0.25f * blend
                dz += nx * 0.25f * blend
            }
        }

        val speedFraction = min(1f, MAX_SPEED * dt / length(dx, dy, dz).coerceAtLeast(EPSILON))
        val reachGoal = !avoiding && speedFraction == 1f
        var nextX = if (reachGoal) goalX else x + dx * speedFraction
        var nextY = (if (reachGoal) goalY else y + dy * speedFraction).coerceIn(perchY, ROOM_DEPTH)
        var nextZ = if (reachGoal) goalZ else z + dz * speedFraction
        val radius = sqrt(nextX * nextX + nextZ * nextZ)
        if (radius > ROOM_RADIUS) {
            nextX *= ROOM_RADIUS / radius
            nextZ *= ROOM_RADIUS / radius
        }

        // The image plane is the lower bound in local Y. The world-height bound also keeps a
        // butterfly over the table the picture lies on; in front of a wall it may dip a little.
        dx = nextX - x
        dy = nextY - y
        dz = nextZ - z
        val currentHeight = (x - perchX) * upX + (y - perchY) * upY + (z - perchZ) * upZ
        val heightChange = dx * upX + dy * upY + dz * upZ
        val dip = WALL_DIP * sqrt(upX * upX + upZ * upZ).coerceAtMost(1f)
        // Slides along that floor rather than stopping on it.
        val under = -dip - (currentHeight + heightChange)
        if (under > 0f && heightChange < 0f) {
            val lift = min(under, -heightChange)
            nextX += upX * lift
            nextY = (nextY + upY * lift).coerceIn(perchY, ROOM_DEPTH)
            nextZ += upZ * lift
            dx = nextX - x
            dy = nextY - y
            dz = nextZ - z
        }
        var fraction = 1f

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
        val targetPitch = if (moving) atan2(dy, planar).coerceIn(-0.7f, 0.7f) else 0f
        val targetBank = if (moving) (turn * -0.9f).coerceIn(-0.6f, 0.6f) else 0f
        yaw = wrap(yaw + turn.coerceIn(-7f * dt, 7f * dt))
        pitch = approach(pitch, targetPitch * (1f - landingBlend), 4f * dt)
        bank = approach(bank, targetBank * (1f - landingBlend), 3f * dt)
        flapSpeed = approach(flapSpeed, if (progress >= 0f || returning) 2.4f else 0.5f, 4f * dt)
    }

    private fun wrap(angle: Float) = (angle + 3f * PI) % (2f * PI) - PI

    private fun approach(value: Float, target: Float, change: Float) =
        value + (target - value).coerceIn(-change, change)

    private fun length(x: Float, y: Float, z: Float) = sqrt(x * x + y * y + z * z)
}

/** Where one butterfly of the swarm sits, how big it is and when it leaves. */
internal class ButterflyPerch(val x: Float, val y: Float, val z: Float, val size: Float, val takeoffDelay: Float)

/**
 * [count] butterflies laid over a [width] x [depth] metre picture like the seeds of a sunflower,
 * so that they cover it evenly. The middle one leaves first and the edge last: a burst.
 */
internal fun butterflyPerches(count: Int, width: Float, depth: Float, seed: Int): List<ButterflyPerch> {
    val random = Random(seed)
    val span = (min(width, depth) * 0.3f).coerceIn(0.035f, 0.13f)
    return List(count) { index ->
        val angle = index * 2.3999632f
        val radius = sqrt((index + 0.5f) / count) * 0.46f
        val size = span * (0.75f + 0.55f * random.nextFloat())
        ButterflyPerch(
            x = cos(angle) * radius * width,
            // The wings open away from the picture; each sits a hair over its neighbours.
            y = 0.004f + size * 0.06f + index * 0.0006f,
            z = sin(angle) * radius * depth,
            size = size,
            takeoffDelay = PERCHED_SECONDS + index * BURST_SECONDS / count,
        )
    }
}

/** Long enough to see the picture covered in butterflies before they burst out of it. */
private const val PERCHED_SECONDS = 1.4f
private const val BURST_SECONDS = 1.3f
