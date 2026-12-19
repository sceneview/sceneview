package io.github.sceneview.demo.demos

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class RerunImportCaptureTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `a tap cannot start a capture while the file is opening`() {
        val opening = mutableStateOf(true)
        var starts = 0
        compose.setContent {
            SceneViewDemoTheme {
                RerunLandingScreen(
                    onBack = {},
                    state = RerunLandingState(emptyList(), null, openingFile = opening.value),
                    actions = RerunLandingActions({ starts++ }, {}, {}, {}, {}, {}, {}),
                )
            }
        }

        compose.onNodeWithTag(OPENING_TAG).assertExists()
        val record = compose.onNodeWithTag(RECORD_ROOM_TAG)
        record.performTouchInput { click() }
        compose.runOnIdle { assertEquals(0, starts) }
        record.assertIsNotEnabled()

        // A failed import stays on the landing. The next tap must work.
        compose.runOnIdle { opening.value = false }
        compose.onNodeWithTag(OPENING_TAG).assertDoesNotExist()
        record.assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(1, starts) }
    }
}
