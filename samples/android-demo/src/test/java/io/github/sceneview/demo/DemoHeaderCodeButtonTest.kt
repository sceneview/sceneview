package io.github.sceneview.demo

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import io.github.sceneview.demo.telemetry.LocalSampleId
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The code button of a demo's header never costs the demo its name. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DemoHeaderCodeButtonTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun onAPhone_theHeaderShowsTheWholeTitleAndTheButton() {
        show(fontScale = 1f)
        rule.onNodeWithTag(DemoScaffoldTestTags.CODE_BUTTON).assertIsDisplayed()
        assertFalse("the title is cut", titleCut())
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp-xhdpi")
    fun onASmallWindowAtMaximumFontScale_theTitleTakesTheRoomOfTheButton() {
        show(fontScale = 2f)
        rule.onNodeWithTag(DemoScaffoldTestTags.CODE_BUTTON).assertDoesNotExist()
        assertFalse("the title is cut", titleCut())
    }

    private fun show(fontScale: Float) {
        rule.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(LocalDensity.current.density, fontScale),
                LocalSampleId provides "geometry",
            ) {
                SceneViewDemoTheme(darkTheme = false) {
                    DemoScaffold(title = TITLE, onBack = {}) { Box(Modifier.fillMaxSize()) }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun titleCut(): Boolean {
        val layouts = mutableListOf<TextLayoutResult>()
        rule.onNodeWithText(TITLE).fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        return layouts.first().isLineEllipsized(0)
    }

    private companion object {
        const val TITLE = "Materials"
    }
}
