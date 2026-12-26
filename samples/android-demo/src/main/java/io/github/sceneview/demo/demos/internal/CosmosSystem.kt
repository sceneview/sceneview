package io.github.sceneview.demo.demos.internal

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/**
 * Where the Star scene's camera is looking: the whole system, the star up close, or the
 * ringed world it follows along its orbit.
 */
internal enum class CosmosFocus {
    System,
    Star,
    Planet,
}

/**
 * The ringed world of the Cosmos Star scene: its sizes and its orbit, its ring and trail meshes,
 * the tap test, and the easing of a flight between two of [CosmosRig]'s poses. Pure functions,
 * so the whole choreography is covered by JVM tests and the QA captures are reproducible.
 *
 * Units are the star's: the plasma star is a unit sphere at the origin.
 */
internal object CosmosSystem {

    const val ORBIT_RADIUS = 3.3f
    const val PLANET_RADIUS = 0.3f
    const val RING_INNER = 0.42f
    const val RING_OUTER = 0.74f

    /** Degrees the planet travels along its orbit per second. */
    private const val ORBIT_DEGREES_PER_SECOND = 6f

    /** Where it is at time zero: right of the star and a little beyond it, so its day side shows. */
    private const val ORBIT_PHASE_DEGREES = 7f

    /** Arc of the orbit trail behind the planet, in degrees. */
    const val TRAIL_DEGREES = 110f

    /** The share of the viewport's half extents the system may fill: room for the chrome. */
    const val SYSTEM_COVER_X = 0.9f
    const val SYSTEM_COVER_Y = 0.6f

    /** A flight, start to settle, in seconds. */
    const val FLY_SECONDS = 1.4f

    /** A camera pose: eye, target and up, three floats each. */
    const val POSE_FLOATS = 9

    /** tan(half vertical FOV) of the default 28 mm lens on a 24 mm sensor height. */
    const val TAN_HALF_VERTICAL_FOV = 12f / 28f

    const val DEG = (PI / 180.0).toFloat()

    /** The planet's angle along its orbit at [time], in radians. */
    fun orbitAngle(time: Float): Float = (ORBIT_PHASE_DEGREES + ORBIT_DEGREES_PER_SECOND * time) * DEG

    /**
     * The design system's `ease-expressive`, cubic-bezier(0.2, 0, 0, 1): a quick start that
     * settles long and soft, like the app's camera fly-in.
     */
    fun easeExpressive(t: Float): Float {
        if (t <= 0f) return 0f
        if (t >= 1f) return 1f
        // x(s) is monotonic on [0, 1]: bisect for the parameter whose x is t, return its y.
        var lo = 0f
        var hi = 1f
        repeat(24) {
            val s = 0.5f * (lo + hi)
            if (bezier(s, 0.2f, 0f) < t) lo = s else hi = s
        }
        return bezier(0.5f * (lo + hi), 0f, 1f)
    }

    private fun bezier(s: Float, p1: Float, p2: Float): Float {
        val u = 1f - s
        return 3f * u * u * s * p1 + 3f * u * s * s * p2 + s * s * s
    }

    // ─── Touch ──────────────────────────────────────────────────────────────────────────────

    /**
     * What a tap at viewport pixel ([x], [y]) on a [width] × [height] viewport lands on, with
     * the camera at [pose] at [time]: the planet (rings included) first, being in front, then
     * the star; null for empty space. A target smaller than [minRadiusPx] on screen is hit
     * within that radius, so the planet stays easy to tap from the far view.
     */
    fun hit(
        pose: FloatArray,
        time: Float,
        width: Float,
        height: Float,
        x: Float,
        y: Float,
        minRadiusPx: Float,
    ): CosmosFocus? {
        if (width <= 0f || height <= 0f) return null
        val aspect = width / height
        val targets = listOf(
            CosmosFocus.Planet to (CosmosRig().planetPosition(time, aspect) to RING_OUTER),
            CosmosFocus.Star to (floatArrayOf(0f, 0f, 0f) to 1f),
        )
        for ((focus, target) in targets) {
            val (center, radius) = target
            val s = project(pose, aspect, center) ?: continue
            val px = (s[0] + 1f) * 0.5f * width
            val py = (1f - s[1]) * 0.5f * height
            val radiusPx = radius / (s[2] * TAN_HALF_VERTICAL_FOV) * 0.5f * height
            if (hypot(x - px, y - py) <= max(radiusPx, minRadiusPx)) return focus
        }
        return null
    }

    /**
     * Where world point [p] lands for a camera at [pose]: normalised device x and y in [-1, 1]
     * across the viewport, and the depth along the view axis; null behind the camera.
     */
    fun project(pose: FloatArray, aspect: Float, p: FloatArray): FloatArray? {
        val axes = FloatArray(9).also { cameraBasis(pose, it) }
        fun along(axis: Int) = (p[0] - pose[0]) * axes[axis] +
            (p[1] - pose[1]) * axes[axis + 1] + (p[2] - pose[2]) * axes[axis + 2]
        val depth = along(6)
        if (depth <= 1e-3f) return null
        val tanH = TAN_HALF_VERTICAL_FOV * aspect
        return floatArrayOf(along(0) / (depth * tanH), along(3) / (depth * TAN_HALF_VERTICAL_FOV), depth)
    }

    /** A flat ring still gets a box with some thickness, so culling never sees a degenerate one. */
    private const val RING_BOUNDS_PAD = 0.01f

    // ─── Geometry ───────────────────────────────────────────────────────────────────────────

    /**
     * The rings: a flat annulus in the XZ plane from [inner] to [outer], [segments] around.
     * Sprite layout (the ring material reads only the position), so it uploads like the rest.
     */
    fun ring(inner: Float = RING_INNER, outer: Float = RING_OUTER, segments: Int = 128): GlowMesh {
        val vertices = FloatArray(segments * 2 * SPRITE_STRIDE)
        val indices = IntArray(segments * 6)
        for (i in 0 until segments) {
            val a = i * 2f * PI.toFloat() / segments
            for ((k, r) in floatArrayOf(inner, outer).withIndex()) {
                val o = (i * 2 + k) * SPRITE_STRIDE
                vertices[o] = r * cos(a)
                vertices[o + 2] = r * sin(a)
                vertices[o + 3] = 1f
                vertices[o + 4] = 1f
                vertices[o + 5] = 1f
                vertices[o + 6] = 1f
            }
            val a0 = i * 2
            val b0 = ((i + 1) % segments) * 2
            val o = i * 6
            indices[o] = a0
            indices[o + 1] = a0 + 1
            indices[o + 2] = b0
            indices[o + 3] = a0 + 1
            indices[o + 4] = b0 + 1
            indices[o + 5] = b0
        }
        return GlowMesh(
            vertices,
            indices,
            SPRITE_STRIDE,
            floatArrayOf(-outer, -RING_BOUNDS_PAD, -outer),
            floatArrayOf(outer, RING_BOUNDS_PAD, outer),
        )
    }

    /**
     * The orbit trail: an arc of the orbit, in the orbit frame, from the planet (at angle zero,
     * `x = radius`) back over [degrees], fading from a faint blue to nothing. Drawn with the
     * additive ribbon material under a node that turns with the planet.
     */
    fun orbitTrail(radius: Float = ORBIT_RADIUS, degrees: Float = TRAIL_DEGREES, points: Int = 96): GlowMesh {
        val xyz = FloatArray(points * 3)
        val rgb = FloatArray(points * 3)
        for (i in 0 until points) {
            val u = i.toFloat() / (points - 1)
            // Behind the planet: the orbit turns from +x toward -z, so the trail runs toward +z.
            val a = -u * degrees * DEG
            xyz[i * 3] = radius * cos(a)
            xyz[i * 3 + 2] = -radius * sin(a)
            // Starts just behind the planet's rings, not through them.
            val fade = (1f - u) * (1f - u) * smoothstep(0.1f, 0.22f, u)
            rgb[i * 3] = 0.3f * fade
            rgb[i * 3 + 1] = 0.55f * fade
            rgb[i * 3 + 2] = 1.1f * fade
        }
        return RibbonBuilder(points).apply { addCurve(xyz, rgb, halfWidth = 0.009f, seed = 0f) }.build()
    }
}
