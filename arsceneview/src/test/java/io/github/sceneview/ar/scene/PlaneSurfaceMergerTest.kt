package io.github.sceneview.ar.scene

import com.google.ar.core.Plane
import com.google.ar.core.Pose
import dev.romainguy.kotlin.math.Float3
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** One floor tracked as several planes carries one field of marks (#5322, #5323). */
class PlaneSurfaceMergerTest {
    private val floor = Plane.Type.HORIZONTAL_UPWARD_FACING
    private val merger = PlaneSurfaceMerger<String>()

    private fun rectangle(width: Float, depth: Float) = floatArrayOf(
        -width / 2, -depth / 2, width / 2, -depth / 2, width / 2, depth / 2, -width / 2, depth / 2,
    )

    private fun plane(
        x: Float, y: Float, z: Float, width: Float, depth: Float,
        yaw: Float = 0f, type: Plane.Type = floor,
    ) = PlaneSurface(
        type, Pose(floatArrayOf(x, y, z), floatArrayOf(0f, sin(yaw / 2), 0f, cos(yaw / 2))),
        rectangle(width, depth),
    )

    private fun PlaneSurface.heights() = (0 until pointCount).map { worldPoint(it).y }

    @Test fun `a second reading of the floor is drawn on the first, where it was`() {
        val large = plane(0f, -1.20f, 0f, 3f, 2f)
        val small = plane(1f, -1.16f, 0.5f, 1.5f, 1f, yaw = 0.6f)
        val drawn = merger.merge(mapOf("small" to small, "large" to large))

        assertSame(large, drawn["large"])
        val moved = drawn.getValue("small")
        moved.heights().forEach { assertEquals(-1.20f, it, 1e-4f) }
        for (i in 0 until small.pointCount) {
            assertEquals(small.worldPoint(i).x, moved.worldPoint(i).x, 1e-4f)
            assertEquals(small.worldPoint(i).z, moved.worldPoint(i).z, 1e-4f)
        }
    }

    @Test fun `merged planes share the axes of their marks`() {
        // Two walls 4° apart in the same place: the dashes only coincide on one normal.
        fun wall(angle: Float, z: Float, width: Float) = PlaneSurface(
            Plane.Type.VERTICAL,
            Pose.makeRotation(0f, sin(angle / 2), 0f, cos(angle / 2))
                .compose(Pose(floatArrayOf(0f, 0f, z), floatArrayOf(sin(0.785398f), 0f, 0f, cos(0.785398f)))),
            rectangle(width, 0.5f),
        )
        val drawn = merger.merge(mapOf("a" to wall(0f, 0f, 1f), "b" to wall(0.07f, 0.01f, 0.6f)))
        val a = PlanePattern.basis(drawn.getValue("a").normal)
        val b = PlanePattern.basis(drawn.getValue("b").normal)
        assertArrayEquals(a.u.toFloatArray(), b.u.toFloatArray(), 1e-5f)
        assertArrayEquals(a.v.toFloatArray(), b.v.toFloatArray(), 1e-5f)
    }

    @Test fun `a step, a table and a neighbour keep their own height`() {
        val ground = plane(0f, 0f, 0f, 3f, 3f)
        for (other in listOf(
            plane(0f, 0.15f, 0f, 1f, 1f), // step
            plane(0f, 0.75f, 0f, 1f, 1f), // table
            plane(2.1f, 0.03f, 0f, 1f, 1f), // beside the floor, not over it
            plane(0f, 0.03f, 0f, 1f, 1f, type = Plane.Type.HORIZONTAL_DOWNWARD_FACING),
        )) {
            val drawn = PlaneSurfaceMerger<String>().merge(mapOf("ground" to ground, "other" to other))
            assertSame(other, drawn["other"])
        }
    }

    @Test fun `a slope that leaves the floor is not flattened`() {
        // 8° ramp: its middle is on the floor, its far edge 14 cm above.
        val angle = Math.toRadians(8.0).toFloat()
        val ramp = PlaneSurface(
            floor, Pose(floatArrayOf(0f, 0f, 0f), floatArrayOf(0f, 0f, sin(angle / 2), cos(angle / 2))),
            rectangle(2f, 1f),
        )
        val drawn = merger.merge(mapOf("ground" to plane(0f, 0f, 0f, 4f, 4f), "ramp" to ramp))
        assertSame(ramp, drawn["ramp"])
    }

    @Test fun `planes that reach each other through a third share its reference`() {
        val drawn = merger.merge(
            mapOf(
                "a" to plane(0f, 0f, 0f, 2f, 2f),
                "b" to plane(1.5f, 0.03f, 0f, 1.6f, 1.6f),
                "c" to plane(2.7f, 0.05f, 0f, 1f, 1f), // over b, clear of a
            ),
        )
        drawn.values.forEach { surface -> surface.heights().forEach { assertEquals(0f, it, 1e-4f) } }
    }

    @Test fun `the plane that joins two others may be the smallest`() {
        val drawn = merger.merge(
            mapOf(
                "a" to plane(0f, 0f, 0f, 2f, 2f),
                "c" to plane(2.4f, 0.05f, 0f, 1.6f, 1.6f), // over the bridge, clear of a
                "bridge" to plane(1.3f, 0.03f, 0f, 1.2f, 1.2f),
            ),
        )
        drawn.values.forEach { surface -> surface.heights().forEach { assertEquals(0f, it, 1e-4f) } }
    }

    @Test fun `two planes trading ranks do not move the marks`() {
        fun height(bridge: Float) = merger.merge(
            mapOf(
                "a" to plane(0f, 0f, 0f, 2f, 2f),
                "c" to plane(2.4f, 0.05f, 0f, 1.6f, 1.6f),
                "bridge" to plane(1.3f, 0.03f, 0f, bridge, bridge),
            ),
        ).getValue("c").center.y
        for (bridge in listOf(1.5f, 1.7f, 1.5f, 1.7f)) assertEquals(0f, height(bridge), 1e-4f)
    }

    @Test fun `the reference does not change with every centimetre of growth`() {
        fun height(first: Float, second: Float) = merger.merge(
            mapOf("first" to plane(0f, 0f, 0f, first, 1f), "second" to plane(0f, 0.04f, 0f, second, 1f)),
        ).getValue("first").center.y
        assertEquals(0f, height(1.0f, 0.9f), 1e-4f)
        assertEquals(0f, height(1.0f, 1.2f), 1e-4f)
        assertEquals("a clearly larger plane takes over", 0.04f, height(1.0f, 1.6f), 1e-4f)
        assertEquals("and keeps the seat in turn", 0.04f, height(1.7f, 1.6f), 1e-4f)
    }

    @Test fun `a merged plane does not flicker at the height limit`() {
        fun isMerged(height: Float) = merger.merge(
            mapOf("ground" to plane(0f, 0f, 0f, 3f, 3f), "other" to plane(0f, height, 0f, 1f, 1f)),
        ).getValue("other").let { abs(it.center.y) < 1e-4f }
        assertFalse(isMerged(0.13f))
        assertTrue("as measured on a real floor", isMerged(0.11f))
        assertTrue(isMerged(0.13f))
        assertFalse(isMerged(0.15f))
        assertFalse(isMerged(0.13f))
    }

    @Test fun `a plane that disappears releases the ones laid on it`() {
        val small = plane(0f, 0.04f, 0f, 1f, 1f)
        assertNotEquals(0.04f, merger.merge(mapOf("ground" to plane(0f, 0f, 0f, 3f, 3f), "small" to small))
            .getValue("small").center.y)
        assertSame(small, merger.merge(mapOf("small" to small))["small"])
        assertTrue(merger.merge(emptyMap()).isEmpty())
    }

    @Test fun `outlines that only touch, or are degenerate, do not overlap`() {
        val square = rectangle(1f, 1f)
        fun at(x: Float) = FloatArray(8) { i -> square[i] + if (i % 2 == 0) x else 0f }
        assertTrue(convexOverlap(square, at(0.9f)))
        assertTrue("one inside the other", convexOverlap(square, rectangle(0.2f, 0.2f)))
        assertFalse(convexOverlap(square, at(1f)))
        assertFalse(convexOverlap(square, at(3f)))
        assertFalse(convexOverlap(square, floatArrayOf(0f, 0f, 1f, 1f)))
        val repeated = floatArrayOf(-0.5f, -0.5f, -0.5f, -0.5f, 0.5f, -0.5f, 0.5f, 0.5f, -0.5f, 0.5f)
        assertTrue(convexOverlap(repeated, at(0.5f)))
        assertEquals(1f, polygonArea(repeated), 1e-6f)
    }

    private fun Float3.toFloatArray() = floatArrayOf(x, y, z)
}
