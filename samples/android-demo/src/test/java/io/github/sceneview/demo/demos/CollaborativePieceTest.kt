package io.github.sceneview.demo.demos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CollaborativePieceTest {

    @Test
    fun `every furniture piece resolves by key and points to a real PBR asset`() {
        assertEquals(4, CollaborativePiece.entries.size)
        for (piece in CollaborativePiece.entries) {
            assertEquals(piece, CollaborativePiece.fromKey(piece.key))
            assertTrue("${piece.key} must load a bundled GLB", piece.assetPath.startsWith("models/") && piece.assetPath.endsWith(".glb"))
            assertTrue("${piece.key} needs positive extent", piece.extentMeters > 0f)
            assertTrue("${piece.key} needs positive shadow footprint", piece.shadowFootprint > 0f)
        }
    }

    @Test
    fun `unknown or legacy primitive keys are rejected by the allow-list`() {
        assertNull(CollaborativePiece.fromKey("cube"))
        assertNull(CollaborativePiece.fromKey("sphere"))
        assertNull(CollaborativePiece.fromKey("../secret.glb"))
    }
}
