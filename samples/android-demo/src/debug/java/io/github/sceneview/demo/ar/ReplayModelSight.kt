package io.github.sceneview.demo.ar

import com.google.ar.core.Coordinates2d
import com.google.ar.core.Frame
import com.google.ar.core.SemanticLabel
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.replay.ARReplayMetrics
import io.github.sceneview.ar.replay.ScreenRect
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.Node
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * What stands between the camera and the placed model, on one frame: where the model is on
 * screen, how far it is, and what ARCore's depth image says is there. Says whether a missing
 * model is a defect or occlusion doing its job.
 *
 * @property model the node to hide for the second picture.
 * @property rect the model's projected bounds, cut to the part of the screen clear of the bars,
 *   or `null` when the model is not in it.
 * @property nearMeters nearest corner of the model's bounds along the view axis.
 * @property farMeters farthest corner.
 * @property realMeters ARCore depth sampled on a grid over [rect]; 0 where it has none. Empty
 *   when the session has no depth image.
 * @property personFraction share of the camera image ARCore labels a person, 0 without semantics.
 */
internal class ReplayModelSight(
    val model: ModelNode?,
    val rect: ScreenRect?,
    val nearMeters: Float,
    val farMeters: Float,
    val realMeters: FloatArray,
    val personFraction: Float,
) {
    /**
     * Share of [rect] where the occlusion shader must let the front half of the model through:
     * no depth, or a real surface behind the model's centre.
     */
    val clearShare: Float
        get() = if (realMeters.isEmpty()) 1f else {
            val centre = (nearMeters + farMeters) / 2
            realMeters.count { it <= 0f || occluderMeters(it) >= centre }.toFloat() / realMeters.size
        }

    /**
     * Why a missing model would prove nothing on this frame, or `null` when it must be drawn.
     *
     * @param occludes the demo hides its model behind real surfaces and people.
     */
    fun excuse(occludes: Boolean): String? = when {
        rect == null -> "the model is not in the clear part of the screen"
        !occludes -> null
        personFraction > 0f -> "ARCore sees a person"
        clearShare < MIN_CLEAR_SHARE ->
            "ARCore's depth puts the room at ${medianRealMeters?.let(::decimals)} m, " +
                "in front of the model at ${decimals(nearMeters)} m"
        else -> null
    }

    val medianRealMeters: Float?
        get() = realMeters.filter { it > 0f }.sorted().let { it.getOrNull(it.size / 2) }

    companion object {
        /** The part of the screen no bar or card covers, as in [ReplayBackgroundTexture]. */
        private val CLEAR_OF_BARS = ScreenRect(0.02f, 0.21f, 0.98f, 0.69f)
        private const val GRID = 8
        private const val MODEL_MIN_VISIBLE_SHARE = 0.5f
        private const val MIN_CLEAR_SHARE = 0.6f

        /** The depth `camera_stream_depth.mat` writes for a real surface at [meters] (rules 1 and 2). */
        fun occluderMeters(meters: Float): Float =
            if (meters >= 8f) Float.MAX_VALUE else meters + 0.03f + meters * (0.02f + 0.01f * meters)

        /** [bounds] clear of the bars, or `null` when less than half of it is. */
        fun clearOfBars(bounds: ScreenRect): ScreenRect? {
            val cut = ScreenRect(
                max(bounds.left, CLEAR_OF_BARS.left), max(bounds.top, CLEAR_OF_BARS.top),
                min(bounds.right, CLEAR_OF_BARS.right), min(bounds.bottom, CLEAR_OF_BARS.bottom),
            )
            return cut.takeIf { !it.isEmpty && it.area >= bounds.area * MODEL_MIN_VISIBLE_SHARE }
        }

        /** Reads [frame] on the main thread. `null` when the camera or the model is not tracked. */
        fun read(frame: Frame, nodes: List<Node>): ReplayModelSight? {
            val camera = frame.camera
            if (camera.trackingState != TrackingState.TRACKING) return null
            val model = nodes.firstNotNullOfOrNull(::visibleModel) ?: return null
            val view = FloatArray(16).also { camera.getViewMatrix(it, 0) }
            val projection = FloatArray(16).also { camera.getProjectionMatrix(it, 0, 0.01f, 100f) }
            val box = model.worldBoundingBox
            val corners = ARReplayMetrics.boxCorners(box.center, box.halfExtent)
            val distances = (0 until corners.size / 3).map { i ->
                -(view[2] * corners[i * 3] + view[6] * corners[i * 3 + 1] + view[10] * corners[i * 3 + 2] + view[14])
            }
            val rect = ARReplayMetrics.projectCoverage(corners, ARReplayMetrics.multiply(projection, view))
                .rect?.let(::clearOfBars)
            return ReplayModelSight(
                model, rect, distances.min(), distances.max(),
                realMeters = rect?.let { runCatching { depthOver(frame, it) }.getOrNull() } ?: FloatArray(0),
                personFraction = runCatching { frame.getSemanticLabelFraction(SemanticLabel.PERSON) }.getOrDefault(0f),
            )
        }

        private fun visibleModel(node: Node): ModelNode? =
            (node as? ModelNode)?.takeIf { it.isVisible && !it.isModelDestroyed }
                ?: node.childNodes.firstNotNullOfOrNull(::visibleModel)

        private fun depthOver(frame: Frame, rect: ScreenRect): FloatArray {
            val points = FloatArray(GRID * GRID * 2) { i ->
                val cell = i / 2
                if (i % 2 == 0) rect.left + rect.width * (cell % GRID + 0.5f) / GRID
                else rect.top + rect.height * (cell / GRID + 0.5f) / GRID
            }
            val uv = FloatArray(points.size)
            frame.transformCoordinates2d(Coordinates2d.VIEW_NORMALIZED, points, Coordinates2d.TEXTURE_NORMALIZED, uv)
            return frame.acquireDepthImage16Bits().use { image ->
                val plane = image.planes[0]
                val depth = plane.buffer.order(ByteOrder.nativeOrder()).asShortBuffer()
                FloatArray(GRID * GRID) { i ->
                    val x = (uv[i * 2] * image.width).toInt().coerceIn(0, image.width - 1)
                    val y = (uv[i * 2 + 1] * image.height).toInt().coerceIn(0, image.height - 1)
                    (depth.get(y * plane.rowStride / 2 + x).toInt() and 0xFFFF) / 1000f
                }
            }
        }
    }
}

/**
 * Proof that the model is drawn: two pictures of the same held camera image, with the model and
 * without it. A pixel that differs is a pixel of the model. The model's projected bounds alone
 * prove nothing: their brightness is also the brightness of the floor the model is missing from.
 *
 * @property failed the model had to be visible and is not, or is drawn black.
 * @property sight what the comparison was graded against, for the report.
 */
internal data class ReplayModelDrawn(
    val failed: Boolean,
    val graded: Boolean,
    val measured: String,
    val sight: ReplayModelSight? = null,
) {
    companion object {
        const val EXPECTED = "the picture changes inside the model's bounds when the model is hidden"
        /** A thin or concave model fills a small part of its bounds. */
        private const val MIN_CHANGED_SHARE = 0.03f
        private const val MIN_MODEL_LUMINANCE = 0.05f
        private const val BOUNDS_MARGIN = 0.04f
        /** Above screenshot rescaling noise, per colour channel. */
        private const val CHANNEL_DIFFERENCE = 16

        /**
         * @param with the screen with the model, row-major `0xAARRGGBB`.
         * @param without the same screen once the model is hidden.
         */
        fun grade(
            sight: ReplayModelSight, with: IntArray, without: IntArray, width: Int, height: Int,
        ): ReplayModelDrawn {
            val rect = requireNotNull(sight.rect) { "nothing to compare" }
            val (share, luminance) = changed(rect, with, without, width, height)
            val drawn = share >= MIN_CHANGED_SHARE
            val pixels = "${percent(share)} of the model's bounds is drawn" +
                (luminance?.let { ", luma ${decimals(it)}" } ?: "")
            val black = (luminance ?: 0f) < MIN_MODEL_LUMINANCE
            return ReplayModelDrawn(failed = !drawn || black, graded = true, pixels, sight)
        }

        fun ungraded(reason: String, sight: ReplayModelSight? = null) =
            ReplayModelDrawn(failed = false, graded = false, reason, sight)

        /**
         * Pixels that differ between the two pictures as a share of [rect], and their mean luma in
         * [with]. Nothing else moves in a held picture, so the search reaches [BOUNDS_MARGIN]
         * beyond the bounds: they are normalised to the AR view, which stops above the
         * navigation bar the screenshot includes.
         */
        private fun changed(
            rect: ScreenRect, with: IntArray, without: IntArray, width: Int, height: Int,
        ): Pair<Float, Float?> {
            var changed = 0
            var luma = 0f
            for (y in edge(rect.top - BOUNDS_MARGIN, height) until edge(rect.bottom + BOUNDS_MARGIN, height)) {
                for (x in edge(rect.left - BOUNDS_MARGIN, width) until edge(rect.right + BOUNDS_MARGIN, width)) {
                    val a = with[y * width + x]
                    val b = without[y * width + x]
                    if ((0..16 step 8).any { abs((a shr it and 0xFF) - (b shr it and 0xFF)) >= CHANNEL_DIFFERENCE }) {
                        changed++
                        luma += ARReplayMetrics.luma(a)
                    }
                }
            }
            return changed / (rect.area * width * height) to (if (changed == 0) null else luma / changed)
        }

        private fun edge(share: Float, size: Int) = (share * size).toInt().coerceIn(0, size)

        private fun percent(share: Float) = String.format(java.util.Locale.ROOT, "%.1f %%", share * 100)
    }
}

private fun decimals(value: Float) = String.format(java.util.Locale.ROOT, "%.2f", value)
