package io.github.sceneview.loaders

import com.google.android.filament.Box
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    @Test
    fun `two materials sharing a skin pay for only the vertices each draws`() {
        val scene = blendedRig(9_000)
        val primitives = scene.meshes.getJSONObject(0).getJSONArray("primitives")
        for (i in 0..1) {
            val indices = ByteBuffer.allocate(9_000).order(ByteOrder.LITTLE_ENDIAN)
            repeat(4_500) { indices.putShort((i * 4_500 + it).toShort()) }
            scene.add("SCALAR", 5123, 4_500, indices.array())
            val primitive = if (i == 0) scene.primitive else {
                JSONObject(scene.primitive.toString()).also { primitives.put(it) }
            }
            primitive.put("indices", 3 + i)
        }
        assertArrayEquals(RIG_BOX, scene.measure(GltfLimits.SYNC_VERTICES).restPose, 0f)
        for (i in 0..2) assertEquals(1, scene.reads["$i.bin"])
    }

    @Test
    fun `rest skinning survives both the synchronous limit and a full decode larger than 24 MB`() {
        for (count in listOf(16_386, 546_000)) {
            val scene = blendedRig(count)
            for (limit in listOf(GltfLimits.MAX_VERTICES, GltfLimits.SYNC_VERTICES)) {
                assertArrayEquals("vertices=$count limit=$limit", RIG_BOX, scene.measure(limit).restPose, 0f)
            }
        }
    }

    @Test
    fun `a turned rigid part cannot spend the skin budget in either node order`() {
        val scene = blendedRig(6)
        val count = 16_380
        val positions = ByteBuffer.allocate(count * 12).order(ByteOrder.LITTLE_ENDIAN)
        repeat(count / 3) { for (v in SMALL_TRIANGLE) positions.putFloat(v) }
        scene.add("VEC3", 5126, count, positions.array())
            .put("min", JSONArray("[0,0,0]")).put("max", JSONArray("[0.1,0.1,0]"))
        scene.meshes.put(JSONObject("""{"primitives":[{"attributes":{"POSITION":3}}]}"""))
        val rigid = JSONObject("""{"mesh":1,"rotation":[0,0,0.38268343,0.92387953]}""")
        scene.nodes.put(rigid)
        assertArrayEquals(RIG_BOX, scene.measure(GltfLimits.SYNC_VERTICES).restPose, 0f)
        scene.nodes.put(3, scene.nodes.getJSONObject(0)).put(0, rigid)
        assertArrayEquals(RIG_BOX, scene.measure(GltfLimits.SYNC_VERTICES).restPose, 0f)
    }

    @Test
    fun `a morphed accessory keeps its displacement beside a centimetre rig`() {
        val scene = blendedRig(3)
        for (joint in 1..2) scene.nodes.getJSONObject(joint).put("scale", JSONArray("[0.01,0.01,0.01]"))
        scene.floats("VEC3", 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f, 11f, 0f, 0f)
        scene.accessor(3).put("min", JSONArray("[0,0,0]")).put("max", JSONArray("[11,1,0]"))
        scene.floats("VEC3", *FloatArray(12) { if (it % 3 == 0) 10f else 0f })
        scene.accessor(4).put("min", JSONArray("[10,0,0]")).put("max", JSONArray("[10,0,0]"))
        scene.add("SCALAR", 5121, 3, byteArrayOf(0, 1, 2))
        scene.meshes.put(JSONObject("""{"primitives":[{"attributes":{"POSITION":3},"indices":5,
            "targets":[{"POSITION":4}]}],"weights":[1]}"""))
        val accessory = JSONObject("""{"mesh":1}""")
        scene.nodes.put(accessory)
        scene.animate(3, "translation", 2f)
        val framing = scene.measure(GltfLimits.SYNC_VERTICES)
        assertArrayEquals(floatArrayOf(-0.005f, 0f, 0f, 11f, 1f, 0f), framing.restPose, 1e-6f)
        assertNull(framing.startPose)
        accessory.put("weights", JSONArray("[-0.5]"))
        assertArrayEquals(floatArrayOf(-5f, 0f, 0f, 0.005f, 1f, 0f), scene.measure().restPose, 1e-6f)
    }

    @Test
    fun `the tip of a large rotating wing still contributes to automatic framing`() {
        val wing = floatArrayOf(0f, 0f, 0f, 5f, 0f, 0f, 0f, 0.1f, 0f)
        val scene = Scene(FloatArray(16_386 * 3) { wing[it % 9] })
        scene.accessor(0).put("min", JSONArray("[0,0,0]")).put("max", JSONArray("[5,0.1,0]"))
        scene.skin()
        scene.animate(1, "rotation", 0f)
        val data = scene.measure(GltfLimits.SYNC_VERTICES).animation!!
        val box = data.sample(0, 24, Box(2.5f, 0.05f, 0f, 2.5f, 0.05f, 0f))!!.bounds
        assertEquals(5f, box.center[1] + box.halfExtent[1], 1e-5f)
        assertTrue(data.coversRenderables(listOf(0)))
    }

    @Test
    fun `a missing skin pass never promises complete animation coverage`() {
        val scene = Scene()
        scene.skin()
        scene.animate(1, "rotation", 0f)
        assertFalse(scene.measure(vertexLimit = 0).animation!!.coversRenderables(listOf(0)))
        scene.buffers.remove("2.bin")
        assertFalse(scene.measure().animation!!.coversRenderables(listOf(0)))
    }

    @Test
    fun `too many tracks for a second pose still fit the envelope`() {
        val scene = Scene()
        scene.skin()
        scene.animate(1, "translation", 9f)
        val joints = scene.json.getJSONArray("skins").getJSONObject(0).getJSONArray("joints")
        val clips = scene.json.getJSONArray("animations")
        val clip = clips.getJSONObject(0)
        for (n in 2..64) {
            scene.nodes.put(JSONObject())
            joints.put(n)
            clip.getJSONArray("samplers").put(clip.getJSONArray("samplers").getJSONObject(0))
            clip.getJSONArray("channels").put(JSONObject(
                """{"sampler":${n - 1},"target":{"node":$n,"path":"translation"}}""",
            ))
        }
        repeat(15) { clips.put(clip) }
        val limited = scene.measure(GltfLimits.SYNC_VERTICES)
        assertNull(limited.startPose)
        assertEquals(scene.measure().animation!!.retainedArrayBytes, limited.animation?.retainedArrayBytes)
    }

    @Test(timeout = 5000)
    fun `deep rigid branches are indexed once for all animation tracks`() {
        val scene = Scene()
        scene.skin()
        scene.animate(1, "rotation", 0f)
        val joints = scene.json.getJSONArray("skins").getJSONObject(0).getJSONArray("joints")
        val clips = scene.json.getJSONArray("animations")
        val clip = clips.getJSONObject(0)
        for (n in 2..8) {
            scene.nodes.put(JSONObject())
            joints.put(n)
            clip.getJSONArray("channels").put(JSONObject("""{"sampler":0,"target":{"node":$n,"path":"rotation"}}"""))
        }
        repeat(255) { clips.put(clip) }
        // 2,000 leaves below a chain of 2,000 nodes, independent of all eight joints.
        scene.meshes.put(JSONObject("""{"primitives":[{"attributes":{"POSITION":0}}]}"""))
        for (n in 9 until 2008) scene.nodes.put(JSONObject("""{"children":[${n + 1}]}"""))
        val children = JSONArray()
        scene.nodes.put(JSONObject().put("children", children))
        repeat(2000) {
            children.put(scene.nodes.length())
            scene.nodes.put(JSONObject("""{"mesh":1}"""))
        }
        val data = scene.measure().animation!!
        assertTrue(data.coversRenderables(listOf(255)))
        assertFalse(data.isFullySkinned)
    }

    @Test
    fun `invalid times cannot publish a start pose even when the first output is readable`() {
        val scene = Scene()
        scene.skin()
        scene.animate(1, "translation", 9f)
        for (time in listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY)) {
            scene.buffers.getValue("3.bin").order(ByteOrder.LITTLE_ENDIAN).putFloat(4, time)
            val framing = scene.measure()
            assertNull(framing.animation)
            assertNull(framing.startPose)
        }
    }

    @Test
    fun `a timeline shared by the pose and the envelope is validated only once`() {
        val scene = Scene()
        scene.skin()
        scene.animate(1, "translation", 9f)
        val framing = scene.measure()
        assertEquals(8f, framing.startPose!![0], 0f)
        assertEquals(1, scene.reads["3.bin"])
        scene.nodes.getJSONObject(0).remove("skin")
        scene.buffers.getValue("3.bin").order(ByteOrder.LITTLE_ENDIAN).putFloat(0, -1f)
        assertNull(scene.measure().startPose)
    }

    @Test
    fun `flattened triangles disappear while points and lines remain`() {
        for (skin in listOf(false, true)) {
            val scene = Scene()
            if (skin) scene.skin()
            scene.meshes.put(JSONObject("""{"primitives":[{"attributes":{"POSITION":0}}]}"""))
            scene.nodes.put(JSONObject("""{"mesh":1}"""))
            val node = if (skin) 1 else 0
            scene.nodes.getJSONObject(node).put("translation", JSONArray("[50,0,0]"))
            scene.flattenX(node)
            for (mode in 4..6) {
                scene.primitive.put("mode", mode)
                assertArrayEquals(TRIANGLE_BOX, scene.measure().startPose, 0f)
            }
            for (mode in 0..3) {
                scene.primitive.put("mode", mode)
                assertEquals(50f, scene.measure().startPose!![3], 0f)
            }
        }
    }

    @Test
    fun `a triangle with repeated indices cannot introduce an isolated vertex or joint tip`() {
        for (skin in listOf(false, true)) {
            val scene = Scene(floatArrayOf(-1f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f, 70f, 0f, 0f))
            scene.accessor(0).put("max", JSONArray("[70,1,0]"))
            if (skin) scene.skin()
            scene.primitive.put("indices", scene.buffers.size)
            scene.add("SCALAR", 5121, 6, byteArrayOf(0, 1, 2, 3, 3, 3))
            assertArrayEquals(TRIANGLE_BOX, scene.measure().restPose, 0f)
            if (skin) {
                val tips = mutableMapOf<Int, GltfRestPose.JointTip>()
                scene.parsed().restPoseBounds(scene.buffers::get, tips)
                assertEquals(-1f, tips.getValue(1).point!![0], 0f)
            }
        }
    }

    @Test
    fun `a flattened triangle with area in the remaining plane is still visible`() {
        val scene = Scene()
        scene.nodes.getJSONObject(0).put("scale", JSONArray("[1,1,0]"))
        scene.animate(0, "translation", 50f)
        assertEquals(51f, scene.measure().startPose!![3], 0f)
    }

    @Test
    fun `a thin parent cannot hide an off-axis child rotation`() {
        val scene = Scene(floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f))
        scene.accessor(0).put("min", JSONArray("[0,0,0]"))
        scene.nodes.getJSONObject(0).put("rotation", JSONArray("[0,0,-0.38268343,0.92387953]"))
        scene.nodes.put(JSONObject("""{"scale":[1,0.00001,1],"children":[0]}"""))
        assertEquals(0.70710677f, scene.measure().restPose!![3], 1e-6f)
    }

    @Test
    fun `a triangle that flattens inside a still visible primitive cannot move its bounds`() {
        // The first face survives on YZ. The second collapses to a line at y=50.
        for (skin in listOf(false, true)) {
            val scene = Scene(floatArrayOf(
                0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f,
                0f, 50f, 0f, 1f, 50f, 0f, 0f, 50f, 1f,
            ))
            scene.accessor(0).put("min", JSONArray("[0,0,0]")).put("max", JSONArray("[1,50,1]"))
            if (skin) scene.skin()
            scene.primitive.put("indices", scene.buffers.size)
            scene.add("SCALAR", 5121, 6, byteArrayOf(3, 5, 4, 0, 2, 1))
            scene.flattenX(if (skin) 1 else 0)
            assertArrayEquals(floatArrayOf(0f, 0f, 0f, 0f, 1f, 1f), scene.measure().startPose, 0f)
        }
    }

    @Test
    fun `topology is per draw even with shared indices`() {
        val scene = Scene(floatArrayOf(-1f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f, 70f, 0f, 0f))
        scene.accessor(0).put("max", JSONArray("[70,1,0]"))
        scene.primitive.put("indices", 1).put("mode", 5)
        scene.add("SCALAR", 5121, 6, byteArrayOf(0, 1, 2, 2, 3, 3))
        scene.meshes.put(JSONObject("""{"primitives":[{"attributes":{"POSITION":0},"mode":0,"indices":1}]}"""))
        scene.nodes.put(JSONObject("""{"mesh":1,"translation":[-60,0,0]}"""))
        scene.animate(0, "translation", 1f)
        assertArrayEquals(floatArrayOf(-61f, 0f, 0f, 10f, 1f, 0f), scene.measure().startPose, 0f)
    }

    @Test
    fun `a noncontiguous selection across skin blocks never includes the holes`() {
        val count = 18_000
        val scene = blendedRig(count)
        val data = scene.buffers.getValue("0.bin").order(ByteOrder.LITTLE_ENDIAN)
        val indices = ByteBuffer.allocate(count).order(ByteOrder.LITTLE_ENDIAN)
        for (v in 0 until count) {
            if (v / 3 % 2 == 0) data.putFloat(12 * v, 50f) else indices.putShort(v.toShort())
        }
        scene.accessor(0).put("max", JSONArray("[50,1,0]"))
        scene.primitive.put("indices", 3)
        scene.add("SCALAR", 5123, count / 2, indices.array())
        val framing = scene.measure(GltfLimits.SYNC_VERTICES)
        assertArrayEquals(RIG_BOX, framing.restPose, 0f)
    }

    @Test
    fun `a skinned morph precedes the joint transform and missing deltas use weighted metadata`() {
        val scene = Scene()
        scene.skin()
        scene.nodes.getJSONObject(1).put("scale", JSONArray("[0.1,1,1]"))
        val delta = scene.floats("VEC3", 10f, 0f, 0f, 10f, 0f, 0f, 10f, 0f, 0f)
        scene.accessor(delta).put("min", JSONArray("[10,0,0]")).put("max", JSONArray("[10,0,0]"))
        scene.primitive.put("targets", JSONArray("""[{"POSITION":$delta}]"""))
        scene.meshes.getJSONObject(0).put("weights", JSONArray("[1]"))
        val expected = floatArrayOf(0.9f, 0f, 0f, 1.1f, 1f, 0f)
        assertArrayEquals(expected, scene.measure().restPose, 1e-6f)
        scene.buffers.remove("$delta.bin")
        assertArrayEquals(expected, scene.measure().restPose, 1e-6f)
    }

    @Test
    fun `a second material has visits left when both draws select just three positions`() {
        val scene = Scene(FloatArray(9_000 * 3) { SMALL_TRIANGLE[it % 9] })
        for (i in 0..1) {
            scene.add("SCALAR", 5121, 3, ByteArray(3) { (it + 3 * i).toByte() })
        }
        scene.primitive.put("indices", 1)
        scene.meshes.put(JSONObject("""{"primitives":[{"attributes":{"POSITION":0},"indices":2}]}"""))
        scene.nodes.put(JSONObject("""{"mesh":1,"translation":[5,0,0]}"""))
        scene.buffers.getValue("0.bin").order(ByteOrder.LITTLE_ENDIAN).putFloat(12 * 8, 40f)
        scene.accessor(0).put("min", JSONArray("[0,0,0]")).put("max", JSONArray("[40,0.1,0]"))
        val rest = scene.measure(GltfLimits.SYNC_VERTICES).restPose
        assertArrayEquals(floatArrayOf(0f, 0f, 0f, 5.1f, 0.1f, 0f), rest, 1e-6f)
    }

    @Test
    fun `a missing skin beside a readable wing keeps the wing tip but needs the measured pose too`() {
        val scene = Scene(floatArrayOf(0f, 0f, 0f, 5f, 0f, 0f, 0f, 0.1f, 0f))
        scene.accessor(0).put("min", JSONArray("[0,0,0]")).put("max", JSONArray("[5,0.1,0]"))
        scene.skin()
        scene.meshes.put(JSONObject("""{"primitives":[{"attributes":{"POSITION":0,"JOINTS_0":1,"WEIGHTS_0":3}}]}"""))
        scene.add("VEC4", 5126, 3, ByteArray(48))
        scene.nodes.put(JSONObject("""{"mesh":1,"skin":0}"""))
        scene.animate(1, "rotation", 0f)
        scene.buffers.remove("3.bin")
        val data = scene.measure().animation!!
        val box = data.sample(0, 24, Box(2.5f, 0.05f, 0f, 2.5f, 0.05f, 0f))!!.bounds
        assertEquals(5f, box.center[1] + box.halfExtent[1], 1e-5f)
        assertFalse(data.coversRenderables(listOf(0)))
    }

    @Test
    fun `a large flattened part can be excluded from its metadata alone`() {
        val scene = Scene()
        val count = 16_386
        val data = ByteBuffer.allocate(count * 12).order(ByteOrder.LITTLE_ENDIAN)
        val triangle = floatArrayOf(-1f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f)
        repeat(count / 3) { for (v in triangle) data.putFloat(v) }
        scene.add("VEC3", 5126, count, data.array())
            .put("min", JSONArray("[-1,0,0]")).put("max", JSONArray("[1,1,0]"))
        scene.meshes.put(JSONObject("""{"primitives":[{"attributes":{"POSITION":1}}]}"""))
        scene.nodes.put(JSONObject("""{"mesh":1,"translation":[50,0,0]}"""))
        scene.flattenX(1)
        assertArrayEquals(TRIANGLE_BOX, scene.measure(GltfLimits.SYNC_VERTICES).startPose, 0f)
        assertNull(scene.reads["1.bin"])
    }

    @Test
    fun `an unvalidated long time axis cannot supply a rigid start pose`() {
        val scene = Scene()
        scene.animate(0, "translation", 9f)
        val count = 300_000
        scene.accessor(1).put("count", count)
        scene.accessor(2).put("count", count)
        for (i in 1..2) {
            val size = count * if (i == 1) 4 else 12
            scene.json.getJSONArray("buffers").getJSONObject(i).put("byteLength", size)
            scene.json.getJSONArray("bufferViews").getJSONObject(i).put("byteLength", size)
            scene.buffers["$i.bin"] = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).apply {
                putFloat(0, 9f)
            }
        }
        assertNull(scene.measure(GltfLimits.SYNC_VERTICES).startPose)
        assertEquals(emptyMap<String, Int>(), scene.reads)
    }

    @Test
    fun `distinct indices do not make a collinear face visible`() {
        val scene = Scene(floatArrayOf(
            0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f,
            20f, 0f, 0f, 30f, 0f, 0f, 40f, 0f, 0f,
        ))
        scene.accessor(0).put("min", JSONArray("[0,0,0]")).put("max", JSONArray("[40,1,0]"))
        scene.add("SCALAR", 5121, 6, byteArrayOf(3, 5, 4, 0, 2, 1))
        val expected = floatArrayOf(0f, 0f, 0f, 1f, 1f, 0f)
        assertArrayEquals(expected, scene.measure().restPose, 0f)
        scene.primitive.put("indices", 1)
        assertArrayEquals(expected, scene.measure().restPose, 0f)
    }

    @Test
    fun `a degenerate face inside the visible box keeps the native bounds`() {
        val scene = Scene(floatArrayOf(
            -1f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f,
            -0.5f, 0f, 0f, 0.5f, 0f, 0f, 0f, 0f, 0f,
        ))
        assertNull(scene.measure().restPose)
    }

    @Test
    fun `a lone collinear triangle cannot move a visible neighbour`() {
        val scene = Scene()
        scene.floats("VEC3", 40f, 0f, 0f, 41f, 1f, 0f, 42f, 2f, 0f)
        scene.accessor(1).put("min", JSONArray("[40,0,0]")).put("max", JSONArray("[42,2,0]"))
        scene.meshes.put(JSONObject("""{"primitives":[{"attributes":{"POSITION":1}}]}"""))
        scene.nodes.put(JSONObject("""{"mesh":1}"""))
        assertArrayEquals(TRIANGLE_BOX, scene.measure().restPose, 0f)
    }

    @Test
    fun `a readable morph cannot force the remainder of a large skin into the decode cache`() {
        val count = 546_000
        val scene = blendedRig(count)
        val delta = ByteBuffer.allocate(count * 12).order(ByteOrder.LITTLE_ENDIAN)
        repeat(count) { delta.putFloat(it * 12, 10f) }
        scene.add("VEC3", 5126, count, delta.array())
            .put("min", JSONArray("[10,0,0]")).put("max", JSONArray("[10,0,0]"))
        scene.primitive.put("targets", JSONArray("""[{"POSITION":3}]"""))
        scene.meshes.getJSONObject(0).put("weights", JSONArray("[1]"))
        assertArrayEquals(floatArrayOf(9.5f, 0f, 0f, 10.5f, 1f, 0f), scene.measure().restPose, 0f)
    }

    @Test
    fun `nonfinite weights never remove one extremum from a published box`() {
        val scene = Scene()
        scene.skin()
        scene.buffers.getValue("2.bin").order(ByteOrder.LITTLE_ENDIAN).putFloat(0, Float.NaN)
        scene.animate(1, "translation", 1f)
        val framing = scene.measure()
        assertArrayEquals(TRIANGLE_BOX, framing.restPose, 0f)
        assertNull(framing.startPose)
        assertFalse(framing.animation!!.coversRenderables(listOf(0)))
    }

    private fun blendedRig(count: Int): Scene {
        val triangle = floatArrayOf(-0.5f, 0f, 0f, 0.5f, 0f, 0f, 0f, 1f, 0f)
        val scene = Scene(FloatArray(count * 3) { triangle[it % 9] })
        scene.accessor(0).put("min", JSONArray("[-0.5,0,0]")).put("max", JSONArray("[0.5,1,0]"))
        scene.nodes.getJSONObject(0).put("skin", 0)
        scene.nodes.put(JSONObject("""{"translation":[-19.5,0,0]}"""))
        scene.nodes.put(JSONObject("""{"translation":[19.5,0,0]}"""))
        scene.json.put("skins", JSONArray("""[{"joints":[1,2]}]"""))
        scene.add("VEC4", 5121, count, ByteArray(count * 4) { if (it % 4 == 1) 1 else 0 })
        scene.floats("VEC4", *FloatArray(count * 4) { if (it % 4 < 2) 0.5f else 0f })
        scene.primitive.getJSONObject("attributes").put("JOINTS_0", 1).put("WEIGHTS_0", 2)
        return scene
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

        fun flattenX(node: Int) {
            animate(node, "scale", 1f)
            buffers.getValue("${buffers.size - 1}.bin").order(ByteOrder.LITTLE_ENDIAN).putFloat(0, 0f)
        }

        fun animate(node: Int, path: String, value: Float) {
            val input = floats("SCALAR", 0f, 1f)
            accessor(input).put("min", JSONArray("[0]")).put("max", JSONArray("[1]"))
            val yz = if (path == "scale") value else 0f
            val output = if (path == "rotation") {
                floats("VEC4", 0f, 0f, 0f, 1f, 0f, 0f, 0.70710677f, 0.70710677f)
            } else floats("VEC3", value, yz, yz, 1f, 1f, 1f)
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
            val count = accessor(0).getInt("count")
            add("VEC4", 5121, count, ByteArray(count * 4) { if (extra) (it % 4).toByte() else 0 })
            floats("VEC4", *FloatArray(count * 4) { if (extra) 0.2f else if (it % 4 == 0) 1f else 0f })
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
        val RIG_BOX = floatArrayOf(-0.5f, 0f, 0f, 0.5f, 1f, 0f)
        val SMALL_TRIANGLE = floatArrayOf(0f, 0f, 0f, 0.1f, 0f, 0f, 0f, 0.1f, 0f)
        val TRIANGLE_BOX = floatArrayOf(-1f, 0f, 0f, 1f, 1f, 0f)
    }
}
