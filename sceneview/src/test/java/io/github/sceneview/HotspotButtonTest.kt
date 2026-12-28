package io.github.sceneview

import android.content.ComponentName
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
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

    private val scene get() = IntRect(0, 0, px(300), px(300))

    private fun open(x: Int, y: Int, area: IntRect = scene, text: String = "Crown", fontScale: Float = 1f) {
        crown.show(IntOffset(px(x), px(y)), area)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                Box(Modifier.size(300.dp)) { HotspotButton(crown, text, 1) }
            }
        }
        compose.onNodeWithContentDescription("1. $text").performClick()
    }

    // At mdpi, a long note prefers 248 dp and three lines, down to four characters and one line.
    private fun HotspotState.longNoteRoom(area: IntRect, x: Int, y: Int): IntRect {
        val point = IntOffset(x, y)
        show(point, area)
        return checkNotNull(noteRoom(point, area.deflate(16), IntSize(248, 80), IntSize(88, 40)))
    }

    @Test
    fun `a long note changes sides only once per sweep and stays put across the threshold`() {
        val button = HotspotState(selection, 48)
        val area = IntRect(0, 0, 411, 800)
        fun below(y: Int): Boolean {
            val room = button.longNoteRoom(area, 205, y)
            assertTrue("y=$y gave $room", room.width >= 248 && room.height >= 80)
            return room.top == y + 24
        }
        // The last full fit is 16 dp of margin + 80 dp of note + half a button from the edge.
        for (y in 24..776) assertEquals("down to $y", y <= 680, below(y))
        for (y in 776 downTo 24) assertEquals("up to $y", y < 120, below(y))
        assertTrue(below(680))
        assertFalse(below(681))
        assertFalse(below(680))
    }

    @Test
    fun `a landscape note moves before its text has to wrap more narrowly`() {
        val button = HotspotState(selection, 48)
        val area = IntRect(0, 0, 800, 360)
        assertEquals(444, button.longNoteRoom(area, 420, 180).left)
        assertEquals(536, button.longNoteRoom(area, 512, 180).left)
        for (x in 513..776) {
            val room = button.longNoteRoom(area, x, 180)
            assertTrue("x=$x gave $room", room.width >= 248 && room.height >= 80)
        }
    }

    @Test
    fun `when no side fits three full lines the current side wins down to the minimum`() {
        val button = HotspotState(selection, 48)
        val area = IntRect(0, 0, 360, 140)
        assertEquals(214, button.longNoteRoom(area, 190, 70).left)
        assertEquals(184, button.longNoteRoom(area, 160, 70).left)
        assertEquals(256, button.longNoteRoom(area, 232, 70).left)
        assertEquals(209, button.longNoteRoom(area, 233, 70).right)
    }

    @Test
    fun `a wide note leaves a margin inside the scene and its reserved panel`() {
        val area = IntRect(0, px(20), px(264), px(280))
        val text = "Change the case color and watch the four large numerals change too."
        open(24, 48, area, text)
        val note = compose.onNodeWithText(text)
        val left = note.getUnclippedBoundsInRoot()
        assertTrue("$left", left.left >= 16.dp && left.right <= 248.dp)
        compose.runOnIdle { crown.show(IntOffset(px(240), px(48)), area) }
        val right = note.getUnclippedBoundsInRoot()
        assertTrue("$right", right.left >= 16.dp && right.right <= 248.dp)
    }

    @Test
    fun `the bezel note opens just above the upper left badge and clears the dial`() {
        val text = "Bezel. Change the case color and watch the four large numerals change too."
        open(75, 132, text = text)
        val rect = compose.onNodeWithText(text).getUnclippedBoundsInRoot()
        assertEquals(108.dp, rect.bottom)
        assertEquals(16.dp, rect.left)
        assertTrue(rect.top >= 16.dp && rect.right >= 75.dp)
    }

    @Test
    fun `a short note fits just below the bottom of the model`() {
        open(150, 206)
        val rect = compose.onNodeWithText("Crown").getUnclippedBoundsInRoot()
        assertEquals(230.dp, rect.top)
        assertTrue(rect.bottom <= 284.dp)
    }

    @Test
    fun `a turn keeps the open side until it runs out of room even across occlusion`() {
        val area = scene.copy(right = px(180))
        open(90, 160, area)
        val note = compose.onNodeWithText("Crown")
        fun turn(y: Int) {
            compose.runOnIdle { crown.show(IntOffset(px(90), px(y)), area) }
        }
        assertEquals(184.dp, note.getUnclippedBoundsInRoot().top)
        turn(120)
        assertEquals(144.dp, note.getUnclippedBoundsInRoot().top)
        turn(204)
        assertEquals(228.dp, note.getUnclippedBoundsInRoot().top)
        turn(260)
        assertEquals(236.dp, note.getUnclippedBoundsInRoot().bottom)
        compose.runOnIdle { crown.hide() }
        note.assertDoesNotExist()
        turn(160)
        assertEquals(136.dp, note.getUnclippedBoundsInRoot().bottom)
        val button = compose.onNodeWithContentDescription("1. Crown")
        button.performClick()
        button.performClick()
        assertEquals(184.dp, note.getUnclippedBoundsInRoot().top)
    }

    @Test
    fun `a short label keeps its side in a small card while the text still fits`() {
        val area = IntRect(0, 0, px(200), px(100))
        open(50, 50, area, "OK")
        val note = compose.onNodeWithText("OK")
        assertEquals(74.dp, note.getUnclippedBoundsInRoot().left)
        compose.runOnIdle { crown.show(IntOffset(px(105), px(50)), area) }
        val rect = note.getUnclippedBoundsInRoot()
        assertEquals(129.dp, rect.left)
        assertTrue(rect.right <= 184.dp)
    }

    @Test
    fun `the note can cover the button on a small card and a tap closes it`() {
        val area = IntRect(0, 0, px(200), px(120))
        val text = "Pull the crown to set the time. ".repeat(20)
        open(100, 60, area, text)
        val note = compose.onNodeWithText(text)
        val rect = note.assertIsDisplayed().getBoundsInRoot()
        assertEquals(4.dp, rect.left)
        assertEquals(196.dp, rect.right)
        assertEquals(4.dp, rect.top)
        assertEquals(116.dp, rect.bottom)
        // At y=52 one line fits below the button with a 4 dp margin. One pixel later it doesn't.
        for (y in listOf(52, 53, 52, 60)) {
            compose.runOnIdle { crown.show(IntOffset(px(100), px(y)), area) }
            val bounds = note.assertIsDisplayed().getBoundsInRoot()
            assertEquals(if (y == 52) 76.dp else 4.dp, bounds.top)
        }
        // Tap outside the button's 48 dp target.
        note.performTouchInput { click(percentOffset(0.25f, 0.5f)) }
        note.assertDoesNotExist()
        compose.runOnIdle { assertFalse(crown.expanded) }
    }

    @Test
    fun `a centered note stays readable at double font size on a short card`() {
        val area = IntRect(0, 0, px(300), px(160))
        val text = "The raised bezel protects the glass. ".repeat(10)
        open(150, 80, area, text, fontScale = 2f)
        val note = compose.onNodeWithText(text).assertIsDisplayed()
        val rect = note.getBoundsInRoot()
        assertEquals(4.dp, rect.top)
        assertEquals(156.dp, rect.bottom)
        note.performTouchInput { click() }
        note.assertDoesNotExist()
    }

    @Test
    fun `a long note keeps its scroll position through occlusion until closed`() {
        val text = "The raised bezel protects the glass. ".repeat(30)
        open(150, 150, text = text)
        val note = compose.onNode(hasScrollAction())
        fun scroll() = note.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
        note.performTouchInput { swipeUp() }
        val offset = scroll()
        assertTrue(offset > 0f)
        compose.runOnIdle { crown.hide() }
        note.assertDoesNotExist()
        compose.runOnIdle { crown.show(scene.center, scene) }
        assertEquals(offset, scroll())
        val button = compose.onNodeWithContentDescription("1. $text")
        button.performClick()
        button.performClick()
        assertEquals(0f, scroll())
    }

    @Test
    fun `a large RTL note scrolls beside the physical button in landscape`() {
        val text = "اسحب التاج لضبط الوقت. ".repeat(30)
        val area = IntRect(px(10), px(12), px(290), px(128))
        crown.show(IntOffset(px(40), px(70)), area)
        compose.setContent {
            Box(Modifier.size(300.dp)) {
                CompositionLocalProvider(
                    LocalLayoutDirection provides LayoutDirection.Rtl,
                    LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f),
                ) { HotspotButton(crown, text, 1) }
            }
        }
        compose.onNodeWithContentDescription("1. $text").performClick()
        val note = compose.onNode(hasScrollAction())
        val rect = note.getBoundsInRoot()
        assertEquals(64.dp, rect.left)
        assertTrue("$rect", rect.right <= 274.dp && rect.top >= 28.dp && rect.bottom <= 112.dp)
        val scroll = note.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        assertTrue(scroll.maxValue() > 0f)
    }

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
    fun `an action takes a tap, a long press and a key, alone and without a note`() {
        var actions = 0
        var below = 0
        lateinit var input: InputModeManager
        move(crown, 40, 44)
        compose.setContent {
            input = LocalInputModeManager.current
            Box(Modifier.size(250.dp)) {
                Box(Modifier.fillMaxSize().clickable { below++ })
                HotspotButton(crown, "Crown", null) { actions++ }
            }
        }
        val button = compose.onNodeWithContentDescription("Crown")
        compose.runOnIdle { input.requestInputMode(InputMode.Keyboard) }
        button.requestFocus().assertIsFocused().performKeyInput { pressKey(Key.Enter) }
        compose.runOnIdle { assertEquals(1, actions) }
        button.performTouchInput { click() }
        compose.runOnIdle { assertEquals(2, actions) }
        button.performTouchInput { longClick() }
        compose.runOnIdle {
            assertEquals(3, actions)
            assertEquals("The button consumed every tap", 0, below)
            assertFalse(crown.expanded)
        }
        compose.onNodeWithText("Crown").assertDoesNotExist()
        compose.runOnIdle { crown.hide() }
        button.assertDoesNotExist()
    }

    @Test
    fun `TalkBack reads an action as a plain button and activates it`() {
        var actions = 0
        lateinit var root: View
        move(crown, 40, 44)
        move(bezel, 150, 44)
        compose.setContent {
            root = LocalView.current
            Box(Modifier.size(250.dp)) {
                HotspotButton(crown, "Crown", null) { actions++ }
                HotspotButton(bezel, "Bezel", null)
            }
        }
        fun info(name: String): AccessibilityNodeInfo {
            val id = compose.onNodeWithContentDescription(name).fetchSemanticsNode().id
            return compose.runOnIdle { checkNotNull(root.accessibilityNodeProvider.createAccessibilityNodeInfo(id)) }
        }
        val action = info("Crown")
        compose.onNodeWithContentDescription("Crown")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        assertTrue(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK in action.actionList)
        assertNull("Nothing to select", action.stateDescription)
        assertEquals("Not selected", info("Bezel").stateDescription)
        val id = compose.onNodeWithContentDescription("Crown").fetchSemanticsNode().id
        compose.runOnIdle {
            root.accessibilityNodeProvider.performAction(id, AccessibilityNodeInfo.ACTION_CLICK, null)
        }
        compose.runOnIdle {
            assertEquals(1, actions)
            assertFalse(crown.expanded)
        }
    }

    @Test
    fun `an open note closes for good when an action takes its place, even out of sight`() {
        var action by mutableStateOf<(() -> Unit)?>(null)
        move(crown, 40, 44)
        compose.setContent {
            Box(Modifier.size(250.dp)) { HotspotButton(crown, "Crown", 1, action) }
        }
        val button = compose.onNodeWithContentDescription("1. Crown")
        val note = compose.onNodeWithText("Crown")
        for (hidden in listOf(false, true)) {
            button.performClick()
            note.assertExists()
            compose.runOnIdle {
                if (hidden) crown.hide()
                action = {}
            }
            note.assertDoesNotExist()
            compose.runOnIdle {
                assertFalse(crown.expanded)
                move(crown, 40, 44)
                action = null
            }
            note.assertDoesNotExist()
        }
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
        val rect = note.getBoundsInRoot()
        assertTrue(rect.right <= 240.dp && rect.bottom <= 220.dp)
        second.performClick()
        note.assertDoesNotExist()
        compose.runOnIdle { assertFalse(bezel.expanded) }
    }
}
