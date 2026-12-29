package io.github.sceneview

import io.github.sceneview.core.splat.SplatCloud
import io.github.sceneview.math.Position
import io.github.sceneview.math.Transform
import io.github.sceneview.math.times
import io.github.sceneview.splat.SplatBuffers
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * A small enclosing volume in mesh space. Slice the height into bands and keep the two
 * tangent lines in eight horizontal directions in each occupied band. At render time adjacent
 * lines meet at the corners of a circumscribed polygon. Extrude it between the actual lowest
 * and highest vertex in the band. Even a single stray vertex counts. Since a perspective
 * frustum is convex, containing every prism also contains triangles spanning several bands.
 *
 * One linear pass, no per-vertex allocation. Only the supports survive the load (72 B per
 * band), shared by instances. The camera, aspect and world transform can all change later.
 */
internal class FramingShape(private val box: Aabb, bands: Int = MAX_BANDS) {
    private val low = box.min.y
    private val scale = if (box.halfExtent.y > 0f) bands / (2f * box.halfExtent.y) else 0f
    private val last = bands - 1
    private val planes = FloatArray(bands * STRIDE) { Float.NEGATIVE_INFINITY }

    fun add(x: Float, y: Float, z: Float) {
        require(x.isFinite() && y.isFinite() && z.isFinite())
        val at = ((y - low) * scale).toInt().coerceIn(0, last) * STRIDE
        val dx = x - box.center.x
        val dz = z - box.center.z
        for (i in 0 until AXES) {
            val p = dx * nx[i] + dz * nz[i]
            planes[at + i] = maxOf(planes[at + i], p)
            planes[at + i + AXES] = maxOf(planes[at + i + AXES], -p)
        }
        planes[at + SIDES] = maxOf(planes[at + SIDES], y)
        planes[at + SIDES + 1] = maxOf(planes[at + SIDES + 1], -y)
    }

    fun appendTo(points: MutableList<Position>, world: Transform) {
        for (at in planes.indices step STRIDE) {
            val top = planes[at + SIDES]
            if (top == Float.NEGATIVE_INFINITY) continue
            val bottom = -planes[at + SIDES + 1]
            for (i in 0 until SIDES) {
                val j = (i + 1) % SIDES
                // Solve n[i] · p = support[i], n[j] · p = support[j].
                val a = planes[at + i]
                val b = planes[at + j]
                val x = box.center.x + (a * nz[j] - b * nz[i]) / determinant
                val z = box.center.z + (b * nx[i] - a * nx[j]) / determinant
                points += world * Position(x, bottom, z)
                if (top != bottom) points += world * Position(x, top, z)
            }
        }
    }

    companion object {
        const val MAX_BANDS = 32
        private const val AXES = 8
        private const val SIDES = AXES * 2
        private const val STRIDE = SIDES + 2
        private val nx = FloatArray(SIDES) { cos(PI * it / AXES).toFloat() }
        private val nz = FloatArray(SIDES) { sin(PI * it / AXES).toFloat() }
        private val determinant = nz[1]
    }
}

/**
 * Collect a whole scene in world space. A mesh we cannot match still contributes its local
 * corners. Fall back to the union box if there is no shape or too many instances to project.
 */
internal class FramingPoints {
    private val points = ArrayList<Position>()
    private var hasShape = false

    fun add(box: Aabb, world: Transform, shape: FramingShape?) {
        if (points.size > MAX_POINTS) return
        val before = points.size
        shape?.appendTo(points, world)
        if (points.size == before) {
            for (corner in box.framingProbes(FitMode.Corners)) points += world * corner
        } else hasShape = true
    }

    fun complete(): List<Position>? = points.takeIf {
        hasShape && it.size <= MAX_POINTS && it.all { p -> p.x.isFinite() && p.y.isFinite() && p.z.isFinite() }
    }

    private companion object {
        const val MAX_POINTS = 4096
    }
}

/** Use the same sample and outlier cut as the subject box. Small clouds keep their 3σ box. */
internal fun splatFramingShape(cloud: SplatCloud, box: Aabb): FramingShape? {
    if (cloud.count < SplatBuffers.MIN_TRIMMED_SPLATS) return null
    val samples = minOf(cloud.count, SplatBuffers.SUBJECT_SAMPLES)
    val low = box.min
    val high = box.max
    val shape = FramingShape(box)
    for (i in 0 until samples) {
        val offset = (i.toLong() * cloud.count / samples).toInt() * 3
        val x = cloud.positions[offset]
        val y = cloud.positions[offset + 1]
        val z = cloud.positions[offset + 2]
        if (x in low.x..high.x && y in low.y..high.y && z in low.z..high.z) shape.add(x, y, z)
    }
    return shape
}
