package io.github.sceneview.demo

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * [FirstFrameCover] when a demo waits for a frame a second time (#4492): the dollhouse opens its
 * 3D view, or another recorded room, long after the screen itself opened. The cover's timeout was
 * counted once from the screen's opening, so that second wait had no cover: the "Still loading…"
 * card flashed at once and the new view's first frames were shown as they came.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FirstFrameCoverTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val rendered = mutableStateOf(false)

    private fun cover() = composeRule.onNodeWithTag(DemoScaffoldTestTags.FIRST_FRAME_SCRIM)
    private fun stalled() = composeRule.onNodeWithTag(DemoScaffoldTestTags.LOADING_STALLED)

    /** The scene's own signal; the clock is driven by hand, so the write is announced by hand. */
    private fun render(value: Boolean) {
        rendered.value = value
        Snapshot.sendApplyNotifications()
    }

    private fun show() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize()) { FirstFrameCover(rendered, loadingLabel = null, onRetry = null) }
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
    }

    @Test
    fun `content replaces the stalled message and keeps retry`() {
        val issue = mutableStateOf<DemoContentIssue?>(null)
        var retried = false
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize()) {
                    FirstFrameCover(
                        rendered, loadingLabel = null, onRetry = { retried = true },
                        contentMessage = issue.value?.message("Model failed"),
                    )
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(FIRST_FRAME_SCRIM_TIMEOUT_MS + 1_000)
        composeRule.onNodeWithText("Still loading…").assertIsDisplayed()
        issue.value = DemoContentIssue.Slow
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNodeWithText("Still loading…").assertDoesNotExist()
        composeRule.onNodeWithText("Still loading part of this scene…").assertIsDisplayed()
        issue.value = DemoContentIssue.Failed
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNodeWithText("Still loading part of this scene…").assertDoesNotExist()
        composeRule.onNodeWithText("Model failed").assertIsDisplayed()
        composeRule.onNodeWithText("Retry").performClick()
        assertTrue(retried)
    }

    @Test
    fun `a failed sky waits for the canyon before replacing the loading indicator`() {
        val issue = mutableStateOf<DemoContentIssue?>(DemoContentIssue.Failed)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            SceneViewDemoTheme {
                DemoScaffold(
                    title = "Demo",
                    onBack = {},
                    firstFrameRendered = rendered,
                    sceneReady = rendered,
                    loadingLabel = "Loading canyon",
                    contentIssue = issue,
                    contentFailureLabel = "Sky failed",
                ) {}
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNodeWithContentDescription("Scene loading").assertIsDisplayed()
        composeRule.onNodeWithText("Loading canyon").assertIsDisplayed()
        composeRule.onNodeWithText("Sky failed").assertDoesNotExist()
        composeRule.mainClock.advanceTimeBy(FIRST_FRAME_SCRIM_TIMEOUT_MS + 1_000)
        composeRule.onNodeWithText("Still loading…").assertIsDisplayed()
        composeRule.onNodeWithText("Sky failed").assertDoesNotExist()

        render(true)
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.onNodeWithContentDescription("Scene loading").assertDoesNotExist()
        composeRule.onNodeWithText("Sky failed").assertIsDisplayed()
    }

    @Test
    fun `the cover card is centred between the top bottom and side panels`() {
        composeRule.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize()) {
                    FirstFrameCover(
                        rendered, loadingLabel = null, onRetry = null,
                        contentMessage = "Model failed",
                        cardPadding = PaddingValues(top = 20.dp, end = 80.dp, bottom = 60.dp),
                    )
                }
            }
        }
        val screen = cover().fetchSemanticsNode().boundsInRoot.center
        val card = stalled().fetchSemanticsNode().boundsInRoot.center
        with(composeRule.density) {
            assertEquals(screen.x - 40.dp.toPx(), card.x, 1f)
            assertEquals(screen.y - 20.dp.toPx(), card.y, 1f)
        }
    }

    @Test
    fun `a demo shows its failure once, before and after the cover`() {
        val issue = mutableStateOf<DemoContentIssue?>(DemoContentIssue.Failed)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            SceneViewDemoTheme {
                DemoScaffold(
                    title = "Demo",
                    onBack = {},
                    firstFrameRendered = rendered,
                    contentIssue = issue,
                    contentFailureLabel = "Model failed",
                ) {}
            }
        }
        composeRule.mainClock.advanceTimeBy(FIRST_FRAME_SCRIM_TIMEOUT_MS + 1_000)
        composeRule.onAllNodesWithText("Model failed").assertCountEquals(1)
        composeRule.onNodeWithText("Still loading…").assertDoesNotExist()

        rendered.value = true
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.onAllNodesWithText("Model failed").assertCountEquals(1)
    }

    @Test
    fun `a second wait long after the screen opened is covered at once, with no stalled card`() {
        show()
        cover().assertIsDisplayed()
        render(true)
        // The user looks at the first view for longer than the timeout.
        composeRule.mainClock.advanceTimeBy(FIRST_FRAME_SCRIM_TIMEOUT_MS + 3_000)
        cover().assertDoesNotExist()

        render(false)
        // One frame: the view that has not drawn yet is composed in this same frame.
        composeRule.mainClock.advanceTimeByFrame()
        cover().assertIsDisplayed()
        stalled().assertDoesNotExist()
    }

    @Test
    fun `the second wait has a timeout of its own`() {
        show()
        render(true)
        composeRule.mainClock.advanceTimeBy(FIRST_FRAME_SCRIM_TIMEOUT_MS + 3_000)
        render(false)
        composeRule.mainClock.advanceTimeBy(FIRST_FRAME_SCRIM_TIMEOUT_MS - 1_000)
        stalled().assertDoesNotExist()
        composeRule.mainClock.advanceTimeBy(2_000)
        stalled().assertIsDisplayed()
    }

    @Test
    fun `a wait that never ends still says so, until the frame lands`() {
        show()
        composeRule.mainClock.advanceTimeBy(FIRST_FRAME_SCRIM_TIMEOUT_MS + 1_000)
        stalled().assertIsDisplayed()
        // The card alone would sit on a black viewport.
        cover().assertIsDisplayed()
        render(true)
        composeRule.mainClock.advanceTimeBy(1_000)
        stalled().assertDoesNotExist()
        cover().assertDoesNotExist()
    }
}
