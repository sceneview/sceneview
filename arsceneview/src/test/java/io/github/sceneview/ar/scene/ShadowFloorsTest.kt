package io.github.sceneview.ar.scene

import com.google.ar.core.Plane
import com.google.ar.core.Pose
import io.github.sceneview.ar.node.ShadowReceiverPlaneNode
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

/** One floor tracked as several planes receives one shadow (#6001). */
class ShadowFloorsTest {
    private val floors = ShadowFloors<String>()

    private fun plane(
        x: Float, y: Float, z: Float, width: Float, depth: Float, yaw: Float = 0f,
        type: Plane.Type = Plane.Type.HORIZONTAL_UPWARD_FACING,
    ) = PlaneSurface.rectangle(
        type, Pose(floatArrayOf(x, y, z), floatArrayOf(0f, sin(yaw / 2), 0f, cos(yaw / 2))), width, depth,
    )

    @Test fun `overlapping readings of one floor are shaded once, everywhere either reaches`() {
        val shared = floors.share(mapOf(
            "small" to plane(2f, -1.16f, 0f, 2f, 1f),
            "large" to plane(0f, -1.20f, 0f, 3f, 2f),
        ))
        assertEquals(setOf("large"), shared.keys)
        val floor = shared.getValue("large")
        // From -1.5 to 3 along x, in the frame of the large plane and at its height.
        assertArrayEquals(floatArrayOf(-1.5f, -1f, 3f, -1f, 3f, 1f, -1.5f, 1f), floor.outline, 1e-4f)
        assertEquals(-1.20f, floor.worldPoint(1).y, 1e-4f)
        // The quad drawn for it.
        val size = ShadowReceiverPlaneNode.rectangleSize(floor.outline)
        val center = ShadowReceiverPlaneNode.rectangleCenter(floor.outline)
        assertArrayEquals(floatArrayOf(4.5f, 0f, 2f), floatArrayOf(size.x, size.y, size.z), 1e-4f)
        assertArrayEquals(floatArrayOf(0.75f, 0f, 0f), floatArrayOf(center.x, center.y, center.z), 1e-4f)
    }

    @Test fun `when the reference goes, the other plane takes the floor back`() {
        val large = plane(0f, 0f, 0f, 3f, 3f)
        val small = plane(1f, 0.05f, 0f, 2f, 2f)
        assertEquals(setOf("large"), floors.share(mapOf("large" to large, "small" to small)).keys)
        assertArrayEquals(small.outline, floors.share(mapOf("small" to small)).getValue("small").outline, 0f)
    }

    @Test fun `a lone plane keeps its own rectangle`() {
        val only = plane(1f, 0f, 2f, 3f, 2f, yaw = 0.4f)
        assertArrayEquals(only.outline, floors.share(mapOf("a" to only)).getValue("a").outline, 0f)
    }

    @Test fun `the shadow stays at the height of the object, even on the smaller plane`() {
        val planes = mapOf(
            "small" to plane(0.5f, -1.12f, 0f, 1f, 1f),
            "large" to plane(0f, -1.20f, 0f, 3f, 2f),
        )
        assertEquals(setOf("large"), floors.share(planes).keys)
        assertEquals(setOf("small"), floors.share(planes, standing = setOf("small")).keys)
    }

    @Test fun `a table, a wall and a floor further away keep their own shadow`() {
        val shared = floors.share(mapOf(
            "floor" to plane(0f, 0f, 0f, 3f, 3f),
            "table" to plane(0f, 0.72f, 0f, 1f, 1f),
            "step" to plane(0f, 0.15f, 0f, 1f, 1f),
            "wall" to plane(0f, 0f, 0f, 1f, 1f, type = Plane.Type.VERTICAL),
            "next room" to plane(9f, 0f, 0f, 3f, 3f),
        ))
        assertEquals(5, shared.size)
    }

    @Test fun `a bed and a desk stay clear of the shadow of an object on the floor`() {
        // Measured in a recorded session: the shoes stood on the floor.
        val planes = mapOf(
            "floor" to plane(1.7f, -1.24f, -1.43f, 4.52f, 1.64f),
            "bed" to plane(0.51f, -0.69f, -2.2f, 3.5f, 1.34f),
            "desk" to plane(2.13f, -0.57f, -0.83f, 2.92f, 0.79f),
            "wall" to plane(0f, 0f, 0f, 1f, 1f, type = Plane.Type.VERTICAL),
        )
        assertEquals(setOf("floor", "wall"), floors.share(planes, standing = setOf("floor")).keys)
        // On the bed, the floor below still receives what falls off its edge.
        assertEquals(setOf("floor", "bed", "desk", "wall"), floors.share(planes, standing = setOf("bed")).keys)
        // With an object on each, everything below the highest one receives.
        assertEquals(4, floors.share(planes, standing = setOf("floor", "desk")).size)
        // No object yet, or one anchored to no plane: nothing says what is too high.
        assertEquals(4, floors.share(planes).size)
    }

    @Test fun `a floor that grows over a third plane takes it in too`() {
        // Turned by 45°, the second plane widens the rectangle of the first until it reaches the third.
        val shared = floors.share(mapOf(
            "first" to plane(0f, 0f, 0f, 2f, 2f),
            "second" to plane(1.8f, 0f, 0f, 2f, 2f, yaw = 0.785398f),
            "third" to plane(2.6f, 0.01f, 1.3f, 0.4f, 0.5f),
        ))
        assertEquals(1, shared.size)
        val floor = shared.values.single()
        assertTrue(floor.outline[4] >= 2.8f)
        assertTrue(floor.outline[5] >= 1.5f)
    }

    @Test fun `the reference does not swap between two planes of nearly the same size`() {
        fun share(second: Float) = floors.share(mapOf(
            "a" to plane(0f, 0f, 0f, 2f, 2f), "b" to plane(1f, 0.05f, 0f, second, 2f),
        )).keys
        assertEquals(setOf("a"), share(1.9f))
        assertEquals(setOf("a"), share(2.4f))
        assertEquals(setOf("b"), share(3.2f))
    }

    @Test fun `two planes that already share a floor may drift a little further apart`() {
        fun share(height: Float) = floors.share(mapOf(
            "a" to plane(0f, 0f, 0f, 3f, 3f), "b" to plane(1f, height, 0f, 2f, 2f),
        )).size
        assertEquals(2, share(0.13f))
        assertEquals(1, share(0.11f))
        assertEquals(1, share(0.13f))
        assertEquals(2, share(0.15f))
    }
}
