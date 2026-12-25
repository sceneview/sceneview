package io.github.sceneview.loaders

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
class GltfPoseMeasurementTest {
    @Test
    fun `missing min and max cannot bypass a zero vertex budget`() {
        val scene = Scene()
        scene.accessor(0).apply { remove("min"); remove("max") }
        assertNull(scene.measure(vertexLimit = 0).restPose)
        assertEquals(emptyMap<String, Int>(), scene.reads)
    }

    @Test
    fun `a skin over budget uses the joint boxes without fetching its vertex attributes`() {
        val scene = Scene()
        scene.skin()
        assertArrayEquals(TRIANGLE_BOX, scene.measure(vertexLimit = 0).restPose, 0f)
        assertEquals(emptyMap<String, Int>(), scene.reads)
    }

    @Test
    fun `many copies of a skin cannot multiply the fallback work indefinitely`() {
        val scene = Scene()
        scene.skin()
        repeat(2048) { scene.nodes.put(JSONObject("""{"mesh":0,"skin":0}""")) }
        assertNull(scene.measure(GltfLimits.SYNC_VERTICES).restPose)
        assertEquals(emptyMap<String, Int>(), scene.reads)
    }

    @Test
    fun `instances and both poses decode the same mesh only once`() {
        val scene = Scene()
        scene.skin()
        scene.nodes.put(JSONObject("""{"mesh":0,"skin":0}"""))
        scene.animate(1, "translation", 2f)
        val framing = scene.measure()
        assertArrayEquals(TRIANGLE_BOX, framing.restPose, 0f)
        assertArrayEquals(floatArrayOf(1f, 0f, 0f, 3f, 1f, 0f), framing.startPose, 0f)
        assertEquals(1, scene.reads["0.bin"])
        assertEquals(1, scene.reads["1.bin"])
        assertEquals(1, scene.reads["2.bin"])
    }

    @Test
    fun `a cached skin still spends vertex visits for each instance and pose`() {
        val scene = Scene()
        scene.skin()
        scene.nodes.put(JSONObject("""{"mesh":0,"skin":0}"""))
        scene.animate(1, "translation", 2f)
        // Two three-vertex instances fit at rest. A partial pose must never be published.
        val framing = scene.measure(vertexLimit = 9)
        assertArrayEquals(TRIANGLE_BOX, framing.restPose, 0f)
        assertNull(framing.startPose)
    }

    @Test
    fun `translation reuses the tight rotated bounds even when the first pass spends every visit`() {
        val scene = Scene()
        scene.nodes.getJSONObject(0).put("rotation", JSONArray("[0,0,0.38268343,0.92387953]"))
        scene.animate(0, "translation", 5f)
        val framing = scene.measure(vertexLimit = 3)
        val half = 0.70710677f
        assertArrayEquals(floatArrayOf(5 - half, -half, 0f, 5 + half, half, 0f), framing.startPose, 1e-5f)
        assertEquals(1, scene.reads["0.bin"])
    }

    @Test
    fun `synchronous loads skip a large vertex payload even with a tiny index list`() {
        val scene = Scene(FloatArray((GltfLimits.SYNC_VERTICES + 2) * 3))
        scene.nodes.getJSONObject(0).put("rotation", JSONArray("[0,0,0.38268343,0.92387953]"))
        scene.add("SCALAR", 5121, 3, byteArrayOf(0, 1, 2))
        scene.primitive.put("indices", 1)
        assertNull(scene.measure(GltfLimits.SYNC_VERTICES).restPose)
        assertNull(scene.reads["0.bin"])
    }

    @Test
    fun `indices over budget leave the full accessor box and read no payload`() {
        val scene = Scene()
        scene.add("SCALAR", 5121, 300, ByteArray(300) { (it % 3).toByte() })
        scene.primitive.put("indices", 1)
        scene.nodes.getJSONObject(0).put("rotation", JSONArray("[0,0,0.38268343,0.92387953]"))
        assertNull(scene.measure(vertexLimit = 3).restPose)
        assertEquals(emptyMap<String, Int>(), scene.reads)
    }

    @Test
    fun `the index set selects skinned points and joint tips too`() {
        val scene = Scene()
        scene.skin()
        scene.add("SCALAR", 5121, 2, byteArrayOf(1, 2))
        scene.primitive.put("mode", 1).put("indices", 3)
        scene.animate(1, "translation", 2f)
        val framing = scene.measure()
        assertArrayEquals(floatArrayOf(0f, 0f, 0f, 1f, 1f, 0f), framing.restPose, 0f)
        assertArrayEquals(floatArrayOf(2f, 0f, 0f, 3f, 1f, 0f), framing.startPose, 0f)
        assertEquals(1, scene.reads["3.bin"])
        val tips = mutableMapOf<Int, GltfRestPose.JointTip>()
        scene.parsed().restPoseBounds(scene.buffers::get, tips)
        assertArrayEquals(floatArrayOf(1f, 0f, 0f), tips.getValue(1).point, 0f)
    }

    @Test
    fun `a complete indexed primitive keeps its aligned fast path`() {
        val scene = Scene()
        scene.add("SCALAR", 5121, 6, byteArrayOf(0, 2, 1, 1, 0, 2))
        scene.primitive.put("indices", 1)
        assertNull(scene.measure().restPose)
        assertNull(scene.reads["0.bin"])
    }

    @Test
    fun `overflow after a parent transform cannot publish an infinite pose`() {
        val scene = Scene()
        scene.nodes.put(JSONObject("""{"scale":[2,1,1],"children":[0]}"""))
        scene.animate(0, "translation", 2e38f)
        assertNull(scene.measure().startPose)
    }

    @Test
    fun `signed normalized extrema keep a ten metre model at the AR threshold`() {
        for ((type, max) in listOf(5120 to 127, 5122 to 32767)) {
            val scene = Scene()
            scene.quantize(type, max)
            scene.nodes.getJSONObject(0).put("scale", JSONArray("[5,1,1]"))
            scene.animate(0, "translation", 1f)
            val framing = scene.measure()
            assertArrayEquals(floatArrayOf(-5f, 0f, 0f, 5f, 1f, 0f), framing.restPose, 0f)
            assertArrayEquals(floatArrayOf(-4f, 0f, 0f, 6f, 1f, 0f), framing.startPose, 0f)
            // Force a strided vertex read. The two paths must agree exactly at both endpoints.
            scene.accessor(0).remove("min")
            assertArrayEquals(framing.restPose, scene.measure().restPose, 0f)
        }
    }

    @Test
    fun `a normalized second part cannot drop position morphs from either pose`() {
        val scene = Scene()
        val delta = scene.floats("VEC3", 0f, 3f, 0f, 0f, 3f, 0f, 0f, 3f, 0f)
        scene.primitive.put("targets", JSONArray("""[{"POSITION":$delta}]"""))
        scene.meshes.getJSONObject(0).put("weights", JSONArray("[1]"))
        scene.add("VEC3", 5121, 3, byteArrayOf(0, 0, 0, 0, 25, 0, 0, 0, 0, 25, 0, 0)).apply {
            put("normalized", true)
            put("min", JSONArray("[0,0,0]"))
            put("max", JSONArray("[25,25,0]"))
        }
        scene.json.getJSONArray("bufferViews").getJSONObject(2).put("byteStride", 4)
        scene.meshes.put(JSONObject("""{"primitives":[{"attributes":{"POSITION":2}}]}"""))
        scene.nodes.put(JSONObject("""{"mesh":1}"""))
        scene.animate(0, "translation", 1f)
        val framing = scene.measure()
        assertNull(framing.restPose)
        assertNull(framing.startPose)
    }

    @Test
    fun `a single output cannot supply two keys`() {
        val scene = Scene()
        scene.animate(0, "translation", 9f)
        scene.accessor(2).put("count", 1)
        assertNull(scene.measure().startPose)
    }

    @Test
    fun `sparse times invalidate the start pose`() {
        val scene = Scene()
        scene.animate(0, "translation", 9f)
        scene.accessor(1).put("sparse", JSONObject(
            """{"count":1,"indices":{"bufferView":1,"componentType":5121},"values":{"bufferView":1}}""",
        ))
        assertNull(scene.measure().startPose)
    }

    @Test
    fun `a rejected sampler outside the winning track invalidates the entire pose`() {
        val scene = Scene()
        scene.animate(0, "translation", 9f)
        val other = scene.floats("VEC3", 0f, 0f, 0f, 1f, 1f, 1f)
        scene.accessor(other).remove("bufferView")
        scene.json.getJSONArray("animations").getJSONObject(0).getJSONArray("samplers")
            .put(JSONObject("""{"input":1,"output":$other}"""))
        assertNull(scene.measure().startPose)
    }

    @Test
    fun `shared positions only contribute the triangle each primitive draws`() {
        for (type in listOf(5121, 5123, 5125)) {
            val scene = Scene(floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f, 10f, 0f, 0f, 11f, 0f, 0f, 10f, 1f, 0f))
            scene.accessor(0).put("min", JSONArray("[0,0,0]")).put("max", JSONArray("[11,1,0]"))
            for (first in listOf(0, 3)) {
                val indices = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN).apply { position(4) }
                for (i in first..first + 2) {
                    when (type) {
                        5121 -> indices.put(i.toByte())
                        5123 -> indices.putShort(i.toShort())
                        else -> indices.putInt(i)
                    }
                }
                scene.add("SCALAR", type, 3, indices.array()).put("byteOffset", 4)
            }
            scene.primitive.put("indices", 1)
            scene.meshes.put(JSONObject("""{"primitives":[{"attributes":{"POSITION":0},"indices":2}]}"""))
            scene.nodes.put(JSONObject("""{"mesh":1,"translation":[-5,0,0]}"""))
            scene.animate(0, "translation", 5f)
            val framing = scene.measure()
            assertArrayEquals(floatArrayOf(5f, 0f, 0f, 6f, 1f, 0f), framing.startPose, 0f)
            assertArrayEquals(floatArrayOf(0f, 0f, 0f, 6f, 1f, 0f), framing.restPose, 0f)
            assertEquals(1, scene.reads["0.bin"])
        }
    }

    @Test
    fun `a triangle collapsed by its skin disappears but a point remains`() {
        val scene = Scene()
        scene.skin()
        scene.nodes.getJSONObject(1).put("translation", JSONArray("[90,0,0]"))
        scene.nodes.put(JSONObject("""{"mesh":1}"""))
        scene.meshes.put(JSONObject("""{"primitives":[{"attributes":{"POSITION":0}}]}"""))
        scene.animate(1, "scale", 0f)
        assertArrayEquals(TRIANGLE_BOX, scene.measure().startPose, 0f)
        scene.primitive.put("mode", 0)
        assertArrayEquals(floatArrayOf(-1f, 0f, 0f, 90f, 1f, 0f), scene.measure().startPose, 0f)
    }

    @Test
    fun `Filament uses only the first four joint influences`() {
        val scene = Scene()
        scene.skin(extra = true)
        scene.animate(5, "translation", 100f)
        assertArrayEquals(TRIANGLE_BOX, scene.measure().startPose, 1e-5f)
    }

    @Test
    fun `a joint scaled to zero still contributes to a blend`() {
        val scene = Scene()
        scene.skin(extra = true)
        scene.nodes.getJSONObject(1).put("translation", JSONArray("[90,0,0]"))
        scene.animate(1, "scale", 0f)
        // The collapsed joint contributes a quarter of its translation. Three others retain size.
        assertArrayEquals(floatArrayOf(21.75f, 0f, 0f, 23.25f, 0.75f, 0f), scene.measure().startPose, 1e-5f)
    }

    @Test
    fun `a tiny scale change under a large parent moves the model by a metre`() {
        val scene = Scene()
        scene.nodes.getJSONObject(0).put("scale", JSONArray("[1e-6,1e-6,1e-6]"))
        scene.nodes.put(JSONObject("""{"scale":[1e6,1e6,1e6],"children":[0]}"""))
        scene.animate(0, "scale", 1.5e-6f)
        assertArrayEquals(floatArrayOf(-1.5f, 0f, 0f, 1.5f, 1.5f, 0f), scene.measure().startPose, 1e-5f)
    }

    @Test
    fun `a tiny nonzero scale can still draw a metre high triangle`() {
        val scene = Scene(floatArrayOf(-1e13f, 0f, 0f, 1e13f, 0f, 0f, 0f, 1e13f, 0f))
        scene.accessor(0).put("min", JSONArray("[-1e13,0,0]")).put("max", JSONArray("[1e13,1e13,0]"))
        scene.animate(0, "scale", 1e-13f)
        assertArrayEquals(TRIANGLE_BOX, scene.measure().startPose, 1e-5f)
    }

    /** One triangle, with a separate external buffer per accessor to count payload reads. */
    private class Scene(positions: FloatArray = floatArrayOf(-1f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f)) {
        val json = JSONObject(
            """{"asset":{"version":"2.0"},"nodes":[{"mesh":0}],"meshes":[{"primitives":[{"attributes":{"POSITION":0}}]}],
                "accessors":[],"bufferViews":[],"buffers":[]}""",
        )
        val nodes = json.getJSONArray("nodes")
        val meshes = json.getJSONArray("meshes")
        val primitive = meshes.getJSONObject(0).getJSONArray("primitives").getJSONObject(0)
        val buffers = mutableMapOf<String, ByteBuffer>()
        val reads = mutableMapOf<String, Int>()

        init {
            floats("VEC3", *positions)
            accessor(0).put("min", JSONArray("[-1,0,0]")).put("max", JSONArray("[1,1,0]"))
        }

        fun accessor(index: Int) = json.getJSONArray("accessors").getJSONObject(index)

        fun add(type: String, component: Int, count: Int, bytes: ByteArray): JSONObject {
            val i = buffers.size
            buffers["$i.bin"] = ByteBuffer.wrap(bytes)
            json.getJSONArray("buffers").put(JSONObject("""{"uri":"$i.bin","byteLength":${bytes.size}}"""))
            json.getJSONArray("bufferViews").put(JSONObject("""{"buffer":$i,"byteLength":${bytes.size}}"""))
            json.getJSONArray("accessors").put(JSONObject(
                """{"bufferView":$i,"componentType":$component,"count":$count,"type":"$type"}""",
            ))
            return accessor(i)
        }

        fun floats(type: String, vararg values: Float): Int {
            val data = ByteBuffer.allocate(values.size * 4).order(ByteOrder.LITTLE_ENDIAN)
            values.forEach(data::putFloat)
            add(type, 5126, values.size / (type.last().digitToIntOrNull() ?: 1), data.array())
            return buffers.size - 1
        }

        fun quantize(type: Int, max: Int) {
            val stride = if (type == 5120) 4 else 8
            val data = ByteBuffer.allocate(stride * 3).order(ByteOrder.LITTLE_ENDIAN)
            for (value in listOf(-max - 1, 0, 0, 0, max, 0, 0, 0, 0, max, 0, 0)) {
                if (type == 5120) data.put(value.toByte()) else data.putShort(value.toShort())
            }
            buffers["0.bin"] = data.apply { flip() }
            json.getJSONArray("buffers").getJSONObject(0).put("byteLength", data.limit())
            json.getJSONArray("bufferViews").getJSONObject(0).put("byteLength", data.limit()).put("byteStride", stride)
            accessor(0).apply {
                put("componentType", type)
                put("normalized", true)
                put("min", JSONArray("[${-max - 1},0,0]"))
                put("max", JSONArray("[$max,$max,0]"))
            }
        }

        fun animate(node: Int, path: String, value: Float) {
            val input = floats("SCALAR", 0f, 1f)
            accessor(input).put("min", JSONArray("[0]")).put("max", JSONArray("[1]"))
            val yz = if (path == "scale") value else 0f
            val output = floats("VEC3", value, yz, yz, 1f, 1f, 1f)
            json.put("animations", JSONArray(
                """[{"samplers":[{"input":$input,"output":$output}],
                     "channels":[{"sampler":0,"target":{"node":$node,"path":"$path"}}]}]""",
            ))
        }

        fun skin(extra: Boolean = false) {
            nodes.getJSONObject(0).put("skin", 0)
            repeat(if (extra) 5 else 1) { nodes.put(JSONObject()) }
            val joints = if (extra) "[1,2,3,4,5]" else "[1]"
            json.put("skins", JSONArray("""[{"joints":$joints}]"""))
            val attributes = primitive.getJSONObject("attributes")
            add("VEC4", 5121, 3, ByteArray(12) { if (extra) (it % 4).toByte() else 0 })
            floats("VEC4", *FloatArray(12) { if (extra) 0.2f else if (it % 4 == 0) 1f else 0f })
            attributes.put("JOINTS_0", 1).put("WEIGHTS_0", 2)
            if (extra) {
                add("VEC4", 5121, 3, ByteArray(12) { 4 })
                floats("VEC4", *FloatArray(12) { if (it % 4 == 0) 0.2f else 0f })
                attributes.put("JOINTS_1", 3).put("WEIGHTS_1", 4)
            }
        }

        fun parsed() = GltfLimits.parse(ByteBuffer.wrap(json.toString().toByteArray())).also {
            it.check(0, buffers::get)
        }

        fun measure(vertexLimit: Int = GltfLimits.MAX_VERTICES): GltfLimits.Parsed.Framing {
            return parsed().framingData(vertexLimit) { uri ->
                reads[uri] = (reads[uri] ?: 0) + 1
                buffers[uri]
            }
        }
    }

    private companion object {
        val TRIANGLE_BOX = floatArrayOf(-1f, 0f, 0f, 1f, 1f, 0f)
    }
}
