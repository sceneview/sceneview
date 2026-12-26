package io.github.sceneview.ar.recording

import android.content.Context
import android.hardware.display.DisplayManager
import android.util.Size
import android.view.Display
import android.view.WindowManager
import io.github.sceneview.ar.ARCore
import io.github.sceneview.ar.ARCoreAvailability
import io.github.sceneview.ar.arcore.ARSession
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import java.io.File

/**
 * The recorder pauses the camera to change its resolution, and ARCore refuses to resume it while
 * the app holds a camera image. The render loop of `ARSceneView` has to bring the picture back:
 * [ARCore], [ARSession] and [ARRecorder] run for real here, over fake natives.
 */
@RunWith(RobolectricTestRunner::class)
@Config(
    manifest = Config.NONE,
    instrumentedPackages = ["com.google.ar.core"],
    shadows = [
        ARRecorderTest.ClosedSessionNative::class,
        ARRecorderTest.ShadowRecordingConfig::class,
        ARRecorderTest.ShadowCameraConfigFilter::class,
    ],
)
class ARRecorderOwedCameraTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val outFile: File get() = File(temporaryFolder.root, "session.mp4")
    private val resolution = Size(1920, 1080)
    private val recorder = ARRecorder()
    private val failures = mutableListOf<Exception>()
    private var onResumed: (ARSession) -> Unit = {}
    private var nowNanos = 0L

    private lateinit var context: Context
    private lateinit var arCore: ARCore
    private val session: ARSession get() = arCore.session!!
    private val native: ARRecorderTest.ClosedSessionNative get() = Shadow.extract(session)

    @Before
    fun setUp() {
        val app = RuntimeEnvironment.getApplication()
        val display = app.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        context = app.createWindowContext(display, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
        arCore = ARCore(
            onSessionCreated = {},
            onSessionResumed = { onResumed(it as ARSession) },
            onSessionPaused = {},
            onArSessionFailed = { failures += it },
            onSessionConfigChanged = { _, _ -> },
        ).apply {
            checkCameraPermission = false
            features = emptySet()
            nanoTime = { nowNanos }
        }
        arCore.resume(context, handler = null)
    }

    @After
    fun tearDown() {
        arCore.detachHost()
        // Synchronous and native-free, then remove the client from the process-wide arbiter.
        arCore.session?.close()
        arCore.destroy()
    }

    /** The render loop, at 60 frames per second. */
    private fun renderFor(millis: Long) {
        repeat((millis / 16L).toInt()) {
            nowNanos += 16_000_000L
            arCore.updateSessionOrNull { false }
        }
    }

    @Test
    fun `an image still open at stop does not freeze the camera once it is closed`() {
        assertTrue(recorder.start(session, outFile, recordingResolution = resolution))
        native.openImages = 1

        assertEquals(outFile, recorder.stop())
        assertEquals(ARRecorder.State.ERROR, recorder.state)
        assertTrue(recorder.errorMessage!!.contains("The camera did not restart"))
        assertFalse(session.isResumed)

        val refused = native.resumeCalls
        renderFor(millis = 500)
        assertFalse(session.isResumed)
        // Not on each frame: a refused resume can take time on the main thread.
        assertTrue(native.resumeCalls - refused in 1..6)

        native.openImages = 0
        renderFor(millis = 200)
        assertTrue(session.isResumed)
        assertSame(native.low, session.cameraConfig)
        assertNull(session.owedCamera)
        assertTrue("The picture came back by itself: nothing to tell the host", failures.isEmpty())
    }

    @Test
    fun `an image still open at start gives the camera back with its own config`() {
        native.openImages = 1
        val nested = mutableListOf<Boolean>()
        onResumed = { nested += recorder.start(it, outFile, recordingResolution = resolution) }

        assertFalse(recorder.start(session, outFile, recordingResolution = resolution))
        assertFalse(session.isResumed)

        native.openImages = 0
        renderFor(millis = 200)
        assertTrue(session.isResumed)
        assertSame(native.low, session.cameraConfig)
        // The camera restart belongs to the failed start(): it does not record on its own.
        assertEquals(listOf(false), nested)
        assertEquals(ARRecorder.State.ERROR, recorder.state)

        onResumed = {}
        assertTrue(recorder.start(session, outFile, recordingResolution = resolution))
        assertEquals(outFile, recorder.stop())
        assertNull(recorder.errorMessage)
    }

    @Test
    fun `an image that is never closed ends up as a session failure that can be retried`() {
        assertTrue(recorder.start(session, outFile, recordingResolution = resolution))
        native.openImages = 1
        recorder.stop()

        renderFor(millis = 5_000)
        assertEquals(1, failures.size)
        assertEquals(ARCoreAvailability.SessionFailed, arCore.arCoreAvailability)
        val calls = native.resumeCalls
        renderFor(millis = 1_000)
        assertEquals("Reported once, then left to the person", calls, native.resumeCalls)

        native.openImages = 0
        arCore.retryARCoreAvailability()
        assertTrue(session.isResumed)
        assertNull(arCore.arCoreAvailability)
    }

    @Test
    fun `refusals that block for a second each do not freeze the app for twenty`() {
        assertTrue(recorder.start(session, outFile, recordingResolution = resolution))
        native.openImages = 1
        native.onRefusedResume = { nowNanos += 1_000_000_000L }
        assertEquals("The take is not lost", outFile, recorder.stop())

        val stopped = nowNanos
        while (failures.isEmpty() && nowNanos - stopped < 60_000_000_000L) renderFor(millis = 16)
        val seconds = (nowNanos - stopped) / 1e9
        assertEquals("The host hears of it", 1, failures.size)
        assertTrue("$seconds s before the host hears of it", seconds < 4)
        assertEquals(ARCoreAvailability.SessionFailed, arCore.arCoreAvailability)

        native.openImages = 0
        arCore.retryARCoreAvailability()
        assertTrue("Try again brings the picture back", session.isResumed)
        assertNull(arCore.arCoreAvailability)
    }

    @Test
    fun `the camera stays off when the app leaves before the image is closed`() {
        assertTrue(recorder.start(session, outFile, recordingResolution = resolution))
        native.openImages = 1
        recorder.stop()

        arCore.pause()
        native.openImages = 0
        renderFor(millis = 500)
        recorder.stop()
        assertFalse(session.isResumed)

        arCore.resume(context, handler = null)
        assertTrue(session.isResumed)
        assertTrue(failures.isEmpty())
    }
}
