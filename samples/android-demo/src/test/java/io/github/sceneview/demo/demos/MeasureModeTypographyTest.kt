package io.github.sceneview.demo.demos

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.demo.theme.SceneViewTokens.Type
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Restore the active weight without clipping any mode on a compact phone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MeasureModeTypographyTest {
    @get:Rule val compose = createComposeRule()

    @Test fun `active label fits in light theme`() = assertModesFit(dark = false)
    @Test fun `active label fits in dark theme`() = assertModesFit(dark = true)

    private fun assertModesFit(dark: Boolean) {
        val modes = listOf("Distance", "Wall", "Room", "Object")
        val selected = mutableStateOf(modes.first())
        compose.setContent {
            SceneViewDemoTheme(darkTheme = dark) {
                MeasureModeTabs(
                    options = modes,
                    selected = selected.value,
                    label = { it },
                    onSelect = { selected.value = it },
                    tag = { "mode-$it" },
                    // A 360 dp phone with 16 dp reserved on each side.
                    modifier = Modifier.width(328.dp).testTag("modes"),
                )
            }
        }
        for (active in modes) {
            compose.onNodeWithTag("mode-$active").performClick()
            val bounds = compose.onNodeWithTag("modes").fetchSemanticsNode().boundsInRoot
            for (mode in modes) {
                val node = compose.onNodeWithText(mode.uppercase(), useUnmergedTree = true)
                val layouts = mutableListOf<TextLayoutResult>()
                node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                val layout = layouts.single()
                val style = Type.caption
                assertEquals(style.fontSize, layout.layoutInput.style.fontSize)
                assertEquals(style.fontWeight, layout.layoutInput.style.fontWeight)
                // The semantics layout reports its paragraph at the row's available width, so
                // didOverflowWidth is true for any text; compare the laid-out line with the text box.
                val lineRight = layout.getLineRight(0)
                assertTrue(
                    "$mode with $active active: line=$lineRight > box=${layout.size.width}, lines=${layout.lineCount}",
                    lineRight <= layout.size.width,
                )
                assertFalse("$mode with $active active: clipped vertically", layout.didOverflowHeight)
                assertEquals(1, layout.lineCount)
                val tab = compose.onNodeWithTag("mode-$mode").fetchSemanticsNode().boundsInRoot
                assertTrue("$mode stays inside the mode row", tab.left >= bounds.left && tab.right <= bounds.right)
            }
        }
    }
}
