package io.github.sceneview.loaders

import io.github.sceneview.collision.PickMesh
import io.github.sceneview.collision.PickRay
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.random.Random

/** #4386: the triangles a tap on a part is matched against, read from the glTF at load. */
@RunWith(RobolectricTestRunner::class) // org.json is an Android API
class GltfPickGeometryTest {

    private val identity = FloatArray(16) { if (it % 5 == 0) 1f else 0f }

    /** Down -Z on (x, y). */
    private fun PickMesh.isMetAt(x: Double, y: Double) =
        distance(PickRay(x, y, 5.0, 0.0, 0.0, -1.0), identity, cullBackFaces = true) != PickMesh.MISS

    @Test
    fun `each primitive of a mesh is a shape of its own`() {
        val geometry = model(primitives = """
            {"attributes": {"POSITION": 0}, "indices": 1},
            {"attributes": {"POSITION": 2}}
        """).pickGeometry()!!
        val (seat, back) = geometry.nodes.single()!!.shapes
        assertTrue(seat.mesh!!.isMetAt(0.2, 0.2))
        assertTrue(!seat.mesh!!.isMetAt(10.2, 0.2))
        assertTrue(back.mesh!!.isMetAt(10.2, 0.2))
        assertTrue(!back.mesh!!.isMetAt(0.2, 0.2))
        assertArrayEquals(doubleArrayOf(10.0, 0.0, 0.0, 11.0, 1.0, 0.0), back.box!!, 0.0)
    }

    @Test
    fun `every other triangle of a strip is turned back to face the same way`() {
        val geometry = model(primitives = """{"attributes": {"POSITION": 3}, "mode": 5}""").pickGeometry()!!
        val strip = geometry.nodes.single()!!.shapes.single().mesh!!
        assertEquals(2, strip.triangleCount)
        assertTrue(strip.isMetAt(0.2, 0.2))
        assertTrue(strip.isMetAt(0.8, 0.8))
    }

    @Test
    fun `what cannot be read keeps its box, in the units it is drawn in`() {
        // Compressed data has no buffer view: only the min / max are left, before they are normalised.
        val geometry = model(primitives = """{"attributes": {"POSITION": 4}, "indices": 1}""").pickGeometry()!!
        val shape = geometry.nodes.single()!!.shapes.single()
        assertNull(shape.mesh)
        assertArrayEquals(doubleArrayOf(-1.0, 0.0, 0.0, 1.0, 1.0, 0.0), shape.box!!, 1e-9)
    }

    @Test
    fun `too many triangles keep their boxes`() {
        // Counted from the JSON, before anything is read.
        val geometry = model(primitives = """
            {"attributes": {"POSITION": 0}, "indices": 1},
            {"attributes": {"POSITION": 5}}
        """).pickGeometry()!!
        for (shape in geometry.nodes.single()!!.shapes) {
            assertNull(shape.mesh)
            assertNotNull(shape.box)
        }
    }

    @Test
    fun `points and lines are nothing to aim at`() {
        val geometry = model(primitives = """{"attributes": {"POSITION": 0}, "mode": 0}""").pickGeometry()!!
        assertTrue(!geometry.nodes.single()!!.shapes.single().isSurface)
    }

    @Test
    fun `compressed triangles without a min and max are still something to aim at`() {
        val geometry = model(primitives = """{"attributes": {"POSITION": 8}, "indices": 1}""").pickGeometry()!!
        val shape = geometry.nodes.single()!!.shapes.single()
        assertNull(shape.mesh)
        assertNull(shape.box)
        assertTrue(shape.isSurface)
    }

    @Test
    fun `a skinned mesh follows its joints, and is a box without its weights`() {
        val skinned = """"skin": 0"""
        val skins = """, "skins": [{"joints": [0], "inverseBindMatrices": 7}]"""
        val rigged = model(
            primitives = """{"attributes": {"POSITION": 0, "JOINTS_0": 6, "WEIGHTS_0": 6}, "indices": 1}""",
            node = skinned, more = skins,
        ).pickGeometry()!!
        assertEquals(0, rigged.nodes.single()!!.skin)
        assertTrue(rigged.nodes.single()!!.shapes.single().mesh!!.isSkinned)
        assertEquals(16, rigged.inverseBinds.single()!!.size)

        val weightless = model(
            primitives = """{"attributes": {"POSITION": 0, "JOINTS_0": 6}, "indices": 1}""",
            node = skinned, more = skins,
        ).pickGeometry()!!
        assertNull(weightless.nodes.single()!!.shapes.single().mesh)
    }

    @Test
    fun `a model without a mesh has nothing to pick`() {
        assertNull(GltfLimits.parse(glb("""{"asset": {"version": "2.0"}, "scenes": [{"nodes": [0]}], "nodes": [{}]}""")).pickGeometry())
        assertNull(GltfLimits.parse(ByteBuffer.wrap("not a glTF".toByteArray())).pickGeometry())
    }

    // The order of the entities

    /** Entities `first, first + 1, …` with these children and primitives, the root moved by [x]. */
    private fun tree(first: Int, vararg structure: Int, x: Float = 0f) = GltfPickGeometry.Tree(
        nodes = IntArray(structure.size / 2) { first + it },
        structure = structure,
    ) {
        FloatArray(structure.size / 2 * GltfPickGeometry.PLACE_SIZE) { Float.NaN }
            .also { identity.copyInto(it); it[12] = x }
    }

    private fun roots(
        nodes: String,
        scene: String,
        meshes: String = """{"primitives": [{"attributes": {"POSITION": 0}}]}""",
        accessors: String = """{"componentType": 5126, "count": 3, "type": "VEC3"}""",
    ) = GltfLimits.parse(
        glb("""
            {"asset": {"version": "2.0"}, "scenes": [{"nodes": $scene}], "nodes": $nodes,
             "meshes": [$meshes], "accessors": [$accessors]}
        """),
    ).pickGeometry()!!

    @Test
    fun `the entities of a single root are its nodes, parents first`() {
        val geometry = roots("""[{"mesh": 0}, {"children": [2, 0]}, {}]""", scene = "[1]")
        assertArrayEquals(intArrayOf(1, 2, 0), geometry.nodesInEntityOrder(listOf(tree(0, 2, 0, 0, 0, 0, 1))))
    }

    @Test
    fun `several roots are told apart by their shape`() {
        // gltfio takes them out of a hash map: in any order, the one no scene lists included.
        val geometry = roots("""[{"mesh": 0}, {"children": [2]}, {"mesh": 0}, {}]""", scene = "[0, 1]")
        val order = geometry.nodesInEntityOrder(listOf(tree(0, 0, 0), tree(1, 1, 0, 0, 1), tree(3, 0, 1)))
        assertArrayEquals(intArrayOf(3, 1, 2, 0), order)
    }

    @Test
    fun `roots of the same shape are told apart by where they stand`() {
        val geometry = roots(
            """[{"mesh": 0, "translation": [1, 0, 0]}, {"mesh": 0, "translation": [2, 0, 0]}, {"mesh": 0}]""",
            scene = "[0, 1, 2]",
        )
        val order = geometry.nodesInEntityOrder(listOf(tree(0, 0, 1, x = 2f), tree(1, 0, 1), tree(2, 0, 1, x = 1f)))
        assertArrayEquals(intArrayOf(1, 2, 0), order)
    }

    @Test
    fun `roots at the same place are told apart by how they are turned`() {
        val geometry = roots(
            """[{"mesh": 0, "scale": [1, 1, 1]}, {"mesh": 0, "scale": [3, 1, 1]}, {"mesh": 0, "scale": [2, 1, 1]}]""",
            scene = "[0, 1, 2]",
        )
        val entities = floatArrayOf(2.0001f, 0.9999f, 3f)
            .mapIndexed { i, scale -> tree(i, 0, 1).also { it.places[0] = scale } }
        assertArrayEquals(intArrayOf(2, 0, 1), geometry.nodesInEntityOrder(entities))
    }

    // Read for every model: comparing each root with all the others took 3 s here, more on a phone.
    @Test(timeout = 5_000)
    fun `ten thousand roots are matched at once`() {
        val count = 10_000
        val entities = (0 until count).shuffled(Random(7))
        // One object each, as Blender exports them.
        val spread = roots(
            nodes = List(count) { """{"mesh": 0, "translation": [${it * 1.5}, 0, -0.0]}""" }.toString(),
            scene = List(count) { it }.toString(),
        )
        assertArrayEquals(
            entities.toIntArray(),
            spread.nodesInEntityOrder(entities.mapIndexed { i, node -> tree(i, 0, 1, x = node * 1.5f) }),
        )
        // All at the origin, each with its own vertices, as CAD exports them. The box Filament keeps.
        fun min(node: Int) = node * 0.1
        fun max(node: Int) = node * 0.1 + 0.3
        val stacked = roots(
            nodes = List(count) { """{"mesh": $it}""" }.toString(),
            scene = List(count) { it }.toString(),
            meshes = List(count) { """{"primitives": [{"attributes": {"POSITION": $it}}]}""" }.joinToString(),
            accessors = List(count) {
                """{"componentType": 5126, "count": 3, "type": "VEC3", "min": [${min(it)}, 0, 0], "max": [${max(it)}, 1, 1]}"""
            }.joinToString(),
        )
        assertArrayEquals(
            entities.toIntArray(),
            stacked.nodesInEntityOrder(
                entities.mapIndexed { i, node ->
                    tree(i, 0, 1).also {
                        val (min, max) = min(node).toFloat() to max(node).toFloat()
                        floatArrayOf((max + min) * 0.5f, 0.5f, 0.5f, (max - min) * 0.5f, 0.5f, 0.5f).copyInto(it.places, 16)
                    }
                },
            ),
        )
    }

    @Test
    fun `thousands of roots nothing tells apart are left to their boxes`() {
        val count = 3_000
        val geometry = roots(
            nodes = List(count) { """{"mesh": 0, "scale": [${it + 1}, 1, 1]}""" }.toString(),
            scene = List(count) { it }.toString(),
        )
        assertNull(geometry.nodesInEntityOrder(List(count) { i -> tree(i, 0, 1).also { it.places[0] = i + 1.5f } }))
    }

    @Test
    fun `entities that are not those of the glTF are not matched`() {
        val geometry = roots("""[{"mesh": 0}, {}]""", scene = "[0, 1]")
        assertNull(geometry.nodesInEntityOrder(listOf(tree(0, 0, 1))))
        assertNull(geometry.nodesInEntityOrder(listOf(tree(0, 0, 1), tree(1, 0, 2))))
        assertNull(geometry.nodesInEntityOrder(emptyList()))
    }

    /**
     * One node, one mesh, and accessors for: 0 a triangle at the origin and 1 its indices, 2 the same
     * triangle 10 to the right, 3 a square as a strip, 4 compressed positions, 5 a huge mesh, 6 as
     * many joints or weights as the triangle needs, 7 an inverse bind matrix, 8 compressed positions
     * without a min and max.
     */
    private fun model(primitives: String, node: String = """"name": "part"""", more: String = ""): GltfLimits.Parsed {
        val bin = ByteBuffer.allocate(256).order(ByteOrder.LITTLE_ENDIAN).apply {
            floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f).forEach(::putFloat) // 0
            floatArrayOf(10f, 0f, 0f, 11f, 0f, 0f, 10f, 1f, 0f).forEach(::putFloat) // 36
            floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f, 1f, 1f, 0f).forEach(::putFloat) // 72
            shortArrayOf(0, 1, 2, 0).forEach(::putShort) // 120
            repeat(3) { put(byteArrayOf(0, 1, 0, 0)) } // 128
            identity.forEach(::putFloat) // 140
        }.array()
        return GltfLimits.parse(
            glb(
                """
                {
                  "asset": {"version": "2.0"}, "scenes": [{"nodes": [0]}],
                  "nodes": [{"mesh": 0, $node}],
                  "meshes": [{"primitives": [$primitives]}],
                  "accessors": [
                    {"bufferView": 0, "componentType": 5126, "count": 3, "type": "VEC3", "min": [0, 0, 0], "max": [1, 1, 0]},
                    {"bufferView": 0, "byteOffset": 120, "componentType": 5123, "count": 3, "type": "SCALAR"},
                    {"bufferView": 0, "byteOffset": 36, "componentType": 5126, "count": 3, "type": "VEC3", "min": [10, 0, 0], "max": [11, 1, 0]},
                    {"bufferView": 0, "byteOffset": 72, "componentType": 5126, "count": 4, "type": "VEC3", "min": [0, 0, 0], "max": [1, 1, 0]},
                    {"componentType": 5122, "normalized": true, "count": 3, "type": "VEC3", "min": [-32767, 0, 0], "max": [32767, 32767, 0]},
                    {"componentType": 5126, "count": 4000000, "type": "VEC3", "min": [0, 0, 0], "max": [1, 1, 0]},
                    {"bufferView": 0, "byteOffset": 128, "componentType": 5121, "count": 3, "type": "VEC4"},
                    {"bufferView": 0, "byteOffset": 140, "componentType": 5126, "count": 1, "type": "MAT4"},
                    {"componentType": 5126, "count": 3, "type": "VEC3"}
                  ],
                  "bufferViews": [{"buffer": 0, "byteLength": 256}],
                  "buffers": [{"byteLength": 256}]$more
                }
                """.trimIndent(),
                bin,
            ),
        )
    }
}
