package io.github.sceneview.demo.demos.internal

import com.google.android.filament.Box
import io.github.sceneview.model.AnimationEnvelope
import io.github.sceneview.cinematicDistance
import io.github.sceneview.demo.demos.ProductPageProfile
import io.github.sceneview.math.Position
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

class ProductPageFramingTest {
    private val envelope = AnimationEnvelope(listOf(Box(0f, 0f, 0f, 0.5f, 0.15f, 0.2f)))

    @Test
    fun `portrait framing leaves more distance for the shoe than landscape`() {
        val portrait = productPageHeroRadius(envelope, aspect = 0.65, realSizeMetres = 0.3f)
        val landscape = productPageHeroRadius(envelope, aspect = 1.8, realSizeMetres = 0.3f)
        assertTrue(portrait.isFinite() && landscape > 0f)
        assertTrue(portrait > landscape)
    }

    @Test
    fun `framing follows the physical scale instead of normalising everything to one metre`() {
        val small = productPageHeroRadius(envelope, aspect = 1.0, realSizeMetres = 0.15f)
        val large = productPageHeroRadius(envelope, aspect = 1.0, realSizeMetres = 0.3f)
        assertEquals(small * 2f, large, 0.0001f)
    }

    @Test
    fun `dimensions enlarge the framing in portrait and landscape`() {
        for (aspect in listOf(0.65, 1.0, 1.8)) {
            val plain = productPageHeroRadius(envelope, aspect, 0.3f)
            val marked = productPageHeroRadius(envelope, aspect, 0.3f, showDimensions = true)
            assertTrue(marked > plain)
            assertEquals(marked * 2f,
                productPageHeroRadius(envelope, aspect, 0.6f, showDimensions = true), 1e-5f)
        }
    }

    @Test
    fun `all marked bounds corners fit even between sampled yaws and at full scroll dolly`() {
        val realSize = 0.3f
        val bounds = productPageMarkedBounds(Position(1f, 0.3f, 0.4f))
        val tanY = tan(Math.toRadians(ProductPageProfile.fovDegrees / 2.0))
        for (aspect in listOf(0.65, 1.0, 1.8)) {
            val radius = productPageHeroRadius(envelope, aspect, realSize, showDimensions = true)
            val distance = cinematicDistance(radius, ProductPageProfile) * 0.7f
            for (yaw in 0 until 360 step 5) for (elevation in 18..40 step 2) {
                val a = Math.toRadians(yaw.toDouble())
                val e = Math.toRadians(elevation.toDouble())
                val back = Position((cos(e) * sin(a)).toFloat(), sin(e).toFloat(), (cos(e) * cos(a)).toFloat())
                val right = Position(cos(a).toFloat(), 0f, -sin(a).toFloat())
                val up = Position((-sin(e) * sin(a)).toFloat(), cos(e).toFloat(), (-sin(e) * cos(a)).toFloat())
                fun dot(p: Position, axis: Position) = p.x * axis.x + p.y * axis.y + p.z * axis.z
                for (corner in 0..7) {
                    val p = Position(
                        if (corner and 1 == 0) bounds.min.x else bounds.max.x,
                        if (corner and 2 == 0) bounds.min.y else bounds.max.y,
                        if (corner and 4 == 0) bounds.min.z else bounds.max.z,
                    ) * realSize
                    val depth = distance - dot(p, back)
                    assertTrue("aspect $aspect yaw $yaw elevation $elevation corner $corner",
                        depth > 0f && kotlin.math.abs(dot(p, right)) < depth * tanY * aspect &&
                            kotlin.math.abs(dot(p, up)) < depth * tanY)
                }
            }
        }
    }

    @Test
    fun `marked bounds include every tag through full billboard pitch and yaw`() {
        val size = Position(1f, 0.3f, 0.4f)
        val bounds = productPageMarkedBounds(size)
        // DimensionMarksGeometry's slot layout; use half the quad diagonal for every orientation.
        val halfWidth = 0.34f * PRODUCT_PAGE_LABEL_SCALE / 2f
        val halfHeight = 0.085f * PRODUCT_PAGE_LABEL_SCALE / 2f
        val reach = sqrt(halfWidth * halfWidth + halfHeight * halfHeight)
        val front = size.z / 2f + 0.07f
        val right = size.x / 2f + 0.07f
        val slots = listOf(
            Position(0f, halfHeight + 0.03f, front + 0.03f + halfWidth),
            Position(right + 0.03f + halfWidth, halfHeight + 0.03f, 0f),
            Position(right + 0.02f, size.y + halfHeight + 0.04f, front + 0.02f),
        )
        for (slot in slots) {
            val centred = slot - Position(y = size.y / 2f)
            assertTrue(centred.x - reach >= bounds.min.x && centred.x + reach <= bounds.max.x)
            assertTrue(centred.y - reach >= bounds.min.y && centred.y + reach <= bounds.max.y)
            assertTrue(centred.z - reach >= bounds.min.z && centred.z + reach <= bounds.max.z)
        }
    }
}
