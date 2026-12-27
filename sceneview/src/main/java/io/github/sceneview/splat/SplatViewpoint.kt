package io.github.sceneview.splat

import io.github.sceneview.core.splat.SplatCloud
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * A camera seen from a cloud: enough to count the pixels its splats blend before drawing them.
 *
 * Merged splats ([SplatTree]) cover what the whole cloud covers, so their number says nothing of
 * the pixels, and a camera inside a scan can ask a modest GPU for a hundred screens of them in one
 * frame, which its driver takes for a hang (#6058). This is what tells it apart from a scan seen
 * from across the room, before the first frame rather than after.
 *
 * @param viewFromModel Column-major: from the coordinates of the cloud to those of the camera,
 *                      which looks down -Z.
 * @param projectionX The first term of the diagonal of the projection, the cotangent of half the
 *                    horizontal field of view.
 * @param projectionY The second one, for the vertical field of view.
 * @param width Of the viewport, in pixels.
 * @param height Of the viewport, in pixels.
 */
internal class SplatViewpoint(
    private val viewFromModel: FloatArray,
    private val projectionX: Float,
    private val projectionY: Float,
    private val width: Int,
    private val height: Int,
) {
    /** The pixels of the quads that `splat.mat` lays for the splats of [cloud] that [shown] keeps. */
    fun blendedPixels(cloud: SplatCloud, shown: BooleanArray?): Double {
        val m = viewFromModel
        val scale = sqrt(m[0] * m[0] + m[1] * m[1] + m[2] * m[2])
        val screen = width.toDouble() * height
        // One splat's pixels per unit of its face, seen from a distance of 1.
        val focal = scale.toDouble() * scale * projectionX * projectionY * screen / 4
        var pixels = 0.0
        for (i in 0 until cloud.count) {
            if (shown != null && !shown[i]) continue
            val p = i * 3
            val x = cloud.positions[p]
            val y = cloud.positions[p + 1]
            val z = cloud.positions[p + 2]
            val depth = -(m[2] * x + m[6] * y + m[10] * z + m[14])
            if (!(depth > NEAREST)) continue
            val opacity = cloud.opacities[i]
            if (!(opacity > 1f / 255f)) continue
            val a = abs(cloud.scales[p])
            val b = abs(cloud.scales[p + 1])
            val c = abs(cloud.scales[p + 2])
            // Part of it in the frame: its centre may be past the edge by as much as it reaches.
            val reach = SplatBuffers.HALF_EXTENT_SIGMA * max(a, max(b, c)) * scale
            if (abs(m[0] * x + m[4] * y + m[8] * z + m[12]) > depth / projectionX + reach) continue
            if (abs(m[1] * x + m[5] * y + m[9] * z + m[13]) > depth / projectionY + reach) continue
            // The quad reaches as far as the splat shows: 3 sigmas, less for a faint one.
            val sigmas = min(SplatBuffers.HALF_EXTENT_SIGMA * SplatBuffers.HALF_EXTENT_SIGMA, 2 * ln(255f * opacity))
            val face = max(a * b, max(b * c, a * c)).toDouble()
            pixels += min(4 * sigmas * face * focal / (depth.toDouble() * depth), screen)
        }
        return pixels
    }

    internal companion object {
        /** `splat.mat` draws no splat closer than this. */
        private const val NEAREST = 1e-4f

        /**
         * An even choice of about [share] of the splats that [shown] keeps, out of [count]. The same
         * splats for the same share, and more of them for a larger one.
         */
        fun evenly(count: Int, share: Double, shown: BooleanArray?): BooleanArray =
            BooleanArray(count) { (shown == null || shown[it]) && unitHash(it) < share }

        /** A fixed pseudo-random number in `(0, 1)` for [index] (the 32-bit finaliser of MurmurHash3). */
        private fun unitHash(index: Int): Float {
            var h = index * -0x61c88647
            h = (h xor (h ushr 16)) * -0x7a143595
            h = (h xor (h ushr 13)) * -0x3d4d51cb
            h = h xor (h ushr 16)
            return ((h ushr 9) + 0.5f) / (1 shl 23)
        }
    }
}
