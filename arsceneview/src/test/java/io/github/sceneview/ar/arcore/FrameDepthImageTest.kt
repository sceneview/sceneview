package io.github.sceneview.ar.arcore

import android.media.Image
import com.google.ar.core.Frame
import com.google.ar.core.exceptions.NotTrackingException
import com.google.ar.core.exceptions.NotYetAvailableException
import com.google.ar.core.exceptions.ResourceExhaustedException
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** An app reads depth on every frame, the first ones included: `null` means "not now", anything else is a mistake. */
@RunWith(RobolectricTestRunner::class)
class FrameDepthImageTest {

    private class RefusingFrame(private val refusal: () -> Throwable) : Frame() {
        override fun acquireDepthImage16Bits(): Image = throw refusal()
        override fun acquireRawDepthImage16Bits(): Image = throw refusal()
        override fun acquireRawDepthConfidenceImage(): Image = throw refusal()
    }

    private val readers = listOf(Frame::depthImage, Frame::rawDepthImage, Frame::rawDepthConfidenceImage)

    @Test
    fun `no depth until the camera tracks`() {
        val frame = RefusingFrame { NotTrackingException() }
        for (read in readers) assertNull(read.name, read(frame))
    }

    @Test
    fun `no depth until ARCore has seen enough`() {
        val frame = RefusingFrame { NotYetAvailableException() }
        for (read in readers) assertNull(read.name, read(frame))
    }

    @Test
    fun `only the smoothed image forgives a session that runs another depth mode`() {
        val frame = RefusingFrame { IllegalStateException("depth mode") }
        assertNull(frame.depthImage())
        assertThrows(IllegalStateException::class.java) { frame.rawDepthImage() }
        assertThrows(IllegalStateException::class.java) { frame.rawDepthConfidenceImage() }
    }

    @Test
    fun `images that were never closed still surface`() {
        val frame = RefusingFrame { ResourceExhaustedException() }
        for (read in readers) assertThrows(read.name, ResourceExhaustedException::class.java) { read(frame) }
    }
}
