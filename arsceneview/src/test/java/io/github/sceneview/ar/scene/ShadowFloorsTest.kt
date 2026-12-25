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

    private fun orders(a: PlaneSurface, b: PlaneSurface, c: PlaneSurface): List<Map<String, PlaneSurface>> {
        val planes = listOf("a" to a, "b" to b, "c" to c)
        return listOf("abc", "acb", "bac", "bca", "cab", "cba").map { order ->
            order.map { planes[it - 'a'] }.toMap()
        }
    }

    @Test fun `a reading halfway up a step cannot lift the lower floor onto the step`() {
        for (planes in orders(
            plane(0f, 0f, 0f, 2f, 2f),
            plane(1.3f, 0.09f, 0f, 2.2f, 2f),
            plane(2.6f, 0.18f, 0f, 2.4f, 2f),
        )) {
            val shared = ShadowFloors<String>().share(planes) {
                if (it == "c") ShadowPriority.ANCHORED else ShadowPriority.TRACKED
            }
            assertEquals(planes.keys.toString(), setOf("a", "c"), shared.keys)
            assertEquals(0f, shared.getValue("a").center.y, 0f)
            assertEquals(0.18f, shared.getValue("c").center.y, 0f)
            // Even a model standing on the middle reading must leave two distinct levels.
            val middle = ShadowFloors<String>().share(planes) {
                if (it == "b") ShadowPriority.MOVING else ShadowPriority.TRACKED
            }
            assertEquals(2, middle.size)
            assertTrue("b" in middle)
        }
    }

    @Test fun `tied areas and centres at different angles do not depend on key identity`() {
        val straight = plane(0f, 0f, 0f, 2f, 2f)
        val turned = plane(0f, 0f, 0f, 2f, 2f, yaw = 0.785398f)
        // These distinct strings have the same hash code.
        val planes = listOf("Aa" to straight, "BB" to turned)
        val forward = ShadowFloors<String>().share(planes.toMap())
        val reverse = ShadowFloors<String>().share(planes.reversed().toMap())
        assertEquals(forward.keys.single(), reverse.keys.single())
    }

    @Test fun `walls merge along their normal and keep opposing walls and the floor separate`() {
        fun wall(z: Float, x: Float = 0.70710677f, axisZ: Float = 0f) = PlaneSurface.rectangle(
            Plane.Type.VERTICAL, Pose(floatArrayOf(0f, 0f, z), floatArrayOf(x, 0f, axisZ, 0.70710677f)),
            2f, 2f,
        )
        val front = wall(0f)
        val planes = mapOf(
            "front" to front,
            "near" to wall(0.08f),
            "back" to wall(0f, x = -0.70710677f),
            "side" to wall(0f, x = 0f, axisZ = 0.70710677f),
            "floor" to plane(0f, 0f, 0f, 2f, 2f),
        )
        val shared = floors.share(planes) {
            if (it == "near") ShadowPriority.MOVING else ShadowPriority.TRACKED
        }
        assertEquals(setOf("near", "back", "side", "floor"), shared.keys)
        assertEquals(0.08f, shared.getValue("near").center.z, 1e-5f)
        assertEquals(5, floors.share(planes + ("near" to wall(0.15f))).size)
    }

    @Test fun `a rotated reading inside a table never extends the shadow beyond the table`() {
        val table = plane(0f, 0.72f, 0f, 2.2f, 2.2f)
        for (planes in orders(
            plane(0f, 0.72f, 0f, 1.4f, 1.4f),
            plane(0f, 0.72f, 0f, 1.5f, 1.5f, yaw = 0.785398f),
            table,
        )) {
            val shared = ShadowFloors<String>().share(planes)
            assertArrayEquals(planes.keys.toString(), table.outline, shared.getValue("c").outline, 1e-5f)
        }
    }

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
        val shared = floors.share(planes) {
            if (it == "small") ShadowPriority.ANCHORED else ShadowPriority.TRACKED
        }
        assertEquals(setOf("small"), shared.keys)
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
