package io.github.sceneview.demo.ar

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.google.ar.core.Config
import com.google.ar.core.PlaybackStatus
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import com.google.ar.core.exceptions.DeadlineExceededException
import com.google.ar.core.exceptions.NotTrackingException
import com.google.ar.core.exceptions.NotYetAvailableException
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.arcore.ARSession
import io.github.sceneview.ar.arcore.configure
import io.github.sceneview.ar.arcore.depthImage
import io.github.sceneview.demo.demoPackage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Switches depth again and again on a session that replays the bundled recording.
 *
 * ARCore can kill the process when its depth mode changes while its `ms_depth` thread works on a
 * frame. It takes one unlucky moment, so one placement per run (the replay bench's Pool demo) hits
 * it about once in twenty runs. Here every replay switches up to forty times.
 *
 * A native crash takes the instrumentation down with it ("Process crashed"): there is nothing to
 * catch, and the test that was running is the culprit.
 *
 * Arguments: `-e depth_replays <n>` (default 3), `-e depth_switches <n>` per replay (default 40),
 * `-e depth_pause_ms <ms>` between two switches (default 1000: depth has to be running again) and
 * `-e depth_camera_off_ms <ms>` with the camera off before the change (default 1100). Run it on a
 * phone with the Depth API, or on the x86_64 replay bench.
 */
@RunWith(AndroidJUnit4::class)
class ARDepthSwitchTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val replays = argument("depth_replays", 3)
    private val switches = argument("depth_switches", 40)
    private val pauseMillis = argument("depth_pause_ms", 1_000).toLong()
    private val cameraOffMillis = argument("depth_camera_off_ms", 1_100).toLong()

    @Before
    fun setUp() {
        val device = UiDevice.getInstance(instrumentation)
        device.executeShellCommand("pm grant $demoPackage android.permission.CAMERA")
        device.wakeUp()
        device.executeShellCommand("wm dismiss-keyguard")
    }

    /** `ARSceneView(planeRenderer = anchor == null)`: SceneView must leave the running depth alone. */
    @Test
    fun hidingThePlaneMarks_leavesDepthOn() {
        val visible = mutableStateOf(true)
        var marked: ARSession? = null
        replay(
            content = { clip, onSession ->
                ARSceneView(
                    modifier = Modifier.fillMaxSize(),
                    playbackDataset = clip,
                    planeRenderer = visible.value,
                    onSessionCreated = onSession,
                )
            },
            switch = { on, session ->
                visible.value = on
                session
            },
            check = { on, session ->
                if (on) marked = session
                // A session created with the marks hidden has not asked for depth yet.
                if (marked === session) {
                    assertEquals("planeRenderer = $on", Config.DepthMode.AUTOMATIC, session.config.depthMode)
                }
            },
        )
    }

    /** The app's own `depthMode`: the session reads as the app set it, ARCore keeps its depth. */
    @Test
    fun typedDepthMode_switchesOnTheRunningSession() {
        val mode = mutableStateOf(Config.DepthMode.AUTOMATIC)
        var computing: ARSession? = null
        replay(
            content = { clip, onSession ->
                ARSceneView(
                    modifier = Modifier.fillMaxSize(),
                    playbackDataset = clip,
                    depthMode = mode.value,
                    onSessionCreated = onSession,
                )
            },
            switch = { on, session ->
                mode.value = if (on) Config.DepthMode.AUTOMATIC else Config.DepthMode.DISABLED
                session
            },
            check = { on, session ->
                val expected = if (on) Config.DepthMode.AUTOMATIC else Config.DepthMode.DISABLED
                assertEquals("depthMode", expected, session.config.depthMode)
                // Another change starts from that config, and must not reach ARCore's depth.
                session.configure {
                    it.planeFindingMode = if (on) {
                        Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL
                    } else {
                        Config.PlaneFindingMode.HORIZONTAL
                    }
                }
                assertEquals("depthMode after another change", expected, session.config.depthMode)
                when (session.computesDepth()) {
                    true -> computing = session
                    // A session created with depth off has none to keep.
                    false -> assertNotSame("ARCore lost its depth, on = $on", computing, session)
                    null -> Unit
                }
            },
        )
    }

    /**
     * From one depth mode to the other: raw depth comes with both, whichever ARCore runs. A session
     * that started with raw depth has no smoothed image, and says so with `null`.
     */
    @Test
    fun rawDepthMode_switchesOnTheRunningSession() {
        val mode = mutableStateOf(Config.DepthMode.RAW_DEPTH_ONLY)
        var automaticWithoutSmoothedDepth = false
        replay(
            start = { index ->
                mode.value = if (index % 2 == 0) Config.DepthMode.RAW_DEPTH_ONLY else Config.DepthMode.AUTOMATIC
            },
            content = { clip, onSession ->
                ARSceneView(
                    modifier = Modifier.fillMaxSize(),
                    playbackDataset = clip,
                    depthMode = mode.value,
                    onSessionCreated = onSession,
                )
            },
            switch = { on, session ->
                mode.value = if (on) Config.DepthMode.AUTOMATIC else Config.DepthMode.RAW_DEPTH_ONLY
                session
            },
            check = { on, session ->
                val expected = if (on) Config.DepthMode.AUTOMATIC else Config.DepthMode.RAW_DEPTH_ONLY
                assertEquals("depthMode", expected, session.config.depthMode)
                assertNotEquals("ARCore's raw depth, on = $on", false, session.computesDepth(raw = true))
                if (on && session.computesDepth() == false) {
                    automaticWithoutSmoothedDepth = true
                    assertNull(session.frame?.depthImage())
                }
            },
        )
        assertTrue("ARCore left raw depth for AUTOMATIC", automaticWithoutSmoothedDepth)
    }

    /** With the camera off long enough, depth really goes off in ARCore, and back on. */
    @Test
    fun longPause_takesDepthOff() {
        val seen = mutableSetOf<Boolean>()
        replay(
            content = { clip, onSession ->
                ARSceneView(
                    modifier = Modifier.fillMaxSize(),
                    playbackDataset = clip,
                    depthMode = Config.DepthMode.AUTOMATIC,
                    onSessionCreated = onSession,
                )
            },
            switch = { on, session ->
                session.configure {
                    it.depthMode = if (on) Config.DepthMode.AUTOMATIC else Config.DepthMode.DISABLED
                }
                session.pause()
                SystemClock.sleep(cameraOffMillis)
                session.resume()
                session
            },
            check = { on, session ->
                session.computesDepth()?.let {
                    assertEquals("ARCore's own depth", on, it)
                    seen += it
                }
            },
        )
        assertEquals("ARCore's depth was never seen both on and off", setOf(true, false), seen)
    }

    /** What ARCore itself does, whatever `session.config` reads. Null while it cannot tell. */
    private fun ARSession.computesDepth(raw: Boolean = false): Boolean? = try {
        frame?.run { if (raw) acquireRawDepthImage16Bits() else acquireDepthImage16Bits() }?.use { true }
    } catch (_: NotYetAvailableException) {
        true
    } catch (_: NotTrackingException) {
        null
    } catch (_: DeadlineExceededException) { // An IllegalStateException too: it must come first.
        null
    } catch (_: IllegalStateException) {
        false
    }

    private fun replay(
        content: @Composable (clip: File, onSession: (Session) -> Unit) -> Unit,
        switch: (on: Boolean, session: ARSession) -> Session,
        check: (on: Boolean, session: ARSession) -> Unit,
        start: (index: Int) -> Unit = {},
    ) {
        val clip = deployClip()
        val session = mutableStateOf<Session?>(null)
        val generation = mutableIntStateOf(0)
        val activity = instrumentation.startActivitySync(
            Intent(context, ComponentActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        ) as ComponentActivity
        try {
            onMain {
                start(0)
                activity.setContent {
                    key(generation.intValue) { content(clip) { session.value = it } }
                }
            }
            repeat(replays) { index ->
                val live = awaitTracking(session)
                assumeTrue("Needs the Depth API", live.isDepthModeSupported(Config.DepthMode.AUTOMATIC))
                var done = 0
                while (done < switches) {
                    // Past the end of the recording ARCore idles: a switch proves nothing there.
                    var playing = false
                    onMain { playing = live.playbackStatus == PlaybackStatus.OK }
                    if (!playing) break
                    val on = done % 2 == 1
                    onMain { switch(on, live) }
                    SystemClock.sleep(pauseMillis)
                    onMain { check(on, live) }
                    done++
                }
                Log.i(TAG, "replay ${index + 1}/$replays: $done switches while playing, alive")
                assertTrue("The recording ended before a single switch", done > 0)
                onMain {
                    session.value = null
                    start(index + 1)
                    generation.intValue++
                }
            }
        } finally {
            onMain { activity.finish() }
            instrumentation.waitForIdleSync()
            clip.delete()
        }
    }

    /** Depth only runs once ARCore tracks, a couple of seconds into the recording. */
    private fun awaitTracking(session: State<Session?>): ARSession {
        val deadline = SystemClock.uptimeMillis() + SESSION_TIMEOUT_MILLIS
        while (SystemClock.uptimeMillis() < deadline) {
            val live = session.value as? ARSession
            var tracking = false
            onMain {
                tracking = live?.frame?.camera?.trackingState == TrackingState.TRACKING
            }
            if (live != null && tracking) return live
            SystemClock.sleep(50)
        }
        throw AssertionError("The recording never tracked within $SESSION_TIMEOUT_MILLIS ms")
    }

    private fun deployClip(): File {
        val target = File(context.getExternalFilesDir("ar-recordings"), "depth-switch.mp4")
        context.assets.open("ar-recordings/$BUNDLED_RECORDING").use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
        assertTrue(target.length() > 0)
        return target
    }

    private fun onMain(block: () -> Unit) {
        var failure: Throwable? = null
        instrumentation.runOnMainSync { failure = runCatching(block).exceptionOrNull() }
        failure?.let { throw it }
    }

    private fun argument(name: String, default: Int): Int =
        InstrumentationRegistry.getArguments().getString(name)?.toIntOrNull() ?: default

    private companion object {
        const val TAG = "ARDepthSwitchTest"
        const val BUNDLED_RECORDING = "bundled-pixel9-sample.mp4"
        const val SESSION_TIMEOUT_MILLIS = 60_000L
    }
}
