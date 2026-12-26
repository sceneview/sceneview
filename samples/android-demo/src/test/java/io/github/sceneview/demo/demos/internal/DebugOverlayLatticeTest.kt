package io.github.sceneview.demo.demos.internal

import io.github.sceneview.demo.demos.internal.DebugOverlayLattice.Companion.NODE_RADIUS
import io.github.sceneview.math.Position
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DebugOverlayLatticeTest {

    @Test
    fun `every preset is a centred block that its bounds hold exactly`() {
        for (count in DebugOverlayLattice.PRESETS) {
            val lattice = DebugOverlayLattice(count)
            val positions = List(count, lattice::positionOf)
            assertEquals("distinct positions for $count", count, positions.toSet().size)
            for (axis in listOf<(Position) -> Float>({ it.x }, { it.y }, { it.z })) {
                val half = axis(lattice.bounds.halfExtent)
                assertEquals("$count", half, positions.maxOf { axis(it) } + NODE_RADIUS, 1e-4f)
                assertEquals("$count", -half, positions.minOf { axis(it) } - NODE_RADIUS, 1e-4f)
            }
        }
    }

    @Test
    fun `the opening block is a 3 x 3 x 3 cube of two alternating finishes`() {
        val lattice = DebugOverlayLattice(DebugOverlayLattice.DEFAULT_NODE_COUNT)
        assertEquals(listOf(3, 3, 3), listOf(lattice.columns, lattice.rows, lattice.depth))
        assertEquals(14, (0 until 27).count(lattice::isAccent))
    }

    @Test
    fun `the block fills from the floor up over the shadow it needs`() {
        val lattice = DebugOverlayLattice(DebugOverlayLattice.STRESS_TARGET)
        for (count in listOf(1, 7, 10, 11, 64, 100, 101, 640, 1_000)) {
            val positions = List(count, lattice::positionOf)
            val footprint = lattice.footprintOf(count)
            assertEquals(lattice.bounds.min.y, footprint.center.y, 1e-6f)
            assertEquals("$count", footprint.min.x, positions.minOf { it.x } - NODE_RADIUS, 1e-4f)
            assertEquals("$count", footprint.max.x, positions.maxOf { it.x } + NODE_RADIUS, 1e-4f)
            assertEquals("$count", footprint.min.z, positions.minOf { it.z } - NODE_RADIUS, 1e-4f)
            assertEquals("$count", footprint.max.z, positions.maxOf { it.z } + NODE_RADIUS, 1e-4f)
        }
        val heights = List(1_000) { lattice.positionOf(it).y }
        assertTrue("a sphere never lands under the ones already there", heights == heights.sorted())
    }
}
