package io.github.sceneview.demo.demos.internal

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import io.github.sceneview.Aabb
import io.github.sceneview.DimensionMarksDefaults
import io.github.sceneview.math.Position
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProductPagePresentationTest {
    @Test
    fun `variant labels capitalise only the first character`() {
        listOf("midnight" to "Midnight", "beach" to "Beach", "street" to "Street",
            "Midnight" to "Midnight", "beach Blue" to "Beach Blue", "écru" to "Écru", "" to "")
            .forEach { (raw, label) -> assertEquals(label, productPageVariantLabel(raw)) }
    }

    @Test
    fun `every colourway of the sneaker has its own swatch, an unknown one has none`() {
        val colors = listOf("midnight", "beach", "street").map { productPageVariantColor(it) }
        assertEquals(3, colors.filterNotNull().distinct().size)
        assertNull(productPageVariantColor("sunset"))
    }

    @Test
    fun `light marks use theme ink and a light tag`() {
        val scheme = lightColorScheme(onSurface = Color(0xFF121722), surface = Color(0xFFF1F3F5))
        val colors = productPageMarkColors(scheme)
        assertEquals(scheme.onSurface, colors.line)
        assertEquals(scheme.onSurface, colors.text)
        assertEquals(scheme.surface, colors.background)
    }

    @Test
    fun `dark marks retain white lines and the SDK dark tag`() {
        val colors = productPageMarkColors(darkColorScheme())
        assertEquals(Color.White, colors.line)
        assertEquals(Color.White, colors.text)
        assertEquals(DimensionMarksDefaults.LabelBackground, colors.background)
    }

    @Test
    fun `an offset authored box lands in the marks bottom centred frame at real size`() {
        // Off-centre pivots and each possible longest axis must all use the same frame.
        for (half in listOf(Position(1f, 0.5f, 0.4f), Position(0.5f, 1f, 0.4f), Position(0.4f, 0.5f, 1f))) {
            val bounds = Aabb(center = Position(3f, -2f, 5f), halfExtent = half)
            val placement = productPagePlacement(bounds)
            val realSize = 0.3f
            val lo = (bounds.min * placement.modelScale + placement.modelPosition) * realSize
            val hi = (bounds.max * placement.modelScale + placement.modelPosition) * realSize
            val marks = placement.size * realSize
            assertEquals(-marks.x / 2f, lo.x, 1e-6f)
            assertEquals(marks.x / 2f, hi.x, 1e-6f)
            assertEquals(0f, lo.y, 1e-6f)
            assertEquals(marks.y, hi.y, 1e-6f)
            assertEquals(-marks.z / 2f, lo.z, 1e-6f)
            assertEquals(marks.z / 2f, hi.z, 1e-6f)
            assertEquals(realSize, maxOf(marks.x, marks.y, marks.z), 1e-6f)
        }
    }

    @Test
    fun `empty bounds never produce an infinite placement scale`() {
        val placement = productPagePlacement(Aabb())
        assertTrue(placement.modelScale.x.isFinite())
        assertEquals(0f, placement.size.x, 0f)
        assertEquals(0f, placement.size.y, 0f)
        assertEquals(0f, placement.size.z, 0f)
    }
}
