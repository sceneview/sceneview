package io.github.sceneview.core.threemf

import kotlin.math.sqrt

/**
 * Adds the area-weighted normal of one triangle to [sums] at its three vertices; [a], [b] and [c]
 * are offsets into [points]. Double intermediates avoid overflow/underflow for finite float32 input.
 */
internal fun addAreaNormal(points: FloatArray, a: Int, b: Int, c: Int, sums: DoubleArray) {
    val ux = points[b].toDouble() - points[a]
    val uy = points[b + 1].toDouble() - points[a + 1]
    val uz = points[b + 2].toDouble() - points[a + 2]
    val vx = points[c].toDouble() - points[a]
    val vy = points[c + 1].toDouble() - points[a + 1]
    val vz = points[c + 2].toDouble() - points[a + 2]
    for (vertex in intArrayOf(a, b, c)) {
        sums[vertex] += uy * vz - uz * vy
        sums[vertex + 1] += uz * vx - ux * vz
        sums[vertex + 2] += ux * vy - uy * vx
    }
}

/** Writes (x, y, z) normalized at [at]; false, after writing +Y, when it has no usable length. */
internal fun writeUnitNormal(out: FloatArray, at: Int, x: Double, y: Double, z: Double): Boolean {
    val length = sqrt(x * x + y * y + z * z)
    val usable = length > 0.0 && length.isFinite()
    out[at] = if (usable) (x / length).toFloat() else 0f
    out[at + 1] = if (usable) (y / length).toFloat() else 1f
    out[at + 2] = if (usable) (z / length).toFloat() else 0f
    return usable
}
