package io.github.sceneview.demo.demos.internal

import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.Float4
import dev.romainguy.kotlin.math.Quaternion
import dev.romainguy.kotlin.math.length
import dev.romainguy.kotlin.math.rotation
import dev.romainguy.kotlin.math.scale
import dev.romainguy.kotlin.math.translation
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

    @Test
    fun `a swept fan part keeps its authored height, scale and pivot`() {
        // The Dyson's loop: 19.66 units up its column, scaled 8.04, nearly unrotated. Writing only
        // its quaternion dropped it to the origin at unit scale, inside the foot (#5367 review).
        val rest = translation(Float3(0f, 19.658f, 0f)) *
            rotation(Quaternion.fromEuler(Float3(-90f, 0f, 0f))) * scale(Float3(8.044f))
        val swept = ProductMotion.sweptAboutPivot(rest, 40f)
        assertEquals(19.658f, swept.w.y, 1e-3f)
        assertEquals(0f, swept.w.x, 1e-3f)
        assertEquals(0f, swept.w.z, 1e-3f)
        // Each basis column keeps its length, so the part keeps its 8.04 scale.
        listOf(swept.x, swept.y, swept.z).forEach { assertEquals(8.044f, length(it.xyz), 1e-3f) }
        // A point on the loop, 8 units out, turns about the column's vertical axis by the yaw.
        val local = Float4(1f, 0f, 0f, 1f)
        val before = (rest * local).xyz
        val after = (swept * local).xyz
        assertEquals(before.y, after.y, 1e-3f)
        assertEquals(length(Float3(before.x, 0f, before.z)), length(Float3(after.x, 0f, after.z)), 1e-3f)
        assertTrue("the loop actually turned", length(after - before) > 1f)
    }

    @Test
    fun `no sweep leaves the rest transform as authored`() {
        val rest = translation(Float3(0f, 12.919f, 0f)) * rotation(Quaternion.fromEuler(Float3(-90f, 0f, 0f)))
        val swept = ProductMotion.sweptAboutPivot(rest, 0f)
        listOf(rest.x to swept.x, rest.y to swept.y, rest.z to swept.z, rest.w to swept.w).forEach { (a, b) ->
            assertEquals(0f, length(a - b), 1e-4f)
        }
    }
}
