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
            assertTrue("the lamp is at -X, 45 degrees up", light.direction.x > 0.6f && light.direction.y < -0.6f)
        }
    }

    @Test
    fun aDitheredLampIsOneSource() {
        val bitmap = Bitmap.createBitmap(4096, 2048, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.rgb(128, 128, 128))
        for (y in 492 until 532) for (x in 3052 until 3092) if ((x + y) % 2 == 0) bitmap.setPixel(x, y, Color.WHITE)
        val light = checkNotNull(prepareEquirectImage(bitmap) {}.light)
        assertTrue("the lamp is at -X, 45 degrees up", light.direction.x > 0.6f && light.direction.y < -0.6f)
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
        assertTrue("the sun is at -X, 45 degrees up", light.direction.x > 0.6f && light.direction.y < -0.6f)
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
            assertEquals("size $size, offset $offset", 0.7071f, light.direction.x, 0.01f)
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
        assertTrue(light.direction.x > 0.5f)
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
        assertTrue("the sun is at -X, 45 degrees up", light.direction.x > 0.6f && light.direction.y < -0.6f)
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
    fun brightSpotAndLightShareNegativeXFace() {
        val bitmap = Bitmap.createBitmap(256, 128, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.GRAY)
        for (y in 43..49) for (x in 189..195) bitmap.setPixel(x, y, Color.WHITE)
        val prepared = prepareEquirectImage(bitmap) {}
        val light = checkNotNull(prepared.light)
        assertTrue(light.direction.x > 0f)
        val size = prepared.sky.size
        // -X face is second, after +X; the bright source is above its centre.
        val bright = prepared.sky.pixels.getInt((size * size + (size / 4) * size + size / 2) * 4)
        val opposite = prepared.sky.pixels.getInt(((size / 4) * size + size / 2) * 4)
        assertTrue((bright and 2047) > (opposite and 2047))
    }

    @Test
    fun centreOfImageIsAtPositiveZLikeAnHdrAndLowSunIsRaised() {
        val bitmap = Bitmap.createBitmap(256, 128, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.GRAY)
        for (y in 58..62) for (x in 126..130) bitmap.setPixel(x, y, Color.WHITE)
        val prepared = prepareEquirectImage(bitmap) {}
        val light = checkNotNull(prepared.light)
        assertTrue(light.direction.z < -0.95f)
        assertTrue(light.direction.y <= -0.25f)
        val size = prepared.sky.size
        // +Z face is fifth, -Z the last.
        val index = (4 * size * size + (size / 2 - size / 20) * size + size / 2) * 4
        val bright = prepared.sky.pixels.getInt(index)
        val back = prepared.sky.pixels.getInt(index + size * size * 4)
        assertTrue((bright and 2047) > (back and 2047))
    }

    @Test
    fun aClippedSunSendsWhatTheGroundReceivedAndTheVisibleSkyDidNot() {
        fun intensity(sky: Int, ground: Int, source: Int, rows: IntRange = 126..129): Float {
            val bitmap = Bitmap.createBitmap(1024, 512, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.rgb(sky, sky, sky))
            for (y in 256 until 512) for (x in 0 until 1024) bitmap.setPixel(x, y, Color.rgb(ground, ground, ground))
            // 45 degrees up, unless told otherwise.
            for (y in rows) for (x in 510..513) bitmap.setPixel(x, y, Color.rgb(source, source, source))
            return checkNotNull(prepareEquirectImage(bitmap) {}.light).intensity
        }
        val grey = 0.2159 // sRGB 128 in linear light
        val dim = 0.0998 // sRGB 90
        // A ground of sRGB 90 under a sky of 128 reflects 15 % of what it receives: the sky sends
        // pi * grey, the sun the rest, from 45 degrees.
        val balanced = (13_500 * (Math.PI * dim / 0.15 - Math.PI * grey) / Math.sin(Math.PI / 4)).toFloat()
        assertEquals(balanced, intensity(sky = 128, ground = 90, source = 255), balanced * 0.1f)
        // A dark ground received no more than the sky sends: the sun lights as much as its surroundings.
        val dark = intensity(sky = 128, ground = 40, source = 255)
        assertTrue("a dark ground asks for a weak sun: $dark", dark in 4_000f..12_000f)
        // A ground brighter than 15 % in the photo is a pale ground: it received pi at most.
        val pale = (13_500 * (Math.PI - Math.PI * grey) / Math.sin(Math.PI / 4)).toFloat()
        assertEquals(pale, intensity(sky = 128, ground = 128, source = 255), pale * 0.1f)
        assertEquals("snow is no stronger sun", pale, intensity(sky = 128, ground = 240, source = 255), pale * 0.1f)
        // 20 degrees up: the same light on the ground takes a stronger sun.
        assertEquals("no more than a sun at noon", 110_000f,
            intensity(sky = 60, ground = 128, source = 255, rows = 198..201), 1f)
        assertTrue("a lamp at night stays dim", intensity(sky = 20, ground = 20, source = 255) < 3_000f)
        assertTrue("a source the photo could measure is not boosted", intensity(128, 128, 235) < 500f)
    }

    @Test
    fun equalLampsShareTheLightTheFloorReceived() {
        fun room(vararg lamps: Double): Float {
            val bitmap = Bitmap.createBitmap(1024, 512, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.rgb(150, 150, 150))
            for (y in 256 until 512) for (x in 0 until 1024) bitmap.setPixel(x, y, Color.rgb(140, 110, 80))
            lamps.forEach { bitmap.disc(azimuth = it, elevation = 60.0, radius = 3.0, level = 255) }
            return checkNotNull(prepareEquirectImage(bitmap) {}.light).intensity
        }
        val one = room(45.0)
        val four = room(45.0, 135.0, -45.0, -135.0)
        assertTrue("one lamp alone lights the floor: $one", one > 25_000f)
        assertTrue("four lamps: each sent a quarter, $four against $one", four < one * 0.6f && four > one * 0.25f)
    }

    /** A disc of [radius] degrees around ([azimuth], [elevation]), on a 1024 x 512 panorama. */
    private fun Bitmap.disc(azimuth: Double, elevation: Double, radius: Double, level: Int) {
        fun towards(az: Double, el: Double) = doubleArrayOf(
            Math.sin(Math.toRadians(az)) * Math.cos(Math.toRadians(el)), Math.sin(Math.toRadians(el)),
            -Math.cos(Math.toRadians(az)) * Math.cos(Math.toRadians(el))
        )
        val centre = towards(azimuth, elevation)
        for (y in 0 until height) for (x in 0 until width) {
            val pixel = towards((x + 0.5) / width * 360 - 180, 90 - (y + 0.5) / height * 180)
            val cos = centre[0] * pixel[0] + centre[1] * pixel[1] + centre[2] * pixel[2]
            if (cos >= Math.cos(Math.toRadians(radius))) setPixel(x, y, Color.rgb(level, level, level))
        }
    }

    @Test
    fun aSunInAWideGlowIsFoundAtItsBurntCore() {
        val bitmap = Bitmap.createBitmap(1024, 512, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.GRAY)
        // A low sun to the right, off the middle of a glow 25 degrees wide: too wide for a direction.
        bitmap.disc(azimuth = 90.0, elevation = 30.0, radius = 25.0, level = 236)
        assertNull("the glow alone gives no direction", prepareEquirectImage(bitmap) {}.light)
        bitmap.disc(azimuth = 100.0, elevation = 25.0, radius = 2.0, level = 255)
        val light = checkNotNull(prepareEquirectImage(bitmap) {}.light)
        assertEquals(Math.sin(Math.toRadians(100.0)) * Math.cos(Math.toRadians(25.0)), light.direction.x.toDouble(), 0.03)
        assertEquals(-Math.sin(Math.toRadians(25.0)), light.direction.y.toDouble(), 0.03)
    }

    @Test
    fun aBurntLampAwayFromAWideGlowDoesNotTakeItsPlace() {
        val bitmap = Bitmap.createBitmap(1024, 512, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.GRAY)
        bitmap.disc(azimuth = 90.0, elevation = 30.0, radius = 25.0, level = 236)
        bitmap.disc(azimuth = -90.0, elevation = 40.0, radius = 1.0, level = 255)
        assertNull(prepareEquirectImage(bitmap) {}.light)
    }

    @Test
    fun aBurntSunOverheadShinesStraightDown() {
        val bitmap = Bitmap.createBitmap(1024, 512, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.GRAY)
        bitmap.disc(azimuth = 40.0, elevation = 87.0, radius = 3.0, level = 255)
        val light = checkNotNull(prepareEquirectImage(bitmap) {}.light)
        assertTrue("straight down: ${light.direction}", light.direction.y < -0.99f)
        assertTrue("with the light of a sun: ${light.intensity}", light.intensity > 20_000f)
    }
}
