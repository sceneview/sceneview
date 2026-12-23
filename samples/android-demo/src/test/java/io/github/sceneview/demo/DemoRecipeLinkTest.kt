package io.github.sceneview.demo

import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.github.sceneview.demo.telemetry.LocalSampleId
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * "Get the code" opens the demo's code sheet, and the sheet opens the recipe's page.
 * `tools/test-recipe-pages.mjs` checks that each page exists and that its recipe names the same demo.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en-rUS-w411dp-h891dp-xhdpi")
class DemoRecipeLinkTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `the settings sheet opens the recipe of its demo`() {
        showScaffold("rolling-balls", actionsMenu = false)
        rule.onNodeWithTag(DemoScaffoldTestTags.SETTINGS_FAB).performClick()
        rule.onNodeWithTag(DemoScaffoldTestTags.GET_CODE_ACTION).performScrollTo().performClick()
        assertSheetOpens("https://sceneview.dev/docs/recipes/physics/")
    }

    @Test
    fun `the overflow menu opens the recipe of its demo`() {
        showScaffold("ar-face", actionsMenu = true)
        rule.onNodeWithTag(DemoScaffoldTestTags.ACTIONS_MENU).performClick()
        rule.onNodeWithTag(DemoScaffoldTestTags.GET_CODE_ACTION)
            .assertTextEquals("Get the code")
        // The sheet links the full source itself, so the menu does not repeat it.
        rule.onNodeWithText("View source").assertDoesNotExist()
        rule.onNodeWithTag(DemoScaffoldTestTags.GET_CODE_ACTION).performClick()
        assertSheetOpens("https://sceneview.dev/docs/recipes/ar-face/")
    }

    @Test
    fun `a screen with its own top bar opens the recipe from it`() {
        rule.setContent {
            SceneViewDemoTheme(darkTheme = false) {
                CompositionLocalProvider(LocalSampleId provides "product-page") { DemoRecipeButton() }
            }
        }
        rule.onNodeWithContentDescription("Get the code").performClick()
        assertSheetOpens("https://sceneview.dev/docs/recipes/product-page/")
    }

    @Test
    fun `a demo without a recipe does not offer one`() {
        showScaffold("cosmos", actionsMenu = true)
        rule.onNodeWithTag(DemoScaffoldTestTags.ACTIONS_MENU).performClick()
        rule.onNodeWithTag(DemoScaffoldTestTags.FEEDBACK_ACTION).assertExists()
        rule.onNodeWithTag(DemoScaffoldTestTags.GET_CODE_ACTION).assertDoesNotExist()
    }

    private fun showScaffold(sampleId: String, actionsMenu: Boolean) {
        rule.setContent {
            SceneViewDemoTheme(darkTheme = false) {
                CompositionLocalProvider(LocalSampleId provides sampleId) {
                    DemoScaffold(title = sampleId, onBack = {}, actionsMenu = actionsMenu) {
                        Box(Modifier.fillMaxSize())
                    }
                }
            }
        }
    }

    private fun assertSheetOpens(url: String) {
        rule.waitForIdle()
        rule.onNodeWithTag(DemoScaffoldTestTags.CODE_SHEET).assertExists()
        rule.onNodeWithTag(DemoScaffoldTestTags.CODE_OPEN_DOCS).performScrollTo().performClick()
        rule.waitForIdle()
        val intent = shadowOf(rule.activity).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals(url, intent.dataString)
    }
}
