package io.github.sceneview.loaders

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** #4386: all a loaded model keeps for its parts is where it came from. */
@RunWith(RobolectricTestRunner::class) // org.json is an Android API
class PickFileTest {

    private val triangle = ByteBuffer.allocate(36).order(ByteOrder.LITTLE_ENDIAN)
        .apply { floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f).forEach(::putFloat) }.array()

    private fun json(buffer: String) = """
        {"asset": {"version": "2.0"}, "scenes": [{"nodes": [0]}], "nodes": [{"mesh": 0}],
         "meshes": [{"primitives": [{"attributes": {"POSITION": 0}}]}],
         "accessors": [{"bufferView": 0, "componentType": 5126, "count": 3, "type": "VEC3", "min": [0, 0, 0], "max": [1, 1, 0]}],
         "bufferViews": [{"buffer": 0, "byteLength": 36}], "buffers": [{"byteLength": 36$buffer}]}
    """.trimIndent()

    private val glb = glb(json(""), triangle).array()
    private val gltf = json(""", "uri": "my%20chair.bin"""").toByteArray()

    private val opened = mutableListOf<String>()

    private fun file(
        location: String,
        files: Map<String, ByteArray>,
        byteCount: Int = files.getValue(location).size,
        resources: Map<String, String?> = emptyMap(),
    ) = PickFile(location, unit = null, byteCount, resources) {
        opened += it
        ByteBuffer.wrap(files[it] ?: throw FileNotFoundException("no $it"))
    }

    private val GltfPickGeometry?.shape get() = this!!.nodes.single { it != null }!!.shapes.single()

    @Test
    fun `a file is opened when it is read, not before`() {
        val file = file("chair.glb", mapOf("chair.glb" to glb))
        assertEquals(emptyList<String>(), opened)
        assertEquals(1, file.read().shape.mesh!!.triangleCount)
        assertEquals(listOf("chair.glb"), opened)
    }

    @Test
    fun `an external buffer is read where the loader found it`() {
        val files = mapOf("models/chair.gltf" to gltf, "elsewhere/chair.bin" to triangle)
        val resources = mapOf("my%20chair.bin" to "elsewhere/chair.bin")
        assertEquals(1, file("models/chair.gltf", files, resources = resources).read().shape.mesh!!.triangleCount)
        assertEquals(listOf("models/chair.gltf", "elsewhere/chair.bin"), opened)
    }

    @Test
    fun `a converted mesh is converted again`() {
        val stl = """
            solid chair
            facet normal 0 0 1
            outer loop
            vertex 0 0 0
            vertex 1000 0 0
            vertex 0 1000 0
            endloop
            endfacet
            endsolid chair
        """.trimIndent().toByteArray()
        val shape = file("chair.stl", mapOf("chair.stl" to stl)).read().shape
        assertNotNull(shape.mesh)
        // Millimetres, by default.
        val size = DoubleArray(3) { shape.box!![it + 3] - shape.box!![it] }
        assertArrayEquals(doubleArrayOf(0.0, 1.0, 1.0), size.sortedArray(), 1e-6)
    }

    @Test
    fun `what cannot be read again says why, and what to do about it`() {
        fun reason(file: PickFile): String {
            val message = assertThrows(IOException::class.java) { file.read() }.message!!
            assertTrue(message, message.endsWith("Set ModelLoader.keepPartTriangles to true before loading this model"))
            return message.substringBefore(". Set")
        }
        assertEquals("gone.glb cannot be read again (FileNotFoundException)", reason(file("gone.glb", emptyMap(), byteCount = 1)))
        assertEquals(
            "chair.glb has changed since it was loaded",
            reason(file("chair.glb", mapOf("chair.glb" to glb), byteCount = glb.size - 1)),
        )
        assertEquals(
            "only the resourceResolver of the app knows where my%20chair.bin is",
            reason(file("chair.gltf", mapOf("chair.gltf" to gltf), resources = mapOf("my%20chair.bin" to null))),
        )
    }

    @Test
    fun `the log is told the name of a file, not the key in its address`() {
        val signed = "https://cdn.example.com/key/chair.glb?signature=key#key"
        fun reason(open: (String) -> ByteBuffer?) = assertThrows(IOException::class.java) {
            PickFile(signed, unit = null, byteCount = 1, mapOf("https://cdn.example.com/chair.bin?signature=key" to null), open).read()
        }.message!!.substringBefore(". Set")
        assertEquals("chair.glb is no longer in FileCache, and is not downloaded twice", reason { null })
        assertEquals("chair.glb cannot be read again (IOException)", reason { throw IOException("403 for $it") })
        assertEquals("the context is gone", reason { throw UnreadablePartsException("the context is gone") })
        assertEquals("chair.glb has changed since it was loaded", reason { ByteBuffer.allocate(2) })
    }

    @Test
    fun `a buffer the load went without leaves the box`() {
        val shape = file("chair.gltf", mapOf("chair.gltf" to gltf)).read().shape
        assertNull(shape.mesh)
        assertNotNull(shape.box)
    }
}
