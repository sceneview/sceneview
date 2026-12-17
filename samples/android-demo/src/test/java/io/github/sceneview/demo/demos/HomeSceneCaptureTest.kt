package io.github.sceneview.demo.demos

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.view.TextureView
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HomeSceneCaptureTest {
    @get:Rule val rule = createComposeRule()

    private class HomeTexture(context: Context) : TextureView(context) {
        var available = true
        var reads = 0
        var failRead = false
        var fill = Color.LTGRAY
        var varied = true
        override fun isAvailable() = available
        override fun getBitmap(width: Int, height: Int): Bitmap {
            check(available && !failRead)
            reads++
            return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
                eraseColor(fill)
                if (varied) setPixel(width / 2, height / 2, Color.DKGRAY)
            }
        }
    }

    @Test fun `transparent and solid teardown buffers never replace the last scene`() {
        val state = HomeModelViewerState()
        val texture = HomeTexture(ApplicationProvider.getApplicationContext()).apply { layout(0, 0, 64, 96) }
        val capture = HomeSceneCapture(state, texture).apply {
            bounds = Rect(0, 0, 64, 96)
            key = state.posterKey(false)
        }
        capture.onFrame(dark = false)
        capture.onGestureEnd()
        val goodFrame = requireNotNull(state.lastFrame)
        val surface = SurfaceTexture(0)
        try {
            texture.varied = false
            for (color in listOf(Color.TRANSPARENT, Color.BLACK, Color.LTGRAY)) {
                texture.fill = color
                assertFalse(capture.capture())
                requireNotNull(texture.surfaceTextureListener).onSurfaceTextureDestroyed(surface)
                assertSame(goodFrame, state.lastFrame)
                assertFalse(goodFrame.bitmap.isRecycled)
            }
            capture.dispose()
            assertSame(goodFrame, state.lastFrame)
        } finally {
            surface.release()
        }
    }

    @Test fun `cover waits for a usable texture update after backend readiness`() {
        val state = HomeModelViewerState()
        val texture = HomeTexture(ApplicationProvider.getApplicationContext()).apply {
            layout(0, 0, 64, 96)
            fill = Color.TRANSPARENT
            varied = false
        }
        val capture = HomeSceneCapture(state, texture).apply {
            bounds = Rect(0, 0, 64, 96)
            key = state.posterKey(false)
        }
        capture.onFrame(dark = false)
        val surface = SurfaceTexture(0)
        try {
            val listener = requireNotNull(texture.surfaceTextureListener)
            listener.onSurfaceTextureUpdated(surface)
            assertNull(state.lastFrame)
            assertFalse(capture.hasPresentedFrame)
            texture.fill = Color.LTGRAY
            texture.varied = true
            // A synchronous capture may prepare the cover, but cannot release it.
            assertTrue(capture.capture())
            assertFalse(capture.hasPresentedFrame)
            listener.onSurfaceTextureUpdated(surface)
            assertTrue(capture.hasPresentedFrame)
            listener.onSurfaceTextureDestroyed(surface)
            assertFalse(capture.hasPresentedFrame)
            assertNotNull(state.lastFrame)
        } finally {
            capture.dispose()
            surface.release()
        }
    }

    @Test fun `a queued light buffer cannot consume the dark poster request, and the chrome does not wait for it`() {
        val state = HomeModelViewerState()
        val texture = HomeTexture(ApplicationProvider.getApplicationContext()).apply { layout(0, 0, 64, 96) }
        val capture = HomeSceneCapture(state, texture).apply {
            bounds = Rect(0, 0, 64, 96)
            key = state.posterKey(false)
        }
        capture.onFrame(dark = false)
        val surface = SurfaceTexture(0)
        try {
            val listener = requireNotNull(texture.surfaceTextureListener)
            listener.onSurfaceTextureUpdated(surface)
            val lightFrame = requireNotNull(state.lastFrame)
            capture.key = state.posterKey(true)
            listener.onSurfaceTextureUpdated(surface) // A light frame queued before the switch.
            assertSame(lightFrame, state.lastFrame)
            capture.onFrame(dark = true)
            listener.onSurfaceTextureUpdated(surface) // Still light, despite the dark submission.
            assertFalse(state.studioTheme.chromeDark(requestedDark = true, liveHome = true))
            assertSame(lightFrame, state.lastFrame)
            assertEquals(1, texture.reads)

            // The second dark frame releases the chrome: no texture update, no poster read-back.
            capture.onFrame(dark = true)
            assertTrue(state.studioTheme.chromeDark(requestedDark = true, liveHome = true))
            assertEquals(1, texture.reads)

            // TextureView can skip buffers. A pause before the next update still sees light.
            capture.onFrame(dark = true)
            assertFalse(capture.capture())
            assertSame(lightFrame, state.lastFrame)
            texture.fill = Color.BLACK
            listener.onSurfaceTextureUpdated(surface)
            assertTrue(state.studioTheme.chromeDark(requestedDark = true, liveHome = true))
            val darkFrame = requireNotNull(state.lastFrame)
            assertTrue(darkFrame.key.dark)
            assertEquals(Color.BLACK, darkFrame.bitmap.getPixel(0, 0))
            assertEquals(2, texture.reads)
        } finally {
            capture.dispose()
            surface.release()
        }
    }

    @Test fun `a failed texture read is reported until a usable update arrives`() {
        val state = HomeModelViewerState()
        val texture = HomeTexture(ApplicationProvider.getApplicationContext()).apply {
            layout(0, 0, 64, 96)
            failRead = true
        }
        val capture = HomeSceneCapture(state, texture).apply {
            bounds = Rect(0, 0, 64, 96)
            key = state.posterKey(false)
        }
        capture.onFrame(dark = false)
        val surface = SurfaceTexture(0)
        try {
            val listener = requireNotNull(texture.surfaceTextureListener)
            listener.onSurfaceTextureUpdated(surface)
            assertTrue(capture.readFailed)
            assertFalse(capture.hasPresentedFrame)
            texture.failRead = false
            assertTrue(capture.capture())
            assertTrue(capture.readFailed)
            listener.onSurfaceTextureUpdated(surface)
            assertFalse(capture.readFailed)
            assertTrue(capture.hasPresentedFrame)
        } finally {
            capture.dispose()
            surface.release()
        }
    }

    @Test fun `failed pause gesture and teardown snapshots do not report a live read error`() {
        val state = HomeModelViewerState()
        val texture = HomeTexture(ApplicationProvider.getApplicationContext()).apply {
            layout(0, 0, 64, 96)
            failRead = true
        }
        val capture = HomeSceneCapture(state, texture).apply {
            bounds = Rect(0, 0, 64, 96)
            key = state.posterKey(false)
        }
        capture.onFrame(dark = false)
        val surface = SurfaceTexture(0)
        try {
            assertFalse(capture.capture()) // onPause
            assertFalse(capture.readFailed)
            capture.onGestureEnd()
            assertFalse(capture.readFailed)
            requireNotNull(texture.surfaceTextureListener).onSurfaceTextureDestroyed(surface)
            assertFalse(capture.readFailed)
            capture.dispose()
            assertFalse(capture.readFailed)
        } finally {
            surface.release()
        }
    }

    @Test fun `capture scales the scene viewport and waits for valid content`() {
        val state = HomeModelViewerState()
        val texture = HomeTexture(ApplicationProvider.getApplicationContext()).apply { layout(0, 0, 1080, 1920) }
        val capture = HomeSceneCapture(state, texture).apply { bounds = Rect(0, 0, 1080, 1920) }
        capture.onFrame(dark = false)
        capture.capture()
        assertNull(state.lastFrame)
        capture.key = state.posterKey(false)
        capture.capture()
        val frame = requireNotNull(state.lastFrame)
        assertEquals(540, frame.bitmap.width)
        assertEquals(960, frame.bitmap.height)
        assertEquals(state.posterKey(false), frame.key)
        capture.dispose()
    }

    @Test fun `the final capture runs before native scene disposal`() {
        val state = HomeModelViewerState()
        val texture = HomeTexture(ApplicationProvider.getApplicationContext()).apply { layout(0, 0, 1080, 1920) }
        val capture = HomeSceneCapture(state, texture).apply {
            bounds = Rect(0, 0, 1080, 1920)
        }
        var mounted by mutableStateOf(true)
        rule.setContent {
            if (mounted) {
                DisposableEffect(Unit) { onDispose { texture.available = false } }
                HomeSceneCaptureEffect(capture, LocalLifecycleOwner.current.lifecycle)
            }
        }
        rule.runOnIdle {
            capture.onFrame(dark = false)
            capture.key = state.posterKey(false)
            mounted = false
        }
        rule.runOnIdle {
            assertNotNull(state.lastFrame)
            assertEquals(false, texture.available)
        }
    }

    @Test fun `native surface destruction captures before delegating to Filament`() {
        val state = HomeModelViewerState()
        val texture = HomeTexture(ApplicationProvider.getApplicationContext()).apply { layout(0, 0, 1080, 1920) }
        val original = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) = Unit
            override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = Unit
            override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
            override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                assertNotNull(state.lastFrame)
                texture.available = false
                return false
            }
        }
        texture.surfaceTextureListener = original
        val capture = HomeSceneCapture(state, texture).apply {
            bounds = Rect(0, 0, 1080, 1920)
            key = state.posterKey(false)
        }
        capture.onFrame(dark = false)
        val surface = SurfaceTexture(0)
        try {
            assertEquals(false, requireNotNull(texture.surfaceTextureListener).onSurfaceTextureDestroyed(surface))
            assertEquals(1, texture.reads)
            capture.dispose()
            org.junit.Assert.assertSame(original, texture.surfaceTextureListener)
        } finally {
            surface.release()
        }
    }

    @Test fun `a gesture keeps the displayed buffer then the final queued frame`() {
        val state = HomeModelViewerState()
        val texture = HomeTexture(ApplicationProvider.getApplicationContext()).apply { layout(0, 0, 1080, 1920) }
        val capture = HomeSceneCapture(state, texture).apply {
            bounds = Rect(0, 0, 1080, 1920)
            key = state.posterKey(false)
        }
        capture.onFrame(dark = false)
        val surface = SurfaceTexture(0)
        try {
            capture.onGestureEnd()
            val atRelease = requireNotNull(state.lastFrame)
            assertEquals(1, texture.reads)
            requireNotNull(texture.surfaceTextureListener).onSurfaceTextureUpdated(surface)
            assertEquals(2, texture.reads)
            org.junit.Assert.assertNotSame(atRelease.bitmap, state.lastFrame?.bitmap)
            requireNotNull(texture.surfaceTextureListener).onSurfaceTextureUpdated(surface)
            assertEquals(2, texture.reads)
        } finally {
            capture.dispose()
            surface.release()
        }
    }
}
