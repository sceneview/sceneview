package io.github.sceneview.demo.demos.internal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.tan

class FlyerFlightTest {
    @Test fun `every flight stays reachable in a narrow portrait camera for ten minutes`() {
        // 54 degree vertical FOV, 9:20 portrait. Reserve room for the actual wing span.
        val halfVertical = tan(Math.toRadians(27.0)).toFloat()
        val halfHorizontal = halfVertical * 9f / 20f
        repeat(36_000) { frame ->
            repeat(FLYER_COUNT) { index ->
                val p = flyerPoint(index, frame / 60f)
                assertTrue("target must remain ahead", p.z < -1f)
                assertTrue("wing span must fit portrait width", abs(p.x) + 0.10f < -p.z * halfHorizontal)
                assertTrue("target must stay in the open camera area", abs(p.y) + 0.10f < -p.z * halfVertical * 0.72f)
            }
        }
    }

    @Test fun `flight never requires a full turn or physical approach`() {
        repeat(FLYER_COUNT) { index ->
            val p = flyerPoint(index, 0f)
            val distance = kotlin.math.sqrt(p.x*p.x + p.y*p.y + p.z*p.z)
            assertTrue(distance in 1f..1.3f)
        }
    }

    @Test fun `completion rewards speed and accuracy without negative scores`() {
        assertEquals(200, flyerScore(2, 20, 100f))
        assertEquals(750, flyerScore(4, 0, 5f))
        assertEquals(400, flyerScore(4, 100, 90f))
        assertTrue(flyerScore(4, 0, 8f) > flyerScore(4, 1, 8f))
    }
}
