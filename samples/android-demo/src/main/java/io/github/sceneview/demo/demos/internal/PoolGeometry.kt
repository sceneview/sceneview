package io.github.sceneview.demo.demos.internal

import dev.romainguy.kotlin.math.cross
import dev.romainguy.kotlin.math.dot
import dev.romainguy.kotlin.math.normalize
import io.github.sceneview.geometries.Geometry
import io.github.sceneview.math.Color
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * The real-size pools offered by [io.github.sceneview.demo.demos.ARPoolDemo]: the water
 * surface in metres, length × width. The coping adds [PoolGeometry.COPING_WIDTH] around it.
 */
internal enum class PoolPreset(val length: Float, val width: Float) {
    COMPACT(6f, 3f),
    FAMILY(8f, 4f),
    LARGE(10f, 5f),
    ;

    val spec: PoolSpec get() = PoolSpec(length = length, width = width)
}

/**
 * One in-ground pool, in the pool's own frame — the frame the placement anchor carries:
 *
 * - the lawn is the plane `y = 0` and the pool is dug below it;
 * - the origin is the middle of the coping's outer edge on the viewer's side, so the
 *   placement reticle sits on the lawn in front of the pool rather than in the water;
 * - the pool runs along **-Z**, away from the viewer. The near wall ([zNear]) is the deep end;
 *   the far wall ([zFar]) is the shallow end, with the Roman steps in its left corner — the
 *   wall the viewer faces, so the steps are in view as soon as the pool lands.
 *
 * @param length       Water length along Z, metres.
 * @param width        Water width along X, metres.
 * @param shallowDepth Floor depth below the lawn at the far wall, metres.
 * @param deepDepth    Floor depth below the lawn at the near wall, metres.
 */
internal data class PoolSpec(
    val length: Float,
    val width: Float,
    val shallowDepth: Float = DEFAULT_SHALLOW_DEPTH,
    val deepDepth: Float = DEFAULT_DEEP_DEPTH,
) {
    init {
        require(length > 0f && width > 0f) { "A pool needs a positive size, got $length × $width m" }
        require(shallowDepth > PoolGeometry.STEP_TOP + PoolGeometry.WATER_DROP) {
            "The shallow end ($shallowDepth m) must leave room for the steps"
        }
        require(deepDepth >= shallowDepth) { "The deep end ($deepDepth m) is shallower than $shallowDepth m" }
    }

    val halfWidth: Float get() = width / 2f

    /** z of the near wall — the deep end, just behind the coping the viewer stands at. */
    val zNear: Float get() = -PoolGeometry.COPING_WIDTH

    /** z of the far wall — the shallow end, with the steps. */
    val zFar: Float get() = zNear - length

    /** Water surface area in square metres. */
    val surfaceAreaM2: Float get() = length * width

    /** Approximate water volume in cubic metres, accounting for waterline drop and symmetric slope. */
    val waterVolumeM3: Float
        get() = surfaceAreaM2 * (((shallowDepth + deepDepth) / 2f) - PoolGeometry.WATER_DROP).coerceAtLeast(0f)

    /**
     * Depth of the floor below the lawn at [z]: [deepDepth] along the near wall, [shallowDepth]
     * along the far one, with a smooth slope across the middle half of the pool — flat where
     * people stand at either end.
     */
    fun floorDepthAt(z: Float): Float =
        deepDepth + (shallowDepth - deepDepth) * smoothstep(RAMP_START, RAMP_END, along(z))

    /** Upward normal of the floor at [z]: tilted towards the deep end across the slope. */
    fun floorNormalAt(z: Float): Direction {
        val x = ((along(z) - RAMP_START) / (RAMP_END - RAMP_START)).coerceIn(0f, 1f)
        val dDepthDt = (shallowDepth - deepDepth) * 6f * x * (1f - x) / (RAMP_END - RAMP_START)
        // floor y = -depth(t), t = (zNear - z) / length, so dy/dz = depth'(t) / length.
        val dyDz = dDepthDt / length
        return normalize(Direction(x = 0f, y = 1f, z = -dyDz))
    }

    /** 0 at the near wall, 1 at the far wall. */
    private fun along(z: Float) = ((zNear - z) / length).coerceIn(0f, 1f)

    companion object {
        const val DEFAULT_SHALLOW_DEPTH = 1.2f
        const val DEFAULT_DEEP_DEPTH = 1.5f

        /** The floor slopes between these fractions of the length; flat outside. */
        const val RAMP_START = 0.25f
        const val RAMP_END = 0.75f
    }
}

/** A generated mesh, ready for `Geometry.Builder(TRIANGLES).vertices(…).indices(…)`. */
internal class PoolMesh(val vertices: List<Geometry.Vertex>, val indices: List<Int>)

/**
 * The procedural meshes of the in-ground pool demo. Four meshes, one material each, plus the
 * [screen] triangle the night veil is drawn with:
 *
 * - [liner] — walls, sloped floor and Roman steps, normals facing **into** the pool. Its vertex
 *   colour carries the object-space normal (`rgb = n × 0.5 + 0.5`, rotation-proof for the
 *   caustic projection) and, in alpha, `1` on the contrasting nose band of each step.
 * - [water] — the surface, [WATER_DROP] below the lawn.
 * - [coping] — the stone border, with a rounded bull-nose overhanging the water and mitred
 *   corners. It is the only part above the lawn.
 * - [hull] — an open-topped box [HULL_GAP] outside the liner, drawn with the SDK's occlusion
 *   material: it writes depth but no colour, so wherever the camera looks *through the lawn*
 *   the hull is nearer than the liner and the real lawn stays on screen. Only the opening
 *   inside the coping shows the dug pool.
 *
 * Pure arithmetic and pure Kotlin: safe to call from any thread. It is the *upload* —
 * `Geometry.Builder.build(engine)` — that must stay on the main thread.
 */
internal object PoolGeometry {

    /** Width of the stone coping around the water, metres. */
    const val COPING_WIDTH = 0.30f

    /** Height of the coping above the lawn, metres. */
    const val COPING_HEIGHT = 0.05f

    /** How far the bull-nose overhangs the water, metres. */
    const val COPING_OVERHANG = 0.025f

    /** Water level below the lawn, metres. */
    const val WATER_DROP = 0.15f

    /** Gap between the liner and the occlusion hull, metres — hidden under the coping. */
    const val HULL_GAP = 0.05f

    /** Depth of the top step below the lawn, metres. */
    const val STEP_TOP = 0.40f

    /** Width of the contrasting band along each step's nose, metres. */
    const val STEP_NOSE = 0.05f

    /** Outer radius of each tread as a fraction of [stairRadius]; the floor is the next step down. */
    private val STEP_RADII = floatArrayOf(0.41f, 0.70f, 1.0f)

    /** Floor and side-wall rows along the length. */
    const val FLOOR_ROWS = 24

    /** Floor columns across the width — matched by the end walls so no seam has a T-junction. */
    const val FLOOR_COLUMNS = 2

    /** Segments of every quarter-circle of the steps. */
    const val ARC_SEGMENTS = 24

    private const val COPING_UNDERSIDE = -0.03f
    private const val COPING_BURIED = -0.01f
    private const val NOSE_RADIUS = 0.02f
    private const val NOSE_SEGMENTS = 4
    private const val STAIR_RADIUS_MAX = 1.6f
    private const val STAIR_RADIUS_OF_WIDTH = 0.45f
    private const val SCREEN_DEPTH = 0.5f

    private val UP = Direction(y = 1f)
    private val DOWN = Direction(y = -1f)
    private val PLUS_X = Direction(x = 1f)
    private val MINUS_X = Direction(x = -1f)
    private val PLUS_Z = Direction(z = 1f)
    private val MINUS_Z = Direction(z = -1f)

    /**
     * Radius of the lowest tread of the Roman steps, measured from the far-left corner: as big
     * as a real one, never wider than ~half the pool, and always inside the flat shallow end.
     */
    fun stairRadius(spec: PoolSpec): Float = min(
        min(STAIR_RADIUS_MAX, STAIR_RADIUS_OF_WIDTH * spec.width),
        (1f - PoolSpec.RAMP_END) * spec.length,
    )

    /** Walls, floor and steps. See [PoolGeometry] for the vertex-colour layout. */
    fun liner(spec: PoolSpec): PoolMesh {
        val mesh = MeshBuilder()
        val xs = List(FLOOR_COLUMNS + 1) { i -> -spec.halfWidth + spec.width * i / FLOOR_COLUMNS }
        val zs = List(FLOOR_ROWS + 1) { j -> spec.zNear + (spec.zFar - spec.zNear) * j / FLOOR_ROWS }
        val floor = zs.map { z ->
            val normal = spec.floorNormalAt(z)
            xs.map { x -> mesh.linerVertex(Position(x, -spec.floorDepthAt(z), z), normal) }
        }
        floor.zipWithNext { near, far -> mesh.strip(near, far, facing = UP) }
        wall(mesh, spec, zs.map { Position(-spec.halfWidth, 0f, it) }, inward = PLUS_X)
        wall(mesh, spec, zs.map { Position(spec.halfWidth, 0f, it) }, inward = MINUS_X)
        wall(mesh, spec, xs.map { Position(it, 0f, spec.zNear) }, inward = MINUS_Z)
        wall(mesh, spec, xs.map { Position(it, 0f, spec.zFar) }, inward = PLUS_Z)
        steps(mesh, spec)
        return mesh.build()
    }

    /** The water surface, one quad facing up. */
    fun water(spec: PoolSpec): PoolMesh {
        val mesh = MeshBuilder()
        val y = -WATER_DROP
        val a = spec.halfWidth
        val corners = listOf(
            Position(-a, y, spec.zNear),
            Position(a, y, spec.zNear),
            Position(a, y, spec.zFar),
            Position(-a, y, spec.zFar),
        ).map { mesh.vertex(it, normal = UP) }
        mesh.quad(corners[0], corners[1], corners[2], corners[3], facing = UP)
        return mesh.build()
    }

    /**
     * The open-topped box around the liner that hides the pool from every ray that enters
     * the ground outside the coping. Positions only: the occlusion material reads nothing else.
     */
    fun hull(spec: PoolSpec): PoolMesh {
        val mesh = MeshBuilder()
        val x0 = -spec.halfWidth - HULL_GAP
        val x1 = spec.halfWidth + HULL_GAP
        val z0 = spec.zFar - HULL_GAP
        val z1 = spec.zNear + HULL_GAP
        val y0 = -(spec.deepDepth + HULL_GAP)
        fun face(a: Position, b: Position, c: Position, d: Position, outward: Direction) {
            mesh.quad(mesh.vertex(a), mesh.vertex(b), mesh.vertex(c), mesh.vertex(d), facing = outward)
        }
        // Corners: left/right, near/far, top (the lawn)/bottom.
        val lnt = Position(x0, 0f, z1)
        val rnt = Position(x1, 0f, z1)
        val lft = Position(x0, 0f, z0)
        val rft = Position(x1, 0f, z0)
        val lnb = Position(x0, y0, z1)
        val rnb = Position(x1, y0, z1)
        val lfb = Position(x0, y0, z0)
        val rfb = Position(x1, y0, z0)
        face(lnt, rnt, rnb, lnb, PLUS_Z)
        face(rft, lft, lfb, rfb, MINUS_Z)
        face(lft, lnt, lnb, lfb, MINUS_X)
        face(rnt, rft, rfb, rnb, PLUS_X)
        face(lnb, rnb, rfb, lfb, DOWN)
        return mesh.build()
    }

    /**
     * One triangle over the whole screen, in device coordinates — x and y in [-1, 1] across the
     * screen — for the night veil, drawn with a `vertexDomain: device` material. Its corners
     * overshoot to (-1, -3) and (3, 1), the way the AR camera image is drawn, so the screen is
     * covered without a diagonal seam. Mid-depth, where no clip plane can catch it.
     */
    fun screen(): PoolMesh {
        val mesh = MeshBuilder()
        val corners = listOf(
            Position(-1f, 1f, SCREEN_DEPTH),
            Position(-1f, -3f, SCREEN_DEPTH),
            Position(3f, 1f, SCREEN_DEPTH),
        ).map { mesh.vertex(it) }
        mesh.triangle(corners[0], corners[1], corners[2], facing = PLUS_Z)
        return mesh.build()
    }

    /**
     * The stone coping: a bull-nose profile swept along the four sides, mitred at the corners.
     * Each profile segment gets its own vertices so the flat faces shade flat.
     */
    fun coping(spec: PoolSpec): PoolMesh {
        val mesh = MeshBuilder()
        val a = spec.halfWidth
        // Side i runs from corner i to the next one and faces outward[i].
        val corners = listOf(
            Position(-a, 0f, spec.zNear), Position(a, 0f, spec.zNear),
            Position(a, 0f, spec.zFar), Position(-a, 0f, spec.zFar),
        )
        val outward = listOf(PLUS_Z, PLUS_X, MINUS_Z, MINUS_X)
        val profile = copingProfile()
        for (i in 0..3) {
            for (segment in profile) {
                val normal = normalize(outward[i] * segment.normalOut + UP * segment.normalUp)
                // Offsets follow the 45° mitre of the two sides that meet at the corner.
                fun at(corner: Int, p: ProfilePoint) = mesh.vertex(
                    corners[corner % 4] + (outward[corner % 4] + outward[(corner + 3) % 4]) * p.out + UP * p.up,
                    normal,
                )
                mesh.quad(
                    at(i, segment.start), at(i + 1, segment.start), at(i + 1, segment.end), at(i, segment.end),
                    facing = normal,
                )
            }
        }
        return mesh.build()
    }

    /** The wall from the lawn line [top] straight down to the floor. */
    private fun wall(mesh: MeshBuilder, spec: PoolSpec, top: List<Position>, inward: Direction) = mesh.strip(
        top.map { mesh.linerVertex(it, inward) },
        top.map { mesh.linerVertex(Position(it.x, -spec.floorDepthAt(it.z), it.z), inward) },
        facing = inward,
    )

    /**
     * Roman steps: concentric quarter-circle treads around the far-left corner, each with a
     * contrasting nose band, dropping by equal risers from [STEP_TOP] to the floor.
     */
    private fun steps(mesh: MeshBuilder, spec: PoolSpec) {
        val corner = Position(-spec.halfWidth, 0f, spec.zFar)
        val radius = stairRadius(spec)
        val rise = (spec.shallowDepth - STEP_TOP) / STEP_RADII.size
        var inner = 0f
        STEP_RADII.forEachIndexed { i, fraction ->
            val y = -(STEP_TOP + i * rise)
            val outer = fraction * radius
            tread(mesh, corner, y, inner, outer - STEP_NOSE, nose = false)
            tread(mesh, corner, y, outer - STEP_NOSE, outer, nose = true)
            // The riser: every direction of the quarter circle has a positive part along (1, 0, 1).
            mesh.strip(mesh.arc(corner, outer, y), mesh.arc(corner, outer, y - rise), facing = Direction(1f, 0f, 1f))
            inner = outer
        }
    }

    private fun tread(mesh: MeshBuilder, corner: Position, y: Float, inner: Float, outer: Float, nose: Boolean) {
        val rim = mesh.arc(corner, outer, y, UP, nose)
        if (inner == 0f) {
            val center = mesh.linerVertex(Position(corner.x, y, corner.z), UP, nose)
            rim.zipWithNext { a, b -> mesh.triangle(center, a, b, facing = UP) }
        } else {
            mesh.strip(mesh.arc(corner, inner, y, UP, nose), rim, facing = UP)
        }
    }

    /** Quarter circle from along the far wall (+X) to along the left wall (+Z); faces outwards without a [normal]. */
    private fun MeshBuilder.arc(
        corner: Position, radius: Float, y: Float, normal: Direction? = null, nose: Boolean = false,
    ) = List(ARC_SEGMENTS + 1) { k ->
        val theta = (PI / 2.0 * k / ARC_SEGMENTS).toFloat()
        val out = Direction(cos(theta), 0f, sin(theta))
        linerVertex(Position(corner.x + radius * out.x, y, corner.z + radius * out.z), normal ?: out, nose)
    }

    /**
     * The coping's cross-section, as (offset outward from the liner plane, height) pairs:
     * underside of the overhang, nose face, rounded nose, top, and the outer face that sinks
     * just below the lawn so no gap shows between stone and grass.
     */
    private fun copingProfile(): List<ProfileSegment> {
        val under = COPING_UNDERSIDE
        val lip = -COPING_OVERHANG
        val top = COPING_HEIGHT
        val outer = COPING_WIDTH
        val noseOut = lip + NOSE_RADIUS
        val noseUp = top - NOSE_RADIUS
        val segments = mutableListOf(
            ProfileSegment(0f, under, lip, under, normalOut = 0f, normalUp = -1f),
            ProfileSegment(lip, under, lip, noseUp, normalOut = -1f, normalUp = 0f),
        )
        for (s in 0 until NOSE_SEGMENTS) {
            val phi0 = PI - PI / 2.0 * s / NOSE_SEGMENTS
            val phi1 = PI - PI / 2.0 * (s + 1) / NOSE_SEGMENTS
            val mid = (phi0 + phi1) / 2.0
            segments += ProfileSegment(
                outStart = noseOut + NOSE_RADIUS * cos(phi0).toFloat(),
                upStart = noseUp + NOSE_RADIUS * sin(phi0).toFloat(),
                outEnd = noseOut + NOSE_RADIUS * cos(phi1).toFloat(),
                upEnd = noseUp + NOSE_RADIUS * sin(phi1).toFloat(),
                normalOut = cos(mid).toFloat(),
                normalUp = sin(mid).toFloat(),
            )
        }
        segments += ProfileSegment(noseOut, top, outer, top, normalOut = 0f, normalUp = 1f)
        segments += ProfileSegment(outer, top, outer, COPING_BURIED, normalOut = 1f, normalUp = 0f)
        return segments
    }

    private class ProfileSegment(
        outStart: Float,
        upStart: Float,
        outEnd: Float,
        upEnd: Float,
        val normalOut: Float,
        val normalUp: Float,
    ) {
        val start = ProfilePoint(outStart, upStart)
        val end = ProfilePoint(outEnd, upEnd)
    }

    private class ProfilePoint(val out: Float, val up: Float)

    /** Liner vertex: the object normal rides in the colour so the shader sees it unrotated. */
    private fun MeshBuilder.linerVertex(position: Position, normal: Direction, nose: Boolean = false): Int =
        vertex(
            position,
            normal = normal,
            color = Color(
                normal.x * 0.5f + 0.5f,
                normal.y * 0.5f + 0.5f,
                normal.z * 0.5f + 0.5f,
                if (nose) 1f else 0f,
            ),
        )

    private class MeshBuilder {
        private val vertices = ArrayList<Geometry.Vertex>()
        private val indices = ArrayList<Int>()

        fun vertex(position: Position, normal: Direction? = null, color: Color? = null): Int {
            vertices += Geometry.Vertex(position = position, normal = normal, color = color)
            return vertices.lastIndex
        }

        /** Adds the triangle wound counter-clockwise as seen from [facing] — Filament's front face. */
        fun triangle(a: Int, b: Int, c: Int, facing: Direction) {
            val pa = vertices[a].position
            val winding = cross(vertices[b].position - pa, vertices[c].position - pa)
            val counterClockwise = dot(winding, facing) >= 0f
            indices += a
            indices += if (counterClockwise) b else c
            indices += if (counterClockwise) c else b
        }

        fun quad(a: Int, b: Int, c: Int, d: Int, facing: Direction) {
            triangle(a, b, c, facing)
            triangle(a, c, d, facing)
        }

        /** The quads between two rows of vertices. */
        fun strip(a: List<Int>, b: List<Int>, facing: Direction) {
            for (k in 0 until a.lastIndex) quad(a[k], a[k + 1], b[k + 1], b[k], facing)
        }

        fun build() = PoolMesh(vertices.toList(), indices.toList())
    }
}
