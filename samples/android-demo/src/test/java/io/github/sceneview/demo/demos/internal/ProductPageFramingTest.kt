package io.github.sceneview.demo.demos.internal

import com.google.android.filament.Box
import io.github.sceneview.Aabb
import io.github.sceneview.model.AnimationEnvelope
import io.github.sceneview.cinematicDistance
import io.github.sceneview.demo.demos.ProductPageProfile
import io.github.sceneview.math.Position
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

class ProductPageFramingTest {
    private val envelope = AnimationEnvelope(listOf(Box(0f, 0f, 0f, 0.5f, 0.25f, 0.2f)))

    @Test
    fun `portrait framing leaves more distance for the shoe than landscape`() {
        for (marked in listOf(false, true)) {
            val portrait = productPageHeroRadius(envelope, 0.65, 0.3f, marked)
            val landscape = productPageHeroRadius(envelope, 1.8, 0.3f, marked)
            assertTrue(portrait.isFinite() && landscape > 0f)
            assertTrue(portrait > landscape)
        }
    }

    @Test
    fun `framing follows physical scale with and without dimensions`() {
        for (marked in listOf(false, true)) {
            val small = productPageHeroRadius(envelope, 1.0, 0.15f, marked)
            val large = productPageHeroRadius(envelope, 1.0, 0.3f, marked)
            assertEquals(small * 2f, large, 0.0001f)
        }
    }

    @Test
    fun `marked framing ignores authored units and offset pivots`() {
        val authored = AnimationEnvelope(listOf(Box(12f, -3f, 5f, 5f, 2.5f, 2f)))
        for (aspect in listOf(0.65, 1.0, 1.8)) {
            assertEquals(productPageHeroRadius(envelope, aspect, 0.3f, true),
                productPageHeroRadius(authored, aspect, 0.3f, true), 1e-5f)
        }
    }

    @Test
    fun `marked framing keeps the fitter fallback for an unavailable viewport aspect`() {
        val fallback = productPageHeroRadius(envelope, 1.0, 0.3f, true)
        for (aspect in listOf(0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY)) {
            assertEquals(fallback, productPageHeroRadius(envelope, aspect, 0.3f, true), 1e-5f)
        }
    }

    @Test
    fun `marked bounds add fifteen percent to the real box rather than tag diagonals`() {
        val size = Position(1f, 0.5f, 0.4f)
        val bounds = productPageMarkedBounds(size)
        assertEquals(1.15f, bounds.extents.x, 1e-6f)
        assertEquals(0.575f, bounds.extents.y, 1e-6f)
        assertEquals(0.46f, bounds.extents.z, 1e-6f)
        assertEquals(Position(), bounds.center)
    }

    @Test
    fun `marked box fills sixty to sixty five percent of a phone hero at rest`() {
        for (aspect in listOf(0.65, 360.0 / 420.0, 1.0)) {
            val projected = projectedMarkedCorners(aspect)
            val widthFill = (projected.maxOf { it.x } - projected.minOf { it.x }) / 2f
            assertTrue("aspect $aspect fill $widthFill", widthFill in 0.60f..0.65f)
        }
    }

    @Test
    fun `marked corners retain horizontal and vertical breathing room on wide heroes`() {
        for (aspect in listOf(0.65, 360.0 / 420.0, 1.0, 1.8, 2.4)) {
            for (p in projectedMarkedCorners(aspect)) {
                assertTrue("aspect $aspect corner $p", kotlin.math.abs(p.x) <= 0.626f)
                assertTrue("aspect $aspect corner $p", kotlin.math.abs(p.y) <= 0.801f)
            }
        }
    }

    @Test
    fun `tag text projects above eleven sp on a 360 dp phone including far tags and font scaling`() {
        for (heightDp in listOf(320f, 420f)) for (fontScale in listOf(1f, 1.3f, 1.8f)) {
            val realSize = 0.3f
            val radius = productPageHeroRadius(envelope, 360.0 / heightDp, realSize, true)
            val scale = productPageLabelScale(radius, realSize, heightDp, fontScale)
            // TextNode uses a 128 px bitmap with an 82 px font, on an 85 mm quad. Include
            // a whole product length behind the pivot, rather than only testing the near tag.
            val textMetres = 0.085f * scale * realSize * (82f / 128f)
            val depth = cinematicDistance(radius, ProductPageProfile) + realSize
            val textDp = textMetres * heightDp / (2f * tanY * depth)
            assertTrue("height $heightDp font $fontScale text $textDp dp", textDp / fontScale >= 11f)
            assertTrue(scale > 0.75f)
            assertEquals(scale, productPageLabelScale(radius * 2f, realSize * 2f, heightDp, fontScale), 1e-5f)
            assertTrue(productPageLabelScale(radius * 2f, realSize, heightDp, fontScale) > scale)
        }
    }

    private val tanY = tan(Math.toRadians(ProductPageProfile.fovDegrees / 2.0)).toFloat()

    /** Independent perspective projection of the corners at the parked dimension camera pose. */
    private fun projectedMarkedCorners(aspect: Double): List<Position> {
        val realSize = 0.3f
        val local = productPageMarkedBounds(Position(1f, 0.5f, 0.4f))
        val bounds = Aabb(halfExtent = local.halfExtent * realSize)
        val distance = cinematicDistance(productPageHeroRadius(envelope, aspect, realSize, true), ProductPageProfile)
        val elevation = Math.toRadians(ProductPageProfile.elevationDegrees.toDouble())
        val c = cos(elevation).toFloat()
        val s = sin(elevation).toFloat()
        return (0..7).map { corner ->
            val p = Position(
                if (corner and 1 == 0) bounds.min.x else bounds.max.x,
                if (corner and 2 == 0) bounds.min.y else bounds.max.y,
                if (corner and 4 == 0) bounds.min.z else bounds.max.z,
            )
            val depth = distance - p.y * s - p.z * c
            assertTrue(depth > 0f)
            Position((p.x / (depth * tanY * aspect)).toFloat(), (p.y * c - p.z * s) / (depth * tanY))
        }
    }
}
