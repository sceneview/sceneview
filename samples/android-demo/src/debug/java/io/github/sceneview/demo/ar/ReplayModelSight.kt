package io.github.sceneview.demo.ar

import android.media.Image
import com.google.ar.core.Coordinates2d
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import com.google.ar.core.SemanticLabel
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.replay.ARReplayMetrics
import io.github.sceneview.ar.replay.ScreenRect
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.Node
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.hypot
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
 * @property person for each sample of [realMeters], whether ARCore labels it a person. Empty
 *   without semantics.
 */
internal class ReplayModelSight(
    val model: ModelNode?,
    val rect: ScreenRect?,
    val nearMeters: Float,
    val farMeters: Float,
    val realMeters: FloatArray,
    val person: BooleanArray,
    val surfaceTapPoints: List<Pair<Float, Float>> = emptyList(),
) {
    /**
     * Share of [rect] where the occlusion shader must let the front half of the model through:
     * nobody there, and no depth or a real surface behind the model's centre.
     */
    val clearShare: Float get() = clearShare(person)

    private fun clearShare(person: BooleanArray): Float {
        val samples = maxOf(realMeters.size, person.size)
        if (samples == 0) return 1f
        val centre = (nearMeters + farMeters) / 2
        return (0 until samples).count { i ->
            val real = realMeters.getOrElse(i) { 0f }
            !person.getOrElse(i) { false } && (real <= 0f || occluderMeters(real) >= centre)
        }.toFloat() / samples
    }

    /**
     * Why a missing model would prove nothing on this frame, or `null` when it must be drawn.
     *
     * @param occludes the demo hides its model behind real surfaces and people.
     */
    fun excuse(occludes: Boolean): String? = when {
        rect == null -> "the model is not in the clear part of the screen"
        !occludes -> null
        clearShare >= MIN_CLEAR_SHARE -> null
        clearShare(person = BooleanArray(0)) >= MIN_CLEAR_SHARE -> "ARCore sees a person in front of the model"
        else ->
            "ARCore's depth puts the room at ${medianRealMeters?.let(::decimals)} m, " +
                "in front of the model at ${decimals(nearMeters)} m"
    }

    val medianRealMeters: Float?
        get() = realMeters.filter { it > 0f }.sorted().let { it.getOrNull(it.size / 2) }

    companion object {
        /** The part of the screen no bar or card covers, as in [ReplayBackgroundTexture]. */
        val CLEAR_OF_BARS = ScreenRect(0.02f, 0.21f, 0.98f, 0.69f)
        private const val GRID = 8
        private const val MODEL_MIN_VISIBLE_SHARE = 0.5f
        private const val MIN_CLEAR_SHARE = 0.6f

        /** Shares of the way from the plane's center to its corners. A small floor needs the far ones. */
        private val TAP_REACHES = floatArrayOf(0.35f, 0.5f, 0.65f, 0.75f, 0.85f)

        /** The depth `camera_stream_depth.mat` writes for a real surface at [meters] (rules 1 and 2). */
        fun occluderMeters(meters: Float): Float =
            if (meters >= 8f) Float.MAX_VALUE else meters + 0.03f + meters * (0.02f + 0.01f * meters)

        /** [bounds] clear of the bars, or `null` when less than half of it is or a side is cut. */
        fun clearOfBars(bounds: ScreenRect): ScreenRect? {
            if (bounds.left <= 0f || bounds.right >= 1f) return null
            val cut = ScreenRect(
                max(bounds.left, CLEAR_OF_BARS.left), max(bounds.top, CLEAR_OF_BARS.top),
                min(bounds.right, CLEAR_OF_BARS.right), min(bounds.bottom, CLEAR_OF_BARS.bottom),
            )
            return cut.takeIf { !it.isEmpty && it.area >= bounds.area * MODEL_MIN_VISIBLE_SHARE }
        }

        /** Reads [frame] on the main thread. `null` when the camera or the model is not tracked. */
        fun read(frame: Frame, nodes: List<Node>, session: Session? = null): ReplayModelSight? {
            val camera = frame.camera
            if (camera.trackingState != TrackingState.TRACKING) return null
            val model = nodes.firstNotNullOfOrNull(::visibleModel) ?: return null
            val view = FloatArray(16).also { camera.getViewMatrix(it, 0) }
            val projection = FloatArray(16).also { camera.getProjectionMatrix(it, 0, 0.01f, 100f) }
            val viewProjection = ARReplayMetrics.multiply(projection, view)
            val box = model.worldBoundingBox
            val corners = ARReplayMetrics.boxCorners(box.center, box.halfExtent)
            val distances = (0 until corners.size / 3).map { i ->
                -(view[2] * corners[i * 3] + view[6] * corners[i * 3 + 1] + view[10] * corners[i * 3 + 2] + view[14])
            }
            val rect = ARReplayMetrics.projectCoverage(corners, viewProjection)
                .rect?.let(::clearOfBars)
            val uv = rect?.let { gridOver(frame, it) }
            val tapPoints = if (session != null && rect != null) {
                projectHostPlaneTapPoints(session, model, rect, viewProjection)
            } else {
                emptyList()
            }
            return ReplayModelSight(
                model, rect, distances.min(), distances.max(),
                // Both images throw while ARCore has none, or when the session did not ask for them.
                realMeters = uv?.let { runCatching { depthAt(frame, it) }.getOrNull() } ?: FloatArray(0),
                person = uv?.let { runCatching { personAt(frame, it) }.getOrNull() } ?: BooleanArray(0),
                surfaceTapPoints = tapPoints,
            )
        }

        /**
         * Projects interior points of the tracked horizontal host plane's polygon onto normalized
         * screen space (`0..1`), strictly inside [CLEAR_OF_BARS], strictly clear of [modelRect],
         * and at least 25 cm from [model]'s world position — so `SURFACE_TAP` targets the real
         * floor on any recording rather than hardcoded screen offsets.
         */
        private fun projectHostPlaneTapPoints(
            session: Session,
            model: ModelNode,
            modelRect: ScreenRect,
            viewProjection: FloatArray,
        ): List<Pair<Float, Float>> {
            val modelPos = model.worldPosition
            val host = session.getAllTrackables(Plane::class.java)
                .filter {
                    it.trackingState == TrackingState.TRACKING &&
                        it.subsumedBy == null &&
                        it.type == Plane.Type.HORIZONTAL_UPWARD_FACING &&
                        maxOf(it.extentX, it.extentZ) >= 0.35f &&
                        minOf(it.extentX, it.extentZ) >= 0.25f &&
                        it.polygon.limit() >= 6
                }
                .minByOrNull { abs(it.centerPose.ty() - modelPos.y) }
                ?: return emptyList()
            val poly = host.polygon.duplicate()
            val count = poly.limit() / 2
            var cx = 0f
            var cz = 0f
            val vx = FloatArray(count)
            val vz = FloatArray(count)
            for (i in 0 until count) {
                vx[i] = poly.get(i * 2)
                vz[i] = poly.get(i * 2 + 1)
                cx += vx[i]
                cz += vz[i]
            }
            cx /= count
            cz /= count
            // ARCore's polygons are convex: every point between the center and a corner is inside.
            val localSamples = ArrayList<Pair<Float, Float>>(1 + count * TAP_REACHES.size)
            localSamples += cx to cz
            for (reach in TAP_REACHES) {
                for (i in 0 until count) {
                    localSamples += (cx + (vx[i] - cx) * reach) to (cz + (vz[i] - cz) * reach)
                }
            }
            val avoidLeft = modelRect.left - 0.06f
            val avoidRight = modelRect.right + 0.06f
            val avoidTop = modelRect.top - 0.06f
            val avoidBottom = modelRect.bottom + 0.06f
            val candidates = ArrayList<Pair<Float, Float>>()
            for ((lx, lz) in localSamples) {
                val world = host.centerPose.transformPoint(floatArrayOf(lx, 0f, lz))
                if (hypot(world[0] - modelPos.x, world[2] - modelPos.z) < 0.25f) continue
                val m = viewProjection
                val cw = m[3] * world[0] + m[7] * world[1] + m[11] * world[2] + m[15]
                if (cw <= 0.1f) continue
                val nx = (m[0] * world[0] + m[4] * world[1] + m[8] * world[2] + m[12]) / cw
                val ny = (m[1] * world[0] + m[5] * world[1] + m[9] * world[2] + m[13]) / cw
                val sx = (nx + 1f) * 0.5f
                val sy = (1f - ny) * 0.5f
                if (sx !in 0.08f..0.92f || sy !in 0.24f..0.67f) continue
                if (sx in avoidLeft..avoidRight && sy in avoidTop..avoidBottom) continue
                candidates += sx to sy
            }
            val sorted = candidates.sortedBy { (sx, sy) -> hypot(sx - 0.5f, sy - 0.55f) }
            val picked = ArrayList<Pair<Float, Float>>(3)
            for (pt in sorted) {
                if (picked.none { hypot(it.first - pt.first, it.second - pt.second) < 0.08f }) {
                    picked += pt
                    if (picked.size == 3) break
                }
            }
            return picked
        }

        private fun visibleModel(node: Node): ModelNode? =
            (node as? ModelNode)?.takeIf { it.isVisible && !it.isModelDestroyed }
                ?: node.childNodes.firstNotNullOfOrNull(::visibleModel)

        /** Camera texture coordinates of a [GRID] × [GRID] grid over [rect]. */
        private fun gridOver(frame: Frame, rect: ScreenRect): FloatArray {
            val points = FloatArray(GRID * GRID * 2) { i ->
                val cell = i / 2
                if (i % 2 == 0) rect.left + rect.width * (cell % GRID + 0.5f) / GRID
                else rect.top + rect.height * (cell / GRID + 0.5f) / GRID
            }
            val uv = FloatArray(points.size)
            frame.transformCoordinates2d(Coordinates2d.VIEW_NORMALIZED, points, Coordinates2d.TEXTURE_NORMALIZED, uv)
            return uv
        }

        private fun depthAt(frame: Frame, uv: FloatArray) = frame.acquireDepthImage16Bits().use { image ->
            val plane = image.planes[0]
            val depth = plane.buffer.order(ByteOrder.nativeOrder()).asShortBuffer()
            FloatArray(GRID * GRID) { i ->
                (depth.get(row(uv, i, image) * plane.rowStride / 2 + column(uv, i, image)).toInt() and 0xFFFF) / 1000f
            }
        }

        private fun personAt(frame: Frame, uv: FloatArray) = frame.acquireSemanticImage().use { image ->
            val plane = image.planes[0]
            BooleanArray(GRID * GRID) { i ->
                plane.buffer.get(row(uv, i, image) * plane.rowStride + column(uv, i, image)).toInt() ==
                    SemanticLabel.PERSON.ordinal
            }
        }

        private fun column(uv: FloatArray, i: Int, image: Image) =
            (uv[i * 2] * image.width).toInt().coerceIn(0, image.width - 1)

        private fun row(uv: FloatArray, i: Int, image: Image) =
            (uv[i * 2 + 1] * image.height).toInt().coerceIn(0, image.height - 1)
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
        /** The room is the same in both pictures: beyond this share, the camera image moved. */
        private const val MAX_MOVED_SHARE = 0.02f
        /** Above screenshot rescaling noise, per colour channel. */
        private const val CHANNEL_DIFFERENCE = 16

        /**
         * @param with the screen with the model, row-major `0xAARRGGBB`.
         * @param without the same screen once the model is hidden.
         * @return `null` when the room around the model differs too: the camera image moved, and
         *   the difference proves nothing about the model.
         */
        fun grade(
            sight: ReplayModelSight, with: IntArray, without: IntArray, width: Int, height: Int,
        ): ReplayModelDrawn? {
            val rect = requireNotNull(sight.rect) { "nothing to compare" }
            if (movedShare(rect, with, without, width, height) > MAX_MOVED_SHARE) return null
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
         * [with]. The search reaches [BOUNDS_MARGIN] beyond the bounds, which are normalised to
         * the AR view: it stops above the navigation bar the screenshot includes. It never leaves
         * the part clear of the bars, where a card that fades out would pass for the model.
         */
        private fun changed(
            rect: ScreenRect, with: IntArray, without: IntArray, width: Int, height: Int,
        ): Pair<Float, Float?> {
            var changed = 0
            var luma = 0f
            val room = ReplayModelSight.CLEAR_OF_BARS
            val top = max(rect.top - BOUNDS_MARGIN, room.top)
            val bottom = min(rect.bottom + BOUNDS_MARGIN, room.bottom)
            for (y in edge(top, height) until edge(bottom, height)) {
                for (x in edge(rect.left - BOUNDS_MARGIN, width) until edge(rect.right + BOUNDS_MARGIN, width)) {
                    val a = with[y * width + x]
                    val b = without[y * width + x]
                    if (differs(a, b)) {
                        changed++
                        luma += ARReplayMetrics.luma(a)
                    }
                }
            }
            return changed / (rect.area * width * height) to (if (changed == 0) null else luma / changed)
        }

        /** Share of the room, clear of the bars and of the model, that differs. */
        private fun movedShare(
            model: ScreenRect, with: IntArray, without: IntArray, width: Int, height: Int,
        ): Float {
            var total = 0
            var moved = 0
            val room = ReplayModelSight.CLEAR_OF_BARS
            val modelX = edge(model.left - BOUNDS_MARGIN, width) until edge(model.right + BOUNDS_MARGIN, width)
            val modelY = edge(model.top - BOUNDS_MARGIN, height) until edge(model.bottom + BOUNDS_MARGIN, height)
            for (y in edge(room.top, height) until edge(room.bottom, height)) {
                for (x in edge(room.left, width) until edge(room.right, width)) {
                    if (x in modelX && y in modelY) continue
                    total++
                    if (differs(with[y * width + x], without[y * width + x])) moved++
                }
            }
            return if (total == 0) 0f else moved.toFloat() / total
        }

        private fun differs(a: Int, b: Int) =
            (0..16 step 8).any { abs((a shr it and 0xFF) - (b shr it and 0xFF)) >= CHANNEL_DIFFERENCE }

        private fun edge(share: Float, size: Int) = (share * size).toInt().coerceIn(0, size)

        private fun percent(share: Float) = String.format(java.util.Locale.ROOT, "%.1f %%", share * 100)
    }
}

private fun decimals(value: Float) = String.format(java.util.Locale.ROOT, "%.2f", value)
