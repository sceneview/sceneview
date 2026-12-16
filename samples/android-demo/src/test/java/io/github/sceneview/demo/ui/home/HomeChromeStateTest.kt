@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package io.github.sceneview.demo.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue.Expanded
import androidx.compose.material3.SheetValue.Hidden
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.common.DemoSheetDefaults
import io.github.sceneview.demo.ui.viewer.ViewerModalBottomSheet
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
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeChromeStateTest {
    @get:Rule val rule = createComposeRule()

    private val chrome = HomeChromeState()
    private var requested by mutableStateOf(true)
    private lateinit var sheet: SheetState
    private var heightPx = 0f
    private var controlsAppeared = false

    @Test
    fun requestHidesControlsEvenWithoutAMotionObserver() {
        rule.setContent {
            CompositionLocalProvider(LocalHomeChromeState provides chrome) {
                PublishHomeViewerSheet(requested)
            }
        }
        rule.runOnIdle {
            assertTrue(chrome.viewerSheetOpen)
            requested = false
        }
        rule.runOnIdle { assertFalse(chrome.viewerSheetOpen) }
    }

    @Test
    fun tapNearTopOfDialogDismissesShortSheet() {
        showShortSheet()
        rule.onNode(isDialog()).performTouchInput { click(Offset(center.x, 48.dp.toPx())) }
        rule.waitForIdle()
        rule.onNode(isDialog()).assertDoesNotExist()
        assertFalse(chrome.viewerSheetOpen)
    }

    @Test
    fun swipeFromHandleRestoresControlsBeforeHidden() {
        showShortSheet()
        startHandleDrag()
        assertEarlyDismissal()
    }

    @Test
    fun swipeFromContentRestoresControlsBeforeHidden() {
        showShortSheet()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("sheet-body").performTouchInput { down(Offset(center.x, 8f)) }
        assertEarlyDismissal()
    }

    @Test
    fun draggingPastHalfwayAndBackNeverShowsControls() {
        showShortSheet()
        // Leave a release offset in the body. A new drag on the handle must clear it.
        rule.onNodeWithTag("sheet-body").performTouchInput { click() }
        startHandleDrag()
        dragPastHalfway()
        rule.onNode(isDialog()).performTouchInput {
            moveBy(Offset(0f, -heightPx * 0.6f), delayMillis = 64)
            up()
        }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertEquals(Expanded, sheet.currentValue)
        assertFalse("Controls flashed during a cancelled dismissal", controlsAppeared)
    }

    private fun showShortSheet() {
        rule.setContent {
            CompositionLocalProvider(LocalHomeChromeState provides chrome) {
                PublishHomeViewerSheet(requested)
                if (requested) {
                    sheet = rememberModalBottomSheetState()
                    ViewerModalBottomSheet(
                        onDismissRequest = { requested = false },
                        sheetState = sheet,
                        modifier = Modifier.onSizeChanged { heightPx = it.height.toFloat() },
                        scrimColor = DemoSheetDefaults.NoScrim,
                    ) {
                        Box(Modifier.fillMaxWidth().height(220.dp).testTag("sheet-body"))
                    }
                }
                // Record every composition that would show the rail, even a one-frame flash.
                if (chrome.viewerRequested && !chrome.viewerSheetOpen) {
                    SideEffect { controlsAppeared = true }
                }
            }
        }
        rule.runOnIdle {
            assertEquals(Expanded, sheet.currentValue)
            assertTrue(sheet.requireOffset() > heightPx)
            assertTrue(chrome.viewerSheetOpen)
            assertFalse("Controls appeared during opening", controlsAppeared)
        }
    }

    private fun startHandleDrag() {
        val handleY = sheet.requireOffset() + 8f
        rule.mainClock.autoAdvance = false
        rule.onNode(isDialog()).performTouchInput { down(Offset(center.x, handleY)) }
    }

    private fun assertEarlyDismissal() {
        dragPastHalfway()
        rule.onNode(isDialog()).performTouchInput { up() }
        rule.mainClock.advanceTimeUntil(1_000) { controlsAppeared || sheet.currentValue == Hidden }
        assertTrue("Controls must return during the slide", controlsAppeared)
        assertEquals(Expanded, sheet.currentValue)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        rule.onNode(isDialog()).assertDoesNotExist()
    }

    private fun dragPastHalfway() {
        repeat(4) {
            rule.onNode(isDialog()).performTouchInput {
                moveBy(Offset(0f, heightPx * 0.17f), delayMillis = 48)
            }
            rule.mainClock.advanceTimeByFrame()
            rule.mainClock.advanceTimeByFrame()
        }
        assertEquals(Hidden, sheet.targetValue)
        assertFalse("The finger is still down", controlsAppeared)
    }
}
