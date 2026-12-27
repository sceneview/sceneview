package io.github.sceneview.demo.demos

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import io.github.sceneview.demo.DemoScaffoldTestTags
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demos.internal.recordingContentsOf
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Verifies that during MP4 replay in [ARRecordPlaybackDemo], the top-left Back arrow and Android
 * system Back follow the same two-step ladder: first close the active playback to return to the
 * recordings gallery, then leave the demo from the gallery (UX audit U11).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ARRecordPlaybackBackNavigationTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var recordingsDir: File
    private lateinit var firstRecording: File
    private var demoExitedCount = 0

    @Before
    fun setUp() {
        DemoSettings.qaMode = false
        DemoSettings.qaDemoState = null
        DemoSettings.arPendingPlaybackFile = null
        demoExitedCount = 0
        recordingsDir = folder.newFolder("ar-recordings")
        File(recordingsDir, "ar-2026-12-17-120000.mp4").apply {
            writeBytes(ByteArray(32))
            setLastModified(1_000L)
        }
        firstRecording = File(recordingsDir, "ar-2026-12-17-120500.mp4").apply {
            writeBytes(ByteArray(32))
            setLastModified(2_000L)
        }
    }

    @After
    fun tearDown() {
        DemoSettings.qaMode = false
        DemoSettings.qaDemoState = null
        DemoSettings.arPendingPlaybackFile = null
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land-xhdpi")
    fun recordingsStayBesideTheLandscapeDock() {
        setContentAndOpenDemo()
        openGallery()
        val dock = composeRule.onNodeWithTag(DemoScaffoldTestTags.DOCK).fetchSemanticsNode().boundsInRoot
        val first = composeRule.onAllNodesWithTag(AR_REC_ROW_TAG)[0].assertIsDisplayed().fetchSemanticsNode()
        assertTrue(first.boundsInRoot.right <= dock.left)
    }

    @Test
    fun topLeftBackArrowDuringPlayback_returnsToGalleryFirst_thenLeavesDemo() {
        setContentAndOpenDemo()
        openFirstRecordingFromGallery()

        composeRule.onNodeWithContentDescription(backButtonLabel()).performClick()
        composeRule.waitForIdle()

        assertEquals("Top-left Back during replay must close playback, not leave the demo", 0, demoExitedCount)
        composeRule.onNodeWithTag(AR_REC_GALLERY_TAG).assertIsDisplayed()
        composeRule.onNodeWithTag(REPLAY_SCENE_TAG).assertDoesNotExist()
        composeRule.onNodeWithText(HOME_LABEL).assertDoesNotExist()

        composeRule.onNodeWithContentDescription(backButtonLabel()).performClick()
        composeRule.waitForIdle()

        assertEquals("Top-left Back from the gallery must leave the demo", 1, demoExitedCount)
        composeRule.onNodeWithText(HOME_LABEL).assertIsDisplayed()
        composeRule.onNodeWithTag(AR_REC_GALLERY_TAG).assertDoesNotExist()
    }

    @Test
    fun systemBackDuringPlayback_returnsToGalleryFirst_thenLeavesDemo() {
        setContentAndOpenDemo()
        openFirstRecordingFromGallery()

        dispatchSystemBack()

        assertEquals("System Back during replay must close playback, not leave the demo", 0, demoExitedCount)
        composeRule.onNodeWithTag(AR_REC_GALLERY_TAG).assertIsDisplayed()
        composeRule.onNodeWithTag(REPLAY_SCENE_TAG).assertDoesNotExist()
        composeRule.onNodeWithText(HOME_LABEL).assertDoesNotExist()

        dispatchSystemBack()

        composeRule.onNodeWithText(HOME_LABEL).assertIsDisplayed()
        composeRule.onNodeWithTag(AR_REC_GALLERY_TAG).assertDoesNotExist()
    }

    @Test
    fun topLeftBackArrowDuringPendingPlaybackFile_returnsToGalleryFirst_thenLeavesDemo() {
        DemoSettings.arPendingPlaybackFile = firstRecording.absolutePath
        setContentAndOpenDemo()

        composeRule.onNodeWithTag(REPLAY_SCENE_TAG).assertIsDisplayed()
        composeRule.onNodeWithTag(AR_REC_GALLERY_TAG).assertDoesNotExist()

        composeRule.onNodeWithContentDescription(backButtonLabel()).performClick()
        composeRule.waitForIdle()

        assertEquals("Top-left Back during direct replay must return to the gallery", 0, demoExitedCount)
        composeRule.onNodeWithTag(AR_REC_GALLERY_TAG).assertIsDisplayed()
        composeRule.onNodeWithTag(REPLAY_SCENE_TAG).assertDoesNotExist()

        composeRule.onNodeWithContentDescription(backButtonLabel()).performClick()
        composeRule.waitForIdle()

        assertEquals("Top-left Back from the gallery must leave the demo", 1, demoExitedCount)
        composeRule.onNodeWithText(HOME_LABEL).assertIsDisplayed()
    }

    @Test
    fun systemBackDuringPlayback_closesSettingsSheetBeforePlayback() {
        setContentAndOpenDemo()
        openFirstRecordingFromGallery()

        composeRule.onNodeWithTag(DemoScaffoldTestTags.SETTINGS_FAB).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(DemoScaffoldTestTags.SETTINGS_CLOSE).assertIsDisplayed()

        dispatchSystemBack()

        composeRule.onNodeWithTag(DemoScaffoldTestTags.SETTINGS_FAB).assertIsDisplayed()
        composeRule.onNodeWithTag(REPLAY_SCENE_TAG).assertIsDisplayed()
        composeRule.onNodeWithTag(AR_REC_GALLERY_TAG).assertDoesNotExist()
        assertEquals(0, demoExitedCount)

        dispatchSystemBack()

        composeRule.onNodeWithTag(AR_REC_GALLERY_TAG).assertIsDisplayed()
        composeRule.onNodeWithTag(REPLAY_SCENE_TAG).assertDoesNotExist()
        assertEquals(0, demoExitedCount)
    }

    @Test
    fun topLeftBackArrowOnRecordStep_leavesDemoDirectly() {
        setContentAndOpenDemo()

        composeRule.onNodeWithTag(CAMERA_SCENE_TAG).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(backButtonLabel()).performClick()
        composeRule.waitForIdle()

        assertEquals("Top-left Back on Record step must leave the demo", 1, demoExitedCount)
        composeRule.onNodeWithText(HOME_LABEL).assertIsDisplayed()
    }

    private fun setContentAndOpenDemo() {
        val fakeLibrary = RecordingLibrary { file ->
            RecordingDetails(
                durationMillis = 12_000L,
                sizeBytes = file.length(),
                thumbnail = null,
                contents = recordingContentsOf(listOf("video/avc", "application/arcore-accel")),
                placementCount = null,
            )
        }
        composeRule.setContent {
            SceneViewDemoTheme(darkTheme = false) {
                val navController = rememberNavController()
                LaunchedEffect(Unit) { navController.navigate(DEMO_ROUTE) }
                NavHost(navController = navController, startDestination = HOME_ROUTE) {
                    composable(HOME_ROUTE) { Text(HOME_LABEL) }
                    composable(DEMO_ROUTE) {
                        ARRecordPlaybackScreen(
                            onBack = {
                                demoExitedCount++
                                navController.popBackStack()
                            },
                            recordingsDir = recordingsDir,
                            loadBundledRecordings = false,
                            library = fakeLibrary,
                        ) { _, replayFile, _ ->
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .testTag(if (replayFile != null) REPLAY_SCENE_TAG else CAMERA_SCENE_TAG),
                            )
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun openGallery() {
        val recordingsLabel: String = RuntimeEnvironment.getApplication().getString(R.string.ar_rec_step_recordings)
        composeRule.onNodeWithText(recordingsLabel).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(AR_REC_GALLERY_TAG).assertIsDisplayed()
    }

    private fun openFirstRecordingFromGallery() {
        openGallery()
        composeRule.onAllNodesWithTag(AR_REC_ROW_TAG).assertCountEquals(2)
        composeRule.onAllNodesWithTag(AR_REC_ROW_TAG)[0].performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(REPLAY_SCENE_TAG).assertIsDisplayed()
        composeRule.onNodeWithTag(AR_REC_GALLERY_TAG).assertDoesNotExist()
    }

    private fun dispatchSystemBack() {
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
    }

    private fun backButtonLabel(): String =
        RuntimeEnvironment.getApplication().getString(R.string.cd_back_button)

    private companion object {
        const val HOME_ROUTE = "list"
        const val DEMO_ROUTE = "demo/ar-record-playback"
        const val HOME_LABEL = "Home"
        const val CAMERA_SCENE_TAG = "ar_rec_camera_scene_probe"
        const val REPLAY_SCENE_TAG = "ar_rec_replay_scene_probe"
    }
}
