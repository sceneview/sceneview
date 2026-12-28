package io.github.sceneview.node

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class TextLabelTest {
    @Test
    fun aLineKeepsItsAspectEvenWhenTheTextureIsRoundedOrCapped() {
        val short = TextLabel(125f, 100f, 20f, 80f)
        val long = TextLabel(5000f, 100f, 20f, 80f)
        assertEquals(128, short.bitmapWidth)
        assertEquals(4096, long.bitmapWidth)
        assertEquals(0.125f, short.size(0.1f, null).x, 1e-6f)
        assertEquals(5f, long.size(0.1f, null).x, 1e-6f)
        assertEquals(0.1f, long.size(0.1f, null).y, 1e-6f)
        assertEquals(0.3f, long.size(0.1f, 0.3f).x, 1e-6f)
        assertEquals(0.006f, long.size(0.1f, 0.3f).y, 1e-6f)
        assertEquals(short.size(0.1f, null), short.size(0.1f, 0.3f))
    }

    @Test
    fun invalidDimensionsNeverReachThePlane() {
        val label = TextLabel(125f, 100f, 20f, 80f)
        for (invalid in listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY)) {
            assertThrows(IllegalArgumentException::class.java) { label.size(invalid, null) }
            assertThrows(IllegalArgumentException::class.java) { label.size(1f, invalid) }
        }
    }
}
