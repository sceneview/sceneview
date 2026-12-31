package io.github.sceneview.ar.rerun

import com.google.ar.core.Camera
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import com.google.ar.core.PointCloud
import com.google.ar.core.Pose
import com.google.ar.core.Session
import com.google.ar.core.Trackable
import com.google.ar.core.TrackingFailureReason
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.recording.ARRecordInterpreter
import kotlinx.coroutines.channels.Channel
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.util.ReflectionHelpers
import java.nio.FloatBuffer

class RerunFrameTest {
    private val session = object : Session() {}

    // The protected Plane constructor gives each wrapper the same handle. Keep ARCore's
    // real equals/hashCode and supply only the getters that would cross JNI.
    private class Floor(private val width: Float = 1f) : Plane() {
        override fun getTrackingState() = TrackingState.TRACKING
        override fun getSubsumedBy(): Plane? = null
        override fun getType() = Type.HORIZONTAL_UPWARD_FACING
        override fun getExtentX() = width
        override fun getExtentZ() = 2f
        override fun getCenterPose(): Pose = Pose.IDENTITY
        override fun getPolygon(): FloatBuffer = FloatBuffer.wrap(floatArrayOf(0f, 0f, 0f, 1f, 1f, 0f))
    }

    private fun frame(timestamp: Long, floor: Plane) = object : Frame() {
        override fun getTimestamp() = timestamp
        override fun getCamera() = object : Camera() {
            override fun getTrackingState() = TrackingState.TRACKING
            override fun getTrackingFailureReason() = TrackingFailureReason.NONE
            override fun getPose(): Pose = Pose.IDENTITY
        }
        override fun <T : Trackable> getUpdatedTrackables(type: Class<T>) = listOf(type.cast(floor)!!)
        override fun acquirePointCloud() = object : PointCloud() {
            override fun getPoints(): FloatBuffer = FloatBuffer.wrap(floatArrayOf(1f, 2f, 3f, 1f))
            override fun close() = Unit
        }
    }

    @Test
    fun `the same plane in new wrappers counts once with its largest area`() {
        val interpreter = ARRecordInterpreter()
        interpreter.ingest(session, frame(1L, Floor()))
        interpreter.ingest(session, frame(2L, Floor(3f)))
        assertEquals(2, interpreter.interpretation.frameCount)
        assertEquals(1, interpreter.interpretation.planeCount)
        assertEquals(6f, interpreter.interpretation.planeAreaMeters2, 0f)
    }

    @Test
    fun `the same plane in new wrappers keeps its Rerun entity`() {
        assertEquals(RerunWireFormat.plane(1L, Floor()), RerunWireFormat.plane(1L, Floor()))
    }

    @Test
    fun `backpressure keeps the entire latest frame in one queue entry`() {
        val bridge = RerunBridge(rateHz = 0)
        try {
            // No writer draining the conflated queue, so this never races a socket.
            val queue = ReflectionHelpers.getField<Channel<String>>(bridge, "outbox")
            bridge.logFrame(session, frame(1L, Floor()))
            val floor = Floor()
            val latest = frame(2L, floor)
            bridge.logFrame(session, latest)
            assertEquals(
                RerunWireFormat.cameraPose(2L, latest.camera.pose) +
                    RerunWireFormat.plane(2L, floor) +
                    latest.acquirePointCloud().use { RerunWireFormat.pointCloud(2L, it) },
                queue.tryReceive().getOrThrow(),
            )
        } finally {
            bridge.close()
        }
    }
}
