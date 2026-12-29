package io.github.sceneview.demo.demos.internal

import io.github.sceneview.math.Position
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A narrow sandstone gorge that winds round a mesa, with a river at `y = 0`. World units are metres.
 *
 * Everything is a function of the [angle] round the loop and the signed radial `offset` from the
 * middle of the river, so the ground, the water, the arches and the flight share one frame.
 */
internal class CanyonTerrain(private val seed: Int = 1729) {

    /** A stone bridge from wall to wall, at [angle], its underside [clearance] metres over the water. */
    data class Arch(val angle: Float, val clearance: Float, val thickness: Float)

    val arches = listOf(
        Arch(angle = turn(1.55f), clearance = 3.6f, thickness = 0.95f),
        Arch(angle = turn(4.5f), clearance = 3.3f, thickness = 1.25f),
        Arch(angle = turn(5.42f), clearance = 4.6f, thickness = 0.8f),
        Arch(angle = turn(10.45f), clearance = 3.5f, thickness = 1.1f),
    )

    fun height(x: Float, z: Float): Float {
        val stretched = z / Z_STRETCH
        val angle = atan2(stretched, x)
        return heightAt(angle, sqrt(x * x + stretched * stretched) - riverRadius(angle))
    }

    /** Ground height [offset] metres from the middle of the river, positive on the outer bank. */
    fun heightAt(angle: Float, offset: Float): Float {
        val point = riverPoint(angle, offset)
        val erosion = noise(point.x * 0.31f, point.z * 0.31f)
        val flutes = noise(point.x * 1.05f, point.z * 1.05f)
        val distance = abs(offset) + erosion * 0.6f + flutes * 0.24f
        val half = halfWidth(angle)
        // The bed: under water in the middle, dry sand against the walls.
        val bed = -0.55f + 0.85f * canyonSmoothstep(half * 0.45f, half, distance) + 0.07f * flutes
        // The walls: four crisp sandstone cliffs and the shelf ledges between them.
        val climb = ((distance - half) / WALL_RUN).coerceIn(0f, 1f) * LEDGES
        val ledge = floor(climb)
        val terrace = (ledge + canyonSmoothstep(0f, 0.42f, climb - ledge)) / LEDGES
        val wallCrags = 0.22f * noise(point.x * 2.1f, point.z * 2.1f) *
            canyonSmoothstep(half + 0.2f, half + 1.4f, distance)
        val rim = RIM + (if (offset > 0f) 1.5f else 0f) + 1.7f * noise(point.x * 0.11f, point.z * 0.11f)
        val plateau = canyonSmoothstep(half + WALL_RUN, half + WALL_RUN + 3f, distance) *
            (0.5f + 0.55f * erosion)
        return bed + terrace * rim + wallCrags + plateau + buttes(offset, point)
    }

    /** Stepped sandstone mesas and spires inside and outside the loop: they frame the horizon. */
    private fun buttes(offset: Float, point: Position): Float {
        if (offset < 0f) {
            val crown = canyonSmoothstep(0.05f, 0.45f, noise(point.x * 0.09f + 3f, point.z * 0.09f - 2f))
            return 7.2f * canyonSmoothstep(10.8f, 11.8f, -offset) +
                6.2f * canyonSmoothstep(14.2f, 15.1f, -offset) +
                5.5f * crown * canyonSmoothstep(16.2f, 17.2f, -offset)
        }
        val mass = noise(point.x * 0.065f + 7f, point.z * 0.065f - 3f)
        val spire = noise(point.x * 0.14f - 4f, point.z * 0.14f + 5f)
        val firstButte = canyonSmoothstep(-0.08f, 0.14f, mass) * canyonSmoothstep(11.8f, 13.0f, offset)
        val outerMesa = canyonSmoothstep(20.5f, 22.0f, offset)
        val pinnacle = canyonSmoothstep(0.28f, 0.42f, spire) * canyonSmoothstep(13.5f, 14.5f, offset)
        return 8.5f * firstButte +
            (10.5f + 5.5f * canyonSmoothstep(-0.2f, 0.35f, mass)) * outerMesa +
            6.5f * pinnacle
    }

    fun halfWidth(angle: Float) = 2.75f + 0.45f * sin(4f * angle + 1.1f)

    private fun noise(x: Float, z: Float) = canyonNoise(x, z, seed)

    companion object {
        const val WALL_RUN = 2.7f
        private const val LEDGES = 4f
        private const val RIM = 8.6f
        private const val Z_STRETCH = 0.82f

        /** The angle of a point [keyframe] twelfths of the way round the loop. */
        fun turn(keyframe: Float): Float = -0.65f + (2 * PI * keyframe / CANYON_KEYFRAMES).toFloat()

        fun riverRadius(angle: Float) =
            25f + 3.4f * sin(2f * angle + 0.3f) + 2.3f * sin(3f * angle - 0.4f) + 1.7f * sin(5f * angle + 0.9f)

        fun riverPoint(angle: Float, offset: Float, height: Float = 0f): Position {
            val radius = riverRadius(angle) + offset
            return Position(radius * cos(angle), height, Z_STRETCH * radius * sin(angle))
        }
    }
}

internal const val CANYON_KEYFRAMES = 12

/** Height of an arch's spine, [across] going from -1 (inner wall) to 1 (outer wall). */
internal fun CanyonTerrain.Arch.spineHeight(across: Float) =
    clearance + thickness - 1.9f * across * across

/** Bilinear value noise in `-1..1`; [period] cells wrap [x], for a texture that tiles. */
internal fun canyonNoise(x: Float, y: Float, seed: Int, period: Int = 0): Float {
    val i = floor(x).toInt()
    val j = floor(y).toInt()
    fun hash(column: Int, row: Int): Float {
        val wrapped = if (period > 0) column.mod(period) else column
        var bits = seed xor (wrapped * 0x1f123bb5) xor (row * 0x5f356495)
        bits = (bits xor (bits ushr 16)) * 0x045d9f3b
        bits = (bits xor (bits ushr 16)) * 0x045d9f3b
        return ((bits xor (bits ushr 16)) ushr 8) / 8388608f - 1f
    }
    val u = canyonSmoothstep(0f, 1f, x - i)
    val v = canyonSmoothstep(0f, 1f, y - j)
    return canyonMix(
        canyonMix(hash(i, j), hash(i + 1, j), u),
        canyonMix(hash(i, j + 1), hash(i + 1, j + 1), u),
        v,
    )
}

internal fun canyonSmoothstep(from: Float, to: Float, value: Float): Float = smoothstep(from, to, value)

internal fun canyonMix(a: Float, b: Float, fraction: Float) = a + (b - a) * fraction

/** A bump of height 1 at 0, and practically 0 two units away. */
internal fun canyonPulse(value: Float) = exp(-value * value)

/**
 * Fades each canyon gate in well ahead of the drone and chase camera so a gate right in front
 * of the lens never turns into a bright full-screen ring on frame 0 or in flight.
 */
internal fun canyonGateAlpha(lead: Float): Float =
    canyonSmoothstep(0.08f, 0.42f, lead) * (1f - canyonSmoothstep(3.2f, 4.4f, lead))

internal fun canyonGateFlare(lead: Float): Float = canyonPulse((lead - 0.22f) / 0.16f)
