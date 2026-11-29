package io.github.sceneview.demo.demos.internal

import io.github.sceneview.math.Position
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class MeasureScreenLabelsTest {
    private fun spot(key: String, rank: MeasureLabelRank, x: Float, y: Float, length: Float = 0f) =
        MeasureProjectedSpot(MeasureLabelSpot(key, key, Position(), rank, length), x, y, width = 200f, height = 60f)

    @Test fun `a lone label sits on its anchor`() {
        val placed = measureScreenLabelLayout(listOf(spot("a", MeasureLabelRank.Segment, 500f, 800f)), 1080f, 2340f, 8f)
        assertEquals(1, placed.size)
        assertEquals(500f, placed[0].x)
        assertEquals(800f, placed[0].y)
        assertFalse(placed[0].leader)
    }

    @Test fun `two labels on one anchor never cover each other`() {
        val placed = measureScreenLabelLayout(
            listOf(spot("a", MeasureLabelRank.Segment, 500f, 800f, 1f), spot("b", MeasureLabelRank.Segment, 510f, 805f, 2f)),
            1080f, 2340f, 8f,
        )
        assertEquals(2, placed.size)
        val (p, q) = placed
        assertTrue(abs(p.y - q.y) >= 60f + 8f || abs(p.x - q.x) >= 200f + 8f)
        // The longer segment keeps its anchor; the other moves and gets a leader.
        assertEquals("b", placed.first { !it.leader }.spot.key)
    }

    @Test fun `the live length is always drawn first, pulled back on screen`() {
        val placed = measureScreenLabelLayout(
            listOf(spot("seg", MeasureLabelRank.Segment, 540f, 1170f, 3f), spot("live", MeasureLabelRank.Live, 540f, -40f)),
            1080f, 2340f, 8f,
        )
        val live = placed.first { it.spot.key == "live" }
        assertTrue(live.y - 30f >= 0f)
        assertEquals(2, placed.size)
    }

    @Test fun `a label whose anchor is off screen is left out`() {
        val placed = measureScreenLabelLayout(listOf(spot("a", MeasureLabelRank.Segment, -50f, 800f)), 1080f, 2340f, 8f)
        assertTrue(placed.isEmpty())
    }

    @Test fun `a label no slot can hold is dropped rather than stacked`() {
        val crowd = (0 until 8).map { spot("s$it", MeasureLabelRank.Segment, 540f, 100f, it.toFloat()) }
        val placed = measureScreenLabelLayout(crowd, 1080f, 2340f, 8f)
        for (i in placed.indices) for (j in i + 1 until placed.size) {
            val a = placed[i]
            val b = placed[j]
            assertFalse(abs(a.x - b.x) < 208f && abs(a.y - b.y) < 68f)
        }
        assertTrue(placed.size < crowd.size)
    }

    @Test fun `no label covers the reticle, the live one steps above it`() {
        val reticle = MeasureKeepOut(540f, 1170f, 40f, 40f)
        val placed = measureScreenLabelLayout(
            listOf(spot("seg", MeasureLabelRank.Segment, 540f, 1150f, 3f), spot("live", MeasureLabelRank.Live, 560f, 1180f)),
            1080f, 2340f, 8f, keepOut = reticle,
        )
        assertEquals(2, placed.size)
        placed.forEach { label ->
            val clear = abs(label.x - 540f) >= 40f + label.width / 2f + 8f || abs(label.y - 1170f) >= 40f + label.height / 2f + 8f
            assertTrue("${label.spot.key} covers the reticle", clear)
        }
        assertTrue(placed.first { it.spot.key == "live" }.y < 1170f)
    }
}
