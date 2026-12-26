package io.github.sceneview.demo.demos

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import com.google.ar.core.CameraConfig
import com.google.ar.core.PlaybackStatus
import com.google.ar.core.RecordingConfig
import com.google.ar.core.RecordingStatus
import com.google.ar.core.Session
import io.github.sceneview.ar.recording.ARRecorder
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.demos.internal.recordingContentsOf
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Leaving the app while [ARRecordPlaybackDemo] records brings the user back to the saved take. */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34],
    qualifiers = "w411dp-h891dp-xhdpi",
    // ARCore's native methods become no-ops: RecordingConfig and Track are real objects here.
    instrumentedPackages = ["com.google.ar.core"],
)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ARRecordPlaybackPauseTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val folder = TemporaryFolder()

    @Before
    fun setUp() = resetSettings()

    @After
    fun tearDown() = resetSettings()

    @Test
    fun leavingTheAppEndsTheTakeAndShowsItOnReturn() {
        val session = RecordableSession()
        val library = RecordingLibrary { file ->
            RecordingDetails(
                durationMillis = 12_000L,
                sizeBytes = file.length(),
                thumbnail = null,
                contents = recordingContentsOf(listOf("video/avc")),
                placementCount = null,
            )
        }
        lateinit var take: TakeState
        composeRule.setContent {
            SceneViewDemoTheme(darkTheme = false) {
                ARRecordPlaybackScreen(
                    onBack = {},
                    recordingsDir = folder.root,
                    loadBundledRecordings = false,
                    library = library,
                ) { current, _, _ ->
                    LaunchedEffect(current) {
                        take = current
                        current.arSession = session
                        current.cameraReady = true
                        current.isTracking = true
                        current.recorder.recordFrame(session)
                    }
                    Box(Modifier.fillMaxSize())
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(AR_REC_SHUTTER_TAG).performClick()
        composeRule.runOnIdle {
            assertEquals(take.recorder.errorMessage, ARRecorder.State.RECORDING, take.recorder.state)
            requireNotNull(take.recordingFile).writeBytes(ByteArray(32))
        }

        composeRule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        assertEquals(1, session.stops)
        assertEquals(ARRecorder.State.IDLE, take.recorder.state)

        composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(AR_REC_SAVED_CARD_TAG).assertIsDisplayed()
        composeRule.onNodeWithTag(AR_REC_SHUTTER_TAG).assertDoesNotExist()
    }

    private fun resetSettings() {
        DemoSettings.qaMode = false
        DemoSettings.qaDemoState = null
        DemoSettings.arPendingPlaybackFile = null
    }

    private class RecordableSession : Session() {
        private var status = RecordingStatus.NONE
        var stops = 0
            private set

        override fun getPlaybackStatus(): PlaybackStatus = PlaybackStatus.NONE
        override fun getRecordingStatus(): RecordingStatus = status

        // The demo reads the sensor orientation of this camera, and does without it.
        override fun getCameraConfig(): CameraConfig = throw IllegalStateException("no camera on the JVM")

        override fun startRecording(config: RecordingConfig?) {
            status = RecordingStatus.OK
        }

        override fun stopRecording() {
            status = RecordingStatus.NONE
            stops++
        }
    }
}
