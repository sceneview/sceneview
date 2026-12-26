package io.github.sceneview.demo.demos

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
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
        // One way to the code, that TalkBack names as a button.
        rule.onNodeWithContentDescription("View Jetpack Compose code for this 3D scene")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assertHasClickAction()
        rule.onNodeWithTag(DemoScaffoldTestTags.CODE_BUTTON).assertDoesNotExist()
        assertNoTextIsCut()
        rule.onNodeWithTag("home-compose-snippet-pill").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(DemoScaffoldTestTags.CODE_SHEET).assertIsDisplayed()
    }

    @Test
    fun whenTheHeadlineLeaves_theCodePillTakesOver() {
        show(fontScale = 1f)
        rule.runOnIdle { lockup = false }
        rule.waitForIdle()
        rule.onNodeWithTag("home-compose-snippet-pill").assertDoesNotExist()
        rule.onNodeWithTag(DemoScaffoldTestTags.CODE_BUTTON).assertIsDisplayed()
        rule.onNodeWithContentDescription("Get the code").assertHasClickAction()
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
        rule.onNodeWithTag("home-compose-snippet-pill").assertDoesNotExist()
        rule.onNodeWithTag(DemoScaffoldTestTags.CODE_BUTTON).assertIsDisplayed()
        assertNoTextIsCut()
    }

    @Test
    fun theSnippetComesBackWithTheRoom() {
        // A rotation measures the headline once in the window it is leaving.
        var width by mutableStateOf(140.dp)
        rule.setContent {
            SceneViewDemoTheme(darkTheme = false) { Box(Modifier.requiredWidth(width)) { HomeComposeLockup("phoenix") } }
        }
        rule.onNodeWithTag("home-compose-snippet-pill").assertDoesNotExist()
        rule.runOnIdle { width = 400.dp }
        rule.onNodeWithTag("home-compose-snippet-pill").assertIsDisplayed()
    }

    private var lockup by mutableStateOf(true)

    private fun show(fontScale: Float) {
        rule.setContent {
            var snippetShown by remember { mutableStateOf(true) }
            CompositionLocalProvider(
                LocalDensity provides Density(LocalDensity.current.density, fontScale),
                LocalSampleId provides "model-viewer",
            ) {
                SceneViewDemoTheme(darkTheme = false) {
                    DemoScaffold(
                        title = "Model Viewer",
                        onBack = {},
                        onSamples = {},
                        homeCodePill = homeCodePillShown(snippetShown),
                        topOverlay = { if (lockup) HomeComposeLockup("phoenix", onSnippetShown = { snippetShown = it }) },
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
