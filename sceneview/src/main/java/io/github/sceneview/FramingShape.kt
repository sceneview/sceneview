package io.github.sceneview

import io.github.sceneview.math.Position
import io.github.sceneview.math.Transform
import io.github.sceneview.math.times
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
