package io.github.sceneview.demo

import android.content.Intent
import android.net.Uri
import androidx.activity.BackEventCompat
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleCallback
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.work.Configuration
import androidx.work.WorkManager
import io.github.sceneview.demo.demos.initialCosmosStop
import io.github.sceneview.demo.demos.internal.CosmosScene
import io.github.sceneview.demo.demos.internal.CosmosStop
import io.github.sceneview.demo.demos.internal.MeshyCaptureBand
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.demo.ui.LocalNavAnimatedScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = DemoApplication::class, sdk = [34], qualifiers = "en-rUS-w393dp-h851dp-port-notnight-440dpi")
class MainActivityDeepLinkTest {
    @get:Rule val rule = createEmptyComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<DemoApplication>()

    @Test(timeout = 60_000)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun backFromColdStarlight_neverExposesTheWindowBetweenFades() {
        launch(link("cosmos?tab=starlight"), animateNavigation = true) { scenario ->
            assertDemo(R.string.demo_cosmos_title)
            assertPhase(ColdCosmosReturn.OnCosmos)
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }

            // Cover the pop's setup frames, the 90 ms boundary and the full 200 ms fade-in.
            val colors = mutableSetOf<Int>()
            repeat(24) { frame ->
                rule.mainClock.advanceTimeByFrame()
                if (frame == 5) assertPhase(ColdCosmosReturn.Returning)
                val image = rule.onRoot().captureToImage().asAndroidBitmap()
                val pixel = image.getPixel(image.width / 8, image.height / 3)
                colors += pixel
                // Magenta behind the real NavHost distinguishes a gap from light Home content.
                val exposed = android.graphics.Color.red(pixel) > 160 &&
                    android.graphics.Color.blue(pixel) > 160 && android.graphics.Color.green(pixel) < 80
                assertFalse("Window exposed at frame $frame", exposed)
            }
            assertTrue("Expected intermediate fade colors", colors.size > 2)
            assertHomeReleased()
            rule.onNodeWithTag("home-scene-poster").assertIsDisplayed()
        }
    }

    @Test(timeout = 60_000)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun backWhileCosmosIsOpening_releasesTheBackgroundOnHome() {
        launch(link("cosmos"), animateNavigation = true) { scenario ->
            // Navigation can already have disposed Home before the 90 ms fade-out ends.
            rule.mainClock.advanceTimeBy(64)
            assertPhase(ColdCosmosReturn.Opening)
            rule.onNodeWithText(app.getString(R.string.ui_preview_placeholder)).assertExists()
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            assertHomeReleased()
        }
    }

    @Test(timeout = 60_000)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun predictiveBack_keepsTheBackgroundUntilThePreviewCommits() {
        fun event(progress: Float) = BackEventCompat(800f * progress, 600f, progress, BackEventCompat.EDGE_LEFT)
        launch(link("cosmos"), animateNavigation = true) { scenario ->
            assertDemo(R.string.demo_cosmos_title)
            val home = rule.onNodeWithTag("root-tab-Home", useUnmergedTree = true)
            home.assertDoesNotExist()
            scenario.onActivity { it.onBackPressedDispatcher.dispatchOnBackStarted(event(0f)) }
            for (progress in listOf(0.25f, 0.75f)) {
                scenario.onActivity { it.onBackPressedDispatcher.dispatchOnBackProgressed(event(progress)) }
                rule.mainClock.advanceTimeBy(64)
            }
            home.assertExists()
            assertPhase(ColdCosmosReturn.OnCosmos)
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            assertHomeReleased()
        }
    }

    /** The demo's Back button stays under the finger while its screen animates out. */
    @Test(timeout = 60_000)
    fun secondTapOnBackDuringTheTransition_staysOnHome() {
        launch(link("lighting"), animateNavigation = true) {
            assertDemo(R.string.demo_lighting_title)
            val back = rule.onNodeWithContentDescription(app.getString(R.string.scan_capture_back))
            back.performClick()
            rule.mainClock.advanceTimeBy(64)
            back.performClick()
            assertHome()
        }
    }

    @Test(timeout = 60_000)
    fun backFromStarlightThenRecreate_staysOnHome() {
        launch(link("cosmos?tab=starlight")) { scenario ->
            assertDemo(R.string.demo_cosmos_title)
            scenario.onActivity {
                // The preview skips the scene's one-shot tab read.
                assertEquals(CosmosStop(CosmosScene.Star), initialCosmosStop())
                it.onBackPressedDispatcher.onBackPressed()
            }
            assertHome()

            scenario.recreate()

            assertHome()
            assertNull(DemoSettings.initialTab)
        }
    }

    @Test(timeout = 60_000)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun recreateOnCosmos_restoresCosmosWithoutReplayingTheTab() {
        launch(link("cosmos?tab=starlight")) { scenario ->
            assertDemo(R.string.demo_cosmos_title)
            scenario.onActivity { assertEquals(CosmosStop(CosmosScene.Star), initialCosmosStop()) }

            scenario.recreate()

            assertDemo(R.string.demo_cosmos_title)
            assertPhase(ColdCosmosReturn.OnCosmos)
            assertNull(DemoSettings.initialTab)
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            assertHomeReleased()
        }
    }

    @Test(timeout = 60_000)
    fun newIntentAfterRecreation_opensTheNewLink() {
        // Lighting gives us a distinct first destination without AR or downloads.
        val original = link("lighting")
        launch(original) { scenario ->
            assertDemo(R.string.demo_lighting_title)
            scenario.recreate()
            assertDemo(R.string.demo_lighting_title)

            val next = link("cosmos")
            try {
                scenario.onActivity {
                    InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(it, next)
                    assertEquals(next.data, it.intent?.data)
                }
                assertDemo(R.string.demo_cosmos_title)
            } finally {
                // ActivityScenario filters lifecycle events by launch URI. After setIntent(next)
                // it ignores DESTROYED and close() waits on Robolectric's paused clock.
                scenario.onActivity { it.setIntent(original) }
            }
        }
    }

    @Test(timeout = 60_000)
    fun demoExtraOnColdStart_opensCosmos() {
        launch(Intent(app, MainActivity::class.java).putExtra("demo", "cosmos")) {
            assertDemo(R.string.demo_cosmos_title)
        }
    }

    @Test(timeout = 60_000)
    fun relaunchFromRecentsWithoutSavedState_ignoresTheOldLink() {
        launch(link("cosmos?tab=starlight").addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)) {
            assertHome()
            assertNull(DemoSettings.initialTab)
        }
    }

    @Test(timeout = 60_000)
    fun relaunchFromRecents_doesNotRearmMeshyCapture() {
        val intent = link("meshy-voyage?capture=1&captureFrame=0.1-0.8")
            .addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        // The previous capture can still be in memory when the task is reopened.
        DemoSettings.meshyCapture = true
        DemoSettings.meshyCaptureBand = MeshyCaptureBand(0.1, 0.8)
        launch(intent) {
            assertHome()
            assertFalse(DemoSettings.meshyCapture)
            assertNull(DemoSettings.meshyCaptureBand)
        }
    }

    @Test(timeout = 60_000)
    fun recreateBeforeFirstNavigation_deliversThePendingLink() {
        launch(link("cosmos?tab=starlight"), deferNavigation = true) { scenario ->
            scenario.onActivity { assertEquals("cosmos", it.pendingDemoIdFlow.value) }

            scenario.recreate()

            assertDemo(R.string.demo_cosmos_title)
            scenario.onActivity {
                assertNull(it.pendingDemoIdFlow.value)
                assertEquals(CosmosStop(CosmosScene.Star), initialCosmosStop())
            }
        }
    }

    @Test(timeout = 60_000)
    fun recreatingDuringMeshyCaptureKeepsPrivateReplay() {
        assumeTrue(BuildConfig.DEBUG)
        val dir = app.filesDir.resolve("ar-recordings").apply { mkdirs() }
        val recording = File.createTempFile("capture", ".mp4", dir).canonicalFile
        try {
            val intent = link("meshy-voyage?capture=1&captureFrame=0.1-0.8")
                .putExtra("ar_playback_file", recording.path)
            launch(intent) { scenario ->
                assertDemo(R.string.demo_meshy_voyage_title)
                assertEquals(recording, DemoSettings.arSessionProbe?.playbackDataset)
                // Drop process-local settings to make sure the intent restores them.
                scenario.onActivity { clearCaptureSettings() }

                scenario.recreate()

                assertDemo(R.string.demo_meshy_voyage_title)
                assertTrue(DemoSettings.meshyCapture)
                assertEquals(recording, DemoSettings.arSessionProbe?.playbackDataset)
                assertEquals(MeshyCaptureBand(0.1, 0.8), DemoSettings.meshyCaptureBand)
            }
        } finally {
            recording.delete()
        }
    }

    private fun link(path: String) = Intent(Intent.ACTION_VIEW, Uri.parse("sceneview://demo/$path"))
        .setClass(app, MainActivity::class.java)

    private fun assertDemo(title: Int) {
        advanceNavigation()
        rule.onNodeWithText(app.getString(title)).assertIsDisplayed()
        rule.onNodeWithText(app.getString(R.string.ui_preview_placeholder)).assertIsDisplayed()
    }

    private fun assertHome() {
        advanceNavigation()
        rule.onNodeWithTag("root-tab-Home").assertIsSelected()
        rule.onNodeWithText(app.getString(R.string.ui_preview_placeholder)).assertDoesNotExist()
    }

    private fun assertPhase(phase: ColdCosmosReturn) {
        rule.onNodeWithTag("cosmos-return-$phase").assertExists()
    }

    private fun assertHomeReleased() {
        assertHome()
        // Android draws outside the test clock. A draw can schedule recomposition beyond
        // the very next frame, so give both clocks a turn before checking the root tag.
        val finished = rule.onAllNodesWithTag("cosmos-return-${ColdCosmosReturn.Finished}")
        for (step in 1..20) {
            rule.onRoot().captureToImage()
            rule.mainClock.advanceTimeBy(100, ignoreFrameDuration = true)
            if (finished.fetchSemanticsNodes().isNotEmpty()) break
        }
        assertPhase(ColdCosmosReturn.Finished)
    }

    private fun advanceNavigation() {
        // Inspection mode snaps transitions. Give the flow collector, NavHost and layout a
        // bounded set of frames even if a preview starts requesting frames continuously.
        rule.mainClock.advanceTimeBy(500)
    }

    private fun launch(
        intent: Intent,
        deferNavigation: Boolean = false,
        animateNavigation: Boolean = false,
        check: (ActivityScenario<MainActivity>) -> Unit,
    ) {
        if (runCatching { WorkManager.getInstance(app) }.isFailure) {
            WorkManager.initialize(app, Configuration.Builder().build())
        }
        intent.putExtra("telemetry_consent", "denied")
        rule.mainClock.autoAdvance = false

        // Keep the real NavHost but replace scenes before composition so the JVM never loads JNI.
        var skipNavHost = deferNavigation
        val monitor = ActivityLifecycleMonitorRegistry.getInstance()
        val callback = ActivityLifecycleCallback { activity, stage ->
            if (activity is MainActivity && stage == Stage.CREATED) {
                val skip = skipNavHost
                skipNavHost = false
                activity.setContent {
                    if (!skip) {
                        // Keep JNI disabled inside destinations even when the NavHost runs its fades.
                        CompositionLocalProvider(LocalInspectionMode providesComputed {
                            !animateNavigation || LocalNavAnimatedScope.currentValue != null
                        }) {
                            SceneViewDemoTheme(dynamicColor = false) {
                                Box(if (animateNavigation) Modifier.background(Color.Magenta) else Modifier) {
                                    SceneViewDemoApp(activity)
                                }
                            }
                        }
                    }
                }
            }
        }
        monitor.addLifecycleCallback(callback)
        try {
            ActivityScenario.launch<MainActivity>(intent).use(check)
        } finally {
            monitor.removeLifecycleCallback(callback)
            DemoSettings.initialTab = null
            clearCaptureSettings()
        }
    }

    private fun clearCaptureSettings() {
        DemoSettings.meshyCapture = false
        DemoSettings.meshyCaptureBand = null
        DemoSettings.arReplayProbe = null
        DemoSettings.arSessionProbe = null
    }
}
