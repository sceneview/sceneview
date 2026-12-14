package io.github.sceneview.demo.demos

import android.graphics.Bitmap
import io.github.sceneview.demo.ui.viewer.ViewerEnvironment
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HomeSceneFrameTest {
    private val state = HomeModelViewerState()
    private fun rendered(dark: Boolean = false): Bitmap =
        Bitmap.createBitmap(96, 160, Bitmap.Config.ARGB_8888).also {
            state.lastFrame = HomeSceneFrame(state.posterKey(dark), it)
        }

    @Test fun `first launch uses the generic poster`() {
        assertNull(state.posterFrame(dark = false))
        assertNull(state.posterFrame(dark = true))
    }

    @Test fun `return uses the last rendered image with the user's orbit`() {
        state.yaw = 180f
        state.distance = 2f
        val frame = rendered()
        assertSame(frame, state.posterFrame(dark = false))
    }

    @Test fun `a changed model uses the generic poster`() {
        rendered()
        state.selectedModel = BUNDLED_VIEWER_MODELS[1]
        assertNull(state.posterFrame(dark = false))
    }

    @Test fun `a changed theme uses the matching generic poster`() {
        val frame = rendered()
        assertNull(state.posterFrame(dark = true))
        assertSame(frame, state.posterFrame(dark = false))
    }

    @Test fun `a changed environment or intensity invalidates the saved pixels`() {
        rendered()
        state.environment = ViewerEnvironment("environments/sky_on_fire_2k.hdr", io.github.sceneview.demo.R.string.demo_materials_env_sunset)
        assertNull(state.posterFrame(dark = false))
        rendered()
        state.intensity = 0.5f
        assertNull(state.posterFrame(dark = false))
        rendered()
        state.showEnvironment = true
        assertNull(state.posterFrame(dark = false))
    }

    @Test fun `a different streamed file invalidates the saved pixels`() {
        rendered()
        state.streamedFileUrl = "file:///another-model.glb"
        assertNull(state.posterFrame(dark = false))
    }
}
