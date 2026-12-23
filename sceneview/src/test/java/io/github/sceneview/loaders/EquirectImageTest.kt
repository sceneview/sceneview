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
        val bitmap = Bitmap.createBitmap(66, 32, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.GRAY)
        val prepared = prepareEquirectImage(bitmap) {}
        assertEquals(32, prepared.sky.size)
        assertEquals(6 * 32 * 32 * 4, prepared.sky.pixels.capacity())
        assertNull(prepared.light)
        assertFalse(bitmap.isRecycled)
        assertTrue(prepared.lighting.pixels.getInt(0) != 0)
    }

    @Test
    fun aPhotoThatIsNoFullSphereIsRefusedWithItsSize() {
        val error = assertThrows(IllegalArgumentException::class.java) { requireFullPanorama(400, 100) }
        assertTrue(error.message, "400x100" in error.message.orEmpty() && "2:1" in error.message.orEmpty())
        for ((width, height) in listOf(1900 to 1000, 2100 to 1000, 2 to 1)) requireFullPanorama(width, height)
        for ((width, height) in listOf(1899 to 1000, 2101 to 1000, 1000 to 1000)) {
            assertThrows(IllegalArgumentException::class.java) { requireFullPanorama(width, height) }
        }
    }

    @Test
    fun hotPixelsDoNotHideALampThePhotoCouldMeasure() {
        val bitmap = Bitmap.createBitmap(4096, 2048, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.rgb(128, 128, 128))
        for (y in 412 until 612) for (x in 2972 until 3172) bitmap.setPixel(x, y, Color.rgb(215, 215, 215))
        for (hot in 0 until 40) {
            bitmap.setPixel(1001 + hot * 20, 700, Color.WHITE)
            if (hot != 0 && hot != 39) continue
            val light = checkNotNull(prepareEquirectImage(bitmap) {}.light) { "${hot + 1} hot pixels" }
            assertTrue("the lamp is at +X, 45 degrees up", light.direction.x < -0.6f && light.direction.y < -0.6f)
        }
    }

    @Test
    fun aDitheredLampIsOneSource() {
        val bitmap = Bitmap.createBitmap(4096, 2048, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.rgb(128, 128, 128))
        for (y in 492 until 532) for (x in 3052 until 3092) if ((x + y) % 2 == 0) bitmap.setPixel(x, y, Color.WHITE)
        val light = checkNotNull(prepareEquirectImage(bitmap) {}.light)
        assertTrue("the lamp is at +X, 45 degrees up", light.direction.x < -0.6f && light.direction.y < -0.6f)
    }

    @Test
    fun scatteredGlintsAreNotOneSourceBrighterThanTheSun() {
        val bitmap = Bitmap.createBitmap(4096, 2048, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.rgb(128, 128, 128))
        for (y in 502..522) for (x in 3062..3082) {
            if ((x - 3072) * (x - 3072) + (y - 512) * (y - 512) <= 100) bitmap.setPixel(x, y, Color.WHITE)
        }
        // 3x3 glints, one per 8x8 block, on a wide patch to the left.
        for (y in 456 until 912 step 8) for (x in 1024 until 1704 step 8) {
            for (dy in 0..2) for (dx in 0..2) bitmap.setPixel(x + dx, y + dy, Color.WHITE)
        }
        val light = checkNotNull(prepareEquirectImage(bitmap) {}.light)
        assertTrue("the sun is at +X, 45 degrees up", light.direction.x < -0.6f && light.direction.y < -0.6f)
    }

    @Test
    fun aSunSmallerThanAnAnalysisCellIsFoundWhereverItFalls() {
        val bitmap = Bitmap.createBitmap(4096, 2048, Bitmap.Config.ARGB_8888)
        for (size in listOf(4, 6)) for (offset in 0..4) {
            bitmap.eraseColor(Color.GRAY)
            // 90 degrees to the right, 45 degrees up, moved one pixel at a time.
            for (y in 0 until size) for (x in 0 until size) {
                bitmap.setPixel(3072 + offset + x, 512 + offset + y, Color.WHITE)
            }
            val light = checkNotNull(prepareEquirectImage(bitmap) {}.light) { "size $size, offset $offset" }
            assertEquals("size $size, offset $offset", -0.7071f, light.direction.x, 0.01f)
            assertEquals("size $size, offset $offset", -0.7071f, light.direction.y, 0.01f)
        }
        bitmap.eraseColor(Color.GRAY)
        bitmap.setPixel(3072, 512, Color.WHITE)
        assertNull("a hot pixel is no sun", prepareEquirectImage(bitmap) {}.light)
    }

    @Test
    fun brightUpperRightRegionProducesMatchingLight() {
        val bitmap = Bitmap.createBitmap(128, 64, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.rgb(70, 70, 70))
        for (y in 15..19) for (x in 94..98) {
            bitmap.setPixel(x, y, Color.rgb(255, 220, 180))
        }
        val result = prepareEquirectImage(bitmap) {}
        val light = checkNotNull(result.light)
        assertTrue(light.direction.x < -0.5f)
        assertTrue(light.direction.y < -0.3f)
        assertTrue(light.color.r > light.color.b)
        assertTrue(light.intensity > 0f)
    }

    @Test
    fun polarAndBroadWhiteRegionsDoNotInventSunNorPromoteALesserLamp() {
        val bitmap = Bitmap.createBitmap(256, 128, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.GRAY)
        for (y in 0..4) for (x in 0 until 256) bitmap.setPixel(x, y, Color.WHITE)
        for (y in 120..127) for (x in 0 until 256) bitmap.setPixel(x, y, Color.WHITE)
        for (y in 30..60) for (x in 30..100) bitmap.setPixel(x, y, Color.WHITE)
        assertNull(prepareEquirectImage(bitmap) {}.light)
        for (y in 28..32) for (x in 190..194) bitmap.setPixel(x, y, Color.WHITE)
        assertNull(prepareEquirectImage(bitmap) {}.light)
    }

    @Test
    fun aSmallSunBeatsAWidePaleCloudAndAWhiteTripodPatch() {
        val bitmap = Bitmap.createBitmap(1024, 512, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.GRAY)
        for (y in 150..200) for (x in 200..260) bitmap.setPixel(x, y, Color.rgb(240, 240, 240))
        for (y in 490..511) for (x in 0 until 1024) bitmap.setPixel(x, y, Color.WHITE)
        for (y in 124..133) for (x in 763..772) bitmap.setPixel(x, y, Color.WHITE)
        val light = checkNotNull(prepareEquirectImage(bitmap) {}.light)
        assertTrue("the sun is at +X, 45 degrees up", light.direction.x < -0.6f && light.direction.y < -0.6f)
    }

    @Test
    fun aSourceBelowTheHorizonGivesNoDirection() {
        val bitmap = Bitmap.createBitmap(1024, 512, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.rgb(30, 30, 30))
        for (y in 290..310) for (x in 100..160) bitmap.setPixel(x, y, Color.WHITE)
        for (y in 200..206) for (x in 600..606) bitmap.setPixel(x, y, Color.WHITE)
        assertNull(prepareEquirectImage(bitmap) {}.light)
    }

    @Test
    fun brightSpotAndLightSharePositiveXFace() {
        val bitmap = Bitmap.createBitmap(256, 128, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.GRAY)
        for (y in 43..49) for (x in 189..195) bitmap.setPixel(x, y, Color.WHITE)
        val prepared = prepareEquirectImage(bitmap) {}
        val light = checkNotNull(prepared.light)
        assertTrue(light.direction.x < 0f)
        val size = prepared.sky.size
        // +X face is first; the bright source is above its centre.
        val bright = prepared.sky.pixels.getInt(((size / 4) * size + size / 2) * 4)
        val opposite = prepared.sky.pixels.getInt((size * size + (size / 4) * size + size / 2) * 4)
        assertTrue((bright and 2047) > (opposite and 2047))
    }

    @Test
    fun centreOfImageFacesDefaultCameraAndLowSunIsRaised() {
        val bitmap = Bitmap.createBitmap(256, 128, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.GRAY)
        for (y in 58..62) for (x in 126..130) bitmap.setPixel(x, y, Color.WHITE)
        val prepared = prepareEquirectImage(bitmap) {}
        val light = checkNotNull(prepared.light)
        assertTrue(light.direction.z > 0.95f)
        assertTrue(light.direction.y <= -0.25f)
        val size = prepared.sky.size
        val index = (5 * size * size + (size / 2 - size / 20) * size + size / 2) * 4
        val bright = prepared.sky.pixels.getInt(index)
        val back = prepared.sky.pixels.getInt(index - size * size * 4)
        assertTrue((bright and 2047) > (back and 2047))
    }

    @Test
    fun clippedSunLightsAsMuchAsItsSurroundingsAndFollowsTheirBrightness() {
        fun intensity(surroundings: Int, source: Int): Float {
            val bitmap = Bitmap.createBitmap(1024, 512, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.rgb(surroundings, surroundings, surroundings))
            for (y in 126..129) for (x in 510..513) bitmap.setPixel(x, y, Color.rgb(source, source, source))
            return checkNotNull(prepareEquirectImage(bitmap) {}.light).intensity
        }
        val ambient = 13_500f * Math.PI.toFloat() * 0.2159f // sRGB 128 in linear light
        assertEquals(ambient, intensity(surroundings = 128, source = 255), ambient * 0.1f)
        assertTrue("a lamp at night stays dim", intensity(surroundings = 20, source = 255) < 1_000f)
        assertTrue("a source the photo could measure is not boosted", intensity(128, 235) < 500f)
    }
}
