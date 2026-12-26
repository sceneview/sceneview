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
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(RobolectricTestRunner::class)
class MlDepthSessionTest {
    private val session = object : Session() {}
    private val frame = object : Frame() {
        private val trackedCamera = object : Camera() {
            override fun getTrackingState() = TrackingState.TRACKING
            override fun getPose(): Pose = Pose.IDENTITY
        }
        var requests = 0
        var timeNs = 1_000_000_000L
        override fun getCamera(): Camera = trackedCamera
        override fun getTimestamp() = timeNs
        override fun acquireCameraImage(): Nothing {
            requests++
            error("No image available")
        }
    }

    private class Estimator(private val infer: () -> Unit = {}) : MonocularDepthEstimator {
        override val inputWidth = 1
        override val inputHeight = 1
        override val outputWidth = 1
        override val outputHeight = 1
        override val outputKind = MonocularDepthEstimator.OutputKind.Metric
        override fun warmUp() = Unit
        override fun estimate(rgb: ByteArray, out: FloatArray) {
            infer()
            out[0] = 1f
        }
        override fun close() = Unit
    }

    @Test
    fun `a replay starting over requests depth even from the same pose`() {
        val estimator = Estimator()
        MlDepthSession(estimator).use { depth ->
            val worker = ReflectionHelpers.getField<Handler>(depth, "worker")
            val smoother = ReflectionHelpers.getField<DepthScaleSmoother>(depth, "smoother")
            // End the first run with a published map and a usable metric fit.
            val ready = CountDownLatch(1)
            worker.post {
                smoother.update(DepthScaleFit.Result.Fit(DepthScale(1.0, 0.0, 20, 0.5f, 4f, 0.0)))
                ReflectionHelpers.getField<MutableStateFlow<ArDepthFrame?>>(depth, "_depthFrames").value =
                    ArDepthFrame(frame.timeNs, 1, 1, ShortBuffer.wrap(shortArrayOf(1000)), null,
                        DepthIntrinsics(1f, 1f, 0f, 0f), Pose.IDENTITY, ArDepthFrame.Source.Ml)
                ReflectionHelpers.getField<MutableStateFlow<MlDepthState>>(depth, "_state").value =
                    MlDepthState.Running(MlDepthStats(1f, 1f, 5f, 20, 20, 0f, false))
                ready.countDown()
            }
            assertTrue(ready.await(5, TimeUnit.SECONDS))
            ReflectionHelpers.setField(depth, "lastCaptureNs", frame.timeNs)
            ReflectionHelpers.setField(depth, "lastCapturedPose", Pose.IDENTITY)
            ReflectionHelpers.setField(depth, "lastResultValid", true)
            // Seven seconds pass without a capture. The restart matches the last capture exactly.
            frame.timeNs = 8_000_000_000L
            depth.onSessionUpdated(session, frame)
            assertEquals(0, frame.requests)
            assertEquals(1_000_000_000L, depth.depthFrames.value?.timestampNs)
            frame.timeNs = 1_000_000_000L
            depth.onSessionUpdated(session, frame)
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

    @Test
    fun `an inference finishing after rewind cannot republish the old map`() {
        val started = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val estimator = Estimator {
            started.countDown()
            check(resume.await(5, TimeUnit.SECONDS))
        }
        MlDepthSession(estimator).use { depth ->
            val worker = ReflectionHelpers.getField<Handler>(depth, "worker")
            // Feed one pixel directly into the worker, without a native ARCore image.
            val capture = ReflectionHelpers.getField<Array<Any>>(depth, "captures").first()
            ReflectionHelpers.getField<YuvCopy>(capture, "yuv").apply {
                width = 1
                height = 1
                y = byteArrayOf(0)
                u = byteArrayOf(0)
                v = byteArrayOf(0)
            }
            ReflectionHelpers.setField(capture, "imageWidth", 1)
            ReflectionHelpers.setField(capture, "imageHeight", 1)
            ReflectionHelpers.setField(capture, "timestampNs", frame.timeNs)
            ReflectionHelpers.getField<AtomicBoolean>(depth, "inFlight").set(true)
            val process = depth.javaClass.getDeclaredMethod("process", capture.javaClass)
            worker.post { process.apply { isAccessible = true }.invoke(depth, capture) }
            try {
                assertTrue(started.await(5, TimeUnit.SECONDS))
                frame.timeNs = 8_000_000_000L
                depth.onSessionUpdated(session, frame)
                frame.timeNs = 1_000_000_000L
                depth.onSessionUpdated(session, frame)
                assertEquals(0, frame.requests)
            } finally {
                resume.countDown()
            }
            val done = CountDownLatch(1)
            worker.post { done.countDown() }
            assertTrue(done.await(5, TimeUnit.SECONDS))
            assertNull(depth.depthFrames.value)
            assertEquals(MlDepthState.WaitingForAnchors(0), depth.state.value)
            depth.onSessionUpdated(session, frame)
            assertEquals(1, frame.requests)
        }
    }
}
