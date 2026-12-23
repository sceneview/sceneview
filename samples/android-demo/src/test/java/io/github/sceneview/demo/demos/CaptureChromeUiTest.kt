package io.github.sceneview.demo.demos
import io.github.sceneview.demo.demos.internal.englishCaptureCopy
import io.github.sceneview.demo.demos.internal.englishScanScopeCopy
import io.github.sceneview.demo.demos.internal.englishScanCopy


import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import android.content.Context
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demos.internal.CaptureChrome
import io.github.sceneview.demo.demos.internal.ScanCopy
import io.github.sceneview.demo.demos.internal.ScanInstruction
import io.github.sceneview.demo.demos.internal.ScanScope
import io.github.sceneview.demo.demos.internal.ScanScopeCopy
import io.github.sceneview.demo.demos.internal.ScanStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The capture screen's top and bottom on the device: one pill (a red dot while recording, duration ·
 * floor area), one instruction line, and a recorder — the camera window, the red stop shutter and
 * Pause (with Next room for a whole home) — and no review step or breadcrumb.
 * The review card, no longer part of the capture, still builds a model instead of "saving".
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CaptureChromeUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun text(id: Int): String =
        ApplicationProvider.getApplicationContext<Context>().getString(id)

    @Test
    fun `the capture's bottom is one instruction and a recorder, nothing else`() {
        var paused = 0
        composeRule.setContent {
            ScanControls(instruction = ScanInstruction.Sweep, doneEnabled = true, onFinish = {}, onTogglePause = { paused++ })
        }
        composeRule.onNodeWithText(text(R.string.scan_capture_sweep)).assertIsDisplayed()
        composeRule.onNodeWithTag(SCAN_FINISH_TAG).assertIsDisplayed()
        composeRule.onNodeWithTag(AR_REC_SHUTTER_TAG).assertIsEnabled()
        composeRule.onNodeWithTag(SCAN_CAMERA_WINDOW_TAG).assertIsDisplayed()
        composeRule.onNodeWithTag(SCAN_PAUSE_TAG).assertIsDisplayed().performClick()
        assertEquals(1, paused)
        composeRule.onNodeWithTag(SCAN_NEXT_ROOM_TAG).assertDoesNotExist()
        // No review step or breadcrumb any more (Thomas, 2026-11-13).
        composeRule.onNodeWithText(englishCaptureCopy.STOP_AND_REVIEW).assertDoesNotExist()
        for (step in ScanStep.entries) composeRule.onNodeWithText(text(step.label)).assertDoesNotExist()
    }

    @Test
    fun `with nothing to say there is no instruction line, and Done waits for a capture`() {
        composeRule.setContent {
            ScanControls(instruction = null, doneEnabled = false, onFinish = {})
        }
        // The red stop shutter waits for a capture.
        composeRule.onNodeWithTag(AR_REC_SHUTTER_TAG).assertIsNotEnabled()
        for (id in listOf(R.string.scan_capture_sweep, R.string.scan_capture_slower, R.string.scan_capture_go_back)) {
            composeRule.onNodeWithText(text(id)).assertDoesNotExist()
        }
    }

    @Test
    fun `a phone without raw depth says so under what to do`() {
        // Codex's review of u30: the explanation could never show, the line always had an instruction.
        composeRule.setContent {
            ScanControls(instruction = ScanInstruction.Sweep, doneEnabled = true, onFinish = {}, limitedDepth = true)
        }
        composeRule.onNodeWithText(text(R.string.scan_capture_sweep), useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag(SCAN_NOTE_TAG, useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.scan_capture_photos_only), useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `the red button's ring is the turn made so far`() {
        composeRule.setContent {
            ScanControls(instruction = ScanInstruction.KeepGoing, doneEnabled = true, onFinish = {}, progress = 0.5f)
        }
        // The line names the circle, and the circle is the shutter's own gauge.
        composeRule.onNodeWithText(text(R.string.scan_capture_keep_going)).assertIsDisplayed()
        composeRule.onNodeWithTag(AR_REC_SHUTTER_TAG).assert(
            SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo(0.5f, 0f..1f)),
        )
        composeRule.onNodeWithContentDescription(text(R.string.scan_capture_finish)).assertIsEnabled()
    }

    @Test
    fun `a scan with no way round has a plain ring and asks whether it has everything`() {
        composeRule.setContent {
            ScanControls(
                instruction = ScanInstruction.WhenReady, doneEnabled = true, onFinish = {},
                scope = ScanScope.Area,
            )
        }
        composeRule.onNodeWithText(text(R.string.scan_capture_when_ready_outdoor)).assertIsDisplayed()
        composeRule.onNodeWithTag(AR_REC_SHUTTER_TAG).assert(
            SemanticsMatcher.keyNotDefined(SemanticsProperties.ProgressBarRangeInfo),
        )
    }

    @Test
    fun `an object left for the room is told to stay on it, in its own words`() {
        composeRule.setContent {
            ScanControls(
                instruction = ScanInstruction.StayPut, doneEnabled = true, onFinish = {},
                scope = ScanScope.Object,
            )
        }
        composeRule.onNodeWithText(text(R.string.scan_capture_stay_object)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.scan_capture_stay_space)).assertDoesNotExist()
    }

    @Test
    fun `a scan that is complete names the circle and the red button`() {
        composeRule.setContent {
            ScanControls(instruction = ScanInstruction.Complete, doneEnabled = true, onFinish = {})
        }
        composeRule.onNodeWithText("The circle is full. Tap the red button to finish").assertIsDisplayed()
    }

    @Test
    fun `an object that cannot be walked round asks in its own words`() {
        composeRule.setContent {
            ScanControls(
                instruction = ScanInstruction.WhenReady, doneEnabled = true, onFinish = {},
                scope = ScanScope.Object, progress = 0.25f,
            )
        }
        composeRule.onNodeWithText(text(R.string.scan_capture_when_ready_object)).assertIsDisplayed()
    }

    @Test
    fun `a space is told what to film inside, with a plain ring`() {
        var instruction by mutableStateOf(ScanInstruction.Sweep)
        composeRule.setContent {
            ScanControls(instruction = instruction, doneEnabled = true, onFinish = {}, scope = ScanScope.Space)
        }
        composeRule.onNodeWithText(text(R.string.scan_capture_sweep_space)).assertIsDisplayed()
        composeRule.onNodeWithTag(AR_REC_SHUTTER_TAG).assert(
            SemanticsMatcher.keyNotDefined(SemanticsProperties.ProgressBarRangeInfo),
        )
        instruction = ScanInstruction.KeepGoing
        composeRule.onNodeWithText(text(R.string.scan_capture_keep_going_space)).assertIsDisplayed()
        // One face at a time, each with the move that films it.
        instruction = ScanInstruction.FaceBack
        composeRule.onNodeWithText(text(R.string.scan_capture_face_back)).assertIsDisplayed()
        instruction = ScanInstruction.FaceBottom
        composeRule.onNodeWithText(text(R.string.scan_capture_face_bottom)).assertIsDisplayed()
        instruction = ScanInstruction.FaceLeft
        composeRule.onNodeWithText(text(R.string.scan_capture_face_left)).assertIsDisplayed()
        instruction = ScanInstruction.FaceRight
        composeRule.onNodeWithText(text(R.string.scan_capture_face_right)).assertIsDisplayed()
        instruction = ScanInstruction.FaceTop
        composeRule.onNodeWithText(text(R.string.scan_capture_face_top)).assertIsDisplayed()
        instruction = ScanInstruction.WhenReady
        composeRule.onNodeWithText(text(R.string.scan_capture_when_ready_space)).assertIsDisplayed()
        // Walked off: the line says where to stand, and which choice a room is.
        instruction = ScanInstruction.StayPut
        composeRule.onNodeWithText(text(R.string.scan_capture_stay_space)).assertIsDisplayed()
    }

    @Test
    fun `a phone with raw depth has one line only`() {
        composeRule.setContent {
            ScanControls(instruction = ScanInstruction.Sweep, doneEnabled = true, onFinish = {})
        }
        composeRule.onNodeWithTag(SCAN_NOTE_TAG, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun `a scan stuck off its pose names the red button and the way back`() {
        composeRule.setContent {
            ScanControls(instruction = ScanInstruction.Stuck, doneEnabled = true, onFinish = {})
        }
        composeRule.onNodeWithText(text(R.string.scan_capture_stuck), useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag(AR_REC_SHUTTER_TAG).assertIsEnabled()
    }

    @Test
    fun `a scan that measures nothing says so, whole`() {
        composeRule.setContent {
            ScanControls(instruction = ScanInstruction.NoDepth, doneEnabled = true, onFinish = {})
        }
        composeRule.onNodeWithText(text(R.string.scan_capture_no_depth), useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `a whole home offers Next room beside Done`() {
        var next = 0
        composeRule.setContent {
            ScanControls(instruction = null, doneEnabled = true, onFinish = {}, onNextRoom = { next++ })
        }
        composeRule.onNodeWithTag(SCAN_NEXT_ROOM_TAG).assertIsDisplayed().performClick()
        composeRule.onNodeWithTag(SCAN_FINISH_TAG).assertIsDisplayed()
        assertEquals(1, next)
    }

    @Test
    fun `a home waits for Start between rooms and can finish without an empty scan`() {
        var started = false
        var finished = false
        composeRule.setContent {
            ScanControls(instruction = null, doneEnabled = false,
                onFinish = { finished = true }, onResumeRoom = { started = true })
        }
        composeRule.onNodeWithTag("scan_start_next_room").assertIsEnabled().performClick()
        composeRule.onNodeWithText("Finish").assertIsEnabled().performClick()
        composeRule.onNodeWithTag(SCAN_FINISH_TAG).assertDoesNotExist()
        assertTrue(started)
        assertTrue(finished)
    }

    @Test
    fun `review builds the model, it does not save a scan`() {
        composeRule.setContent {
            ScanReviewCard(empty = false, figures = "1 200 points · 0:42", onKeepScanning = {}, onSave = {})
        }
        composeRule.onNodeWithText(englishCaptureCopy.BUILD_MODEL).assertIsDisplayed()
        composeRule.onNodeWithText(englishCaptureCopy.REVIEW_DETAIL).assertIsDisplayed()
        composeRule.onNodeWithText(englishScanCopy.SAVE_SCAN).assertDoesNotExist()
        composeRule.onNodeWithTag(SCAN_STEPS_TAG)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, englishCaptureCopy.stepDescription(ScanStep.Review)))
    }

    @Test
    fun `a room whose walls are closed over a hatched floor is not shown complete`() {
        composeRule.setContent {
            ScanRoomGauge(share = CaptureChrome.share(1f, wallsDone = true, floorShare = 0.3f), complete = false)
        }
        val said = composeRule.onNodeWithTag(SCAN_ROOM_GAUGE_TAG).fetchSemanticsNode()
            .config[SemanticsProperties.StateDescription]
        assertTrue(said, !said.contains("100"))
    }

    @Test
    fun `paused, the line says nothing is captured and Pause turns to Resume`() {
        composeRule.setContent {
            ScanControls(instruction = ScanInstruction.KeepGoing, doneEnabled = true, onFinish = {}, paused = true, onTogglePause = {})
        }
        composeRule.onNodeWithText(text(R.string.scan_capture_paused)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.scan_capture_keep_going)).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(text(R.string.scan_capture_resume)).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-rGB")
    fun `the top is one pill, a red dot while recording, duration and floor area`() {
        composeRule.setContent { ScanHud(seconds = 23f, floorSquareMetres = 14f, recording = true) }
        composeRule.onNodeWithTag(SCAN_REC_DOT_TAG).assertIsDisplayed()
        composeRule.onNodeWithTag(SCAN_HUD_TAG).assertIsDisplayed()
        composeRule.onNodeWithText("0:23 · 14 m² scanned").assertIsDisplayed()
        composeRule.onNodeWithText(englishScanCopy.PAUSED, substring = true).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "en-rUS")
    fun `the recording pill shows the floor area in square feet in US English`() {
        composeRule.setContent { ScanHud(seconds = 23f, floorSquareMetres = 14f, recording = true) }
        composeRule.onNodeWithText("0:23 · 151 ft² scanned").assertIsDisplayed()
    }

    @Test
    fun `a cupboard's pill says its name and its time, no floor area`() {
        composeRule.setContent {
            ScanHud(seconds = 41f, floorSquareMetres = null, label = englishScanScopeCopy.label(ScanScope.Space, 1), recording = true)
        }
        composeRule.onNodeWithText("Cupboard or shelf · 0:41").assertIsDisplayed()
        composeRule.onNodeWithText("scanned", substring = true).assertDoesNotExist()
    }
}
