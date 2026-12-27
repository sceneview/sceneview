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

/** #4386: the triangles a tap on a part is matched against, read from the glTF. */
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

    /** With the box Filament keeps, of a mesh from [min] to [max] along x. */
    private fun GltfPickGeometry.Tree.withBox(min: Double, max: Double) = also {
        val (low, high) = min.toFloat() to max.toFloat()
        floatArrayOf((high + low) * 0.5f, 0.5f, 0.5f, (high - low) * 0.5f, 0.5f, 0.5f).copyInto(places, 16)
    }

    private fun meshes(count: Int) =
        List(count) { """{"primitives": [{"attributes": {"POSITION": $it}}]}""" }.joinToString()

    /** `[min, max]` along x, for each of [count] accessors. */
    private fun accessors(count: Int, box: (Int) -> Pair<Double, Double>? = { null }) = List(count) { index ->
        val bounds = box(index)?.let { (min, max) -> """, "min": [$min, 0, 0], "max": [$max, 1, 1]""" }.orEmpty()
        """{"componentType": 5126, "count": 3, "type": "VEC3"$bounds}"""
    }.joinToString()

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
    fun `a camera or a light is a root of its own, as ModelNode makes it`() {
        val light = """"extensions": {"KHR_lights_punctual": {"light": 0}}"""
        val geometry = roots(
            """[{"children": [1, 2, 4]}, {"camera": 0, "children": [3]}, {"mesh": 0}, {}, {$light}]""", scene = "[0]",
        )
        // The entities come in the order of the glTF tree: 0, 1, 3, 2, 4.
        val body = GltfPickGeometry.Tree(intArrayOf(0, 3), intArrayOf(1, 0, 0, 1)) { FloatArray(0) }
        val order = geometry.nodesInEntityOrder(listOf(body, tree(1, 1, 0, 0, 0), tree(4, 0, 0)))
        assertArrayEquals(intArrayOf(0, 1, 3, 2, 4), order)
    }

    @Test
    fun `roots of the same shape are told apart by where they stand`() {
        val geometry = roots(
            """[{"mesh": 0, "translation": [1, 0, 0]}, {"mesh": 1, "translation": [2, 0, 0]}, {"mesh": 2}]""",
            scene = "[0, 1, 2]", meshes(3), accessors(3),
        )
        val order = geometry.nodesInEntityOrder(listOf(tree(0, 0, 1, x = 2f), tree(1, 0, 1), tree(2, 0, 1, x = 1f)))
        assertArrayEquals(intArrayOf(1, 2, 0), order)
    }

    @Test
    fun `roots at the same place are told apart by how they are turned`() {
        val geometry = roots(
            """[{"mesh": 0, "scale": [1, 1, 1]}, {"mesh": 1, "scale": [3, 1, 1]}, {"mesh": 2, "scale": [2, 1, 1]}]""",
            scene = "[0, 1, 2]", meshes(3), accessors(3),
        )
        val entities = floatArrayOf(2.0001f, 0.9999f, 3f)
            .mapIndexed { i, scale -> tree(i, 0, 1).also { it.places[0] = scale } }
        assertArrayEquals(intArrayOf(2, 0, 1), geometry.nodesInEntityOrder(entities))
    }

    @Test
    fun `roots the app moved are told apart by their boxes`() {
        val geometry = roots(
            """[{"mesh": 0}, {"mesh": 1, "translation": [5, 0, 0]}, {"mesh": 2}]""",
            scene = "[0, 1, 2]", meshes(3), accessors(3) { it * 0.1 to it * 0.1 + 0.3 },
        )
        // The second one now stands where the first one was, and the others are elsewhere.
        val entities = listOf(
            tree(0, 0, 1, x = 9f).withBox(0.2, 0.5),
            tree(1, 0, 1, x = 0f).withBox(0.1, 0.4),
            tree(2, 0, 1, x = 7f).withBox(0.0, 0.3),
        )
        assertArrayEquals(intArrayOf(2, 1, 0), geometry.nodesInEntityOrder(entities))
    }

    @Test
    fun `moved roots nothing tells apart are left to their boxes, unless they draw the same`() {
        val nodes = """[{"mesh": 0}, {"mesh": 1, "translation": [5, 0, 0]}]"""
        // A glTF without the min and max of its positions: Filament has a box, not the file.
        fun moved(vararg x: Float) = x.mapIndexed { i, at -> tree(i, 0, 1, x = at).withBox(0.0, 1.0) }
        assertNull(roots(nodes, scene = "[0, 1]", meshes(2), accessors(2)).nodesInEntityOrder(moved(9f, 7f)))
        // One that has not moved leaves a single root for the other.
        assertArrayEquals(
            intArrayOf(0, 1),
            roots(nodes, scene = "[0, 1]", meshes(2), accessors(2)).nodesInEntityOrder(moved(0f, 7f)),
        )
        val same = """[{"mesh": 0}, {"mesh": 0, "translation": [5, 0, 0]}]"""
        assertArrayEquals(intArrayOf(0, 1), roots(same, scene = "[0, 1]").nodesInEntityOrder(moved(9f, 7f))!!.sortedArray())
    }

    /** Two halves of one square: the same box, other triangles. [names] `null` leaves the nodes without one. */
    private fun halves(names: List<String>?): GltfPickGeometry {
        fun name(index: Int) = names?.let { """, "name": "${it[index]}"""" }.orEmpty()
        val bin = ByteBuffer.allocate(72).order(ByteOrder.LITTLE_ENDIAN).apply {
            floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f).forEach(::putFloat)
            floatArrayOf(1f, 1f, 0f, 0f, 1f, 0f, 1f, 0f, 0f).forEach(::putFloat)
        }.array()
        fun half(offset: Int) = """{"bufferView": 0, "byteOffset": $offset, "componentType": 5126, "count": 3, "type": "VEC3",
            "min": [0, 0, 0], "max": [1, 1, 0]}"""
        return GltfLimits.parse(
            glb(
                """
                {"asset": {"version": "2.0"}, "scenes": [{"nodes": [0, 1]}],
                 "nodes": [{"mesh": 0, "translation": [0, 0, 1]${name(0)}}, {"mesh": 1${name(1)}}],
                 "meshes": [${meshes(2)}], "accessors": [${half(0)}, ${half(36)}],
                 "bufferViews": [{"buffer": 0, "byteLength": 72}], "buffers": [{"byteLength": 72}]}
                """.trimIndent(),
                bin,
            ),
        ).pickGeometry()!!
    }

    /** The entity of a half at [z], under the [name] gltfio gives it. */
    private fun half(entity: Int, z: Float, name: String?) =
        GltfPickGeometry.Tree(intArrayOf(entity), intArrayOf(0, 1), name) {
            identity.copyOf(GltfPickGeometry.PLACE_SIZE).also {
                it[14] = z
                floatArrayOf(0.5f, 0.5f, 0f, 0.5f, 0.5f, 0f).copyInto(it, 16)
            }
        }

    @Test
    fun `two pieces with the same box the app exchanged are told apart by their names`() {
        val geometry = halves(listOf("lower", "upper"))
        assertTrue(geometry.nodes[1]!!.shapes.single().mesh!!.isMetAt(0.75, 0.75))
        // The upper half now stands where the file has the lower one, and the other way round.
        val exchanged = listOf(half(0, z = 1f, name = "upper"), half(1, z = 0f, name = "lower"))
        assertArrayEquals(intArrayOf(1, 0), geometry.nodesInEntityOrder(exchanged))
        // One of them only, the lower half being elsewhere.
        val replaced = listOf(half(0, z = 5f, name = "lower"), half(1, z = 1f, name = "upper"))
        assertArrayEquals(intArrayOf(0, 1), geometry.nodesInEntityOrder(replaced))
    }

    @Test
    fun `two pieces with the same box and no name of their own are left to their boxes`() {
        val still = listOf(half(0, z = 0f, name = null), half(1, z = 1f, name = null))
        assertNull(halves(null).nodesInEntityOrder(still))
        assertNull(halves(listOf("half", "half")).nodesInEntityOrder(still.indices.map { half(it, 1f - it, "half") }))
        // While the model loads, each stands where its file has it.
        assertArrayEquals(intArrayOf(1, 0), halves(null).nodesInEntityOrder(still, mayHaveMoved = false))
    }

    // Comparing each root with all the others took 3 s here, more on a phone.
    @Test(timeout = 5_000)
    fun `ten thousand roots are matched at once`() {
        val count = 10_000
        val entities = (0 until count).shuffled(Random(7))
        // One object each, as Blender exports them.
        val spread = roots(
            nodes = List(count) { """{"mesh": ${it % 2}, "translation": [${it * 1.5}, 0, -0.0]}""" }.toString(),
            scene = List(count) { it }.toString(), meshes(2), accessors(2),
        )
        assertArrayEquals(
            entities.toIntArray(),
            spread.nodesInEntityOrder(entities.mapIndexed { i, node -> tree(i, 0, 1, x = node * 1.5f) }),
        )
        // All at the origin, each with its own vertices, as CAD exports them. The app has moved half of them.
        val stacked = roots(
            nodes = List(count) { """{"mesh": $it}""" }.toString(),
            scene = List(count) { it }.toString(), meshes(count), accessors(count) { it * 0.1 to it * 0.1 + 0.3 },
        )
        assertArrayEquals(
            entities.toIntArray(),
            stacked.nodesInEntityOrder(
                entities.mapIndexed { i, node -> tree(i, 0, 1, x = i % 2f).withBox(node * 0.1, node * 0.1 + 0.3) },
            ),
        )
    }

    @Test
    fun `thousands of roots nothing tells apart are left to their boxes`() {
        val count = 3_000
        val geometry = roots(
            nodes = List(count) { """{"mesh": $it, "scale": [${it + 1}, 1, 1]}""" }.toString(),
            scene = List(count) { it }.toString(), meshes(count), accessors(count),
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
