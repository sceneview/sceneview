package io.github.sceneview.demo.ui.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import io.github.sceneview.demo.theme.SceneViewDemoTheme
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
}
