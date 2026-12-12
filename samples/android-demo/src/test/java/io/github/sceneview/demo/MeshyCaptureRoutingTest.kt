package io.github.sceneview.demo

import android.net.Uri
import io.github.sceneview.demo.demos.internal.MeshyCaptureBand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MeshyCaptureRoutingTest {
    @Test
    fun `capture flag accepts explicit URL and adb values only`() {
        for (value in listOf(true, 1, "1", "true")) assertTrue(DeepLinkRouter.captureRequested(value))
        for (value in listOf(null, false, 0, "0", "", "yes", "TRUE", 2))
            assertFalse(DeepLinkRouter.captureRequested(value))
    }

    @Test
    fun `capture is scoped to the registered Meshy route on either supported host`() {
        assertTrue(DeepLinkRouter.parseCapture(Uri.parse("sceneview://demo/meshy-voyage?capture=1")))
        assertTrue(DeepLinkRouter.parseCapture(Uri.parse("https://sceneview.dev/open?demo=meshy-voyage&capture=1")))
        assertFalse(DeepLinkRouter.parseCapture(Uri.parse("sceneview://demo/cosmos?capture=1")))
        assertFalse(DeepLinkRouter.parseCapture(Uri.parse("sceneview://demo/meshy-voyage?capture=0")))
        assertFalse(DeepLinkRouter.parseCapture(Uri.parse("sceneview://demo/meshy-voyage")))
        assertFalse(DeepLinkRouter.parseCapture(Uri.parse("https://example.com/open?demo=meshy-voyage&capture=1")))
        assertFalse(DeepLinkRouter.parseCapture(null))
    }

    @Test
    fun `frame is scoped to a capture-enabled Meshy URL`() {
        val query = "captureFrame=0.045-0.725"
        val expected = MeshyCaptureBand(0.045, 0.725)
        fun frame(url: String) = DeepLinkRouter.parseCaptureFrame(Uri.parse(url))
        assertEquals(expected, frame("sceneview://demo/meshy-voyage?capture=1&$query"))
        assertEquals(expected, frame("https://sceneview.dev/open?demo=meshy-voyage&capture=1&$query"))
        assertNull(frame("sceneview://demo/meshy-voyage?$query"))
        assertNull(frame("sceneview://demo/meshy-voyage?capture=1&captureFrame=0.8-0.2"))
        assertNull(frame("sceneview://demo/cosmos?capture=1&$query"))
    }

    @Test
    fun `Meshy is AR capable but its orbit does not require the camera`() {
        val entry = ALL_DEMOS.single { it.id == "meshy-voyage" }
        assertTrue(entry.isArDemo)
        assertFalse(entry.opensCameraOnEntry)
        // No preview until the reel provides a real capture (DEMO_IMAGES.md handoff).
        assertNull(DemoPreviews.resourceFor(entry.id))
    }
}
