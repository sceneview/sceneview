package io.github.sceneview.node

import android.graphics.SurfaceTexture
import android.view.Surface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * A hardware bitmap in the view of a `ViewNode` no longer ends the app.
 *
 * `ViewNode` draws its view on `Surface.lockCanvas`, a software canvas, and Android refuses a
 * hardware bitmap there with an `IllegalArgumentException` thrown inside the window traversal.
 * Coil and Glide decode to hardware bitmaps by default, so a card with an `AsyncImage` closed the
 * app when the picture arrived. [drawSoftware] is what `ViewNode.Layout.dispatchDraw` now draws
 * through.
 */
@RunWith(RobolectricTestRunner::class)
class ViewNodeHardwareBitmapTest {

    private fun withSurface(test: (Surface) -> Unit) {
        val texture = SurfaceTexture(0).also { it.detachFromGLContext() }
        val surface = Surface(texture)
        try {
            test(surface)
        } finally {
            surface.release()
            texture.release()
        }
    }

    @Test
    fun `the refusal of a hardware bitmap is not thrown and the canvas is posted`() {
        // `BaseCanvas.onHwBitmapInSwMode`, word for word: an IllegalStateException on Android 8.0
        // and 8.1, an IllegalArgumentException since Android 9.
        val refusals = listOf<RuntimeException>(
            IllegalStateException("Software rendering doesn't support hardware bitmaps"),
            IllegalArgumentException("Software rendering doesn't support hardware bitmaps"),
        )
        for (refusal in refusals) withSurface { surface ->
            val drawn = surface.drawSoftware { throw refusal }

            assertFalse(refusal.toString(), drawn)
            // A canvas left locked makes the next `lockCanvas` throw: the next frame draws.
            var frames = 0
            assertTrue(surface.drawSoftware { frames++ })
            assertEquals(1, frames)
        }
    }

    @Test
    fun `any other failure of the content still comes out and the canvas is posted`() = withSurface { surface ->
        assertThrows(IllegalArgumentException::class.java) {
            surface.drawSoftware { throw IllegalArgumentException("radius must be > 0") }
        }
        assertThrows(IllegalStateException::class.java) {
            surface.drawSoftware { error("the app's own bug") }
        }

        assertTrue(surface.drawSoftware { })
    }
}
