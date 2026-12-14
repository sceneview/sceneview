package io.github.sceneview.ar

import com.google.ar.core.PlaybackStatus
import io.github.sceneview.ar.camera.STALE_CAMERA_COVER_TIMEOUT_NANOS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A view whose camera stopped keeps the camera image it last presented (#5137): the default
 * lifecycle pauses the session as a `NavHost` exit transition starts, and the frame presented right
 * after that sampled a camera texture ARCore no longer fed. The same buffer protects a retained
 * viewport during the first ticks after returning from a system overlay (#4493).
 */
class ARFramePresentGateTest {
    private var nowNanos = 0L
    private val gate = ARFramePresentGate { nowNanos }

    private fun present(
        sessionIsClosed: Boolean? = false,
        hostIsResumed: Boolean = true,
        cameraInUseByAnotherSession: Boolean = false,
        boundCameraTimestamp: Long? = 100L,
        hasNewArFrame: Boolean = false,
        sceneChanged: Boolean = false,
        framesOwed: Int = 0,
    ) = gate.shouldPresent(
        sessionIsClosed = sessionIsClosed,
        hostIsResumed = hostIsResumed,
        cameraInUseByAnotherSession = cameraInUseByAnotherSession,
        hasCameraStream = boundCameraTimestamp != null,
        boundCameraTimestamp = boundCameraTimestamp ?: 0L,
        hasNewArFrame = hasNewArFrame,
        sceneChanged = sceneChanged,
        framesOwed = framesOwed,
    )

    @Test
    fun `a running session presents a new camera image`() {
        assertTrue(present(hasNewArFrame = true))
    }

    @Test
    fun `a running session presents a virtual content change between two camera images`() {
        assertTrue(present(sceneChanged = true))
    }

    @Test
    fun `a running session skips a tick with nothing new`() {
        assertFalse(present())
    }

    @Test
    fun `a paused host cannot overwrite the surface even if a resize owes a frame`() {
        gate.onPresented(100L)
        gate.onHostPaused(100L)

        assertFalse(present(hostIsResumed = false, sceneChanged = true, framesOwed = 1))
    }

    @Test
    fun `the queued camera draw finishes before pause invalidates its texture`() {
        gate.onPresented(100L)
        val calls = mutableListOf<String>()
        val drained = gate.pauseForHost(
            // A newer image was bound but beginFrame declined it.
            timestampToHold = 200L,
            sessionIsResumed = true,
            flushAndWait = { timeout ->
                assertTrue(timeout in 1L..1_000_000_000L)
                calls += "finish"
                true
            },
            pauseSession = { calls += "pause" },
        )

        assertTrue(drained)
        assertEquals(listOf("finish", "pause"), calls)
        gate.onHostResumed(sessionIsResumed = true)
        assertFalse(present(boundCameraTimestamp = 200L, sceneChanged = true))
        assertTrue(present(boundCameraTimestamp = 300L))
    }

    @Test
    fun `no wait without a submitted camera image on a retained surface or a running session`() {
        var pauses = 0
        fun pause(running: Boolean) = gate.pauseForHost(
            timestampToHold = 100L,
            sessionIsResumed = running,
            flushAndWait = { error("Unnecessary backend wait") },
            pauseSession = { pauses++ },
        )

        pause(running = true)
        gate.onPresented(100L)
        pause(running = false)
        gate.onSurfaceDestroyed()
        pause(running = true)
        assertEquals(3, pauses)
    }

    @Test
    fun `a timeout releases the camera even for the last draw of a finished recording`() {
        gate.onPresented(100L)
        var pauses = 0
        val drained = gate.pauseForHost(
            timestampToHold = cameraTimestampToHold(100L, PlaybackStatus.FINISHED),
            sessionIsResumed = true,
            flushAndWait = { false },
            pauseSession = { pauses++ },
        )

        assertFalse(drained)
        assertEquals(1, pauses)
        gate.onHostResumed(sessionIsResumed = true)
        assertTrue(present(sceneChanged = true))
    }

    @Test
    fun `a backend exception cannot skip camera release`() {
        gate.onPresented(100L)
        var pauses = 0
        assertThrows(IllegalStateException::class.java) {
            gate.pauseForHost(
                timestampToHold = 100L,
                sessionIsResumed = true,
                flushAndWait = { error("Backend failure") },
                pauseSession = { pauses++ },
            )
        }
        assertEquals(1, pauses)
    }

    @Test
    fun `resume keeps the last image through missing and duplicate camera frames`() {
        gate.onPresented(100L)
        gate.onHostPaused(100L)
        gate.onHostResumed(sessionIsResumed = true)

        // A node animation or an owed frame cannot overwrite the retained buffer during warm-up.
        assertFalse(present(boundCameraTimestamp = 0L, sceneChanged = true, framesOwed = 1))
        assertFalse(present(sceneChanged = true))
        // A new ARCore timestamp alone is insufficient if the stream could not bind its texture.
        assertFalse(present(hasNewArFrame = true, sceneChanged = true, framesOwed = 1))
    }

    @Test
    fun `pause resume bind and present keep the last image until the fresh one reaches the surface`() {
        var boundTimestamp = 100L
        gate.onPresented(boundTimestamp)
        gate.onHostPaused(cameraTimestampToHold(boundTimestamp, PlaybackStatus.OK))
        assertFalse(present(hostIsResumed = false, boundCameraTimestamp = boundTimestamp, sceneChanged = true))
        gate.onHostResumed(sessionIsResumed = true)

        // ARCore returned a newer frame, but the camera stream still holds the old image.
        assertFalse(present(boundCameraTimestamp = boundTimestamp, hasNewArFrame = true))

        boundTimestamp = 200L
        assertTrue(present(boundCameraTimestamp = boundTimestamp))
        // Filament declined the first submission. The next tick may have the same timestamp.
        assertTrue(present(boundCameraTimestamp = boundTimestamp))

        gate.onPresented(boundTimestamp)
        assertFalse(present(boundCameraTimestamp = boundTimestamp))
        assertTrue(present(boundCameraTimestamp = boundTimestamp, sceneChanged = true))
    }

    @Test
    fun `a failed resume with the host still resumed keeps drawing its nodes`() {
        gate.onPresented(100L)
        gate.onHostPaused(100L)
        assertFalse(present(hostIsResumed = false, sceneChanged = true))

        // CameraNotAvailableException on return from Home: the session is not resumed, the host
        // is, and #5132 keeps the scene alive in that state.
        gate.onHostResumed(sessionIsResumed = false)
        assertTrue(present(sceneChanged = true))
    }

    @Test
    fun `the hold times out from resume even when no new frame arrives`() {
        gate.onPresented(100L)
        gate.onHostPaused(100L)
        nowNanos += 2 * STALE_CAMERA_COVER_TIMEOUT_NANOS
        gate.onHostResumed(sessionIsResumed = true)
        assertFalse(present(sceneChanged = true))

        nowNanos += STALE_CAMERA_COVER_TIMEOUT_NANOS - 1
        assertFalse(present(sceneChanged = true))
        nowNanos++
        assertTrue(present(sceneChanged = true))
    }

    @Test
    fun `a viewport size change releases the hold and a repeated size keeps it`() {
        gate.onSurfaceResized(width = 800, height = 600)
        gate.onPresented(100L)
        gate.onHostPaused(100L)
        gate.onHostResumed(sessionIsResumed = true)

        gate.onSurfaceResized(width = 800, height = 600)
        assertFalse(present(framesOwed = 1))
        gate.onSurfaceResized(width = 800, height = 400)
        assertTrue(present(framesOwed = 1))
    }

    @Test
    fun `a second pause requires an image different from the one already bound at that pause`() {
        gate.onPresented(100L)
        gate.onHostPaused(100L)
        gate.onHostResumed(sessionIsResumed = true)
        assertTrue(present(boundCameraTimestamp = 200L, hasNewArFrame = true))

        // A new interruption arrived before that eligible frame was submitted.
        gate.onHostPaused(200L)
        gate.onHostResumed(sessionIsResumed = true)
        assertFalse(present(boundCameraTimestamp = 200L, sceneChanged = true))
        assertTrue(present(boundCameraTimestamp = 300L))
    }

    @Test
    fun `a replacement surface can receive its owed frame under the startup cover`() {
        gate.onPresented(100L)
        gate.onHostPaused(100L)
        gate.onSurfaceDestroyed()
        gate.onHostResumed(sessionIsResumed = true)

        assertTrue(present(framesOwed = 1))
    }

    @Test
    fun `a bound image that was never submitted does not freeze startup`() {
        gate.onHostPaused(100L)
        gate.onHostResumed(sessionIsResumed = true)

        assertTrue(present(framesOwed = 1))
    }

    @Test
    fun `a camera stream removed during a pause does not freeze virtual content`() {
        gate.onPresented(100L)
        gate.onHostPaused(100L)
        gate.onHostResumed(sessionIsResumed = true)

        assertTrue(present(boundCameraTimestamp = null, sceneChanged = true))
    }

    @Test
    fun `finished playback can keep drawing virtual content after resume`() {
        gate.onPresented(100L)
        gate.onHostPaused(cameraTimestampToHold(100L, PlaybackStatus.FINISHED))
        gate.onHostResumed(sessionIsResumed = true)

        assertTrue(present(sceneChanged = true))
    }

    @Test
    fun `only live camera or active playback with an image supplies a timestamp to hold`() {
        assertEquals(100L, cameraTimestampToHold(100L, PlaybackStatus.NONE))
        assertEquals(100L, cameraTimestampToHold(100L, PlaybackStatus.OK))
        assertEquals(0L, cameraTimestampToHold(100L, PlaybackStatus.FINISHED))
        assertEquals(0L, cameraTimestampToHold(100L, playbackStatus = null))
        assertEquals(0L, cameraTimestampToHold(0L, PlaybackStatus.NONE))
    }

    @Test
    fun `no session or a closed one presents nothing, owed frame or not`() {
        assertFalse(present(sessionIsClosed = null, hasNewArFrame = true, framesOwed = 1))
        assertFalse(present(sessionIsClosed = true, sceneChanged = true, framesOwed = 1))
    }

    @Test
    fun `a view waiting for the camera can still pay a new swap chain the frame it owes`() {
        assertTrue(present(cameraInUseByAnotherSession = true, framesOwed = 1))
    }

    @Test
    fun `a resumed host keeps its last buffer until it gets the camera back`() {
        gate.onPresented(100L)
        gate.onHostPaused(100L)
        gate.onHostResumed(sessionIsResumed = true)

        assertFalse(present(cameraInUseByAnotherSession = true, boundCameraTimestamp = 200L, framesOwed = 1))
        assertTrue(present(boundCameraTimestamp = 200L, framesOwed = 1))
    }

    @Test
    fun `a view that has never bound a camera image can still present virtual content`() {
        assertTrue(present(cameraInUseByAnotherSession = true, boundCameraTimestamp = 0L, sceneChanged = true))
    }

    @Test
    fun `a resumed host can redraw virtual content outside a lifecycle interruption`() {
        // An app can pause the session directly while its lifecycle is still resumed.
        assertTrue(present(sceneChanged = true))
    }

    @Test
    fun `a camera taken by another view keeps its last image while content changes`() {
        assertFalse(present(cameraInUseByAnotherSession = true, sceneChanged = true))
    }
}
