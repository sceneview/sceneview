package io.github.sceneview.demo.demos

import android.content.Context
import android.graphics.Bitmap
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
        override fun isAvailable() = available
        override fun getBitmap(width: Int, height: Int): Bitmap {
            check(available)
            reads++
            return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        }
    }

    @Test fun `capture scales the scene viewport and waits for valid content`() {
        val state = HomeModelViewerState()
        val texture = HomeTexture(ApplicationProvider.getApplicationContext()).apply { layout(0, 0, 1080, 1920) }
        val capture = HomeSceneCapture(state, texture).apply { bounds = Rect(0, 0, 1080, 1920) }
        capture.onFrame()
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
            capture.onFrame()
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
        capture.onFrame()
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
        capture.onFrame()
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
