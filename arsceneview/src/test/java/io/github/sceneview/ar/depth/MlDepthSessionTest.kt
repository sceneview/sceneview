package io.github.sceneview.ar.depth

import com.google.ar.core.Camera
import com.google.ar.core.Frame
import com.google.ar.core.Pose
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
class MlDepthSessionTest {
    @Test
    fun `a replay starting over requests depth even from the same pose`() {
        val estimator = object : MonocularDepthEstimator {
            override val inputWidth = 1
            override val inputHeight = 1
            override val outputWidth = 1
            override val outputHeight = 1
            override val outputKind = MonocularDepthEstimator.OutputKind.Metric
            override fun warmUp() = Unit
            override fun estimate(rgb: ByteArray, out: FloatArray) = Unit
            override fun close() = Unit
        }
        val trackedCamera = object : Camera() {
            override fun getTrackingState() = TrackingState.TRACKING
            override fun getPose(): Pose = Pose.IDENTITY
        }
        val frame = object : Frame() {
            var requests = 0
            override fun getCamera(): Camera = trackedCamera
            override fun getTimestamp() = 1_000_000_000L
            override fun acquireCameraImage(): Nothing {
                requests++
                error("No image available")
            }
        }
        MlDepthSession(estimator).use { depth ->
            ReflectionHelpers.getField<java.util.concurrent.atomic.AtomicBoolean>(depth, "ready").set(true)
            ReflectionHelpers.setField(depth, "lastCaptureNs", 8_000_000_000L)
            ReflectionHelpers.setField(depth, "lastCapturedPose", Pose.IDENTITY)
            ReflectionHelpers.setField(depth, "lastResultValid", true)
            depth.onSessionUpdated(object : Session() {}, frame)
            assertEquals(1, frame.requests)
        }
    }
}
