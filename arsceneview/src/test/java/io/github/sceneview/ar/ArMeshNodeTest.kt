package io.github.sceneview.ar

import android.view.MotionEvent
import io.github.sceneview.ar.node.PoseNode
import io.github.sceneview.gesture.MoveGestureDetector
import org.robolectric.RuntimeEnvironment
import com.google.android.filament.Engine
import com.google.ar.core.AugmentedFace
import com.google.ar.core.AugmentedFace.RegionType
import com.google.ar.core.Frame
import com.google.ar.core.Pose
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.node.AugmentedFaceNode
import io.github.sceneview.ar.node.StreetscapeMeshRenderable
import io.github.sceneview.node.Node
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import java.nio.FloatBuffer
import java.nio.IntBuffer
import java.nio.ShortBuffer

@RunWith(RobolectricTestRunner::class)
@Config(
    manifest = Config.NONE, sdk = [34],
    instrumentedPackages = ["com.google.android.filament"],
    shadows = [SessionDependencyShadows.EngineHandles::class, SessionDependencyShadows.EntityHandles::class],
)
class ArMeshNodeTest {
    private val engine = Engine::class.java
        .getDeclaredConstructor(Long::class.javaPrimitiveType, Engine.Config::class.java)
        .apply { isAccessible = true }.newInstance(1L, null)

    @Test
    fun nonEditablePoseForwardsEachMoveOnce() {
        var moves = 0
        val parent = object : Node(engine, 1) {
            override fun onMove(detector: MoveGestureDetector, e: MotionEvent): Boolean {
                moves++
                return true
            }
        }
        val child = PoseNode(engine)
        child.parent = parent
        val detector = MoveGestureDetector(
            RuntimeEnvironment.getApplication(), object : MoveGestureDetector.SimpleOnMoveListener {}
        )
        val event = MotionEvent.obtain(0, 1, MotionEvent.ACTION_MOVE, 0f, 0f, 0)
        assertTrue(child.onMove(detector, event))
        event.recycle()
        assertEquals(1, moves)
    }

    @Test
    fun facePosesAdvanceWhileMeshIsPendingEvenOnDuplicateFrames() {
        val face = object : AugmentedFace() {
            var tick = 0
            var vertexReads = 0
            var normalReads = 0
            override fun getTrackingState() = if (tick == 0) TrackingState.PAUSED else TrackingState.TRACKING
            override fun getCenterPose() = Pose.makeTranslation(tick.toFloat(), 0f, 0f)
            override fun getRegionPose(type: RegionType) =
                Pose.makeTranslation(tick.toFloat(), type.ordinal + 1f, 0f)
            override fun getMeshVertices() = FloatBuffer.allocate(9).also { vertexReads++ }
            override fun getMeshNormals() = FloatBuffer.allocate(9).also { normalReads++ }
            override fun getMeshTextureCoordinates() = FloatBuffer.allocate(6)
            override fun getMeshTriangleIndices() = ShortBuffer.wrap(shortArrayOf(0, 1, 2))
        }
        val node = AugmentedFaceNode(engine, face)
        // Keep the real gate but hold the first release instead of calling Filament.
        lateinit var release: Runnable
        val uploads = ArMeshUploads<Any>("AugmentedFaceNode", 1, { true }, {}) { _, batch ->
            batch.stream { release = it }
        }
        ReflectionHelpers.setField(node, "meshUploads", uploads)
        fun update(timestamp: Long) {
            face.tick++
            node.frame = object : Frame() { override fun getTimestamp() = timestamp }
            node.update(face)
        }

        update(1L)
        update(2L)
        assertTrue(uploads.hasPending)
        assertEquals(face.tick.toFloat(), node.centerNode.pose.tx(), 0f)
        update(2L)
        assertEquals(2, face.vertexReads)
        assertEquals(2, face.normalReads)
        assertEquals(face.tick.toFloat(), node.centerNode.pose.tx(), 0f)
        for (region in RegionType.values()) {
            val pose = node.regionNodes.getValue(region).pose
            assertEquals(face.tick.toFloat(), pose.tx(), 0f)
            assertEquals(region.ordinal + 1f, pose.ty(), 0f)
        }
        release.run()
        assertEquals(face.tick.toFloat(), node.centerNode.pose.tx(), 0f)
    }

    @Test
    fun failedStreetscapeBuildWaitsForNewCounts() {
        val renderable = StreetscapeMeshRenderable(engine, Node(engine), null) {}
        // The triangle references two vertices missing from the truncated position buffer.
        assertFalse(renderable.sync(3, 3, { FloatBuffer.allocate(3) }, { IntBuffer.wrap(intArrayOf(0, 1, 2)) }))
        assertFalse(renderable.sync(3, 3, { error("retried positions") }, { error("retried indices") }))
        assertTrue(renderable.sync(0, 0, { error("empty positions") }, { error("empty indices") }))
    }
}
