package io.github.sceneview

import kotlin.math.PI
import kotlin.math.cos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RoundShapeDetailTest {
    @Test
    fun halfPixelOutlineUpToAFullPhoneWidth() {
        for (radius in 1..900) {
            val sides = roundSegments(radius.toFloat(), 24)
            val error = radius * (1.0 - cos(PI / sides))
            assertTrue("radius $radius, $sides sides miss by $error px", error <= 0.5)
            assertEquals(0, sides % 4)
        }
        assertEquals(24, roundSegments(30f, 24))
        assertEquals(96, roundSegments(540f, 24))
        assertEquals(96, roundSegments(50_000f, 24))
    }

    @Test
    fun zoomNoiseAroundATransitionDoesNotRebuildTheMesh() {
        for ((threshold, low) in listOf(58 to 24, 162 to 40, 415 to 64)) {
            val high = roundSegments(threshold + 1f, low)
            assertTrue(high > low)
            assertEquals(high, roundSegments(threshold - 1f, high))
            assertEquals(low, roundSegments(threshold * 0.65f, high))
        }
    }

    @Test
    fun aThousandMarkersStayBelowThePreviousGridEvenWhenEveryOneRequestsAFullScreenMesh() {
        val budget = RoundMeshBudget()
        val small = (24 + 1) * (12 + 1)
        val large = (96 + 1) * (48 + 1)
        repeat(1000) { budget.include(small) }
        val promoted = (1..1000).count { budget.resize(small, large) }
        assertTrue(promoted > 0)
        val vertices = (1000 - promoted) * small + promoted * large
        assertTrue(vertices <= 1000 * small + 32_768)
        assertTrue(vertices < 1000 * 25 * 25)
        assertTrue(budget.resize(large, small))
        assertTrue(budget.resize(small, large))
    }
}
