package io.github.sceneview.web.splat

import kotlin.math.pow
import kotlin.math.sqrt

/** CPU reference for the vertex shader, independent of Filament and a WebGL context. */
internal object SplatWebMath {
    // Constants are identical to Android splat.mat / camera_stream_flat.mat.
    fun srgbToLinear(value: Double): Double {
        val s = value.coerceIn(0.0, 1.0)
        return if (s < 0.04045) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
    }

    fun inverseFilmic(x: Double): Double =
        (0.03 - 0.59 * x - sqrt(0.0009 + 1.3702 * x - 1.0127 * x * x)) / (-5.02 + 4.86 * x)

    /**
     * Whether the world point ([x], [y], [z]) falls inside the frame of a camera, given its
     * column-major view and projection matrices as Filament returns them: in front of the
     * camera and within the left, right, bottom and top planes.
     */
    fun isPointInView(viewFromWorld: DoubleArray, clipFromView: DoubleArray, x: Double, y: Double, z: Double): Boolean {
        val vx = viewFromWorld[0] * x + viewFromWorld[4] * y + viewFromWorld[8] * z + viewFromWorld[12]
        val vy = viewFromWorld[1] * x + viewFromWorld[5] * y + viewFromWorld[9] * z + viewFromWorld[13]
        val vz = viewFromWorld[2] * x + viewFromWorld[6] * y + viewFromWorld[10] * z + viewFromWorld[14]
        val cx = clipFromView[0] * vx + clipFromView[4] * vy + clipFromView[8] * vz + clipFromView[12]
        val cy = clipFromView[1] * vx + clipFromView[5] * vy + clipFromView[9] * vz + clipFromView[13]
        val cw = clipFromView[3] * vx + clipFromView[7] * vy + clipFromView[11] * vz + clipFromView[15]
        return cw > 0.0 && cx >= -cw && cx <= cw && cy >= -cw && cy <= cw
    }

    /**
     * Project R·S through the same pixel Jacobian and 1.3/P clamp as splat_web.mat.
     * [viewFromModel] is the row-major linear node-to-view transform (rotation AND scale).
     * [center] is already in view space. Returns covariance [a, b, c], including 0.3 px².
     */
    fun covariance2D(
        quaternion: FloatArray, scale: FloatArray, center: FloatArray,
        projectionX: Double, projectionY: Double, width: Double, height: Double,
        viewFromModel: DoubleArray = doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0),
    ): DoubleArray {
        val x = quaternion[0].toDouble(); val y = quaternion[1].toDouble()
        val z = quaternion[2].toDouble(); val w = quaternion[3].toDouble()
        val rotation = doubleArrayOf(
            1 - 2 * (y*y + z*z), 2 * (x*y - w*z), 2 * (x*z + w*y),
            2 * (x*y + w*z), 1 - 2 * (x*x + z*z), 2 * (y*z - w*x),
            2 * (x*z - w*y), 2 * (y*z + w*x), 1 - 2 * (x*x + y*y),
        )
        val tm = DoubleArray(9) { index ->
            val row = index / 3; val col = index % 3
            (0..2).sumOf { k -> viewFromModel[row * 3 + k] * rotation[k * 3 + col] } * scale[col]
        }
        val depth = -center[2].toDouble()
        require(depth > 1e-4)
        val tx = (center[0] / depth).coerceIn(-1.3 / projectionX, 1.3 / projectionX) * depth
        val ty = (center[1] / depth).coerceIn(-1.3 / projectionY, 1.3 / projectionY) * depth
        val fx = projectionX * width * 0.5; val fy = projectionY * height * 0.5
        val j0 = DoubleArray(3) { fx / depth * tm[it] + fx * tx / (depth*depth) * tm[6 + it] }
        val j1 = DoubleArray(3) { fy / depth * tm[3 + it] + fy * ty / (depth*depth) * tm[6 + it] }
        return doubleArrayOf(
            j0.sumOf { it * it } + 0.3,
            (0..2).sumOf { j0[it] * j1[it] },
            j1.sumOf { it * it } + 0.3,
        )
    }
}
