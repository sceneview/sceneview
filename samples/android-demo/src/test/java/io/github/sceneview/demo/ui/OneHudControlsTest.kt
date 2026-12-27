package io.github.sceneview.demo.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.DockItem
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.sample.ui.StudioSlider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en-w411dp-h891dp-notnight-440dpi")
class OneHudControlsTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `StudioSlider meets 48 dp touch target and exposes TalkBack progress actions`() {
        var value by mutableFloatStateOf(2f)
        rule.setContent {
            SceneViewDemoTheme(darkTheme = false) {
                Box(Modifier.width(300.dp)) {
                    StudioSlider(
                        value = value,
                        onValueChange = { value = it },
                        valueRange = 0f..10f,
                        steps = 9,
                        modifier = Modifier.fillMaxWidth().testTag("slider"),
                    )
                }
            }
        }
        val slider = rule.onNodeWithTag("slider")
        slider.assertHeightIsAtLeast(SceneViewTokens.Layout.touchTarget)
        slider.assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.ProgressBarRangeInfo,
                ProgressBarRangeInfo(2f, 0f..10f, 9),
            ),
        )
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(6.8f) }
        rule.waitForIdle()
        assertEquals(7f, value, 0.01f)
    }

    @Test
    fun `StudioSlider reverses drag in RTL and reports disabled semantics`() {
        var rtlValue by mutableFloatStateOf(0.5f)
        var enabled by mutableStateOf(true)
        rule.setContent {
            SceneViewDemoTheme(darkTheme = false) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Box(Modifier.width(300.dp)) {
                        StudioSlider(
                            value = rtlValue,
                            onValueChange = { rtlValue = it },
                            enabled = enabled,
                            modifier = Modifier.fillMaxWidth().testTag("rtl-slider"),
                        )
                    }
                }
            }
        }
        val node = rule.onNodeWithTag("rtl-slider")
        node.performTouchInput { swipeRight() }
        rule.waitForIdle()
        assertTrue("Swiping right in RTL should decrease value from 0.5f, got $rtlValue", rtlValue < 0.5f)

        enabled = false
        rule.waitForIdle()
        node.assertIsNotEnabled()
    }

    @Test
    fun `DemoChoiceChip and ConnectedChoiceRow keep 48 dp targets and expected semantics`() {
        var picked by mutableStateOf("One")
        var checked by mutableStateOf(false)
        rule.setContent {
            SceneViewDemoTheme(darkTheme = false) {
                Column {
                    DemoChoiceChip(
                        label = "Option A",
                        selected = picked == "One",
                        onClick = { picked = "One" },
                        modifier = Modifier.testTag("choice-a"),
                    )
                    DemoChoiceChip(
                        label = "Toggle B",
                        selected = checked,
                        toggle = true,
                        onClick = { checked = !checked },
                        modifier = Modifier.testTag("toggle-b"),
                    )
                    ConnectedChoiceRow(
                        options = listOf("One", "Two"),
                        selected = picked,
                        onSelect = { picked = it },
                        label = { it },
                        optionTestTag = { "segment-$it" },
                    )
                }
            }
        }
        rule.onNodeWithTag("choice-a")
            .assertHeightIsAtLeast(SceneViewTokens.Layout.touchTarget)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
            .assertIsSelected()

        rule.onNodeWithTag("toggle-b")
            .assertHeightIsAtLeast(SceneViewTokens.Layout.touchTarget)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox))
            .assertIsOff()
            .performClick()
            .assertIsOn()

        rule.onNodeWithTag("segment-One").assertIsSelected().assertIsOn()
        rule.onNodeWithTag("segment-Two").performClick()
        rule.waitForIdle()
        assertEquals("Two", picked)
        rule.onNodeWithTag("segment-Two").assertIsSelected().assertIsOn()
        rule.onNodeWithTag("choice-a").assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, false))
    }

    @Test
    fun `adjacent dock buttons are separated by 6 dp breathing gap`() {
        rule.setContent {
            SceneViewDemoTheme(darkTheme = false) {
                DemoScaffold(
                    title = "Viewer",
                    onBack = {},
                    hasScene = false,
                    dock = listOf(
                        DockItem(Icons.Outlined.WbSunny, "First", {}, selected = true),
                        DockItem(Icons.Outlined.WbSunny, "Second", {}, selected = true),
                    ),
                ) { Box(Modifier.fillMaxSize()) }
            }
        }
        val first = rule.onNodeWithContentDescription("First").getUnclippedBoundsInRoot()
        val second = rule.onNodeWithContentDescription("Second").getUnclippedBoundsInRoot()
        assertTrue(
            "Adjacent dock items need ~6 dp separation, measured ${second.left - first.right}",
            second.left - first.right >= 5.5.dp,
        )
    }
}
