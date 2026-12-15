package io.github.sceneview.demo.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.demos.HomeModelViewerState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HomeScenePosterTest {
    @get:Rule val rule = createComposeRule()

    @Test(timeout = 60_000)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a composed but undrawn poster cannot release the Cosmos background`() {
        var allowDraw by mutableStateOf(false)
        var drawn = false
        rule.setContent {
            SceneViewDemoTheme(darkTheme = false) {
                CompositionLocalProvider(LocalHomePosterDrawn provides { drawn = true }) {
                    Box(Modifier.size(96.dp, 160.dp).testTag("destination").drawWithContent {
                        if (allowDraw) drawContent()
                    }) {
                        HomeScenePoster(presented = false)
                    }
                }
            }
        }
        rule.mainClock.advanceTimeBy(60_000)
        rule.onNodeWithTag("destination").captureToImage()
        rule.runOnIdle {
            assertFalse(drawn)
            allowDraw = true
        }
        rule.onNodeWithTag("destination").captureToImage()
        rule.runOnIdle { assertTrue(drawn) }
    }

    @Test fun `the poster-only transition exposes no actionable dock buttons`() {
        val state = HomeModelViewerState().apply { animationNames = listOf("Drive"); arSupported = true }
        rule.setContent {
            SceneViewDemoTheme(darkTheme = false) {
                HomeScene(state, active = false, onSamples = {})
            }
        }
        for (label in listOf("Models", "Light", "Reset", "Animate", "View in AR")) {
            rule.onNodeWithContentDescription(label).assertIsNotEnabled()
        }
        rule.onNodeWithTag("home-scene-poster").assertIsDisplayed()
        org.junit.Assert.assertEquals(BUNDLED_MODEL, state.selectedModel)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `cached return image is painted throughout loading then replaced by the live image`() {
        var presented by mutableStateOf(false)
        val cached = android.graphics.Bitmap.createBitmap(96, 160, android.graphics.Bitmap.Config.ARGB_8888).apply {
            eraseColor(android.graphics.Color.RED)
        }
        rule.setContent {
            SceneViewDemoTheme(darkTheme = false) {
                Box(Modifier.size(96.dp, 160.dp).testTag("handover")) {
                    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                        drawRect(androidx.compose.ui.graphics.Color.Blue)
                    }
                    HomeScenePoster(presented, frame = cached)
                }
            }
        }
        fun centerPixel() = rule.onNodeWithTag("handover").captureToImage().asAndroidBitmap().let {
            it.getPixel(it.width / 2, it.height / 2)
        }
        assertEquals(android.graphics.Color.RED, centerPixel())
        rule.mainClock.advanceTimeBy(60_000)
        assertEquals(android.graphics.Color.RED, centerPixel())
        rule.runOnIdle { presented = true }
        assertEquals(android.graphics.Color.BLUE, centerPixel())
    }

    @Test fun `clean frame has no cached poster after live presentation`() {
        val previous = DemoSettings.qaCleanHomeFrame
        var presented by mutableStateOf(false)
        try {
            DemoSettings.qaCleanHomeFrame = true
            val bitmap = android.graphics.Bitmap.createBitmap(96, 160, android.graphics.Bitmap.Config.ARGB_8888)
            rule.setContent {
                SceneViewDemoTheme(darkTheme = false) { HomeScenePoster(presented, frame = bitmap) }
            }
            rule.onNodeWithTag("home-scene-poster").assertIsDisplayed()
            rule.runOnIdle { presented = true }
            rule.onNodeWithTag("home-scene-poster").assertDoesNotExist()
        } finally {
            DemoSettings.qaCleanHomeFrame = previous
        }
    }

    @Test fun `poster covers an arbitrarily slow native load and leaves only after presentation`() {
        var presented by mutableStateOf(false)
        rule.setContent {
            SceneViewDemoTheme(darkTheme = false) { HomeScenePoster(presented) }
        }
        rule.onNodeWithTag("home-scene-poster").assertIsDisplayed()
        rule.mainClock.advanceTimeBy(60_000)
        rule.onNodeWithTag("home-scene-poster").assertIsDisplayed()
        rule.runOnIdle { presented = true }
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithTag("home-scene-poster").assertDoesNotExist()
        rule.runOnIdle { presented = false }
        rule.onNodeWithTag("home-scene-poster").assertIsDisplayed()
    }

    @Test fun `poster fills the scene bounds as the root tab band changes height`() {
        var tabHeight by mutableStateOf(80.dp)
        rule.setContent {
            SceneViewDemoTheme(darkTheme = false) {
                Box(Modifier.size(300.dp, 600.dp).testTag("device-window")) {
                    Box(Modifier.fillMaxSize().padding(bottom = tabHeight)) {
                        Box(Modifier.fillMaxSize().testTag("scene-viewport")) {
                            HomeScenePoster(false, Modifier.matchParentSize())
                        }
                    }
                }
            }
        }
        fun checkBounds() {
            val window = rule.onNodeWithTag("device-window").getUnclippedBoundsInRoot()
            val viewport = rule.onNodeWithTag("scene-viewport").getUnclippedBoundsInRoot()
            val poster = rule.onNodeWithTag("home-scene-poster").getUnclippedBoundsInRoot()
            assertEquals(viewport, poster)
            assertEquals(window.height - tabHeight, poster.height)
        }
        checkBounds()
        rule.runOnIdle { tabHeight = 104.dp }
        checkBounds()
    }

    private companion object {
        val BUNDLED_MODEL = HomeModelViewerState().selectedModel
    }
}
