package io.github.sceneview.demo.common

import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.junit4.createComposeRule
import io.github.sceneview.demo.SceneViewColors
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.demo.theme.SceneViewTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The floor follows the theme: it stayed charcoal under a white sky, half the screen each. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StageSkyTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sky(dark: Boolean): StageSky {
        lateinit var sky: StageSky
        composeRule.setContent { SceneViewDemoTheme(darkTheme = dark) { sky = themedStageSky() } }
        composeRule.waitForIdle()
        return sky
    }

    @Test
    fun `the light stage has the light floor`() {
        val sky = sky(dark = false)
        assertEquals(SceneViewTokens.Showroom.Light.top, sky.floor)
        assertTrue(sky.zenith.luminance() > 0.5f && sky.horizon.luminance() > 0.5f)
    }

    @Test
    fun `the dark stage has the dark floor`() {
        val sky = sky(dark = true)
        assertEquals(SceneViewColors.SurfaceDim, sky.floor)
        assertTrue(sky.zenith.luminance() < 0.1f && sky.horizon.luminance() < 0.1f)
    }
}
