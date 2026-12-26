package io.github.sceneview.demo.demos.internal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DebugOverlayLatticeTest {

    @Test
    fun `single sphere sits exactly at origin and cube presets pack symmetrically`() {
        val single = DebugOverlayLattice.positionOf(0, 1)
        assertEquals(0f, single.x, 1e-6f)
        assertEquals(0f, single.y, 1e-6f)
        assertEquals(0f, single.z, 1e-6f)

        val dims27 = DebugOverlayLattice.dimensionsFor(27)
        assertEquals(DebugOverlayLattice.Dimensions(3, 3, 3), dims27)

        val dims125 = DebugOverlayLattice.dimensionsFor(125)
        assertEquals(DebugOverlayLattice.Dimensions(5, 5, 5), dims125)

        for (count in DebugOverlayLattice.PRESETS) {
            val positions = List(count) { i -> DebugOverlayLattice.positionOf(i, count) }
            val midX = (positions.minOf { it.x } + positions.maxOf { it.x }) / 2f
            val midY = (positions.minOf { it.y } + positions.maxOf { it.y }) / 2f
            val midZ = (positions.minOf { it.z } + positions.maxOf { it.z }) / 2f
            assertEquals("midX for count=$count", 0f, midX, 1e-4f)
            assertEquals("midY for count=$count", 0f, midY, 1e-4f)
            assertEquals("midZ for count=$count", 0f, midZ, 1e-4f)
            assertTrue("distinct positions for count=$count", positions.toSet().size == count)
        }
    }

    @Test
    fun `checkerboard parity splits accent and metallic cells across lattice`() {
        val accentCount = (0 until 27).count { DebugOverlayLattice.isAccentCell(it, 27) }
        assertEquals(14, accentCount)
    }
}
