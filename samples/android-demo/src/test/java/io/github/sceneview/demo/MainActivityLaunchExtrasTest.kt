package io.github.sceneview.demo

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * #5810: launch extras (`cameraDistance`, `arPendingPlaybackFile`, `qaMode`) are consumed once
 * when the launch link is routed and must not be re-applied on activity recreation or Recents
 * relaunch.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MainActivityLaunchExtrasTest {

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        if (runCatching { WorkManager.getInstance(context) }.isFailure) {
            WorkManager.initialize(context, Configuration.Builder().build())
        }
        resetSettings()
    }

    @After
    fun tearDown() {
        resetSettings()
    }

    private fun resetSettings() {
        DemoSettings.qaMode = false
        DemoSettings.qaMotion = false
        DemoSettings.qaCleanHomeFrame = false
        DemoSettings.qaBackdrop = null
        DemoSettings.qaDemoState = null
        DemoSettings.arPendingPlaybackFile = null
        DemoSettings.cameraDistance = null
    }

    @Test
    fun recreationAfterConsumedLaunchDoesNotReapplyStaleExtras() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val playbackFile = java.io.File(context.getExternalFilesDir(null), "clip.mp4")
        val launchIntent = Intent(Intent.ACTION_VIEW, Uri.parse("sceneview://demo/model-viewer?cameraDistance=2.5"))
            .putExtra("qa_mode", true)
            .putExtra("ar_playback_file", playbackFile.absolutePath)

        val controller = Robolectric.buildActivity(MainActivity::class.java, launchIntent).create()
        val first = controller.get()
        assertTrue("Fresh launch must apply qaMode", DemoSettings.qaMode)
        assertEquals(2.5f, DemoSettings.cameraDistance ?: 0f, 0.001f)
        assertEquals(playbackFile.absolutePath, DemoSettings.arPendingPlaybackFile)

        // Simulate the user navigating away / consuming the one-shot extras and disabling QA mode.
        first.consumePendingDemo()
        DemoSettings.qaMode = false
        DemoSettings.cameraDistance = null
        DemoSettings.arPendingPlaybackFile = null

        val savedState = Bundle()
        controller.saveInstanceState(savedState)

        // Recreate with the original intent and saved state: stale extras must NOT come back.
        Robolectric.buildActivity(MainActivity::class.java, launchIntent).create(savedState).get()
        assertFalse("Recreation must not re-enable consumed qaMode", DemoSettings.qaMode)
        assertNull("Recreation must not re-apply stale cameraDistance", DemoSettings.cameraDistance)
        assertNull("Recreation must not re-apply stale arPendingPlaybackFile", DemoSettings.arPendingPlaybackFile)
    }

    @Test
    fun relaunchFromRecentsClearsStaleExtrasAndIgnoresOldIntent() {
        val launchIntent = Intent(Intent.ACTION_VIEW, Uri.parse("sceneview://demo/model-viewer?cameraDistance=3.0"))
            .putExtra("qa_mode", true)
            .addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)

        // Even if a prior task left settings populated in the same process, Recents must clear them.
        DemoSettings.qaMode = true
        DemoSettings.cameraDistance = 1.8f

        Robolectric.buildActivity(MainActivity::class.java, launchIntent).create().get()
        assertFalse("Recents relaunch must clear stale qaMode", DemoSettings.qaMode)
        assertNull("Recents relaunch must clear stale cameraDistance", DemoSettings.cameraDistance)
        assertNull("Recents relaunch must clear stale arPendingPlaybackFile", DemoSettings.arPendingPlaybackFile)
    }
}
