package io.github.sceneview

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HotspotButtonTest {
    @get:Rule(order = 0)
    val registerActivity = object : ExternalResource() {
        override fun before() {
            val context = RuntimeEnvironment.getApplication()
            shadowOf(context.packageManager).addActivityIfNotPresent(
                ComponentName(context.packageName, ComponentActivity::class.java.name),
            )
        }
    }

    @get:Rule(order = 1)
    val compose = createComposeRule()

    private val selection = mutableStateOf<HotspotState?>(null)
    private val crown by lazy { HotspotState(selection, px(48)) }
    private val bezel by lazy { HotspotState(selection, px(48)) }
    private fun px(dp: Int) = with(compose.density) { dp.dp.roundToPx() }
    private fun move(state: HotspotState, x: Int, y: Int) =
        state.show(IntOffset(px(x), px(y)), IntRect(px(8), px(12), px(240), px(220)))

    @Test
    fun `button follows the point, keeps a 48 dp target, and leaves no stale action or note`() {
        compose.setContent {
            Box(Modifier.size(250.dp)) {
                HotspotButton(crown, "Crown", 1)
            }
        }
        val button = compose.onNodeWithContentDescription("1. Crown")
        button.assertDoesNotExist()
        compose.runOnIdle { move(crown, 40, 44) }
        button.assertHasClickAction().assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assertWidthIsEqualTo(48.dp).assertHeightIsEqualTo(48.dp)
        button.performTouchInput { click() }
        val note = compose.onNodeWithText("Crown")
        val below = note.getUnclippedBoundsInRoot()
        assertTrue(below.left >= 8.dp && below.top >= 68.dp)
        compose.runOnIdle { move(crown, 210, 190) }
        button.assertWidthIsEqualTo(48.dp).assertHeightIsEqualTo(48.dp)
        val above = note.getUnclippedBoundsInRoot()
        assertTrue(above.right <= 240.dp && above.bottom <= 166.dp)
        compose.runOnIdle { crown.hide() }
        button.assertDoesNotExist()
        note.assertDoesNotExist()
        // A click that comes after the button left does nothing, and the note was only hidden.
        compose.runOnIdle {
            crown.toggle()
            assertTrue(crown.expanded)
            move(crown, 9, 9)
        }
        button.assertDoesNotExist()
        compose.runOnIdle { move(crown, 40, 44) }
        note.assertExists()
        button.performClick()
        note.assertDoesNotExist()
        button.performClick()
        compose.runOnIdle { crown.close() }
        compose.runOnIdle { move(crown, 40, 44) }
        note.assertDoesNotExist()
    }

    @Test
    fun `a short landscape scene fits the note beside the button`() {
        val area = IntRect(px(8), px(12), px(240), px(80))
        crown.show(IntOffset(px(40), px(48)), area)
        compose.setContent {
            Box(Modifier.size(250.dp)) {
                HotspotButton(crown, "Set the time", 1)
            }
        }
        compose.onNodeWithContentDescription("1. Set the time").performClick()
        val note = compose.onNodeWithText("Set the time")
        val right = note.getUnclippedBoundsInRoot()
        assertTrue(right.left >= 64.dp && right.top >= 12.dp && right.bottom <= 80.dp)
        compose.runOnIdle { crown.show(IntOffset(px(208), px(48)), area) }
        val left = note.getUnclippedBoundsInRoot()
        assertTrue(left.right <= 184.dp && left.left >= 8.dp)
    }

    @Test
    fun `only one note opens, a second click closes it, and long text stays above the bottom panel`() {
        val text = "The numerals share the bezel finish. ".repeat(20)
        move(crown, 48, 150)
        move(bezel, 210, 70)
        compose.setContent {
            Box(Modifier.size(250.dp)) {
                HotspotButton(crown, "Crown", 1)
                HotspotButton(bezel, text, null)
            }
        }
        compose.onNodeWithContentDescription("1. Crown").performClick()
        compose.onNodeWithText("Crown").assertExists()
        val second = compose.onNodeWithContentDescription(text)
        second.performClick()
        compose.onNodeWithText("Crown").assertDoesNotExist()
        val note = compose.onNodeWithText(text)
        val rect = note.getUnclippedBoundsInRoot()
        assertTrue(rect.right <= 240.dp && rect.bottom <= 220.dp)
        second.performClick()
        note.assertDoesNotExist()
        compose.runOnIdle { assertFalse(bezel.expanded) }
    }
}
