package io.github.sceneview.ar.recording

import android.util.Range
import android.util.Size
import com.google.ar.core.CameraConfig
import com.google.ar.core.RecordingStatus
import com.google.ar.core.exceptions.RecordingFailedException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * JVM tests for camera-config selection and paused resolution changes, behind the
 * `recordingResolution` parameter added in
 * [#1065](https://github.com/sceneview/sceneview/issues/1065).
 *
 * [CameraConfig] declares a `protected CameraConfig()` no-arg constructor, so a test double
 * subclass can stub the JNI-backed `getImageSize()` without an emulator. `getImageSize()`
 * returns an [android.util.Size], itself shadowed by Robolectric.
 */
@RunWith(RobolectricTestRunner::class)
@Config(
    manifest = Config.NONE,
    shadows = [
        ARRecorderTest.ShadowRecordingConfig::class,
        ARRecorderTest.ShadowCameraConfigFilter::class,
    ],
)
class ARRecorderCameraConfigTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val outFile: File get() = File(temporaryFolder.root, "session.mp4")

    /** Separate wrappers can describe exactly the same ARCore configuration. */
    private class FakeCameraConfig(
        private val size: Size,
        private val id: String = "0",
        private val texture: Size = Size(1920, 1080),
        private val fps: Range<Int> = Range(30, 30),
        private val depth: CameraConfig.DepthSensorUsage = CameraConfig.DepthSensorUsage.DO_NOT_USE,
        private val stereo: CameraConfig.StereoCameraUsage = CameraConfig.StereoCameraUsage.DO_NOT_USE,
        private val facing: CameraConfig.FacingDirection = CameraConfig.FacingDirection.BACK,
    ) : CameraConfig() {
        override fun getImageSize(): Size = size
        override fun getCameraId(): String = id
        override fun getTextureSize(): Size = texture
        override fun getFpsRange(): Range<Int> = fps
        override fun getFacingDirection(): CameraConfig.FacingDirection = facing
        override fun getDepthSensorUsage(): CameraConfig.DepthSensorUsage = depth
        override fun getStereoCameraUsage(): CameraConfig.StereoCameraUsage = stereo
        override fun toString(): String = "FakeCameraConfig(${size.width}x${size.height})"
    }

    private fun config(width: Int, height: Int): CameraConfig = FakeCameraConfig(Size(width, height))

    @Test
    fun `empty config list yields null so the caller leaves the session untouched`() {
        assertNull(ARRecorder.pickCameraConfig(emptyList(), Size(1920, 1080)))
    }

    @Test
    fun `single config is always returned regardless of how far it is from the request`() {
        val only = config(640, 480)
        assertEquals(only, ARRecorder.pickCameraConfig(listOf(only), Size(1920, 1080)))
    }

    @Test
    fun `exact match wins over every other config`() {
        val exact = config(1920, 1080)
        val configs = listOf(config(640, 480), exact, config(3840, 2160))
        assertEquals(exact, ARRecorder.pickCameraConfig(configs, Size(1920, 1080)))
    }

    @Test
    fun `picks the config with the closest pixel count to the request`() {
        val configs = listOf(
            config(640, 480),    // 307_200 px
            config(1280, 720),   // 921_600 px
            config(1920, 1080),  // 2_073_600 px — closest to a 1080p request
            config(3840, 2160),  // 8_294_400 px
        )
        assertEquals(
            config(1920, 1080).imageSize,
            ARRecorder.pickCameraConfig(configs, Size(1920, 1080))!!.imageSize,
        )
    }

    @Test
    fun `requesting 1080p on a Pixel-class config list does NOT return the 640x480 default`() {
        // The exact bug from #1065: ARCore's default is the low-res config, but a 1080p
        // request must escape it.
        val configs = listOf(config(640, 480), config(1280, 960), config(1920, 1080))
        val picked = ARRecorder.pickCameraConfig(configs, Size(1920, 1080))!!
        assertEquals(1920, picked.imageSize.width)
        assertEquals(1080, picked.imageSize.height)
    }

    @Test
    fun `tie on absolute pixel distance breaks towards the higher-resolution config`() {
        // Request 1_000_000 px. Two configs are equidistant: 800x1000 (800_000, -200_000)
        // and 1000x1200 (1_200_000, +200_000). The higher-res one must win.
        val low = config(800, 1000)
        val high = config(1000, 1200)
        val picked = ARRecorder.pickCameraConfig(listOf(low, high), Size(1000, 1000))!!
        assertEquals(high.imageSize, picked.imageSize)
    }

    @Test
    fun `request smaller than every available config still returns the closest (smallest)`() {
        val configs = listOf(config(1280, 720), config(1920, 1080), config(3840, 2160))
        val picked = ARRecorder.pickCameraConfig(configs, Size(320, 240))!!
        assertEquals(config(1280, 720).imageSize, picked.imageSize)
    }

    @Test
    fun `active session changes resolution before recording and restores it after stopping`() {
        val low = config(640, 480)
        val high = config(1920, 1080)
        // Start from the second supported resolution, as on the AR bench regression case.
        val session = ARRecorderTest.FakeSession(
            supportedCameraConfigs = listOf(low, high),
            initialCameraConfig = high,
            isRunning = true,
        )
        val recorder = ARRecorder()

        assertTrue(recorder.start(session, outFile, recordingResolution = low.imageSize))
        assertEquals(ARRecorder.State.RECORDING, recorder.state)
        assertEquals(low.imageSize, session.cameraConfig.imageSize)
        assertTrue(session.isRunning)
        assertEquals(listOf("pause", "camera:640x480", "resume", "start"), session.events)

        assertEquals(outFile, recorder.stop())
        assertSame(high, session.cameraConfig)
        assertTrue(session.isRunning)
        assertEquals(ARRecorder.State.IDLE, recorder.state)
        assertEquals(
            listOf("pause", "camera:640x480", "resume", "start", "stop",
                "pause", "camera:1920x1080", "resume"),
            session.events,
        )
    }

    @Test
    fun `an already paused session stays paused on both start and stop`() {
        val low = config(640, 480)
        val high = config(1920, 1080)
        val session = ARRecorderTest.FakeSession(supportedCameraConfigs = listOf(low, high))
        val recorder = ARRecorder()

        assertTrue(recorder.start(session, outFile, recordingResolution = high.imageSize))
        assertFalse(session.isRunning)
        recorder.stop()

        assertSame(low, session.cameraConfig)
        assertFalse(session.isRunning)
        assertEquals(listOf("camera:1920x1080", "start", "stop", "camera:640x480"), session.events)
    }

    @Test
    fun `stop after a lifecycle pause does not resume the session`() {
        val low = config(640, 480)
        val high = config(1920, 1080)
        val session = ARRecorderTest.FakeSession(
            supportedCameraConfigs = listOf(low, high), isRunning = true,
        )
        val recorder = ARRecorder()
        assertTrue(recorder.start(session, outFile, recordingResolution = high.imageSize))
        session.pause()
        session.events.clear()

        recorder.stop()

        assertSame(low, session.cameraConfig)
        assertFalse(session.isRunning)
        assertEquals(listOf("camera:640x480"), session.events)
    }

    @Test
    fun `equivalent config wrappers skip setter pause and restoration`() {
        val original = config(1920, 1080)
        val equivalent = config(1920, 1080)
        val session = ARRecorderTest.FakeSession(
            supportedCameraConfigs = listOf(equivalent),
            initialCameraConfig = original,
            isRunning = true,
        )
        val recorder = ARRecorder()

        assertTrue(recorder.start(session, outFile, recordingResolution = equivalent.imageSize))
        recorder.stop()

        assertSame(original, session.cameraConfig)
        assertNull(session.lastSetCameraConfig)
        assertEquals(listOf("start", "stop"), session.events)
        assertTrue(session.isRunning)
    }

    @Test
    fun `same CPU size with a different camera stream or sensor mode is a real change`() {
        val size = Size(1920, 1080)
        val alternatives = listOf(
            FakeCameraConfig(size, id = "1"),
            FakeCameraConfig(size, texture = Size(1280, 720)),
            FakeCameraConfig(size, fps = Range(60, 60)),
            FakeCameraConfig(size, depth = CameraConfig.DepthSensorUsage.REQUIRE_AND_USE),
            FakeCameraConfig(size, stereo = CameraConfig.StereoCameraUsage.REQUIRE_AND_USE),
        )
        for (original in alternatives) {
            val selected = config(1920, 1080)
            val session = ARRecorderTest.FakeSession(
                supportedCameraConfigs = listOf(selected),
                initialCameraConfig = original,
                isRunning = true,
            )
            val recorder = ARRecorder()

            assertTrue(recorder.start(session, outFile, recordingResolution = size))
            assertSame(selected, session.cameraConfig)
            recorder.stop()

            assertSame(original, session.cameraConfig)
            assertEquals(2, session.events.count { it == "pause" })
            assertTrue(session.isRunning)
        }
    }

    @Test
    fun `failed start restores the config while paused and resumes the active session`() {
        checkFailedStart(RecordingFailedException("disk full"))
    }

    @Test
    fun `runtime failure starting recording also restores the config and resumes`() {
        checkFailedStart(IllegalStateException("native start failed"))
    }

    private fun checkFailedStart(failure: Exception) {
        val low = config(640, 480)
        val high = config(1920, 1080)
        val session = ARRecorderTest.FakeSession(
            supportedCameraConfigs = listOf(low, high),
            isRunning = true,
            startRecordingException = lazy { failure },
            failOnStartRecordingFromCall = 1,
        )
        val recorder = ARRecorder()

        assertFalse(recorder.start(session, outFile, recordingResolution = high.imageSize))

        assertEquals(ARRecorder.State.ERROR, recorder.state)
        assertSame(low, session.cameraConfig)
        assertTrue(session.isRunning)
        assertEquals(
            listOf("pause", "camera:1920x1080", "resume", "start",
                "pause", "camera:640x480", "resume"),
            session.events,
        )
    }

    @Test
    fun `failed stop still restores while paused and resumes the active session`() {
        val low = config(640, 480)
        val high = config(1920, 1080)
        val session = ARRecorderTest.FakeSession(
            supportedCameraConfigs = listOf(low, high), isRunning = true,
            stopRecordingException = lazy { RecordingFailedException("I/O error") },
        )
        val recorder = ARRecorder()
        assertTrue(recorder.start(session, outFile, recordingResolution = high.imageSize))
        session.events.clear()

        assertNull(recorder.stop())

        assertEquals(ARRecorder.State.ERROR, recorder.state)
        assertSame(low, session.cameraConfig)
        assertTrue(session.isRunning)
        assertEquals(listOf("stop", "pause", "camera:640x480", "resume"), session.events)
    }

    @Test
    fun `a rejected setter resumes without saving a config to restore`() {
        val low = config(640, 480)
        val high = config(1920, 1080)
        val session = ARRecorderTest.FakeSession(
            supportedCameraConfigs = listOf(low, high), isRunning = true,
        ).apply { cameraConfigException = IllegalArgumentException("invalid config") }
        val recorder = ARRecorder()

        assertFalse(recorder.start(session, outFile, recordingResolution = high.imageSize))
        recorder.stop()

        assertSame(low, session.cameraConfig)
        assertNull(session.lastSetCameraConfig)
        assertTrue(session.isRunning)
        assertEquals(listOf("pause", "resume"), session.events)
    }

    @Test
    fun `failed restoration retains the original config for another stop attempt`() {
        val low = config(640, 480)
        val high = config(1920, 1080)
        val session = ARRecorderTest.FakeSession(
            supportedCameraConfigs = listOf(low, high), isRunning = true,
        )
        val recorder = ARRecorder()
        assertTrue(recorder.start(session, outFile, recordingResolution = high.imageSize))
        session.cameraConfigException = IllegalStateException("restore failed")
        // The recording itself went well: the camera must not cost the app its file.
        assertEquals(outFile, recorder.stop())
        assertEquals(ARRecorder.State.ERROR, recorder.state)
        assertSame(high, session.cameraConfig)
        assertTrue(session.isRunning)

        session.cameraConfigException = null
        session.events.clear()
        assertEquals(outFile, recorder.stop())

        assertSame(low, session.cameraConfig)
        assertTrue(session.isRunning)
        assertEquals(listOf("pause", "camera:640x480", "resume"), session.events)
        session.events.clear()
        assertTrue(recorder.start(session, outFile))
        recorder.stop()
        assertEquals(listOf("start", "stop"), session.events)
    }

    @Test
    fun `an image open during a start prevents recording but the camera restarts with its own config`() {
        val low = config(640, 480)
        val high = config(1920, 1080)
        val session = ARRecorderTest.FakeSession(
            supportedCameraConfigs = listOf(low, high), isRunning = true,
        ).apply {
            openCameraImages = 1
            // Only the app can close its image: here, right after ARCore refused to resume.
            onResumeRefused = { openCameraImages = 0 }
        }
        val recorder = ARRecorder()

        assertFalse(recorder.start(session, outFile, recordingResolution = high.imageSize))
        assertEquals(ARRecorder.State.ERROR, recorder.state)
        assertEquals("acquired camera images are still open", recorder.errorMessage)
        assertSame(low, session.cameraConfig)
        assertTrue(session.isRunning)
        assertEquals(0, session.startRecordingCount)
        assertEquals(
            listOf("pause", "camera:1920x1080", "resume", "camera:640x480", "resume"),
            session.events,
        )

        assertTrue(recorder.start(session, outFile, recordingResolution = high.imageSize))
        recorder.stop()
        assertSame(low, session.cameraConfig)
        assertTrue(session.isRunning)
    }

    @Test
    fun `an image open during a stop costs neither the file nor the camera`() {
        val low = config(640, 480)
        val high = config(1920, 1080)
        val session = ARRecorderTest.FakeSession(
            supportedCameraConfigs = listOf(low, high), isRunning = true,
        )
        val recorder = ARRecorder()
        assertTrue(recorder.start(session, outFile, recordingResolution = high.imageSize))
        session.openCameraImages = 1
        session.onResumeRefused = { session.openCameraImages = 0 }

        assertEquals(outFile, recorder.stop())

        assertSame(low, session.cameraConfig)
        assertTrue(session.isRunning)
        assertEquals(ARRecorder.State.IDLE, recorder.state)
        assertNull(recorder.errorMessage)
    }

    @Test
    fun `an image that stays open is reported and nothing resumes the session behind the app`() {
        val low = config(640, 480)
        val high = config(1920, 1080)
        val session = ARRecorderTest.FakeSession(
            supportedCameraConfigs = listOf(low, high), isRunning = true,
        ).apply { openCameraImages = 1 }
        val recorder = ARRecorder()

        assertFalse(recorder.start(session, outFile, recordingResolution = high.imageSize))
        assertTrue(recorder.errorMessage!!.contains("The camera did not restart"))
        assertSame(low, session.cameraConfig)
        assertFalse(session.isRunning)

        // This app drives its own Session: from now on, it alone knows whether it may run.
        session.openCameraImages = 0
        recorder.stop()
        assertFalse(session.isRunning)
        session.resume()
        assertTrue(recorder.start(session, outFile, recordingResolution = high.imageSize))
        recorder.stop()
        assertTrue(session.isRunning)
    }

    @Test
    fun `a new take at the same resolution after a pause leaves the camera alone`() {
        val low = config(640, 480)
        val high = config(1920, 1080)
        val session = ARRecorderTest.FakeSession(
            supportedCameraConfigs = listOf(low, high), isRunning = true,
        )
        val recorder = ARRecorder()
        val nextFile = File(temporaryFolder.root, "next.mp4")
        assertTrue(recorder.start(session, outFile, recordingResolution = high.imageSize))
        session.pause()
        session.events.clear()
        session.onResumed = {
            session.onResumed = {}
            assertTrue(recorder.start(session, nextFile, recordingResolution = high.imageSize))
        }

        session.resume()

        assertEquals(listOf("resume", "start"), session.events)
        assertEquals(ARRecorder.State.RECORDING, recorder.state)
        assertSame(high, session.cameraConfig)
        // The config from before the first take is not forgotten.
        assertEquals(nextFile, recorder.stop())
        assertSame(low, session.cameraConfig)
        assertTrue(session.isRunning)
    }

    @Test
    fun `a new take at another resolution after a pause restarts the camera once`() {
        val low = config(640, 480)
        val medium = config(1280, 720)
        val high = config(1920, 1080)
        val session = ARRecorderTest.FakeSession(
            supportedCameraConfigs = listOf(low, medium, high), isRunning = true,
        )
        val recorder = ARRecorder()
        assertTrue(recorder.start(session, outFile, recordingResolution = high.imageSize))
        session.pause()
        session.resume()
        session.events.clear()

        assertTrue(recorder.start(session, outFile, recordingResolution = medium.imageSize))
        assertEquals(listOf("pause", "camera:1280x720", "resume", "start"), session.events)
        session.pause()
        session.resume()
        session.events.clear()

        // Back to the config from before the first take: stop() has nothing left to restore.
        assertTrue(recorder.start(session, outFile, recordingResolution = low.imageSize))
        assertEquals(outFile, recorder.stop())
        assertEquals(listOf("pause", "camera:640x480", "resume", "start", "stop"), session.events)
        assertSame(low, session.cameraConfig)
    }

    @Test
    fun `detached resolution recording cannot block a replacement session`() {
        // Detach itself forgets restoration, whether or not a later stop resets the UI.
        for (stopAfterDetach in listOf(false, true)) {
            val low = config(640, 480)
            val high = config(1920, 1080)
            val first = ARRecorderTest.FakeSession(
                supportedCameraConfigs = listOf(low, high), isRunning = true,
            )
            val recorder = ARRecorder()
            assertTrue(recorder.start(first, outFile, recordingResolution = high.imageSize))
            first.pause()
            recorder.detach()
            if (stopAfterDetach) assertEquals(outFile, recorder.stop())
            recorder.clearError()

            val replacementConfig = config(1280, 720)
            val replacement = ARRecorderTest.FakeSession(
                initialCameraConfig = replacementConfig, isRunning = true,
            )
            val nextFile = File(temporaryFolder.root, "replacement.mp4")
            assertTrue(recorder.start(replacement, nextFile))
            assertEquals(ARRecorder.State.RECORDING, recorder.state)
            assertEquals(nextFile, recorder.recordingFile)
            assertEquals(nextFile, recorder.stop())

            assertEquals(0, first.stopRecordingCount)
            assertSame(low, first.cameraConfig)
            assertEquals(listOf("start", "stop"), replacement.events)
            assertSame(replacementConfig, replacement.cameraConfig)
            assertNull(replacement.lastSetCameraConfig)
        }
    }

    @Test
    fun `publishing a replacement session restores the old session only`() {
        val low = config(640, 480)
        val high = config(1920, 1080)
        val first = ARRecorderTest.FakeSession(
            supportedCameraConfigs = listOf(low, high), isRunning = true,
        )
        val recorder = ARRecorder()
        assertTrue(recorder.start(first, outFile, recordingResolution = high.imageSize))
        first.pause()

        val replacement = ARRecorderTest.FakeSession(initialCameraConfig = low)
        recorder.recordFrame(replacement)
        assertTrue(recorder.start(outFile))
        recorder.stop()

        assertEquals(listOf("start", "stop"), replacement.events)
        assertNull(replacement.lastSetCameraConfig)
        assertSame(low, first.cameraConfig)
    }

    @Test
    fun `detach restores pending config after native auto stop`() {
        val low = config(640, 480)
        val high = config(1920, 1080)
        val session = ARRecorderTest.FakeSession(
            supportedCameraConfigs = listOf(low, high), isRunning = true,
        )
        val recorder = ARRecorder()
        assertTrue(recorder.start(session, outFile, recordingResolution = high.imageSize))
        session.pause()
        session.resume()
        recorder.recordFrame(session)
        assertEquals(ARRecorder.State.RECORDING, recorder.state)
        assertEquals(RecordingStatus.NONE, session.recordingStatus)

        assertSame(high, session.cameraConfig)
        recorder.detach()
        assertSame(low, session.cameraConfig)
        assertTrue(session.isRunning)
        assertEquals(0, session.stopRecordingCount)
        assertTrue(recorder.start(session, outFile))
        recorder.stop()
    }

    @Test
    fun `native IO failure retains the original config until cleanup and preserves the error`() {
        val low = config(640, 480)
        val high = config(1920, 1080)
        val session = ARRecorderTest.FakeSession(
            supportedCameraConfigs = listOf(low, high), isRunning = true,
        )
        val recorder = ARRecorder()
        assertTrue(recorder.start(session, outFile, recordingResolution = high.imageSize))
        session.recordingStatusValue = RecordingStatus.IO_ERROR
        recorder.recordFrame(session)
        assertEquals(ARRecorder.State.IO_ERROR, recorder.state)
        val error = recorder.errorMessage
        assertEquals(1, session.stopRecordingCount)
        recorder.recordFrame(session)
        recorder.detach()
        assertSame(low, session.cameraConfig)
        assertTrue(session.isRunning)
        assertEquals(1, session.stopRecordingCount)
        assertEquals(ARRecorder.State.IO_ERROR, recorder.state)
        assertEquals(error, recorder.errorMessage)
        assertTrue(recorder.start(session, outFile))
        assertNull(recorder.errorMessage)
        recorder.stop()
    }

    @Test
    fun `an IO failure frees the native recorder and stop returns what was written`() {
        val recorder = ARRecorder()
        val session = ARRecorderTest.FakeSession(isRunning = true)
        assertTrue(recorder.start(session, outFile))
        session.recordingStatusValue = RecordingStatus.IO_ERROR
        recorder.recordFrame(session)

        assertEquals(outFile, recorder.stop())
        assertEquals(1, session.stopRecordingCount)
        assertEquals(ARRecorder.State.IO_ERROR, recorder.state)

        // The documented retry, without a stop() in between: ARCore must not refuse a second take.
        assertTrue(recorder.start(session, outFile))
        session.recordingStatusValue = RecordingStatus.IO_ERROR
        recorder.recordFrame(session)
        assertTrue(recorder.start(session, outFile))
        assertEquals(ARRecorder.State.RECORDING, recorder.state)
        assertNull(recorder.errorMessage)
        assertEquals(outFile, recorder.stop())
    }

    @Test
    fun `stop does not return a file that ARCore could not close after an IO failure`() {
        val recorder = ARRecorder()
        val session = ARRecorderTest.FakeSession(
            isRunning = true, stopRecordingException = lazy { RecordingFailedException("disk full") },
        )
        assertTrue(recorder.start(session, outFile))
        session.recordingStatusValue = RecordingStatus.IO_ERROR
        recorder.recordFrame(session)

        assertNull(recorder.stop())
        assertEquals(ARRecorder.State.IO_ERROR, recorder.state)
        assertNull(recorder.stop())
    }

    @Test
    fun `calls from the callbacks of a camera change neither undo it nor lose the session`() {
        val low = config(640, 480)
        val high = config(1920, 1080)
        val session = ARRecorderTest.FakeSession(
            supportedCameraConfigs = listOf(low, high), isRunning = true,
        )
        val recorder = ARRecorder()
        val nested = mutableListOf<File?>()
        session.onPaused = {
            nested += recorder.stop()
            recorder.detach()
        }
        session.onResumed = {
            nested += recorder.stop()
            assertFalse(recorder.start(session, File(temporaryFolder.root, "nested.mp4")))
        }

        assertTrue(recorder.start(session, outFile, recordingResolution = high.imageSize))
        assertEquals(ARRecorder.State.RECORDING, recorder.state)
        assertSame(high, session.cameraConfig)
        assertEquals(listOf("pause", "camera:1920x1080", "resume", "start"), session.events)

        assertEquals(outFile, recorder.stop())
        assertEquals(ARRecorder.State.IDLE, recorder.state)
        assertNull(recorder.errorMessage)
        assertSame(low, session.cameraConfig)
        assertEquals(1, session.startRecordingCount)
        assertEquals(1, session.stopRecordingCount)
        // The outer stop() alone hands the file over.
        assertEquals(List<File?>(4) { null }, nested)
    }

    @Test
    fun `a front camera session records with the closest front config`() {
        val front = CameraConfig.FacingDirection.FRONT
        val low = FakeCameraConfig(Size(640, 480), id = "1", facing = front)
        val high = FakeCameraConfig(Size(1280, 720), id = "1", facing = front)
        val session = ARRecorderTest.FakeSession(
            supportedCameraConfigs = listOf(config(640, 480), config(1920, 1080), low, high),
            initialCameraConfig = low,
            isRunning = true,
        )
        val recorder = ARRecorder()

        assertTrue(recorder.start(session, outFile, recordingResolution = Size(1920, 1080)))
        assertSame(high, session.cameraConfig)
        assertEquals(outFile, recorder.stop())
        assertSame(low, session.cameraConfig)
    }

    @Test
    fun `a front camera without a matching config keeps its own and still records`() {
        val only = FakeCameraConfig(Size(640, 480), id = "1", facing = CameraConfig.FacingDirection.FRONT)
        val session = ARRecorderTest.FakeSession(
            supportedCameraConfigs = listOf(config(640, 480), config(1920, 1080)),
            initialCameraConfig = only,
            isRunning = true,
        )
        val recorder = ARRecorder()

        assertTrue(recorder.start(session, outFile, recordingResolution = Size(1920, 1080)))
        assertSame(only, session.cameraConfig)
        assertEquals(listOf("start"), session.events)
        recorder.stop()
    }

    @Test
    fun `new start restores pending config before recording without a resolution`() {
        val low = config(640, 480)
        val high = config(1920, 1080)
        val session = ARRecorderTest.FakeSession(
            supportedCameraConfigs = listOf(low, high), isRunning = true,
        )
        val recorder = ARRecorder()
        assertTrue(recorder.start(session, outFile, recordingResolution = high.imageSize))
        session.pause()
        session.resume()
        recorder.recordFrame(session)
        assertTrue(recorder.start(outFile))
        assertSame(low, session.cameraConfig)
        assertEquals(ARRecorder.State.RECORDING, recorder.state)
        recorder.stop()
    }

    @Test
    fun `duplicate starts without a config swap cannot replace the original recording`() {
        // Exercise both ERROR from a duplicate start and IDLE after clearing that error.
        for (clearError in listOf(false, true)) {
            val low = config(640, 480)
            val high = config(1920, 1080)
            val session = ARRecorderTest.FakeSession(
                supportedCameraConfigs = listOf(low, high), isRunning = true,
            )
            val recorder = ARRecorder()
            assertTrue(recorder.start(session, outFile))
            val originalConfig = session.lastConfig
            val rejectedFile = File(temporaryFolder.root, "rejected.mp4")

            assertFalse(recorder.start(rejectedFile))
            assertEquals(ARRecorder.State.ERROR, recorder.state)
            if (clearError) recorder.clearError()
            recorder.recordFrame(session)

            assertFalse(recorder.start(session, rejectedFile, recordingResolution = high.imageSize))
            assertEquals(ARRecorder.State.ERROR, recorder.state)
            assertEquals(listOf("start"), session.events)
            assertEquals(1, session.startRecordingCount)
            assertEquals(0, session.stopRecordingCount)
            assertSame(originalConfig, session.lastConfig)
            assertEquals(outFile, recorder.recordingFile)
            assertSame(low, session.cameraConfig)
            assertTrue(session.isRunning)

            assertEquals(outFile, recorder.stop())
            assertEquals(listOf("start", "stop"), session.events)
            // Stopping the active take permits a new take with another resolution.
            assertTrue(recorder.start(session, outFile, recordingResolution = high.imageSize))
            assertSame(high, session.cameraConfig)
            assertEquals(2, session.startRecordingCount)
            recorder.stop()
        }
    }

    @Test
    fun `duplicate start does not pause or lose the original restore config`() {
        val low = config(640, 480)
        val high = config(1920, 1080)
        val session = ARRecorderTest.FakeSession(
            supportedCameraConfigs = listOf(low, high), isRunning = true,
        )
        val recorder = ARRecorder()
        assertTrue(recorder.start(session, outFile, recordingResolution = high.imageSize))
        session.events.clear()

        repeat(2) {
            assertFalse(recorder.start(session, outFile, recordingResolution = low.imageSize))
        }
        assertTrue(session.events.isEmpty())
        assertSame(high, session.cameraConfig)
        recorder.stop()
        assertSame(low, session.cameraConfig)
        assertTrue(session.isRunning)
    }

    @Test
    fun `known running session is paused before setter and saves the swap before resuming`() {
        checkKnownLifecycleChange(initiallyRunning = true)
    }

    @Test
    fun `known paused session applies the config without resuming`() {
        checkKnownLifecycleChange(initiallyRunning = false)
    }

    private fun checkKnownLifecycleChange(initiallyRunning: Boolean) {
        val session = ARRecorderTest.FakeSession(isRunning = initiallyRunning)
        val selected = config(1920, 1080)
        changeRecordingCameraConfig(
            isResumed = initiallyRunning,
            pause = session::pause,
            resume = session::resume,
            setCameraConfig = { session.cameraConfig = selected },
            onChanged = { session.events += "saved" },
        )
        assertSame(selected, session.cameraConfig)
        assertEquals(initiallyRunning, session.isRunning)
        assertEquals(
            if (initiallyRunning) listOf("pause", "camera:1920x1080", "saved", "resume")
            else listOf("camera:1920x1080", "saved"),
            session.events,
        )
    }
}
