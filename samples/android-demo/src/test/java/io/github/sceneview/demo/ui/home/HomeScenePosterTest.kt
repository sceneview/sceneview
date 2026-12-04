package io.github.sceneview.demo.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HomeScenePosterTest {
    @get:Rule val rule = createComposeRule()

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
}
