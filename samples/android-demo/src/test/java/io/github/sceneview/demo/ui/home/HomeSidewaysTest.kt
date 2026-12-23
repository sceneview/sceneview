package io.github.sceneview.demo.ui.home

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import io.github.sceneview.demo.DemoScaffoldTestTags
import io.github.sceneview.demo.demos.HomeModelViewerState
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** On a phone held sideways the headline and the snippet used to sit under the dock. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en-w851dp-h393dp-land-notnight-440dpi")
class HomeSidewaysTest {
    @get:Rule val rule = createComposeRule()

    private fun show() = rule.setContent {
        SceneViewDemoTheme(darkTheme = false) {
            HomeScene(HomeModelViewerState(), active = false, onSamples = {})
        }
    }

    @Test fun `sideways the code pill replaces the headline and its snippet`() {
        show()
        rule.onNodeWithTag("home-compose-snippet-pill").assertDoesNotExist()
        rule.onNodeWithTag("home-scene-gesture-hint").assertDoesNotExist()
        rule.onNodeWithTag(DemoScaffoldTestTags.CODE_BUTTON).assertIsDisplayed().performClick()
        rule.onNodeWithTag(DemoScaffoldTestTags.CODE_SNIPPET).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-w915dp-h527dp-land-notnight-440dpi")
    fun `a small display size sideways has no room for the headline either`() {
        show()
        rule.onNodeWithTag("home-compose-snippet-pill").assertDoesNotExist()
        rule.onNodeWithTag(DemoScaffoldTestTags.CODE_BUTTON).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-w393dp-h851dp-port-notnight-440dpi")
    fun `upright the snippet is there instead of the code pill`() {
        show()
        rule.onNodeWithTag("home-compose-snippet-pill").assertIsDisplayed()
        rule.onNodeWithTag(DemoScaffoldTestTags.CODE_BUTTON).assertDoesNotExist()
    }
}
