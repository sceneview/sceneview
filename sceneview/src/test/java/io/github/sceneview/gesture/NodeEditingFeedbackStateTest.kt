package io.github.sceneview.gesture

import android.view.MotionEvent
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.node.FilamentWithoutJni
import io.github.sceneview.node.Node
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** State coverage for the refresh hook called by the overlay's projection loop. */
@RunWith(RobolectricTestRunner::class)
@Config(instrumentedPackages = ["com.google.android.filament"])
class NodeEditingFeedbackStateTest {
    private lateinit var node: Node
    private lateinit var feedback: NodeEditingFeedbackState

    @Before
    fun setUp() {
        node = Node(FilamentWithoutJni.engine())
        feedback = NodeEditingFeedbackState(node, scaleBaseline = 1f)
    }

    @Test
    fun `refresh follows an application rotation at rest`() {
        assertEquals(0f, feedback.yawDegrees, 0.01f)

        node.rotation = Rotation(y = 90f)
        // Invoke the same refresh hook as the overlay's frame loop.
        feedback.refreshRotationFromNode()

        assertEquals(90f, feedback.yawDegrees, 0.01f)
        assertEquals(0f, feedback.rotationDeltaDegrees, 0f)
    }

    @Test
    fun `refreshing the absolute heading preserves the active gesture delta`() {
        feedback.onEditingBegin(node, NodeEditingKind.Rotate)
        node.rotation = Rotation(y = 3f)
        feedback.onRotationEdited(node, 3f)
        node.rotation = Rotation(y = -120f)

        feedback.refreshRotationFromNode()

        assertEquals(-120f, feedback.yawDegrees, 0.01f)
        assertEquals(3f, feedback.rotationDeltaDegrees, 0f)
        assertEquals("+3°", rotationBadgeText(feedback.rotationDeltaDegrees))
    }

    @Test
    fun `a new twist restarts the delta at zero`() {
        feedback.onEditingBegin(node, NodeEditingKind.Rotate)
        feedback.onRotationEdited(node, -22f)
        feedback.onEditingEnd(node, NodeEditingKind.Rotate)

        feedback.onEditingBegin(node, NodeEditingKind.Rotate)

        assertEquals(0f, feedback.rotationDeltaDegrees, 0f)
    }

    /** One pinch update on [node]: the fingers now [factor] times as far apart. */
    private fun pinch(factor: Float) {
        val detector = ScaleGestureDetector(
            RuntimeEnvironment.getApplication(), object : ScaleGestureDetector.SimpleOnScaleListener {}
        )
        val event = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_MOVE, 0f, 0f, 0)
        node.onScale(detector, event, factor)
        event.recycle()
    }

    @Test
    fun `a hard pinch with a high sensitivity leaves the node as it is`() {
        node.isEditable = true
        node.scaleGestureSensitivity = 2f
        node.addEditingListener(feedback)

        pinch(factor = 240f / 600f)

        assertEquals("not turned inside out", Scale(1f), node.scale)
        assertEquals(NodeScaleLimit.Min, feedback.scaleLimit)
        assertEquals(100f, feedback.scalePercent, 0f)
    }

    @Test
    fun `the badge follows the size of a mirrored node`() {
        node.isEditable = true
        node.scaleGestureSensitivity = 1f
        node.scale = Scale(-1f, 1f, 1f)
        val mirrored = NodeEditingFeedbackState(node)
        node.addEditingListener(mirrored)

        assertEquals(100f, mirrored.scalePercent, 0.01f)
        pinch(factor = 1.27f)
        assertEquals(127f, mirrored.scalePercent, 0.01f)

        mirrored.onEditingBegin(node, NodeEditingKind.Scale)
        assertEquals("read off the node too", 127f, mirrored.scalePercent, 0.01f)
    }
}
