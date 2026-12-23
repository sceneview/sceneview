package io.github.sceneview.demo.demos

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.DemoScaffoldTestTags
import io.github.sceneview.demo.telemetry.LocalSampleId
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Home's badge, headline and code snippet say less at large text; none of them is cut. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeLargeTextTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun onAPhone_everythingShows() {
        show(fontScale = 1f)
        rule.onNodeWithText("Live 3D · Filament").assertIsDisplayed()
        rule.onNodeWithTag("home-compose-snippet-pill").assertIsDisplayed()
        assertNoTextIsCut()
    }

    @Test
    fun onAPhoneAtMaximumFontScale_noTextIsCut() {
        show(fontScale = 2f)
        assertNoTextIsCut()
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp-xhdpi")
    fun onASmallWindowAtMaximumFontScale_noTextIsCut() {
        show(fontScale = 2f)
        rule.onNodeWithText("3D & AR in Compose").assertIsDisplayed()
        rule.onNodeWithTag(DemoScaffoldTestTags.CODE_BUTTON).assertIsDisplayed()
        assertNoTextIsCut()
    }

    private fun show(fontScale: Float) {
        rule.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(LocalDensity.current.density, fontScale),
                LocalSampleId provides "model-viewer",
            ) {
                SceneViewDemoTheme(darkTheme = false) {
                    DemoScaffold(
                        title = "Model Viewer",
                        onBack = {},
                        onSamples = {},
                        topOverlay = { HomeComposeLockup() },
                    ) { Box(Modifier.fillMaxSize()) }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun assertNoTextIsCut() {
        val cut = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .mapNotNull { node ->
                val layouts = mutableListOf<TextLayoutResult>()
                node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
                layouts.firstOrNull()?.takeIf { it.isLineEllipsized(it.lineCount - 1) }?.layoutInput?.text?.text
            }
        assertEquals(emptyList<String>(), cut)
    }
}
