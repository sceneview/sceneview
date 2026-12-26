package io.github.sceneview.ar.recording

import android.content.Context
import android.hardware.display.DisplayManager
import android.util.Size
import android.view.Display
import android.view.WindowManager
import android.view.Surface
import com.google.ar.core.CameraConfig
import com.google.ar.core.CameraConfigFilter
import com.google.ar.core.PlaybackStatus
import com.google.ar.core.RecordingConfig
import com.google.ar.core.RecordingStatus
import com.google.ar.core.Session
import com.google.ar.core.exceptions.RecordingFailedException
import com.google.ar.core.exceptions.SessionNotPausedException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import io.github.sceneview.ar.DeferredCameraPause
import io.github.sceneview.ar.arcore.ARSession
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadow.api.Shadow
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import java.io.File
import java.nio.file.Files

/**
 * JVM unit tests for [ARRecorder].
 *
 * The ARCore [Session] and [RecordingConfig] classes are not `final`, so we exercise
 * the recorder against:
 *
 *  * a hand-rolled [FakeSession] subclass that overrides only the methods we need
 *    ([Session.getPlaybackStatus], [Session.startRecording], [Session.stopRecording]),
 *  * a Robolectric [Shadow][org.robolectric.shadow.api.Shadow] for [RecordingConfig]
 *    so calls to the native-backed setters become observable in pure JVM.
 *
 * All tests run on the Robolectric runtime, which neutralises the JNI symbols ARCore
 * would otherwise pull in. No emulator is required.
 *
 * Closes [sceneview/sceneview#875](https://github.com/sceneview/sceneview/issues/875).
 */
@RunWith(RobolectricTestRunner::class)
@Config(
    shadows = [
        ARRecorderTest.ShadowRecordingConfig::class,
        ARRecorderTest.ShadowCameraConfigFilter::class,
    ],
    manifest = Config.NONE,
)
class ARRecorderTest {

    // ── Shared fixtures ──────────────────────────────────────────────────────

    private lateinit var tempDir: File
    private lateinit var outFile: File

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("ar-recorder-test").toFile()
        outFile = File(tempDir, "session.mp4")
        ShadowRecordingConfig.reset()
    }

    @After
    fun tearDown() {
        outFile.delete()
        tempDir.deleteRecursively()
        ShadowRecordingConfig.reset()
    }

    // ── Initial state ────────────────────────────────────────────────────────

    @Test
    fun `initial state is IDLE with no error and no file`() {
        val recorder = ARRecorder()
        assertEquals(ARRecorder.State.IDLE, recorder.state)
        assertNull(recorder.errorMessage)
        assertNull(recorder.recordingFile)
    }

    // ── start() preconditions ────────────────────────────────────────────────

    @Test
    fun `start without prior attach returns false and transitions to ERROR with a clear message`() {
        val recorder = ARRecorder()
        val started = recorder.start(outFile)
        assertFalse(started)
        assertEquals(ARRecorder.State.ERROR, recorder.state)
        val msg = recorder.errorMessage
        assertNotNull("errorMessage should be populated", msg)
        assertTrue(
            "expected message to mention session attachment, got: $msg",
            msg!!.contains("session", ignoreCase = true),
        )
    }

    @Test
    fun `attach does not change state`() {
        val recorder = ARRecorder()
        recorder.attach(FakeSession())
        assertEquals(ARRecorder.State.IDLE, recorder.state)
        assertNull(recorder.errorMessage)
        assertNull(recorder.recordingFile)
    }

    @Test
    fun `attach with same session twice is observably idempotent`() {
        val recorder = ARRecorder()
        val session = FakeSession()
        recorder.attach(session)
        val before = Triple(recorder.state, recorder.errorMessage, recorder.recordingFile)
        recorder.attach(session)
        val after = Triple(recorder.state, recorder.errorMessage, recorder.recordingFile)
        assertEquals(before, after)
    }

    // ── recordFrame() — stateless side-channel mirror (audit #876) ───────────

    @Test
    fun `recordFrame does not change state`() {
        val recorder = ARRecorder()
        recorder.recordFrame(FakeSession())
        assertEquals(ARRecorder.State.IDLE, recorder.state)
        assertNull(recorder.errorMessage)
        assertNull(recorder.recordingFile)
    }

    @Test
    fun `recordFrame publishes the session for a subsequent start`() {
        val recorder = ARRecorder()
        val session = FakeSession(playbackStatus = PlaybackStatus.NONE)

        // Mirror RerunBridge.logFrame: caller passes session every frame.
        recorder.recordFrame(session)

        val started = recorder.start(outFile)
        assertTrue("start() should succeed after recordFrame()", started)
        assertEquals(ARRecorder.State.RECORDING, recorder.state)
        assertEquals(1, session.startRecordingCount)
    }

    @Test
    fun `start with explicit session and file does not need a prior recordFrame`() {
        val recorder = ARRecorder()
        val session = FakeSession(playbackStatus = PlaybackStatus.NONE)

        // Stateless overload — no need to publish the session first.
        val started = recorder.start(session, outFile)

        assertTrue("start(session, file) should succeed without recordFrame()", started)
        assertEquals(ARRecorder.State.RECORDING, recorder.state)
        assertEquals(outFile, recorder.recordingFile)
        assertNull(recorder.errorMessage)
        assertEquals(1, session.startRecordingCount)
    }

    @Test
    fun `start with explicit session refreshes the published reference for stop`() {
        val recorder = ARRecorder()
        val first = FakeSession(playbackStatus = PlaybackStatus.NONE)
        val second = FakeSession(playbackStatus = PlaybackStatus.NONE)

        // Publish the first session, then immediately replace it via the explicit-session
        // start overload — stop() must call stopRecording on the SECOND session.
        recorder.recordFrame(first)
        assertTrue(recorder.start(second, outFile))
        recorder.stop()

        assertEquals(0, first.stopRecordingCount)
        assertEquals(1, second.stopRecordingCount)
    }

    // ── start() success ──────────────────────────────────────────────────────

    @Test
    fun `start when attached and playback is NONE transitions to RECORDING`() {
        val recorder = ARRecorder()
        val session = FakeSession(playbackStatus = PlaybackStatus.NONE)
        recorder.attach(session)

        val started = recorder.start(outFile)

        assertTrue("start() should succeed", started)
        assertEquals(ARRecorder.State.RECORDING, recorder.state)
        assertEquals(outFile, recorder.recordingFile)
        assertNull(recorder.errorMessage)
        // ARCore was actually told to record — guards against a fail-open refactor
        // that would set state without invoking the underlying session.
        assertEquals(1, session.startRecordingCount)
    }

    @Test
    fun `start creates the parent directory of the recording file`() {
        val recorder = ARRecorder()
        recorder.attach(FakeSession())
        val nested = File(tempDir, "deep/nested/dir/session.mp4")
        try {
            assertFalse(nested.parentFile!!.exists())

            val started = recorder.start(nested)

            assertTrue(started)
            assertTrue(
                "parent directory should be created by start()",
                nested.parentFile!!.exists(),
            )
        } finally {
            nested.parentFile?.deleteRecursively()
        }
    }

    // ── start() blocked while in playback ────────────────────────────────────

    @Test
    fun `start while session is in playback OK returns false and goes to ERROR`() {
        assertStartRefusedDuringPlayback(PlaybackStatus.OK)
    }

    @Test
    fun `start while session is in playback FINISHED returns false and goes to ERROR`() {
        assertStartRefusedDuringPlayback(PlaybackStatus.FINISHED)
    }

    @Test
    fun `start while session is in playback IO_ERROR returns false and goes to ERROR`() {
        assertStartRefusedDuringPlayback(PlaybackStatus.IO_ERROR)
    }

    private fun assertStartRefusedDuringPlayback(status: PlaybackStatus) {
        val recorder = ARRecorder()
        val session = FakeSession(playbackStatus = status)
        recorder.attach(session)

        val started = recorder.start(outFile)

        assertFalse(started)
        assertEquals(ARRecorder.State.ERROR, recorder.state)
        // Playback rejection MUST NOT leak through to ARCore — guards against
        // a fail-open refactor that would set ERROR but still invoke startRecording.
        assertEquals(0, session.startRecordingCount)
        val msg = recorder.errorMessage
        assertNotNull(msg)
        assertTrue(
            "expected error to mention playback, got: $msg",
            msg!!.contains("playback", ignoreCase = true),
        )
    }

    // ── stop() ──────────────────────────────────────────────────────────────

    @Test
    fun `stop while RECORDING returns the file and transitions to IDLE`() {
        val recorder = ARRecorder()
        val session = FakeSession()
        recorder.attach(session)
        recorder.start(outFile)
        assertEquals(ARRecorder.State.RECORDING, recorder.state)

        val returned = recorder.stop()

        assertEquals(ARRecorder.State.IDLE, recorder.state)
        assertEquals(outFile, returned)
        // recordingFile is preserved so the caller can list/share the MP4 afterwards.
        assertEquals(outFile, recorder.recordingFile)
        // ARCore was actually told to stop — guards against a refactor that would
        // drop the recording without notifying the session (which would leak file handles).
        assertEquals(1, session.stopRecordingCount)
    }

    @Test
    fun `stop while IDLE leaves state IDLE and surfaces no error`() {
        val recorder = ARRecorder()
        val session = FakeSession()
        recorder.attach(session)

        val returned = recorder.stop()

        assertNull(returned)
        assertEquals(ARRecorder.State.IDLE, recorder.state)
        assertNull(recorder.errorMessage)
        assertEquals(0, session.stopRecordingCount)
    }

    @Test
    fun `stop with no attached session returns the recordingFile and stays IDLE`() {
        // Documents the current early-return branch in stop() when sessionRef is null.
        val recorder = ARRecorder()
        val returned = recorder.stop()
        assertNull(returned)
        assertEquals(ARRecorder.State.IDLE, recorder.state)
    }

    // ── Double-start path ──────────────────────────────────────────────────

    @Test
    fun `start while already RECORDING returns ERROR without a second native start`() {
        val recorder = ARRecorder()
        val session = FakeSession()
        recorder.attach(session)
        assertTrue(recorder.start(outFile))

        val secondAttempt = recorder.start(outFile)

        assertFalse(secondAttempt)
        assertEquals(1, session.startRecordingCount)
        assertEquals(ARRecorder.State.ERROR, recorder.state)
        val msg = recorder.errorMessage
        assertNotNull(msg)
        assertTrue(
            "expected message to explain the duplicate start, got: $msg",
            msg!!.contains("already recording", ignoreCase = true),
        )
    }

    @Test
    fun `a refused second start does not interrupt the custom data of the running take`() {
        val recorder = ARRecorder()
        val session = FakeSession()
        assertTrue(recorder.start(session, outFile))
        // ARCore's Track is native: registered after the start, it never reaches the config.
        val track = recorder.addTrack(java.util.UUID.randomUUID(), "application/octet-stream")
        assertFalse(recorder.start(outFile))

        val written = mutableListOf<java.util.UUID>()
        val frame = object : com.google.ar.core.Frame() {
            override fun recordTrackData(uuid: java.util.UUID, data: java.nio.ByteBuffer) {
                written += uuid
            }
        }
        assertTrue(recorder.recordTrack(track, frame, java.nio.ByteBuffer.allocate(1)))
        assertEquals(listOf(track.uuid), written)
    }

    @Test
    fun `a take cut short by a pause keeps its Stop button until stop returns the file`() {
        // An app shows Stop while the state is RECORDING, and saves the file that stop() returns.
        val recorder = ARRecorder()
        val session = FakeSession(isRunning = true)
        assertTrue(recorder.start(session, outFile))

        session.pause()
        assertEquals(RecordingStatus.NONE, session.recordingStatus)
        session.resume()
        repeat(2) { recorder.recordFrame(session) }

        assertEquals(ARRecorder.State.RECORDING, recorder.state)
        assertNull(recorder.errorMessage)
        assertEquals(outFile, recorder.stop())
        assertEquals(ARRecorder.State.IDLE, recorder.state)
    }

    @Test
    fun `a take cut short by a pause takes no more custom data`() {
        val recorder = ARRecorder()
        val session = FakeSession(isRunning = true)
        assertTrue(recorder.start(session, outFile))
        val track = recorder.addTrack(java.util.UUID.randomUUID(), "application/octet-stream")
        session.pause()
        session.resume()
        recorder.recordFrame(session)

        val frame = object : com.google.ar.core.Frame() {
            override fun recordTrackData(uuid: java.util.UUID, data: java.nio.ByteBuffer) {
                throw AssertionError("ARCore is not recording")
            }
        }
        assertFalse(recorder.recordTrack(track, frame, java.nio.ByteBuffer.allocate(1)))
    }

    @Test
    fun `the app can end the take from onSessionPaused and gets each file once`() {
        val recorder = ARRecorder()
        val saved = mutableListOf<File?>()
        val session = FakeSession(
            isRunning = true,
            supportedCameraConfigs = listOf(fakeCameraConfig(640, 480), fakeCameraConfig(1920, 1080)),
        ).apply {
            onPaused = { if (recorder.state == ARRecorder.State.RECORDING) saved += recorder.stop() }
        }
        // The camera change of start() and stop() pauses the session too: nothing to save there.
        assertTrue(recorder.start(session, outFile, recordingResolution = Size(1920, 1080)))
        assertEquals(emptyList<File?>(), saved)

        session.pause()
        assertEquals(listOf<File?>(outFile), saved)
        assertEquals(ARRecorder.State.IDLE, recorder.state)
        assertEquals(640, session.cameraConfig.imageSize.width)
        assertFalse(session.isRunning)

        session.resume()
        val nextFile = File(tempDir, "next.mp4")
        assertTrue(recorder.start(session, nextFile, recordingResolution = Size(1920, 1080)))
        assertEquals(nextFile, recorder.stop())
        assertEquals(listOf<File?>(outFile), saved)
    }

    @Test
    fun `native auto stop permits another take with or without a resumed frame`() {
        for (pollFrame in listOf(false, true)) {
            val recorder = ARRecorder()
            val session = FakeSession(isRunning = true)
            val nextFile = File(tempDir, "next.mp4")
            assertTrue(recorder.start(session, outFile))
            assertEquals(RecordingStatus.OK, session.recordingStatus)
            assertEquals(true, ShadowRecordingConfig.lastInstance!!.autoStopOnPause)

            session.pause()
            assertEquals(RecordingStatus.NONE, session.recordingStatus)
            session.resume()
            if (pollFrame) {
                recorder.recordFrame(session)
                assertEquals(ARRecorder.State.RECORDING, recorder.state)
                assertNull(recorder.errorMessage)
                assertEquals(outFile, recorder.recordingFile)
            }

            assertTrue(recorder.start(session, nextFile))
            assertEquals(ARRecorder.State.RECORDING, recorder.state)
            assertEquals(nextFile, recorder.recordingFile)
            assertEquals(2, session.startRecordingCount)
            assertEquals(0, session.stopRecordingCount)
            assertEquals(listOf("start", "pause", "resume", "start"), session.events)
            recorder.stop()
        }
    }

    @Test
    fun `native auto stop preserves errors until a successful start or clearError`() {
        for (clearError in listOf(false, true)) {
            val recorder = ARRecorder()
            val session = FakeSession(isRunning = true)
            assertTrue(recorder.start(session, outFile))
            assertFalse(recorder.start(outFile))
            val error = recorder.errorMessage
            if (clearError) recorder.clearError()

            session.pause()
            session.resume()
            recorder.recordFrame(session)

            assertEquals(if (clearError) ARRecorder.State.RECORDING else ARRecorder.State.ERROR, recorder.state)
            assertEquals(if (clearError) null else error, recorder.errorMessage)
            assertTrue(recorder.start(outFile))
            assertNull(recorder.errorMessage)
            assertEquals(2, session.startRecordingCount)
            recorder.stop()
        }
    }

    @Test
    fun `an unreadable native status cannot release the duplicate start guard`() {
        val recorder = ARRecorder()
        val session = FakeSession()
        assertTrue(recorder.start(session, outFile))
        session.recordingStatusException = IllegalStateException("status unavailable")

        recorder.recordFrame(session)
        assertFalse(recorder.start(outFile))
        recorder.clearError()
        assertFalse(recorder.start(outFile))

        assertEquals(1, session.startRecordingCount)
        assertEquals(outFile, recorder.recordingFile)
        session.recordingStatusException = null
        recorder.stop()
    }

    // ── ARCore exception paths ──────────────────────────────────────────────

    @Test
    fun `start propagates RecordingFailedException as ERROR with a message`() {
        val recorder = ARRecorder()
        val session = FakeSession(
            startRecordingException = lazy { RecordingFailedException("disk full") },
            failOnStartRecordingFromCall = 1,
        )
        recorder.attach(session)

        val started = recorder.start(outFile)

        assertFalse(started)
        assertEquals(ARRecorder.State.ERROR, recorder.state)
        assertNotNull(recorder.errorMessage)
        assertTrue(recorder.errorMessage!!.contains("disk full"))
    }

    @Test
    fun `stop propagates RecordingFailedException as ERROR with a message`() {
        val recorder = ARRecorder()
        val session = FakeSession(
            stopRecordingException = lazy { RecordingFailedException("io issue") },
        )
        recorder.attach(session)
        assertTrue(recorder.start(outFile))

        val returned = recorder.stop()

        assertNull(returned)
        assertEquals(ARRecorder.State.ERROR, recorder.state)
        assertNotNull(recorder.errorMessage)
        assertTrue(recorder.errorMessage!!.contains("io issue"))
    }

    // ── clearError() ─────────────────────────────────────────────────────────

    @Test
    fun `clearError on ERROR resets state to IDLE and nulls the message`() {
        val recorder = ARRecorder()
        // Force an ERROR state by calling start() without attach().
        recorder.start(outFile)
        assertEquals(ARRecorder.State.ERROR, recorder.state)
        assertNotNull(recorder.errorMessage)

        recorder.clearError()

        assertEquals(ARRecorder.State.IDLE, recorder.state)
        assertNull(recorder.errorMessage)
    }

    @Test
    fun `clearError when not in ERROR is a no-op`() {
        val recorder = ARRecorder()
        // IDLE → no-op
        recorder.clearError()
        assertEquals(ARRecorder.State.IDLE, recorder.state)
        assertNull(recorder.errorMessage)

        // RECORDING → no-op (state must not regress)
        recorder.attach(FakeSession())
        recorder.start(outFile)
        assertEquals(ARRecorder.State.RECORDING, recorder.state)
        recorder.clearError()
        assertEquals(ARRecorder.State.RECORDING, recorder.state)
    }

    // ── attach mid-RECORDING ─────────────────────────────────────────────────

    @Test
    fun `attach with a new session mid-RECORDING finalizes the old recording`() {
        val recorder = ARRecorder()
        val first = FakeSession()
        val second = FakeSession()
        recorder.attach(first)
        assertTrue(recorder.start(outFile))

        recorder.attach(second)
        assertEquals(1, first.stopRecordingCount)
        // The file is finished, but the app does not have it yet.
        assertEquals(ARRecorder.State.RECORDING, recorder.state)

        assertEquals(outFile, recorder.stop())
        assertEquals(ARRecorder.State.IDLE, recorder.state)
        assertEquals(1, first.stopRecordingCount)
        assertEquals(0, second.stopRecordingCount)
    }

    @Test
    fun `failed stop error survives native NONE and detach`() {
        val recorder = ARRecorder()
        val session = FakeSession(stopRecordingException = lazy { RecordingFailedException("io issue") })
        assertTrue(recorder.start(session, outFile))
        assertNull(recorder.stop())
        val message = recorder.errorMessage
        session.recordingStatusValue = RecordingStatus.NONE
        recorder.recordFrame(session)
        recorder.detach()
        assertEquals(ARRecorder.State.ERROR, recorder.state)
        assertEquals(message, recorder.errorMessage)
        recorder.clearError()
        assertEquals(ARRecorder.State.IDLE, recorder.state)
    }

    @Test
    @Config(
        instrumentedPackages = ["com.google.ar.core"],
        shadows = [ClosedSessionNative::class],
    )
    fun `closed ARSession is never polled or stopped and cannot start again`() {
        val app = RuntimeEnvironment.getApplication()
        val display = app.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        val session = ARSession(
            context = app.createWindowContext(display, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null),
            onResumed = {},
            onPaused = {},
            onConfigChanged = { _, _ -> },
        )
        val native = Shadow.extract<ClosedSessionNative>(session)
        val recorder = ARRecorder()
        assertTrue(recorder.start(session, outFile))
        session.close()
        recorder.recordFrame(session)
        assertEquals(ARRecorder.State.RECORDING, recorder.state)
        assertEquals(outFile, recorder.stop())
        assertEquals(ARRecorder.State.IDLE, recorder.state)
        assertFalse(recorder.start(session, outFile))
        recorder.detach()
        assertTrue(native.closed)
        assertEquals(ARRecorder.State.ERROR, recorder.state)
    }

    @Test
    @Config(
        instrumentedPackages = ["com.google.ar.core"],
        shadows = [ClosedSessionNative::class],
    )
    fun `restore during a deferred host pause leaves the camera paused`() {
        val app = RuntimeEnvironment.getApplication()
        val display = app.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        val session = ARSession(
            context = app.createWindowContext(display, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null),
            onResumed = {},
            onPaused = {},
            onConfigChanged = { _, _ -> },
        )
        val native = Shadow.extract<ClosedSessionNative>(session)
        val recorder = ARRecorder()
        session.resume()
        assertTrue(recorder.start(session, outFile, recordingResolution = native.high.imageSize))
        assertTrue(session.isResumed)
        assertSame(native.high, session.cameraConfig)
        DeferredCameraPause(session, null) { session.pause() }.start()

        recorder.stop()

        assertNull(session.pendingHostPause)
        assertFalse(session.isResumed)
        assertSame(native.low, session.cameraConfig)
        assertEquals(ARRecorder.State.IDLE, recorder.state)
    }

    @Test
    @Config(
        instrumentedPackages = ["com.google.ar.core"],
        shadows = [ClosedSessionNative::class],
    )
    fun `start from onSessionResumed changes the camera once and records`() {
        val app = RuntimeEnvironment.getApplication()
        val display = app.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        val recorder = ARRecorder()
        val starts = mutableListOf<Boolean>()
        var resumes = 0
        val session = ARSession(
            context = app.createWindowContext(display, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null),
            onResumed = { resumed ->
                // Bounded, so that a loop fails the assertions below instead of the test JVM.
                if (resumes++ < 6) {
                    starts += recorder.start(resumed, outFile, recordingResolution = Size(1920, 1080))
                }
            },
            onPaused = {},
            onConfigChanged = { _, _ -> },
        )
        val native = Shadow.extract<ClosedSessionNative>(session)

        session.resume()

        // The host's resume, then the one of the camera change, whose nested start() steps aside.
        assertEquals(2, resumes)
        assertEquals(listOf(false, true), starts)
        assertEquals(ARRecorder.State.RECORDING, recorder.state)
        assertNull(recorder.errorMessage)
        assertEquals(RecordingStatus.OK, session.recordingStatus)
        assertSame(native.high, session.cameraConfig)
        assertTrue(session.isResumed)

        // Restoring the camera resumes the session as well: Stop must not start a new take.
        assertEquals(outFile, recorder.stop())
        assertEquals(3, resumes)
        assertEquals(ARRecorder.State.IDLE, recorder.state)
        assertNull(recorder.errorMessage)
        assertEquals(RecordingStatus.NONE, session.recordingStatus)
        assertSame(native.low, session.cameraConfig)
        assertTrue(session.isResumed)
    }

    @Test
    @Config(
        instrumentedPackages = ["com.google.ar.core"],
        shadows = [ClosedSessionNative::class],
    )
    fun `stop from the onSessionPaused of a closing session returns the file without an error`() {
        val app = RuntimeEnvironment.getApplication()
        val display = app.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        val recorder = ARRecorder()
        val saved = mutableListOf<File?>()
        val session = ARSession(
            context = app.createWindowContext(display, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null),
            onResumed = {},
            onPaused = { if (recorder.state == ARRecorder.State.RECORDING) saved += recorder.stop() },
            onConfigChanged = { _, _ -> },
        )
        session.resume()
        assertTrue(recorder.start(session, outFile, recordingResolution = Size(1920, 1080)))

        // The screen leaves the composition: the callback runs before ARCore's own pause.
        session.beginClose()!!.invoke()

        assertEquals(listOf<File?>(outFile), saved)
        assertEquals(ARRecorder.State.IDLE, recorder.state)
        assertNull(recorder.errorMessage)
    }

    @Suppress("UNUSED_PARAMETER")
    @Implements(Session::class)
    class ClosedSessionNative {
        var closed = false
        private var status = RecordingStatus.NONE
        val low: CameraConfig = FakeCameraConfig(Size(640, 480))
        val high: CameraConfig = FakeCameraConfig(Size(1920, 1080))
        private var currentConfig = low
        private var running = false

        /** Images the app has not closed: ARCore does not resume after a camera config change. */
        var openImages = 0

        /** ARCore can wait for the image to close, on the caller's thread, before it refuses. */
        var onRefusedResume: () -> Unit = {}
        var resumeCalls = 0
            private set

        @Implementation
        protected fun __constructor__(context: Context, features: Set<Session.Feature>) = Unit

        @Implementation
        protected fun getPlaybackStatus(): PlaybackStatus {
            checkOpen()
            return PlaybackStatus.NONE
        }

        @Implementation
        protected fun getRecordingStatus(): RecordingStatus {
            checkOpen()
            return status
        }

        @Implementation
        protected fun startRecording(config: RecordingConfig) {
            checkOpen()
            status = RecordingStatus.OK
        }

        @Implementation
        protected fun stopRecording() {
            checkOpen()
            status = RecordingStatus.NONE
        }

        @Implementation
        protected fun getSupportedCameraConfigs(filter: CameraConfigFilter): List<CameraConfig> = listOf(low, high)

        @Implementation
        protected fun getCameraConfig(): CameraConfig {
            checkOpen()
            return currentConfig
        }

        @Implementation
        protected fun setCameraConfig(config: CameraConfig) {
            checkOpen()
            if (running) throw SessionNotPausedException()
            currentConfig = config
        }

        @Implementation
        protected fun pause() {
            checkOpen()
            running = false
            status = RecordingStatus.NONE
        }

        @Implementation
        protected fun resume() {
            checkOpen()
            resumeCalls++
            if (openImages > 0) onRefusedResume()
            check(openImages == 0) { "acquired camera images are still open" }
            running = true
        }

        @Implementation
        protected fun setDisplayGeometry(rotation: Int, width: Int, height: Int) = Unit

        @Implementation
        protected fun close() {
            closed = true
        }

        private fun checkOpen() {
            if (closed) throw AssertionError("Native call after session close")
        }
    }

    // ── RecordingConfig wiring ───────────────────────────────────────────────

    @Test
    fun `start without recordingRotation does not call setRecordingRotation`() {
        val recorder = ARRecorder()
        val session = FakeSession()
        recorder.attach(session)

        recorder.start(outFile, recordingRotation = null)

        val captured = ShadowRecordingConfig.lastInstance
        assertNotNull("a RecordingConfig should have been built", captured)
        assertEquals(outFile.absolutePath, captured!!.mp4Path)
        assertEquals(true, captured.autoStopOnPause)
        assertNull(
            "setRecordingRotation must not be called when rotation is null",
            captured.rotation,
        )
        assertSame("the shadow should record the same Session instance", session, captured.session)
    }

    @Test
    fun `start converts Surface ROTATION ordinal to degrees for setRecordingRotation`() {
        // Regression for #1648: callers pass a Surface.ROTATION_* constant (ordinal 0/1/2/3);
        // ARCore's RecordingConfig.setRecordingRotation wants degrees (0/90/180/270). The
        // recorder must convert — forwarding ROTATION_90 (ordinal 1) verbatim recorded the
        // dataset as 1°, i.e. sideways.
        val recorder = ARRecorder()
        val session = FakeSession()
        recorder.attach(session)

        recorder.start(outFile, recordingRotation = Surface.ROTATION_90)

        val captured = ShadowRecordingConfig.lastInstance
        assertNotNull(captured)
        assertEquals(outFile.absolutePath, captured!!.mp4Path)
        assertEquals(true, captured.autoStopOnPause)
        assertEquals(
            "ROTATION_90 (ordinal 1) must reach ARCore as 90 degrees",
            90,
            captured.rotation,
        )
    }

    @Test
    fun `surfaceRotationToDegrees maps every Surface ROTATION constant to degrees`() {
        assertEquals(0, ARRecorder.surfaceRotationToDegrees(Surface.ROTATION_0))
        assertEquals(90, ARRecorder.surfaceRotationToDegrees(Surface.ROTATION_90))
        assertEquals(180, ARRecorder.surfaceRotationToDegrees(Surface.ROTATION_180))
        assertEquals(270, ARRecorder.surfaceRotationToDegrees(Surface.ROTATION_270))
        // Unrecognised input falls back to ARCore's own default of 0.
        assertEquals(0, ARRecorder.surfaceRotationToDegrees(42))
    }

    @Test
    fun `start always sets autoStopOnPause to true`() {
        val recorder = ARRecorder()
        val session = FakeSession()
        recorder.attach(session)
        recorder.start(outFile, recordingRotation = Surface.ROTATION_270)
        assertEquals(true, ShadowRecordingConfig.lastInstance!!.autoStopOnPause)
    }

    // ── recordingResolution camera-config selection (#1065) ──────────────────

    @Test
    fun `start without recordingResolution leaves the camera config untouched`() {
        // The 640x480 default bug stays only because nothing overrode the config —
        // start() must not touch it when no resolution is requested.
        val recorder = ARRecorder()
        val session = FakeSession(
            supportedCameraConfigs = listOf(fakeCameraConfig(1920, 1080)),
        )
        recorder.attach(session)

        assertTrue(recorder.start(outFile, recordingResolution = null))

        assertNull("setCameraConfig must not be called", session.lastSetCameraConfig)
    }

    @Test
    fun `start with recordingResolution selects the matching high-res camera config`() {
        // Mirrors the #1065 acceptance: a 1080p request on a Pixel-class config list must
        // escape ARCore's low-res 640x480 default and apply the 1920x1080 config.
        val recorder = ARRecorder()
        val session = FakeSession(
            supportedCameraConfigs = listOf(
                fakeCameraConfig(640, 480),
                fakeCameraConfig(1280, 720),
                fakeCameraConfig(1920, 1080),
            ),
        )
        recorder.attach(session)

        assertTrue(recorder.start(outFile, recordingResolution = Size(1920, 1080)))

        val applied = session.lastSetCameraConfig
        assertNotNull("a camera config should have been applied", applied)
        assertEquals(1920, applied!!.imageSize.width)
        assertEquals(1080, applied.imageSize.height)
        // The recording still actually starts.
        assertEquals(ARRecorder.State.RECORDING, recorder.state)
        assertEquals(1, session.startRecordingCount)
    }

    @Test
    fun `start with recordingResolution on the explicit-session overload threads the value through`() {
        val recorder = ARRecorder()
        val session = FakeSession(
            supportedCameraConfigs = listOf(
                fakeCameraConfig(640, 480),
                fakeCameraConfig(1920, 1080),
            ),
        )

        assertTrue(recorder.start(session, outFile, recordingResolution = Size(1920, 1080)))

        assertEquals(1920, session.lastSetCameraConfig!!.imageSize.width)
    }

    @Test
    fun `start with recordingResolution still records when the device exposes no camera configs`() {
        // Degenerate device — getSupportedCameraConfigs returns empty. The recorder must
        // NOT crash and must still start recording with ARCore's existing config.
        val recorder = ARRecorder()
        val session = FakeSession(supportedCameraConfigs = emptyList())
        recorder.attach(session)

        assertTrue(recorder.start(outFile, recordingResolution = Size(1920, 1080)))

        assertNull("no config to apply — setCameraConfig must not be called", session.lastSetCameraConfig)
        assertEquals(ARRecorder.State.RECORDING, recorder.state)
    }

    @Test
    fun `start with recordingResolution survives getSupportedCameraConfigs throwing`() {
        // A JNI-backed query can throw on a session in an odd state — the recording must
        // still proceed rather than abort.
        val recorder = ARRecorder()
        val session = FakeSession(getSupportedCameraConfigsThrows = true)
        recorder.attach(session)

        assertTrue(recorder.start(outFile, recordingResolution = Size(1920, 1080)))

        assertNull(session.lastSetCameraConfig)
        assertEquals(ARRecorder.State.RECORDING, recorder.state)
    }

    // ── recordingResolution camera-config restore after stop() (#1358) ───────

    @Test
    fun `stop restores the camera config that start swapped out for recordingResolution`() {
        // #1358: start(recordingResolution=…) swaps the session's cameraConfig to a higher-res
        // one. After stop(), the original config MUST be restored so the higher-res CPU image
        // stream does not outlive the recording.
        val originalConfig = fakeCameraConfig(640, 480)
        val highResConfig = fakeCameraConfig(1920, 1080)
        val recorder = ARRecorder()
        val session = FakeSession(
            supportedCameraConfigs = listOf(originalConfig, highResConfig),
            initialCameraConfig = originalConfig,
        )
        recorder.attach(session)

        assertTrue(recorder.start(outFile, recordingResolution = Size(1920, 1080)))
        // The swap happened.
        assertSame(highResConfig, session.cameraConfig)

        recorder.stop()

        // The prior config is back.
        assertSame("stop() must restore the pre-recording camera config", originalConfig, session.cameraConfig)
        assertEquals(ARRecorder.State.IDLE, recorder.state)
    }

    @Test
    fun `stop does not touch the camera config when start requested no recordingResolution`() {
        // No swap → nothing to restore. stop() must not call setCameraConfig at all.
        val originalConfig = fakeCameraConfig(640, 480)
        val recorder = ARRecorder()
        val session = FakeSession(
            supportedCameraConfigs = listOf(originalConfig),
            initialCameraConfig = originalConfig,
        )
        recorder.attach(session)

        assertTrue(recorder.start(outFile, recordingResolution = null))
        recorder.stop()

        assertNull("no swap happened — setCameraConfig must never be called", session.lastSetCameraConfig)
    }

    @Test
    fun `stop does not touch the camera config when the device exposed no matching config`() {
        // recordingResolution requested but getSupportedCameraConfigs returned empty — no swap
        // occurred, so stop() must not attempt a restore.
        val recorder = ARRecorder()
        val session = FakeSession(supportedCameraConfigs = emptyList())
        recorder.attach(session)

        assertTrue(recorder.start(outFile, recordingResolution = Size(1920, 1080)))
        recorder.stop()

        assertNull("no swap happened — setCameraConfig must never be called", session.lastSetCameraConfig)
    }

    @Test
    fun `a second recordingResolution recording restores the config from its own start`() {
        // The captured config must be cleared on each stop() so a later recording restores
        // the config in effect at ITS start, not a stale one.
        val originalConfig = fakeCameraConfig(640, 480)
        val highResConfig = fakeCameraConfig(1920, 1080)
        val recorder = ARRecorder()
        val session = FakeSession(
            supportedCameraConfigs = listOf(originalConfig, highResConfig),
            initialCameraConfig = originalConfig,
        )
        recorder.attach(session)

        assertTrue(recorder.start(outFile, recordingResolution = Size(1920, 1080)))
        recorder.stop()
        assertSame(originalConfig, session.cameraConfig)

        // Second recording with no resolution swap — stop() must NOT re-apply a stale config.
        assertTrue(recorder.start(outFile, recordingResolution = null))
        recorder.stop()
        assertSame("stale config must not be restored on a no-swap recording", originalConfig, session.cameraConfig)
    }

    @Test
    fun `stop restores the camera config even when stopRecording throws`() {
        // A failed stopRecording() must not leak the higher-res config — the restore runs
        // in a finally block.
        val originalConfig = fakeCameraConfig(640, 480)
        val highResConfig = fakeCameraConfig(1920, 1080)
        val recorder = ARRecorder()
        val session = FakeSession(
            supportedCameraConfigs = listOf(originalConfig, highResConfig),
            initialCameraConfig = originalConfig,
            stopRecordingException = lazy { RecordingFailedException("io issue") },
        )
        recorder.attach(session)

        assertTrue(recorder.start(outFile, recordingResolution = Size(1920, 1080)))
        recorder.stop()

        assertSame("config must be restored despite the stopRecording failure", originalConfig, session.cameraConfig)
        assertEquals(ARRecorder.State.ERROR, recorder.state)
    }

    @Test
    fun `a failed start restores the camera config it swapped before startRecording threw`() {
        // The swap happens before startRecording(). If start fails, the prior config must be
        // restored — a failed recording must not leak the high-res stream.
        val originalConfig = fakeCameraConfig(640, 480)
        val highResConfig = fakeCameraConfig(1920, 1080)
        val recorder = ARRecorder()
        val session = FakeSession(
            supportedCameraConfigs = listOf(originalConfig, highResConfig),
            initialCameraConfig = originalConfig,
            startRecordingException = lazy { RecordingFailedException("disk full") },
            failOnStartRecordingFromCall = 1,
        )
        recorder.attach(session)

        assertFalse(recorder.start(outFile, recordingResolution = Size(1920, 1080)))

        assertSame("a failed start must restore the pre-swap config", originalConfig, session.cameraConfig)
        assertEquals(ARRecorder.State.ERROR, recorder.state)
    }

    // ── Test doubles ─────────────────────────────────────────────────────────

    /** [CameraConfig] test double — stubs only what the selector reads. */
    private class FakeCameraConfig(private val size: Size) : CameraConfig() {
        override fun getImageSize(): Size = size
        override fun getFacingDirection(): CameraConfig.FacingDirection = CameraConfig.FacingDirection.BACK
    }

    private fun fakeCameraConfig(width: Int, height: Int): CameraConfig =
        FakeCameraConfig(Size(width, height))

    /**
     * Hand-rolled [Session] subclass for unit tests.
     *
     * `Session` declares a `protected Session()` no-arg constructor specifically so subclasses
     * can be created in tests without going through the JNI-backed `Session(Context)` path.
     * We only override the methods [ARRecorder] actually calls.
     */
    internal class FakeSession(
        private val playbackStatus: PlaybackStatus = PlaybackStatus.NONE,
        private val startRecordingException: Lazy<Exception>? = null,
        /**
         * 1-based call index at which [startRecording] starts throwing. `null` means never.
         * Lets us simulate "first call OK, second call fails" for the double-start scenario.
         */
        private val failOnStartRecordingFromCall: Int? = null,
        private val stopRecordingException: Lazy<RecordingFailedException>? = null,
        /** Configs returned by [getSupportedCameraConfigs] — empty simulates a degenerate device. */
        private val supportedCameraConfigs: List<CameraConfig> = emptyList(),
        /** When true, [getSupportedCameraConfigs] throws — simulates a JNI failure. */
        private val getSupportedCameraConfigsThrows: Boolean = false,
        /** The config in effect before recording — what a `recordingResolution` swap must restore. */
        initialCameraConfig: CameraConfig? = supportedCameraConfigs.firstOrNull(),
        /** The real setter rejects a running session before changing any config. */
        var isRunning: Boolean = false,
        /** Current recording status — what `Session.getRecordingStatus()` reports. */
        var recordingStatusValue: com.google.ar.core.RecordingStatus =
            com.google.ar.core.RecordingStatus.NONE,
    ) : Session() {

        val events = mutableListOf<String>()
        var cameraConfigException: RuntimeException? = null
        var openCameraImages: Int = 0

        /** Runs when [resume] refuses to start because of [openCameraImages]. */
        var onResumeRefused: () -> Unit = {}
        var recordingStatusException: RuntimeException? = null

        /** What `ARSceneView(onSessionPaused, onSessionResumed)` calls, inside [pause] and [resume]. */
        var onPaused: () -> Unit = {}
        var onResumed: () -> Unit = {}

        var startRecordingCount: Int = 0
            private set
        var stopRecordingCount: Int = 0
            private set
        var lastConfig: RecordingConfig? = null
            private set
        /** The last config passed to [setCameraConfig], or `null` if it was never called. */
        var lastSetCameraConfig: CameraConfig? = null
            private set
        /** The session's current camera config — readable by [getCameraConfig], mutated by [setCameraConfig]. */
        private var currentCameraConfig: CameraConfig? = initialCameraConfig

        override fun getPlaybackStatus(): PlaybackStatus = playbackStatus

        override fun getRecordingStatus(): RecordingStatus {
            recordingStatusException?.let { throw it }
            return recordingStatusValue
        }

        override fun startRecording(config: RecordingConfig?) {
            events += "start"
            startRecordingCount += 1
            lastConfig = config
            val failFrom = failOnStartRecordingFromCall
            val ex = startRecordingException
            if (ex != null && failFrom != null && startRecordingCount >= failFrom) {
                throw ex.value
            }
            check(recordingStatusValue == RecordingStatus.NONE) { "recording has been started already" }
            recordingStatusValue = RecordingStatus.OK
        }

        override fun stopRecording() {
            events += "stop"
            stopRecordingCount += 1
            stopRecordingException?.let { throw it.value }
            recordingStatusValue = RecordingStatus.NONE
        }

        override fun getSupportedCameraConfigs(filter: CameraConfigFilter?): List<CameraConfig> {
            if (getSupportedCameraConfigsThrows) {
                throw IllegalStateException("simulated getSupportedCameraConfigs failure")
            }
            val facing = Shadow.extract<ShadowCameraConfigFilter>(filter).facing
            return supportedCameraConfigs.filter { it.facingDirection == facing }
        }

        override fun setCameraConfig(cameraConfig: CameraConfig?) {
            if (isRunning) throw SessionNotPausedException()
            cameraConfigException?.let { throw it }
            events += "camera:${cameraConfig!!.imageSize}"
            lastSetCameraConfig = cameraConfig
            currentCameraConfig = cameraConfig
        }

        override fun pause() {
            events += "pause"
            isRunning = false
            // ARRecorder always enables RecordingConfig.setAutoStopOnPause(true).
            if (recordingStatusValue == RecordingStatus.OK) {
                recordingStatusValue = RecordingStatus.NONE
            }
            onPaused()
        }

        override fun resume() {
            events += "resume"
            check(!isRunning) { "session is already running" }
            if (openCameraImages > 0) {
                onResumeRefused()
                throw IllegalStateException("acquired camera images are still open")
            }
            isRunning = true
            onResumed()
        }

        override fun getCameraConfig(): CameraConfig =
            currentCameraConfig ?: throw IllegalStateException("no camera config set")
    }

    /**
     * Robolectric shadow for [CameraConfigFilter].
     *
     * Its `CameraConfigFilter(Session)` constructor and the chained `setFacingDirection` /
     * `setTargetFps` setters are JNI-backed (`nativeCreateCameraConfigFilter`, …). The shadow
     * replaces the constructor with a no-op and returns `this` from the fluent setters so the
     * [ARRecorder] code path can build a filter in pure JVM. [FakeSession.getSupportedCameraConfigs]
     * applies the direction, the only part of the filter that a test sets.
     */
    @Implements(CameraConfigFilter::class)
    class ShadowCameraConfigFilter {

        @RealObject
        @JvmField
        var realFilter: CameraConfigFilter? = null

        var facing: CameraConfig.FacingDirection? = null
            private set

        @Suppress("unused")
        @Implementation
        fun __constructor__(session: Session) {
            // No-op — neutralises nativeCreateCameraConfigFilter.
        }

        @Implementation
        fun setFacingDirection(
            direction: CameraConfig.FacingDirection?,
        ): CameraConfigFilter {
            facing = direction
            return realFilter!!
        }

        @Implementation
        fun setTargetFps(
            targetFps: java.util.EnumSet<CameraConfig.TargetFps>?,
        ): CameraConfigFilter = realFilter!!
    }

    /**
     * Robolectric shadow for [RecordingConfig].
     *
     * The production code calls `RecordingConfig(session)` (which would normally hit
     * `nativeCreateRecordingConfig`) followed by chained setters. The shadow replaces every
     * native-backed method with an in-memory record that the tests can inspect.
     */
    @Implements(RecordingConfig::class)
    class ShadowRecordingConfig {

        // The actual RecordingConfig object this shadow is attached to — wired by
        // Robolectric via @RealObject. Used to return `this` from fluent setters.
        @RealObject
        @JvmField
        var realConfig: RecordingConfig? = null

        var session: Session? = null
            private set
        var mp4Path: String? = null
            private set
        var autoStopOnPause: Boolean? = null
            private set
        var rotation: Int? = null
            private set

        @Suppress("unused") // Called by Robolectric via @Implementation.
        @Implementation
        fun __constructor__(session: Session) {
            this.session = session
            register(this)
        }

        @Implementation
        fun setMp4DatasetFilePath(path: String?): RecordingConfig {
            this.mp4Path = path
            return realConfig!!
        }

        @Implementation
        fun setAutoStopOnPause(autoStop: Boolean): RecordingConfig {
            this.autoStopOnPause = autoStop
            return realConfig!!
        }

        @Implementation
        fun setRecordingRotation(rotation: Int): RecordingConfig {
            this.rotation = rotation
            return realConfig!!
        }

        companion object {
            // Tracks the most recently constructed RecordingConfig instance, accessed by tests.
            @Volatile
            var lastInstance: ShadowRecordingConfig? = null
                private set

            fun reset() { lastInstance = null }

            private fun register(shadow: ShadowRecordingConfig) {
                lastInstance = shadow
            }
        }
    }
}
