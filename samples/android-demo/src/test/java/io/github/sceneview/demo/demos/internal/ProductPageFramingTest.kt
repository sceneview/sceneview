package io.github.sceneview.demo.demos.internal

import com.google.android.filament.Box
import io.github.sceneview.model.AnimationEnvelope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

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
}
