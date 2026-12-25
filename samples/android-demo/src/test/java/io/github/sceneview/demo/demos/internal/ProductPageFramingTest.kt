package io.github.sceneview.demo.demos.internal

import com.google.android.filament.Box
import io.github.sceneview.Aabb
import io.github.sceneview.cinematicDistance
import io.github.sceneview.demo.demos.ProductPageProfile
import io.github.sceneview.math.Position
import io.github.sceneview.model.AnimationEnvelope
import io.github.sceneview.toAabb
import kotlin.math.cos
import kotlin.math.sin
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
    private val pixelAspect = 1080.0 / 1148.0
    private val pixelHeroHeightDp = 1148f / 2.75f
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
        for (point in renderedPoints(fit, authored.bounds.toAabb())) {
            val p = project(point, fit, pixelAspect)
            assertTrue("transformed scene point clipped: $p", abs(p.x) <= 0.851f && abs(p.y) <= 0.801f)
        }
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
    fun `the page opens on the front three quarters wherever the turntable is`() {
        for (turned in listOf(0.0, 35.0, 90.0, 200.0, 310.0)) {
            val a = Math.toRadians(turned)
            val yaw = productPageOpeningYaw(Position(sin(a).toFloat(), 0.3f, cos(a).toFloat()))
            // The camera seen from the turned product, whose toe is on +X and whose side is on +Z.
            val seenFrom = ((turned - yaw) % 360 + 360) % 360
            assertEquals("turntable at $turned", PRODUCT_PAGE_DIMENSIONS_YAW_DEGREES.toDouble(), seenFrom, 1e-3)
        }
    }

    @Test
    fun `rendered group fills eighty five percent of the Pixel 4a hero and centres near y760`() {
        val frame = framing()
        val points = renderedPoints(frame).map { project(it, frame, pixelAspect) }
        val widthFill = (points.maxOf { it.x } - points.minOf { it.x }) / 2f
        assertTrue("Pixel 4a width fill $widthFill", widthFill >= 0.8f)
        assertEquals(0.85f, widthFill, 1e-4f)
        assertEquals(918f, widthFill * 1080f, 0.2f)
        val fullHero = points.map { fullHeroPoint(it) }
        val center = (fullHero.maxOf { it.y } + fullHero.minOf { it.y }) / 2f
        assertEquals(759.72f, 312f + (1f - center) / 2f * 1148f, 0.2f)
    }

    @Test
    fun `rendered model strokes and tag quads stay inside and centred above the faded bottom band`() {
        for (aspect in listOf(0.65, 360.0 / 420.0, pixelAspect, 1.8, 2.4)) {
            val frame = framing(aspect)
            val rendered = renderedPoints(frame)
            val points = rendered.map { project(it, frame, aspect) }
            assertEquals(100, points.size)
            // Compare against independently reconstructed scene geometry, not the fitter's union.
            assertEquals(rendered.size, frame.points.size)
            for (point in rendered) assertTrue("rendered point absent from fit: $point",
                frame.points.any { distance3(it, point) < 1e-5f })
            for (p in points) {
                assertTrue("aspect $aspect corner $p", abs(p.x) <= 0.851f)
                assertTrue("aspect $aspect corner $p", abs(p.y) <= 0.801f)
                // contentPadding maps this visible-area frustum into the full hero viewport.
                val fromTop = (1f - fullHeroPoint(p).y) / 2f
                assertTrue("corner in fade: $fromTop", fromTop in 0f..PRODUCT_PAGE_VISIBLE_FRACTION)
            }
            assertEquals(0f, (points.maxOf { it.x } + points.minOf { it.x }) / 2f, 1e-4f)
            assertEquals(0f, (points.maxOf { it.y } + points.minOf { it.y }) / 2f, 1e-4f)
            val fullHero = points.map { fullHeroPoint(it) }
            val centerFromTop = (1f - (fullHero.maxOf { it.y } + fullHero.minOf { it.y }) / 2f) / 2f
            assertEquals(0.39f, centerFromTop, 1e-4f)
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
                projected.y * (1148f * PRODUCT_PAGE_VISIBLE_FRACTION / 2f), projected.z)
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
                    assertTrue("tag $index missing from point fit: $corner",
                        frame.points.any { distance3(it, corner) < 1e-5f })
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
        // The actual SceneView lens, rather than a second assumed FOV in the test.
        val lensTanY = (12.0 / frame.focalLengthMm).toFloat()
        assertTrue("point behind camera: $p", depth > 0f)
        return Position((dot(relative, right) / (depth * lensTanY * aspect / PRODUCT_PAGE_VISIBLE_FRACTION)).toFloat(),
            dot(relative, up) / (depth * lensTanY), depth)
    }

    /** SceneView's contentPadding scales Y and shifts the optical centre above the fade. */
    private fun fullHeroPoint(p: Position) =
        Position(p.x, PRODUCT_PAGE_VISIBLE_FRACTION * p.y + 1f - PRODUCT_PAGE_VISIBLE_FRACTION, p.z)

    /**
     * Independent reconstruction of ProductPageHero + DimensionMarks. Start with authored model
     * coordinates and apply the exact model and shared parent transforms used by the scene.
     * Keep each CubeNode and each oriented TextNode separate: corners of a union are not rendered.
     */
    private fun renderedPoints(frame: ProductPageDimensionsFraming, authored: Aabb =
        Aabb(Position(12f, -3f, 5f), Position(5f, 2.5f, 2f))): List<Position> = buildList {
        val placement = productPagePlacement(authored)
        addAll(corners(authored).map { (it * placement.modelScale + placement.modelPosition) * realSize })
        // Centre and full size of each CubeNode, in the marks' normalised bottom-centred frame.
        val cubes = listOf(
            Position(0f, 0.0005f, 0.27f) to Position(1.028f, 0.001f, 0.028f),
            Position(0.57f, 0.0005f, 0f) to Position(0.028f, 0.001f, 0.428f),
            Position(0f, 0.004f, 0.27f) to Position(1f, 0.008f, 0.008f),
            Position(-0.5f, 0.03f, 0.27f) to Position(0.008f, 0.06f, 0.008f),
            Position(0.5f, 0.03f, 0.27f) to Position(0.008f, 0.06f, 0.008f),
            Position(0.57f, 0.004f, 0f) to Position(0.008f, 0.008f, 0.4f),
            Position(0.57f, 0.03f, -0.2f) to Position(0.008f, 0.06f, 0.008f),
            Position(0.57f, 0.25f, 0.27f) to Position(0.008f, 0.5f, 0.008f),
            Position(0.57f, 0.5f, 0.27f) to Position(0.06f, 0.008f, 0.008f),
            Position(0.57f, 0.004f, 0.27f) to Position(0.06f, 0.008f, 0.008f),
        )
        for ((center, size) in cubes) addAll(corners(Aabb(center, size / 2f)).map { it * realSize })
        val hw = 0.17f * frame.labelScale
        val hh = 0.0425f * frame.labelScale
        for (center in listOf(Position(0f, hh + 0.03f, 0.30f + hw),
            Position(0.60f + hw, hh + 0.03f, 0f), Position(0.59f, 0.54f + hh, 0.29f))) {
            addAll(tagCorners(center * realSize, frame.fit.eye, hw * realSize, hh * realSize))
        }
    }

    private fun distance3(a: Position, b: Position): Float = sqrt(dot(a - b, a - b))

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
