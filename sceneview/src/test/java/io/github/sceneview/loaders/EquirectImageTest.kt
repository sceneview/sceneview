package io.github.sceneview.loaders

import android.graphics.Bitmap
import android.graphics.Color
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class EquirectImageTest {
    @Test
    fun uniformPanoramaHasNoDirectionalLightAndIsResampled() {
        val bitmap = Bitmap.createBitmap(65, 40, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.GRAY)
        val prepared = prepareEquirectImage(bitmap) {}
        assertEquals(64, prepared.sky.width)
        assertEquals(32, prepared.sky.height)
        assertNull(prepared.light)
        assertFalse(bitmap.isRecycled)
        assertTrue(prepared.lighting.pixels.get(0) > 0.215f)
    }

    @Test
    fun brightUpperRightRegionProducesMatchingLight() {
        val bitmap = Bitmap.createBitmap(128, 64, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.rgb(70, 70, 70))
        for (y in 12..22) for (x in 90..100) {
            bitmap.setPixel(x, y, Color.rgb(255, 220, 180))
        }
        val result = prepareEquirectImage(bitmap) {}
        val light = checkNotNull(result.light)
        assertTrue(light.direction.x < -0.5f)
        assertTrue(light.direction.y < -0.3f)
        assertTrue(light.color.r > light.color.b)
        assertTrue(light.intensity > 0f)
    }
}
