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
 * A narrow Navajo sandstone gorge winding round sculpted monument mesas, with natural stone
 * arches and a river at `y = 0`. World units are metres.
 *
 * Everything is a function of the [angle] round the loop and the signed radial `offset` from the
 * middle of the river, so the riverbed, the fractured walls, the arches, and the flight
 * share one frame.
 */
internal class CanyonTerrain(private val seed: Int = 1729) {

    /** A stone bridge anchored into both cliffs at [angle], its underside [clearance] metres over water. */
    data class Arch(val angle: Float, val clearance: Float, val thickness: Float)

    val arches = listOf(
        Arch(angle = turn(1.42f), clearance = 3.9f, thickness = 1.05f),
        Arch(angle = turn(4.50f), clearance = 3.6f, thickness = 1.25f),
        Arch(angle = turn(5.48f), clearance = 4.9f, thickness = 0.90f),
        Arch(angle = turn(10.45f), clearance = 3.8f, thickness = 1.15f),
    )

    fun height(x: Float, z: Float): Float {
        val stretched = z / Z_STRETCH
        val angle = atan2(stretched, x)
        return heightAt(angle, sqrt(x * x + stretched * stretched) - riverRadius(angle))
    }

    /** Ground height [offset] metres from the middle of the river, positive on the outer bank. */
    fun heightAt(angle: Float, offset: Float): Float {
        val point = riverPoint(angle, offset)
        // Broad and medium geological faults resolved cleanly by the grid (avoid high-freq aliasing).
        val erosion = noise(point.x * 0.22f, point.z * 0.22f)
        val mediumSculpt = noise(point.x * 0.44f + 2.7f, point.z * 0.44f - 1.9f)
        val ridgeA = 1f - abs(noise(point.x * 0.32f + 4.1f, point.z * 0.32f - 2.3f))
        val ridgeB = 1f - abs(noise(point.x * 0.58f - 1.7f, point.z * 0.58f + 5.9f))
        val fins = (ridgeA * 0.65f + ridgeB * 0.35f) - 0.5f

        val half = halfWidth(angle)
        // Meandering river asymmetry: inner bends form gentle gravel/sand bars; outer bends undercut steeper walls.
        val curveBias = sin(2f * angle + 0.3f) * 0.45f + sin(3f * angle - 0.4f) * 0.35f + sin(5f * angle + 0.9f) * 0.20f
        val innerBar = canyonSmoothstep(0.05f, 0.85f, if (offset < 0f) curveBias else -curveBias)

        val distance = abs(offset) + erosion * 0.68f + mediumSculpt * 0.24f + fins * 0.38f *
            canyonSmoothstep(half + 0.2f, half + 2.2f, abs(offset))
        // The bed: deep submerged channel in the middle, sloping cobble/sand bars toward the bank.
        val bed = -0.58f + 0.86f * canyonSmoothstep(half * (0.40f + 0.12f * innerBar), half + 0.12f * innerBar, distance) +
            0.05f * mediumSculpt
        // Six stepped sandstone cliff bands with steep vertical risers and clear horizontal ledges.
        val climb = ((distance - half) / WALL_RUN).coerceIn(0f, 1f) * LEDGES
        val ledge = floor(climb)
        val frac = climb - ledge
        val cliffRiser = 0.78f * canyonSmoothstep(0.03f, 0.20f, frac) + 0.22f * frac
        val terrace = (ledge + cliffRiser) / LEDGES

        val wallSculpt = (0.14f * mediumSculpt + 0.26f * fins) *
            canyonSmoothstep(half + 0.25f, half + 1.50f, distance)
        val rim = RIM + (if (offset > 0f) 1.7f else 0.2f) + 2.0f * noise(point.x * 0.095f, point.z * 0.095f)
        val plateau = canyonSmoothstep(half + WALL_RUN, half + WALL_RUN + 3.4f, distance) *
            (0.45f + 0.60f * erosion + 0.25f * ridgeA)
        return bed + terrace * rim + wallSculpt + plateau + buttes(offset, point)
    }

    /** Inner gravel-bar factor (`0..1`) at [angle] on the given bank [side] (`-1` or `+1`). */
    fun pointBarFactor(angle: Float, side: Float): Float {
        val curveBias = sin(2f * angle + 0.3f) * 0.45f + sin(3f * angle - 0.4f) * 0.35f + sin(5f * angle + 0.9f) * 0.20f
        return canyonSmoothstep(-0.15f, 0.75f, if (side < 0f) curveBias else -curveBias)
    }

    /** Layered monument mesas and distant canyon rims framing the horizon over the rim. */
    private fun buttes(offset: Float, point: Position): Float {
        if (offset < 0f) {
            val crown = canyonSmoothstep(-0.18f, 0.48f, noise(point.x * 0.075f + 3f, point.z * 0.075f - 2f))
            val spire = 1f - abs(noise(point.x * 0.14f - 5f, point.z * 0.14f + 4f))
            return 7.4f * canyonSmoothstep(10.2f, 12.1f, -offset) +
                5.8f * canyonSmoothstep(13.6f, 15.8f, -offset) +
                4.6f * (0.65f * crown + 0.35f * spire) * canyonSmoothstep(15.6f, 18.2f, -offset)
        }
        val mass = noise(point.x * 0.052f + 7f, point.z * 0.052f - 3f)
        val distantMass = noise(point.x * 0.032f - 11f, point.z * 0.032f + 9f)
        val firstButte = canyonSmoothstep(-0.15f, 0.24f, mass) * canyonSmoothstep(11.8f, 14.2f, offset)
        val outerMesa = canyonSmoothstep(19.5f, 22.5f, offset)
        val farEscarpment = canyonSmoothstep(33.0f, 41.0f, offset) *
            canyonSmoothstep(-0.20f, 0.35f, distantMass)
        return 8.0f * firstButte +
            (9.8f + 5.2f * canyonSmoothstep(-0.25f, 0.42f, mass)) * outerMesa +
            (11.5f + 7.5f * (1f - abs(distantMass))) * farEscarpment
    }

    fun halfWidth(angle: Float) = 2.75f + 0.45f * sin(4f * angle + 1.1f)

    private fun noise(x: Float, z: Float) = canyonNoise(x, z, seed)

    companion object {
        const val WALL_RUN = 2.9f
        private const val LEDGES = 6f
        private const val RIM = 9.2f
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
internal fun CanyonTerrain.Arch.spineHeight(across: Float): Float =
    clearance + thickness - 0.65f * across * across

/** Bilinear value noise in `-1..1`; [period] cells wrap [x], for a texture that tiles. */
internal fun canyonNoise(x: Float, y: Float, seed: Int, period: Int = 0): Float {
    val i = floor(x).toInt()
    val j = floor(y).toInt()
    fun hash(column: Int, row: Int): Float {
        val wrapped = if (period > 0) column.mod(period) else column
        var bits = (seed * 0x27d4eb2d) xor (wrapped * 0x1f123bb5) xor (row * 0x5f356495)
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

/** Half-angle argument for the reticle spin: completes four exact turns per 12 s loop. */
internal fun canyonGateHalfSpin(seconds: Float, index: Int): Float =
    ((seconds / 3f + index * 0.52f) * PI).toFloat()
