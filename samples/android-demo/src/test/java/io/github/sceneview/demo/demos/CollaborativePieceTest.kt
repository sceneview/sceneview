package io.github.sceneview.demo.demos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CollaborativePieceTest {

    @Test
    fun `a piece must fit on the floor even when tapped diagonally at the rim`() {
        val piece = CollaborativePiece.Phoenix
        assertTrue(piece.fitsOnFloor(0.6f, -0.6f))
        assertFalse(piece.fitsOnFloor(1.4f, 0f))
        assertFalse(piece.fitsOnFloor(-1f, 1f))
    }

    @Test
    fun `every approved model resolves by key and points to a real PBR asset`() {
        assertEquals(1, CollaborativePiece.entries.size)
        for (piece in CollaborativePiece.entries) {
            assertEquals(piece, CollaborativePiece.fromKey(piece.key))
            assertTrue("${piece.key} must load a bundled GLB", piece.assetPath.startsWith("models/") && piece.assetPath.endsWith(".glb"))
            assertTrue("${piece.key} needs positive extent", piece.extentMeters > 0f)
            assertTrue("${piece.key} needs positive shadow footprint", piece.shadowFootprint > 0f)
        }
    }

    @Test
    fun `old peer keys resolve to the Phoenix`() {
        for (key in listOf("sofa", "armchair", "lamp", "stool", "car")) {
            assertEquals(CollaborativePiece.Phoenix, CollaborativePiece.fromKey(key))
        }
        // The shared piece follows the casting registry (the Lantern, 0.5 m, since 07/12).
        assertEquals(0.5f, CollaborativePiece.Phoenix.extentMeters, 0f)
    }

    @Test
    fun `unknown or legacy primitive keys are rejected by the allow-list`() {
        assertNull(CollaborativePiece.fromKey("cube"))
        assertNull(CollaborativePiece.fromKey("sphere"))
        assertNull(CollaborativePiece.fromKey("../secret.glb"))
    }
}
