package io.github.sceneview.demo.ui

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class ScrollingChipRowTest {

    @get:Rule
    val rule = createComposeRule()

    /** "Close-up" used to read one letter per line at 200 % text. */
    @Test
    fun chipsStayOnOneRowWithWholeLabelsAtTwiceTheTextSize() {
        val labels = listOf("Hero", "Front", "Side", "Top", "Close-up", "Cylinder", "Capsule")
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                SceneViewDemoTheme(darkTheme = true, dynamicColor = false) {
                    ScrollingChipRow(Modifier.width(320.dp)) {
                        labels.forEach { GlassChip(it, selected = false, toggle = false, onClick = {}) }
                    }
                }
            }
        }
        val tops = labels.map { label ->
            val chip = rule.onNodeWithText(label).performScrollTo()
            val layouts = mutableListOf<TextLayoutResult>()
            rule.onNodeWithText(label, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            // Not `hasVisualOverflow`: the semantics paragraph is as wide as its slot, endless in a scroll.
            val layout = layouts.single()
            assertEquals(1, layout.lineCount)
            assertFalse("$label is cut", layout.isLineEllipsized(0) || layout.didOverflowHeight)
            assertTrue("$label is cut", layout.getLineRight(0) <= layout.size.width)
            chip.getUnclippedBoundsInRoot().top
        }
        assertEquals(1, tops.distinct().size)
    }
}
