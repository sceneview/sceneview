package io.github.sceneview.snapshot

import io.github.sceneview.math.Position
import io.github.sceneview.tangentEye
import java.nio.ByteBuffer
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** Where a thumbnail camera sits and what it looks at. [near] and [far] bracket the subject. */
internal data class SnapshotFraming(
    val eye: Position,
    val target: Position,
    val up: Position,
    val near: Float,
    val far: Float,
)

/**
 * Frame the mesh [points] or the eight box corners at the requested angle. The same
 * [tangentEye] as the live view finds the required depth and offset in one pass per axis.
 * A still image needs no turning room, regardless of its size.
 *
 * @param yawDegrees rotation of the camera around the vertical axis, from the model's front (+Z)
 * toward its right (+X).
 * @param pitchDegrees elevation of the camera above the model's horizontal plane, in (-90, 90).
 * @param verticalFovDegrees the lens's vertical field of view.
 * @param aspect image width / height.
 * @param padding fraction of the image width and height left empty on each side, in [0, 0.5).
 */
internal fun frameSnapshot(
    center: Position,
    halfExtent: Position,
    yawDegrees: Float,
    pitchDegrees: Float,
    verticalFovDegrees: Float,
    aspect: Float,
    padding: Float,
    points: List<Position>? = null,
): SnapshotFraming {
    val yaw = Math.toRadians(yawDegrees.toDouble())
    val pitch = Math.toRadians(pitchDegrees.toDouble())
    // Camera basis: back points from the model toward the camera.
    val back = doubleArrayOf(sin(yaw) * cos(pitch), sin(pitch), cos(yaw) * cos(pitch))
    val right = doubleArrayOf(cos(yaw), 0.0, -sin(yaw))
    val up = doubleArrayOf(
        back[1] * right[2] - back[2] * right[1],
        back[2] * right[0] - back[0] * right[2],
        back[0] * right[1] - back[1] * right[0],
    )

    val fill = 1.0 - 2.0 * padding
    val tanY = tan(Math.toRadians(verticalFovDegrees / 2.0)) * fill
    val tanX = tanY * aspect

    val half = halfExtent.toDoubles()
    val count = points?.size ?: 8
    val xs = DoubleArray(count)
    val ys = DoubleArray(count)
    val zs = DoubleArray(count)
    val p = DoubleArray(3)
    for (i in 0 until count) {
        for (axis in 0..2) {
            p[axis] = when {
                points != null -> points[i][axis].toDouble() - center[axis]
                i and (1 shl axis) == 0 -> -half[axis]
                else -> half[axis]
            }
        }
        xs[i] = dot(p, right)
        ys[i] = dot(p, up)
        zs[i] = dot(p, back)
    }
    val radius = sqrt(dot(half, half))
    // A point-sized model still gets a camera at a finite, non-zero distance.
    val scale = if (radius > 1e-6) radius else 1.0
    val maxZ = zs.max()
    val minZ = zs.min()

    val horizontal = tangentEye(xs, zs, tanX)
    val vertical = tangentEye(ys, zs, tanY)
    val distance = maxOf(
        horizontal.depth,
        vertical.depth,
        maxZ + scale * 1e-2,
        if (radius > 1e-6) 0.0 else 1.0,
    )
    val shiftX = horizontal.offset
    val shiftY = vertical.offset

    val origin = center.toDoubles()
    val target = DoubleArray(3) { origin[it] + right[it] * shiftX + up[it] * shiftY }
    val eye = DoubleArray(3) { target[it] + back[it] * distance }

    val nearest = distance - maxZ
    val farthest = distance - minZ
    val near = max(nearest * 0.5, distance * 1e-3)
    val far = max(farthest * 2.0, near * 4.0)
    return SnapshotFraming(
        eye = eye.toPosition(),
        target = target.toPosition(),
        up = up.toPosition(),
        near = near.toFloat(),
        far = far.toFloat(),
    )
}

private fun dot(a: DoubleArray, b: DoubleArray) = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]

private fun Position.toDoubles() = doubleArrayOf(x.toDouble(), y.toDouble(), z.toDouble())

private fun DoubleArray.toPosition() = Position(this[0].toFloat(), this[1].toFloat(), this[2].toFloat())

/**
 * Copies an RGBA image whose rows are [rowStride] bytes apart into a tightly packed buffer, the
 * layout `Bitmap.copyPixelsFromBuffer` expects. Returns a view of [source] when it is already
 * packed. [source] is read from its position 0 and left untouched.
 */
internal fun packRgbaRows(
    source: ByteBuffer,
    width: Int,
    height: Int,
    rowStride: Int,
    pixelStride: Int,
): ByteBuffer {
    require(pixelStride == 4) { "Expected 4 bytes per RGBA pixel, got $pixelStride" }
    val rowBytes = width * 4
    require(rowStride >= rowBytes) { "Row stride $rowStride is shorter than a $width-pixel row" }
    val input = source.duplicate().apply { position(0) }
    if (rowStride == rowBytes) {
        return input.apply { limit(rowBytes * height) }.slice()
    }
    val packed = ByteBuffer.allocateDirect(rowBytes * height)
    for (y in 0 until height) {
        input.limit(y * rowStride + rowBytes)
        input.position(y * rowStride)
        packed.put(input)
    }
    packed.rewind()
    return packed
}

/**
 * Whether a packed RGBA image (as [packRgbaRows] returns it) has at least one pixel that is not
 * fully transparent. A render that left every pixel at alpha 0 drew nothing. [pixels] is read from
 * its position 0 and left untouched.
 */
internal fun hasVisiblePixel(pixels: ByteBuffer): Boolean {
    for (alpha in 3 until pixels.limit() step 4) {
        if (pixels.get(alpha) != 0.toByte()) return true
    }
    return false
}

/**
 * Whether a bounding box can be framed: every coordinate finite and the box more than a point. An
 * empty model reports a zero box, a broken one NaN or infinite values.
 */
internal fun isFramable(center: FloatArray, halfExtent: FloatArray): Boolean =
    center.all { it.isFinite() } &&
        halfExtent.all { it.isFinite() && it >= 0f } &&
        halfExtent.any { it > 0f }
