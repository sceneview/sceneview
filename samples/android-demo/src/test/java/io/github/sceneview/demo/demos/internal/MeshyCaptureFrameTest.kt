package io.github.sceneview.demo.demos.internal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MeshyCaptureFrameTest {
    @Test
    fun `Pixel 4a default uses the centred crop from y210 to y2130`() {
        assertEquals(MeshyCaptureFrame(0, 210, 1080, 1920), meshyCaptureFrame(1080, 2340))
    }

    @Test
    fun `native 9 by 16 window has no letterbox offset`() {
        assertEquals(MeshyCaptureFrame(0, 0, 1080, 1920), meshyCaptureFrame(1080, 1920))
    }

    @Test
    fun `landscape window fits the frame to its height`() {
        assertEquals(MeshyCaptureFrame(656, 0, 608, 1080), meshyCaptureFrame(1920, 1080))
    }

    @Test
    fun `the recording crop maps the landing and caption from the same bounds`() {
        val band = MeshyCaptureBand.parse("0.045-0.725")
        val crop = meshyCaptureFrame(1080, 2340, band)
        assertEquals(MeshyCaptureFrame(92, 105, 895, 1591), crop)
        assertEquals(1696, crop.bottom)
        assertEquals(467.90f, crop.x(MeshyVoyage.LANDING_SCREEN_X), 0.001f)
        assertEquals(1186.88f, crop.y(MeshyVoyage.LANDING_SCREEN_Y), 0.001f)
        assertEquals(0.42f, crop.fractionX(467.90f), 0.00001f)
        assertEquals(0.68f, crop.fractionY(1186.88f), 0.00001f)
        assertEquals(1345.98f, crop.y(MeshyVoyage.CAPTION_Y), 0.001f)
        assertTrue(crop.contains(crop.x(0.5f), crop.y(0.5f), 0.08f))
        assertFalse(crop.contains(crop.x(0.93f), crop.y(0.5f), 0.08f))
        assertFalse(crop.contains(crop.x(0.5f), crop.y(0.93f), 0.08f))
    }

    @Test
    fun `invalid ranges and ranges wider than the window use the default`() {
        for (value in listOf(null, "", "0.5", "-0.2-0.8", "0.8-0.2", "0.5-0.5",
            "NaN-0.8", "0.4-Infinity", "0.4-1.1", "0.4-0.6-0.8")) {
            assertNull(value, MeshyCaptureBand.parse(value))
        }
        val fallback = meshyCaptureFrame(1080, 2340)
        assertEquals(fallback, meshyCaptureFrame(1080, 2340, MeshyCaptureBand.parse("0-1")))
        assertEquals(fallback, meshyCaptureFrame(1080, 2340, MeshyCaptureBand.parse("0.5-0.50001")))
    }
}
