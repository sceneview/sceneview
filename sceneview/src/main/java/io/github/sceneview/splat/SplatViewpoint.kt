package io.github.sceneview.splat

import io.github.sceneview.core.splat.SplatCloud
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * A camera seen from a cloud: what the pixels its splats blend are counted with, on each frame and
 * before drawing it.
 *
 * Merged splats ([SplatTree]) cover what the whole cloud covers, so their number says nothing of
 * the pixels, and a camera inside a scan can ask a modest GPU for a hundred screens of them in one
 * frame, which its driver takes for a hang (#6058). [reachWithin] shortens them for that frame,
 * whatever moved since the last one: the camera, its lens, the viewport or the node.
 *
 * One instance per node, filled again on each frame. Main thread only.
 */
internal class SplatViewpoint {
    private val viewFromModel = FloatArray(16)
    private var projectionX = 0f
    private var projectionY = 0f
    private var offsetX = 0f
    private var offsetY = 0f
    private var width = 0
    private var height = 0

    /**
     * @param viewFromModel Column-major: from the coordinates of the cloud to those of the camera,
     *                      which looks down -Z.
     * @param projectionX The first term of the diagonal of the projection, the cotangent of half
     *                    the horizontal field of view.
     * @param projectionY The second one, for the vertical field of view.
     * @param width Of the viewport, in pixels.
     * @param height Of the viewport, in pixels.
     * @param offsetX Horizontal position of the optical axis in normalized device coordinates.
     * @param offsetY Vertical position of the optical axis, including any content padding.
     * @return `false` when nothing moved: what was counted for the same splats still holds.
     */
    fun set(
        viewFromModel: FloatArray, projectionX: Float, projectionY: Float, width: Int, height: Int,
        offsetX: Float = 0f, offsetY: Float = 0f,
    ): Boolean {
        if (viewFromModel.contentEquals(this.viewFromModel) && projectionX == this.projectionX &&
            projectionY == this.projectionY && width == this.width && height == this.height &&
            offsetX == this.offsetX && offsetY == this.offsetY
        ) return false
        viewFromModel.copyInto(this.viewFromModel)
        this.projectionX = projectionX
        this.projectionY = projectionY
        this.offsetX = offsetX
        this.offsetY = offsetY
        this.width = width
        this.height = height
        return true
    }

    /**
     * About how many pixels the quads that `splat.mat` lays for the splats of [cloud] that [shown]
     * keeps blend, with a reach of [reach] sigmas. Counted on [SAMPLED] of them at most: a level is
     * in tree order, so sampling one per block spreads the sample across the scan.
     * Usually useful when [shown] keeps about 1% or more. Below that the estimate is unreliable:
     * it can be zero or several times the actual cost even for a regular mask.
     */
    fun blendedPixels(cloud: SplatCloud, shown: BooleanArray?, reach: Float): Double {
        val m = viewFromModel
        val scale = sqrt(m[0] * m[0] + m[1] * m[1] + m[2] * m[2])
        val screen = width.toDouble() * height
        // One splat's pixels per unit of its face, seen from a distance of 1.
        val focal = scale.toDouble() * scale * abs(projectionX) * abs(projectionY) * screen / 4
        val step = max((cloud.count + SAMPLED - 1) / SAMPLED, 1)
        var pixels = 0.0
        var random = 0L
        for (first in 0 until cloud.count step step) {
            // A regular mask can hide every sample at a regular stride. Draw one splat at random in
            // each block, always from the same seed: the sample is the same across frames.
            var i = first
            if (shown != null) {
                random = (random * 1_664_525L + 1_013_904_223L) and 0xFFFFFFFFL
                i = first + ((random * min(step, cloud.count - first)) ushr 32).toInt()
                if (!shown[i]) continue
            }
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
            // Count a splat up to one radius past the edge of the shifted frame.
            val extent = reach * max(a, max(b, c)) * scale
            val vx = m[0] * x + m[4] * y + m[8] * z + m[12]
            val vy = m[1] * x + m[5] * y + m[9] * z + m[13]
            if (abs(vx * projectionX + offsetX * depth) > depth + extent * abs(projectionX)) continue
            if (abs(vy * projectionY + offsetY * depth) > depth + extent * abs(projectionY)) continue
            // The quad reaches as far as the splat shows, which is less for a faint one.
            val sigmas = min(reach * reach, 2 * ln(255f * opacity))
            val quad = 4 * sigmas * max(a * b, max(b * c, a * c)).toDouble() * focal / (depth.toDouble() * depth)
            // A splat with no size to speak of (NaN in the file) is not drawn either.
            if (quad.isFinite()) pixels += min(quad, screen)
        }
        return pixels * step
    }

    /**
     * The reach, [most] at the longest, with which the splats that blend [pixels] at [most] stay
     * within [budget]. The pixels go with the square of the reach, but for the faint splats and
     * those larger than the screen: counting again on the way is enough to land close.
     */
    fun reachWithin(cloud: SplatCloud, shown: BooleanArray?, most: Float, pixels: Double, budget: Double): Float {
        if (pixels <= budget) return most
        val reach = most * sqrt(budget / pixels).toFloat()
        if (reach <= LEAST_REACH) return LEAST_REACH
        val blended = blendedPixels(cloud, shown, reach)
        if (blended <= budget) return reach
        return max(LEAST_REACH, reach * sqrt(budget / blended).toFloat())
    }

    /** [blendedPixels] at [CLOSED_REACH], up to [CLOSED_PIXELS]: what it takes to show no hole. */
    fun closedPixels(cloud: SplatCloud, shown: BooleanArray?): Double =
        min(CLOSED_PIXELS, blendedPixels(cloud, shown, CLOSED_REACH))

    internal companion object {
        /** The whole gaussian: `splat.mat` draws the splats of the file exactly. */
        const val WHOLE_REACH = SplatBuffers.HALF_EXTENT_SIGMA

        /**
         * The longest reach of merged splats. They stand for surfaces, whose edges are not that soft:
         * past this they blend twice the pixels, and the picture is no closer to the scan.
         */
        const val MERGED_REACH = 2.2f

        /**
         * The shortest reach that leaves surfaces closed. On the demo's scan, from its own splats to
         * 8 192 merged ones, one pixel of the subject in a hundred then shows what is behind it. It is
         * four at 1.3 sigmas, which reads as a net, for 0.6 times the pixels.
         */
        const val CLOSED_REACH = 1.7f

        /**
         * No more pixels than that to close them, for a camera in the middle of a scan: seventeen
         * screens of a phone, 85 ms on the Adreno 610 of #6058.
         */
        const val CLOSED_PIXELS = 45_000_000.0

        /** Under this a splat is a flat dot, and a smaller one saves little that shows. */
        const val LEAST_REACH = 0.3f

        /** Maximum number of splats sampled per estimate, before filtering. */
        const val SAMPLED = 4096

        /** `splat.mat` draws no splat closer than this. */
        private const val NEAREST = 1e-4f
    }
}
