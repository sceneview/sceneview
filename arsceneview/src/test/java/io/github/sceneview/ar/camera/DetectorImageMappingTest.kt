package io.github.sceneview.ar.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DetectorImageMappingTest {

    @Test
    fun `detector pixels map back to the image pixel they were read from`() {
        // A detector fed the image with a clockwise rotation reports in the rotated image. The
        // corner the detector calls its origin is a different image corner at each rotation.
        val w = IMAGE.width.toFloat()
        val h = IMAGE.height.toFloat()
        val detectorOrigin = mapOf(
            0 to CameraImagePoint(0f, 0f),
            90 to CameraImagePoint(0f, h),
            180 to CameraImagePoint(w, h),
            270 to CameraImagePoint(w, 0f),
        )

        detectorOrigin.forEach { (rotation, expected) ->
            val mapping = DetectorImageMapping(IMAGE, rotation)

            assertImagePoint(
                actual = mapping.detectorPixelToImagePixel(0f, 0f),
                expected = expected,
                message = "detector origin at $rotation degrees",
            )
            assertImagePoint(
                actual = mapping.detectorPixelToImagePixel(
                    mapping.detectorWidth / 2f,
                    mapping.detectorHeight / 2f,
                ),
                expected = CameraImagePoint(w / 2f, h / 2f),
                message = "detector centre at $rotation degrees",
            )
        }
    }

    @Test
    fun `left quarter of the detector maps back to the image at every quarter turn`() {
        val expectedByRotation = mapOf(
            0 to CameraImagePoint(160f, 240f),
            90 to CameraImagePoint(320f, 360f),
            180 to CameraImagePoint(480f, 240f),
            270 to CameraImagePoint(320f, 120f),
        )
        expectedByRotation.forEach { (rotation, expected) ->
            val detector = DetectorImageMapping(IMAGE, rotation)
            val leftQuarter = detector.detectorPixelToImagePixel(
                detector.detectorWidth / 4f,
                detector.detectorHeight / 2f,
            )
            assertImagePoint(leftQuarter, expected, "left quarter at $rotation degrees")
        }
    }

    @Test
    fun `image sizes and points compare by value without being data classes`() {
        assertEquals(CameraImageSize(640, 480), CameraImageSize(640, 480))
        assertEquals(CameraImageSize(640, 480).hashCode(), CameraImageSize(640, 480).hashCode())
        assertTrue(CameraImageSize(640, 480) != CameraImageSize(480, 640))
        assertEquals(CameraImagePoint(1f, 2f), CameraImagePoint(1f, 2f))
        assertEquals(CameraImagePoint(1f, 2f).hashCode(), CameraImagePoint(1f, 2f).hashCode())
        assertTrue(CameraImagePoint(1f, 2f) != CameraImagePoint(2f, 1f))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects a non-positive image size`() {
        CameraImageSize(0, 480)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects a non-quarter-turn rotation`() {
        DetectorImageMapping(IMAGE, 45)
    }

    private fun assertImagePoint(
        actual: CameraImagePoint,
        expected: CameraImagePoint,
        message: String = "point",
    ) {
        assertEquals("$message x", expected.x, actual.x, EPSILON)
        assertEquals("$message y", expected.y, actual.y, EPSILON)
    }

    private companion object {
        const val EPSILON = 0.01f
        val IMAGE = CameraImageSize(640, 480)
    }
}
