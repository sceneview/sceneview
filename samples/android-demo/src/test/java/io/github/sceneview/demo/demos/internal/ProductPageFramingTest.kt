package io.github.sceneview.demo.demos.internal

import com.google.android.filament.Box
import io.github.sceneview.Aabb
import io.github.sceneview.cinematicDistance
import io.github.sceneview.demo.demos.ProductPageProfile
import io.github.sceneview.math.Position
import io.github.sceneview.model.AnimationEnvelope
import io.github.sceneview.toAabb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sqrt
import kotlin.math.tan

class ProductPageFramingTest {
    private val envelope = AnimationEnvelope(listOf(Box(0f, 0f, 0f, 0.5f, 0.25f, 0.2f)))
    private val size = Position(1f, 0.5f, 0.4f)
    private val realSize = 0.3f
    private val pixelAspect = 1080.0 / 1030.0
    private val pixelHeroHeightDp = 1030f / 3f
    private val tanY = tan(Math.toRadians(ProductPageProfile.fovDegrees / 2.0)).toFloat()

    @Test
    fun `portrait framing leaves more distance for the shoe than landscape`() {
        assertTrue(productPageHeroRadius(envelope, 0.65, realSize) >
            productPageHeroRadius(envelope, 1.8, realSize))
        assertTrue(framing(0.65).fit.distance > framing(1.8).fit.distance)
    }

    @Test
    fun `framing follows physical scale with and without dimensions`() {
        assertEquals(productPageHeroRadius(envelope, 1.0, 0.15f) * 2f,
            productPageHeroRadius(envelope, 1.0, realSize), 1e-5f)
        val small = productPageDimensionsFraming(size, pixelAspect, 0.15f, pixelHeroHeightDp)
        val large = framing()
        assertPosition(small.fit.eye * 2f, large.fit.eye)
        assertPosition(small.fit.target * 2f, large.fit.target)
        assertEquals(small.labelScale, large.labelScale, 1e-5f)
    }

    @Test
    fun `marked framing ignores authored units and offset pivots`() {
        val authored = AnimationEnvelope(listOf(Box(12f, -3f, 5f, 5f, 2.5f, 2f)))
        val placed = productPagePlacement(authored.bounds.toAabb()).size
        val fit = productPageDimensionsFraming(placed, pixelAspect, realSize, pixelHeroHeightDp)
        assertPosition(framing().fit.eye, fit.fit.eye)
        assertPosition(framing().fit.target, fit.fit.target)
    }

    @Test
    fun `marked framing keeps the fitter fallback for an unavailable viewport aspect`() {
        val fallback = framing(1.0)
        for (aspect in listOf(0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY)) {
            assertPosition(fallback.fit.eye, framing(aspect).fit.eye)
            assertPosition(fallback.fit.target, framing(aspect).fit.target)
        }
    }

    @Test
    fun `dimension camera parks front right at thirty five degrees and eighteen degrees elevation`() {
        val back = framing().fit.eye - framing().fit.target
        assertEquals(35.0, Math.toDegrees(atan2(back.x.toDouble(), back.z.toDouble())), 1e-4)
        assertEquals(18.0, Math.toDegrees(atan2(back.y.toDouble(),
            sqrt((back.x * back.x + back.z * back.z).toDouble()))), 1e-4)
    }

    @Test
    fun `marked bounds fill at least eighty percent of the Pixel 4a hero width`() {
        val frame = framing()
        val points = corners(frame.bounds).map { project(it, frame, pixelAspect) }
        val widthFill = (points.maxOf { it.x } - points.minOf { it.x }) / 2f
        assertTrue("Pixel 4a width fill $widthFill", widthFill >= 0.8f)
        assertEquals(0.85f, widthFill, 1e-4f)
    }

    @Test
    fun `all eight marked corners stay inside and centred above the faded bottom band`() {
        for (aspect in listOf(0.65, 360.0 / 420.0, pixelAspect, 1.8, 2.4)) {
            val frame = framing(aspect)
            val points = corners(frame.bounds).map { project(it, frame, aspect) }
            assertEquals(8, points.size)
            for (p in points) {
                assertTrue("aspect $aspect corner $p", abs(p.x) <= 0.851f)
                assertTrue("aspect $aspect corner $p", abs(p.y) <= 0.801f)
                // contentPadding maps this visible-area frustum into the full hero viewport.
                val fullHeroY = PRODUCT_PAGE_VISIBLE_FRACTION * p.y + 1f - PRODUCT_PAGE_VISIBLE_FRACTION
                val fromTop = (1f - fullHeroY) / 2f
                assertTrue("corner in fade: $fromTop", fromTop in 0f..PRODUCT_PAGE_VISIBLE_FRACTION)
            }
            assertEquals(0f, (points.maxOf { it.x } + points.minOf { it.x }) / 2f, 1e-4f)
            assertEquals(0f, (points.maxOf { it.y } + points.minOf { it.y }) / 2f, 1e-4f)
            if (aspect >= 1.8) {
                assertEquals(0.8f, (points.maxOf { it.y } - points.minOf { it.y }) / 2f, 1e-4f)
            }
        }
    }

    @Test
    fun `depth line projects longer than forty pixels and clear of the height post on Pixel 4a`() {
        val frame = framing()
        fun pixels(p: Position): Position {
            val projected = project(p * realSize, frame, pixelAspect)
            // Convert each visible-area NDC axis to its physical pixel span.
            return Position(projected.x * 540f,
                projected.y * (1030f * PRODUCT_PAGE_VISIBLE_FRACTION / 2f), projected.z)
        }
        // DimensionMarksGeometry: depth along Z at right = w/2 + 0.07, height at front = d/2 + 0.07.
        val start = pixels(Position(0.57f, 0.004f, -0.2f))
        val end = pixels(Position(0.57f, 0.004f, 0.2f))
        val foot = pixels(Position(0.57f, 0f, 0.27f))
        val top = pixels(Position(0.57f, 0.5f, 0.27f))
        val length = distance(start, end)
        assertTrue("depth line $length px", length >= 40f)
        assertTrue("depth recedes to the right", start.x > end.x)
        val gap = segmentGap(start, end, foot, top)
        val nearestDepth = minOf(start.z, end.z, foot.z, top.z)
        val strokePx = 1080f * (0.008f * realSize) /
            (2f * nearestDepth * tanY * (pixelAspect / PRODUCT_PAGE_VISIBLE_FRACTION).toFloat())
        assertTrue("depth/height gap $gap px, stroke $strokePx px", gap > strokePx)
    }

    @Test
    fun `full billboards including the depth tag fit with the current text size rule`() {
        for (heightDp in listOf(320f, pixelHeroHeightDp, 420f)) for (fontScale in listOf(1f, 1.3f, 1.8f)) {
            val aspect = 360.0 / heightDp
            val frame = productPageDimensionsFraming(size, aspect, realSize, heightDp, fontScale)
            val halfWidth = 0.34f * frame.labelScale / 2f
            val halfHeight = 0.085f * frame.labelScale / 2f
            val slots = listOf(
                Position(0f, halfHeight + 0.03f, 0.27f + 0.03f + halfWidth),
                Position(0.57f + 0.03f + halfWidth, halfHeight + 0.03f, 0f),
                Position(0.59f, 0.5f + halfHeight + 0.04f, 0.29f),
            )
            for ((index, slot) in slots.withIndex()) {
                val quad = tagCorners(slot * realSize, frame.fit.eye,
                    halfWidth * realSize, halfHeight * realSize)
                for (corner in quad) {
                    val lo = frame.bounds.min
                    val hi = frame.bounds.max
                    assertTrue("tag $index outside marked bounds: $corner",
                        corner.x in lo.x..hi.x && corner.y in lo.y..hi.y && corner.z in lo.z..hi.z)
                    val p = project(corner, frame, aspect)
                    assertTrue("tag $index clipped: $p", abs(p.x) < 1f && abs(p.y) < 1f)
                }
                val points = quad.map { project(it, frame, aspect) }
                val textDp = (points.maxOf { it.y } - points.minOf { it.y }) / 2f *
                    heightDp * PRODUCT_PAGE_VISIBLE_FRACTION * (82f / 128f)
                assertTrue("tag $index font $fontScale text $textDp dp", textDp / fontScale >= 11f)
            }
            val radius = frame.fit.distance * tanY / ProductPageProfile.frameMargin
            assertEquals(productPageLabelScale(radius, realSize,
                heightDp * PRODUCT_PAGE_VISIBLE_FRACTION, fontScale), frame.labelScale, 1e-4f)
        }
    }

    @Test
    fun `label scaling retains the twelve sp distance rule and physical scale invariance`() {
        for (heightDp in listOf(320f, 420f)) for (fontScale in listOf(1f, 1.8f)) {
            val radius = 0.4f
            val scale = productPageLabelScale(radius, realSize, heightDp, fontScale)
            val textMetres = 0.085f * scale * realSize * (82f / 128f)
            val depth = cinematicDistance(radius, ProductPageProfile) + realSize
            assertTrue(textMetres * heightDp / (2f * tanY * depth) / fontScale >= 11.99f)
            assertEquals(scale, productPageLabelScale(radius * 2f, realSize * 2f, heightDp, fontScale), 1e-5f)
            assertTrue(productPageLabelScale(radius * 2f, realSize, heightDp, fontScale) > scale)
        }
    }

    private fun framing(aspect: Double = pixelAspect) =
        productPageDimensionsFraming(size, aspect, realSize, pixelHeroHeightDp)

    /** Independent pinhole projection into the visible frustum (before the bottom padding). */
    private fun project(p: Position, frame: ProductPageDimensionsFraming, aspect: Double): Position {
        val delta = frame.fit.eye - frame.fit.target
        val length = sqrt(dot(delta, delta))
        val back = delta * (1f / length)
        val horizontal = sqrt(back.x * back.x + back.z * back.z)
        val right = Position(back.z / horizontal, 0f, -back.x / horizontal)
        val up = Position(-back.x * back.y / horizontal, horizontal, -back.z * back.y / horizontal)
        val relative = p - frame.fit.eye
        val depth = -dot(relative, back)
        assertTrue("point behind camera: $p", depth > 0f)
        return Position((dot(relative, right) / (depth * tanY * aspect / PRODUCT_PAGE_VISIBLE_FRACTION)).toFloat(),
            dot(relative, up) / (depth * tanY), depth)
    }

    private fun corners(bounds: Aabb) = (0..7).map { i ->
        Position(if (i and 1 == 0) bounds.min.x else bounds.max.x,
            if (i and 2 == 0) bounds.min.y else bounds.max.y,
            if (i and 4 == 0) bounds.min.z else bounds.max.z)
    }

    /** Full camera-facing quad with its top towards world +Y, matching TextNode's billboard. */
    private fun tagCorners(center: Position, eye: Position, halfWidth: Float, halfHeight: Float): List<Position> {
        val delta = eye - center
        val horizontal = sqrt(delta.x * delta.x + delta.z * delta.z)
        val length = sqrt(horizontal * horizontal + delta.y * delta.y)
        val right = Position(delta.z / horizontal, 0f, -delta.x / horizontal)
        val up = Position(-delta.x * delta.y / (horizontal * length), horizontal / length,
            -delta.z * delta.y / (horizontal * length))
        return listOf(-1f, 1f).flatMap { x ->
            listOf(-1f, 1f).map { y -> center + right * (x * halfWidth) + up * (y * halfHeight) }
        }
    }

    private fun dot(a: Position, b: Position) = a.x * b.x + a.y * b.y + a.z * b.z
    private fun distance(a: Position, b: Position): Float = sqrt((a.x - b.x) * (a.x - b.x) + (a.y - b.y) * (a.y - b.y))
    private fun pointSegmentDistance(p: Position, a: Position, b: Position): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / (dx * dx + dy * dy)).coerceIn(0f, 1f)
        return distance(p, Position(a.x + t * dx, a.y + t * dy))
    }

    private fun segmentGap(a: Position, b: Position, c: Position, d: Position): Float {
        fun cross(p: Position, q: Position, r: Position) =
            (q.x - p.x) * (r.y - p.y) - (q.y - p.y) * (r.x - p.x)
        if (cross(a, b, c) * cross(a, b, d) <= 0f && cross(c, d, a) * cross(c, d, b) <= 0f) return 0f
        return minOf(pointSegmentDistance(a, c, d), pointSegmentDistance(b, c, d),
            pointSegmentDistance(c, a, b), pointSegmentDistance(d, a, b))
    }

    private fun assertPosition(expected: Position, actual: Position) {
        assertEquals(expected.x, actual.x, 1e-5f)
        assertEquals(expected.y, actual.y, 1e-5f)
        assertEquals(expected.z, actual.z, 1e-5f)
    }
}
