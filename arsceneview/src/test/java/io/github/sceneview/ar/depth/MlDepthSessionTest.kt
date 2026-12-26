package io.github.sceneview.ar.depth

import android.os.Handler
import com.google.ar.core.Camera
import com.google.ar.core.Frame
import com.google.ar.core.Pose
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.util.ReflectionHelpers
import java.nio.ShortBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
class MlDepthSessionTest {
    @Test
    fun `a replay starting over requests depth even from the same pose`() {
        val estimator = object : MonocularDepthEstimator {
            override val inputWidth = 1
            override val inputHeight = 1
            override val outputWidth = 1
            override val outputHeight = 1
            override val outputKind = MonocularDepthEstimator.OutputKind.AffineInverse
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
            val worker = ReflectionHelpers.getField<Handler>(depth, "worker")
            val smoother = ReflectionHelpers.getField<DepthScaleSmoother>(depth, "smoother")
            // End the first run with a published map and a usable metric fit.
            val ready = CountDownLatch(1)
            worker.post {
                smoother.update(DepthScaleFit.Result.Fit(DepthScale(1.0, 0.0, 20, 0.5f, 4f, 0.0)))
                ReflectionHelpers.getField<MutableStateFlow<ArDepthFrame?>>(depth, "_depthFrames").value =
                    ArDepthFrame(8_000_000_000L, 1, 1, ShortBuffer.wrap(shortArrayOf(1000)), null,
                        DepthIntrinsics(1f, 1f, 0f, 0f), Pose.IDENTITY, ArDepthFrame.Source.Ml)
                ReflectionHelpers.getField<MutableStateFlow<MlDepthState>>(depth, "_state").value =
                    MlDepthState.Running(MlDepthStats(1f, 1f, 5f, 20, 20, 0f, false))
                ready.countDown()
            }
            assertTrue(ready.await(5, TimeUnit.SECONDS))
            ReflectionHelpers.setField(depth, "lastCaptureNs", 8_000_000_000L)
            ReflectionHelpers.setField(depth, "lastCapturedPose", Pose.IDENTITY)
            ReflectionHelpers.setField(depth, "lastResultValid", true)
            depth.onSessionUpdated(object : Session() {}, frame)
            assertEquals(1, frame.requests)
            assertNull(depth.depthFrames.value)
            assertFalse(ReflectionHelpers.getField<Boolean>(depth, "lastResultValid"))
            assertEquals(MlDepthState.WaitingForAnchors(0), depth.state.value)

            // An unanchored frame on the new timeline cannot borrow the previous scale.
            val processed = CountDownLatch(1)
            var scale: DepthScale? = null
            worker.post {
                scale = smoother.update(DepthScaleFit.Result.Rejected(DepthScaleFit.Rejection.TooFewAnchors))
                processed.countDown()
            }
            assertTrue(processed.await(5, TimeUnit.SECONDS))
            assertNull(scale)
        }
    }
}
