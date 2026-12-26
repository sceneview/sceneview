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
            val meanX = positions.map { it.x }.average().toFloat()
            val meanY = positions.map { it.y }.average().toFloat()
            val meanZ = positions.map { it.z }.average().toFloat()
            assertEquals("meanX for count=$count", 0f, meanX, 1e-4f)
            assertEquals("meanY for count=$count", 0f, meanY, 1e-4f)
            assertEquals("meanZ for count=$count", 0f, meanZ, 1e-4f)
            assertTrue("distinct positions for count=$count", positions.toSet().size == count)
        }
    }

    @Test
    fun `checkerboard parity splits accent and metallic cells across lattice`() {
        val accentCount = (0 until 27).count { DebugOverlayLattice.isAccentCell(it, 27) }
        assertEquals(14, accentCount)
    }
}
