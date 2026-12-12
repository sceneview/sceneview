package io.github.sceneview.ar

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ARFramePresentGateTest {
    private val gate = ARFramePresentGate()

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
    fun `resume keeps the last image through missing and duplicate camera frames`() {
        gate.onPresented(100L)
        gate.onHostPaused(100L)

        // A node animation or resize cannot overwrite the surface during camera warm-up.
        assertFalse(present(boundCameraTimestamp = 0L, sceneChanged = true, framesOwed = 1))
        assertFalse(present(sceneChanged = true))
        // A new ARCore timestamp alone is insufficient if the stream could not bind its texture.
        assertFalse(present(hasNewArFrame = true, sceneChanged = true, framesOwed = 1))
    }

    @Test
    fun `the fresh image stays eligible until presentation succeeds`() {
        gate.onPresented(100L)
        gate.onHostPaused(100L)

        assertTrue(present(boundCameraTimestamp = 200L, hasNewArFrame = true))
        // Filament declined the first submission. The next tick may have the same timestamp.
        assertTrue(present(boundCameraTimestamp = 200L))

        gate.onPresented(200L)
        assertFalse(present(boundCameraTimestamp = 200L))
        assertTrue(present(boundCameraTimestamp = 200L, sceneChanged = true))
    }

    @Test
    fun `a second pause requires an image different from the one already bound at that pause`() {
        gate.onPresented(100L)
        gate.onHostPaused(100L)
        assertTrue(present(boundCameraTimestamp = 200L, hasNewArFrame = true))

        // A new interruption arrived before that eligible frame was submitted.
        gate.onHostPaused(200L)
        assertFalse(present(boundCameraTimestamp = 200L, sceneChanged = true))
        assertTrue(present(boundCameraTimestamp = 300L))
    }

    @Test
    fun `a replacement surface can receive its owed frame under the startup cover`() {
        gate.onPresented(100L)
        gate.onHostPaused(100L)
        gate.onSurfaceDestroyed()

        assertTrue(present(framesOwed = 1))
    }

    @Test
    fun `a bound image that was never submitted does not freeze startup`() {
        gate.onHostPaused(100L)

        assertTrue(present(framesOwed = 1))
    }

    @Test
    fun `a camera stream removed during a pause does not freeze virtual content`() {
        gate.onPresented(100L)
        gate.onHostPaused(100L)

        assertTrue(present(boundCameraTimestamp = null, sceneChanged = true))
    }

    @Test
    fun `playback with no new image can keep drawing virtual content after resume`() {
        gate.onPresented(100L)
        gate.onHostPaused(boundLiveCameraTimestamp = 0L)

        assertTrue(present(sceneChanged = true))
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
