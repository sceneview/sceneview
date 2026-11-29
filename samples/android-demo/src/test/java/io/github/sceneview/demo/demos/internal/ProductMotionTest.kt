package io.github.sceneview.demo.demos.internal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProductMotionTest {
    private fun assertPose(expected: ProductMotion.Pose, actual: ProductMotion.Pose) {
        listOf(expected.x to actual.x, expected.y to actual.y, expected.z to actual.z,
            expected.pitch to actual.pitch, expected.yaw to actual.yaw, expected.roll to actual.roll)
            .forEach { (a, b) -> assertEquals(a, b, 0.0001f) }
    }

    @Test
    fun `each clip loops without a position or orientation jump`() {
        ProductMotion.Subject.entries.forEach { subject ->
            repeat(2) { clip ->
                val start = ProductMotion.pose(subject, clip, 0f)
                assertPose(start, ProductMotion.pose(subject, clip, ProductMotion.DURATION_SECONDS))
                assertPose(ProductMotion.pose(subject, clip, 1.25f),
                    ProductMotion.pose(subject, clip, ProductMotion.DURATION_SECONDS + 1.25f))
            }
        }
    }

    @Test
    fun `fan stays on its base with a bounded sweep`() {
        repeat(2) { clip ->
            repeat(801) { frame ->
                val p = ProductMotion.pose(ProductMotion.Subject.FAN, clip, frame / 100f)
                assertEquals(0f, p.x, 0f)
                assertEquals(0f, p.y, 0f)
                assertEquals(0f, p.z, 0f)
                assertTrue(kotlin.math.abs(p.yaw) <= if (clip == 0) 40f else 20f)
            }
        }
    }

    @Test
    fun `drone clears the floor and stays inside its framed flight envelope`() {
        repeat(2) { clip ->
            repeat(801) { frame ->
                val p = ProductMotion.pose(ProductMotion.Subject.DRONE, clip, frame / 100f)
                assertTrue(p.y in 0.324f..0.376f)
                assertTrue(kotlin.math.abs(p.x) <= 0.081f)
                assertTrue(kotlin.math.abs(p.z) <= 0.051f)
            }
        }
    }

    @Test
    fun `blend endpoints preserve each clip and never break floor clearance`() {
        val a = ProductMotion.pose(ProductMotion.Subject.DRONE, 0, 2f)
        val b = ProductMotion.pose(ProductMotion.Subject.DRONE, 1, 2f)
        assertPose(a, a.blend(b, 0f))
        assertPose(b, a.blend(b, 1f))
        assertEquals((a.x + b.x) / 2f, a.blend(b, 0.5f).x, 0.0001f)
        repeat(101) { assertTrue(a.blend(b, it / 100f).y >= 0.324f) }
    }

    @Test
    fun `invalid time starts in a deterministic finite pose`() {
        ProductMotion.Subject.entries.forEach { subject ->
            val start = ProductMotion.pose(subject, 0, 0f)
            listOf(-1f, Float.NaN, Float.POSITIVE_INFINITY).forEach {
                assertPose(start, ProductMotion.pose(subject, 0, it))
            }
        }
    }
}
