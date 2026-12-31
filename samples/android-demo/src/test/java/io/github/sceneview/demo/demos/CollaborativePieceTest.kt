package io.github.sceneview.demo.demos

import io.github.sceneview.math.Position
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CollaborativePieceTest {

    @Test
    fun `taps near the rim move inward just enough to fit the piece without changing direction`() {
        val piece = CollaborativePiece.Phoenix
        val limit = 1.45f - piece.extentMeters / sqrt(2f)
        val inside = Position(0.6f, 0f, -0.6f)
        assertEquals(Position(0f), piece.clampToFloor(Position(0f)))
        assertEquals(inside, piece.clampToFloor(inside))
        assertEquals(limit, piece.clampToFloor(Position(1.4f, 0f, 0f)).x, 1e-6f)
        val diagonal = piece.clampToFloor(Position(-1f, 0f, 1f))
        assertEquals(-limit / sqrt(2f), diagonal.x, 1e-6f)
        assertEquals(limit / sqrt(2f), diagonal.z, 1e-6f)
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
