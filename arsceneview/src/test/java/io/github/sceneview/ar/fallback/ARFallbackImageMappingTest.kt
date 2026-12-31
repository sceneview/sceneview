package io.github.sceneview.ar.fallback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.atan

/**
 * The field of view a [ARFallbackSceneView] draws with and the part of the camera buffer it shows,
 * from what `CameraCharacteristics` reports.
 */
class ARFallbackImageMappingTest {

    // A usual entry phone: a 4:3 sensor of 6.4 × 4.8 mm behind a 4.71 mm lens, mounted so that
    // its long side runs along the phone's long side (orientation 90).
    private val lens = ARFallbackLens(
        focalLengthMm = 4.71f, sensorWidthMm = 6.4f, sensorHeightMm = 4.8f,
        pixelArrayWidth = 4000, pixelArrayHeight = 3000,
        activeArrayWidth = 4000, activeArrayHeight = 3000, sensorOrientation = 90,
    )

    private fun fov(sizeMm: Double, focal: Double = 4.71) = Math.toDegrees(2 * atan(sizeMm / (2 * focal))).toFloat()

    private fun ARFallbackImageMapping.buffer(sx: Float, sy: Float) =
        (uv[0] * sx + uv[1] * sy + uv[2]) to (uv[3] * sx + uv[4] * sy + uv[5])

    private fun assertPoint(expected: Pair<Float, Float>, actual: Pair<Float, Float>) {
        assertEquals("u of $actual", expected.first, actual.first, 1e-4f)
        assertEquals("v of $actual", expected.second, actual.second, 1e-4f)
    }

    @Test
    fun `a tall phone screen keeps the sensor's long side and loses a fifth of its short one`() {
        // The 16:9 stream keeps 6.4 × 3.6 mm of the sensor; upright it is 3.6 wide and 6.4 tall.
        // A 1080 × 2400 view is narrower still: 6.4 × 0.45 = 2.88 mm of width are left.
        val mapping = fallbackImageMapping(lens, 1920, 1080, 0, 1080, 2400)
        assertEquals(fov(6.4), mapping.verticalFovDegrees, 1e-3f)
        assertEquals(fov(2.88), mapping.horizontalFovDegrees, 1e-3f)
        assertEquals(68.4f, mapping.verticalFovDegrees, 0.1f)
        assertEquals(34.0f, mapping.horizontalFovDegrees, 0.1f)
    }

    @Test
    fun `the lens' nominal field of view is never what is on screen`() {
        // The whole sensor would give 68° by 54°. A 4:3 stream on a 9:20 screen shows 68° by 34°,
        // a 16:9 one on a 3:4 tablet 58° by 42°: only the three crops say which.
        val tablet = fallbackImageMapping(lens, 1920, 1080, 0, 1500, 2000)
        assertEquals(fov(3.6), tablet.horizontalFovDegrees, 1e-3f)
        assertEquals(fov(4.8), tablet.verticalFovDegrees, 1e-3f)
        val fourByThree = fallbackImageMapping(lens, 1440, 1080, 0, 1080, 2400)
        assertEquals(fov(6.4), fourByThree.verticalFovDegrees, 1e-3f)
        assertEquals(fov(2.88), fourByThree.horizontalFovDegrees, 1e-3f)
    }

    @Test
    fun `turning the phone on its side swaps the two fields of view`() {
        val portrait = fallbackImageMapping(lens, 1920, 1080, 0, 1080, 2400)
        for (rotation in listOf(90, 270)) {
            val landscape = fallbackImageMapping(lens, 1920, 1080, rotation, 2400, 1080)
            assertEquals(portrait.verticalFovDegrees, landscape.horizontalFovDegrees, 1e-3f)
            assertEquals(portrait.horizontalFovDegrees, landscape.verticalFovDegrees, 1e-3f)
        }
    }

    @Test
    fun `an active array smaller than the pixel array narrows the field of view`() {
        val cropped = lens.copy(activeArrayWidth = 3840, activeArrayHeight = 2880)
        val mapping = fallbackImageMapping(cropped, 1920, 1080, 0, 1080, 2400)
        assertEquals(fov(6.4 * 0.96), mapping.verticalFovDegrees, 1e-3f)
        // An array size the phone does not report is taken as the whole sensor.
        val unknown = lens.copy(pixelArrayWidth = 0, pixelArrayHeight = 0, activeArrayWidth = 0, activeArrayHeight = 0)
        assertEquals(fov(6.4), fallbackImageMapping(unknown, 1920, 1080, 0, 1080, 2400).verticalFovDegrees, 1e-3f)
    }

    @Test
    fun `the center of the view is the center of the buffer, whichever way the phone is held`() {
        for (rotation in listOf(0, 90, 180, 270)) {
            val (w, h) = if (rotation % 180 == 0) 1080 to 2400 else 2400 to 1080
            val mapping = fallbackImageMapping(lens, 1920, 1080, rotation, w, h)
            assertPoint(0.5f to 0.5f, mapping.buffer(0.5f, 0.5f))
            for ((sx, sy) in listOf(0f to 0f, 1f to 0f, 0f to 1f, 1f to 1f)) {
                val (u, v) = mapping.buffer(sx, sy)
                assertTrue("u $u", u in -1e-4f..1.0001f)
                assertTrue("v $v", v in -1e-4f..1.0001f)
            }
        }
    }

    @Test
    fun `the buffer is turned by the sensor's mounting minus the screen's turn`() {
        // A view with the stream's own shape, so that nothing is cropped and corners meet corners.
        // Upright phone, sensor mounted at 90°: the buffer's first row is the picture's right edge.
        val portrait = fallbackImageMapping(lens, 1920, 1080, 0, 1080, 1920)
        assertPoint(0f to 1f, portrait.buffer(0f, 0f))
        assertPoint(0f to 0f, portrait.buffer(1f, 0f))
        assertPoint(1f to 0f, portrait.buffer(1f, 1f))
        // Phone turned a quarter turn counter-clockwise: the buffer is already upright.
        val landscape = fallbackImageMapping(lens, 1920, 1080, 90, 1920, 1080)
        assertPoint(0f to 0f, landscape.buffer(0f, 0f))
        assertPoint(1f to 1f, landscape.buffer(1f, 1f))
        // The other way round: upside down.
        val reverse = fallbackImageMapping(lens, 1920, 1080, 270, 1920, 1080)
        assertPoint(1f to 1f, reverse.buffer(0f, 0f))
        assertPoint(0f to 0f, reverse.buffer(1f, 1f))
        // Held upside down.
        val upsideDown = fallbackImageMapping(lens, 1920, 1080, 180, 1080, 1920)
        assertPoint(1f to 0f, upsideDown.buffer(0f, 0f))
        assertPoint(0f to 1f, upsideDown.buffer(1f, 1f))
        // A sensor mounted the other way (270°), upright phone.
        val flipped = fallbackImageMapping(lens.copy(sensorOrientation = 270), 1920, 1080, 0, 1080, 1920)
        assertPoint(1f to 0f, flipped.buffer(0f, 0f))
        assertPoint(0f to 1f, flipped.buffer(1f, 1f))
    }

    @Test
    fun `the crop is taken evenly from both sides`() {
        // 9:20 screen on a 9:16 picture: a tenth of the width is hidden on each side, and the
        // picture's width runs along the buffer's rows when the sensor is mounted at 90°.
        val mapping = fallbackImageMapping(lens, 1920, 1080, 0, 1080, 2400)
        assertPoint(0f to 0.9f, mapping.buffer(0f, 0f))
        assertPoint(0f to 0.1f, mapping.buffer(1f, 0f))
        assertPoint(1f to 0.9f, mapping.buffer(0f, 1f))
    }

    @Test
    fun `figures that cannot be a phone camera are replaced by a usual lens`() {
        assertSame(lens, plausibleLens(lens))
        val typical = TYPICAL_LENS
        // No characteristics at all, a zero focal length, a size in the wrong unit.
        assertEquals(typical, plausibleLens(null))
        assertEquals(typical, plausibleLens(lens.copy(focalLengthMm = 0f)))
        assertEquals(typical, plausibleLens(lens.copy(sensorWidthMm = Float.NaN)))
        assertEquals(typical, plausibleLens(lens.copy(sensorWidthMm = 6400f, sensorHeightMm = 4800f)))
        assertEquals(typical, plausibleLens(lens.copy(focalLengthMm = 47.1f)))
        // The Android emulator: 5 mm in front of a 3.2 mm sensor, 35° for a picture that shows 62°.
        assertEquals(typical, plausibleLens(lens.copy(focalLengthMm = 5f, sensorWidthMm = 3.2f, sensorHeightMm = 2.4f)))
        // The way the sensor is mounted is kept: it does not depend on the lens.
        assertEquals(270, plausibleLens(lens.copy(focalLengthMm = 0f, sensorOrientation = 270)).sensorOrientation)
        // The usual lens covers about 67° on its long side.
        assertEquals(67.3f, fallbackImageMapping(typical, 1440, 1080, 0, 1080, 1440).verticalFovDegrees, 0.2f)
    }

    @Test
    fun `the stream that leaves the most pixels on the view is chosen, up to 1080p`() {
        val sizes = listOf(4000 to 3000, 3840 to 2160, 1920 to 1080, 1440 to 1080, 1280 to 720, 640 to 480)
        // A tall phone: 16:9 loses less to the crop than 4:3.
        assertEquals(1920 to 1080, chooseStreamSize(sizes, 2400, 1080))
        // A 4:3 tablet sees as many pixels of both: the lighter stream wins.
        assertEquals(1440 to 1080, chooseStreamSize(sizes, 2000, 1500))
        // The view's own orientation does not matter.
        assertEquals(1920 to 1080, chooseStreamSize(sizes, 1080, 2400))
        // Nothing small enough: the smallest there is, rather than nothing.
        assertEquals(3840 to 2160, chooseStreamSize(listOf(4000 to 3000, 3840 to 2160), 2400, 1080))
        assertNull(chooseStreamSize(emptyList(), 2400, 1080))
        assertNull(chooseStreamSize(listOf(0 to 0), 2400, 1080))
    }
}
