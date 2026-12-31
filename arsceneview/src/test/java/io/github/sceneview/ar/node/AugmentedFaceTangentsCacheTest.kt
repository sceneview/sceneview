package io.github.sceneview.ar.node

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteOrder

/** The TANGENTS slot of an unlit [AugmentedFaceNode] mesh, as Filament reads it. */
class AugmentedFaceTangentsCacheTest {

    /** ARCore face mesh has 468 vertices in practice — picks a representative size. */
    private val faceVertexCount = 468

    @Test
    fun `every vertex holds an identity quaternion`() {
        val buf = identityTangents(faceVertexCount)

        assertEquals("Filament reads from the position", 0, buf.position())
        assertEquals(
            "buffer must hold vertexCount * 4 floats * 4 bytes",
            faceVertexCount * 4 * 4,
            buf.limit()
        )

        // Verify the identity-quaternion layout (0, 0, 0, 1) per vertex.
        val floats = buf.asFloatBuffer()
        for (v in 0 until faceVertexCount) {
            assertEquals(0f, floats.get(v * 4 + 0), 0f)
            assertEquals(0f, floats.get(v * 4 + 1), 0f)
            assertEquals(0f, floats.get(v * 4 + 2), 0f)
            assertEquals(1f, floats.get(v * 4 + 3), 0f)
        }
    }

    @Test
    fun `direct ByteBuffer uses native order so Filament reads correct floats`() {
        val buf = identityTangents(vertexCount = 1)
        assertTrue("must be a direct (off-heap) buffer for Filament JNI", buf.isDirect)
        assertEquals(
            "must use native byte order (Filament expects host endianness)",
            ByteOrder.nativeOrder(),
            buf.order()
        )
    }
}
