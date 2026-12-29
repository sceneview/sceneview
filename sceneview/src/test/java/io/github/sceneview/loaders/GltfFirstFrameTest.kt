package io.github.sceneview.loaders

import io.github.sceneview.node.FilamentWithoutJni
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

@RunWith(RobolectricTestRunner::class)
@Config(instrumentedPackages = ["com.google.android.filament"])
class GltfFirstFrameTest {

    @get:Rule val folder = TemporaryFolder()

    private fun file(path: String) = listOf(File(path), File("../$path")).first { it.isFile }

    private fun loader() = ModelLoader(FilamentWithoutJni.engine(), RuntimeEnvironment.getApplication())

    @Test
    fun `a caller can measure a file before creating a node`() = runBlocking {
        val loader = loader()
        val butterfly = file("samples/web-demo/site/models/animated_butterfly.glb")
        val size = requireNotNull(loader.firstFrameBounds(butterfly.absolutePath)).extents
        assertEquals(0.0737051f, size.x, 1e-6f)
        assertEquals(0.0709285f, size.y, 1e-6f)
        assertEquals(0.0896401f, size.z, 1e-6f)
        // No guessed dimensions when there is no animation, or when Draco hides the vertices.
        for (name in listOf("unit_cube_1m.glb", "khronos_fox.glb")) {
            assertNull(loader.firstFrameBounds(file("sceneview/src/androidTest/assets/$name").absolutePath))
        }
    }

    @Test
    fun `a rod that extends the width to 11_5 at rest slides inside the 4_2 body at time zero`() = runBlocking {
        val points = floats("VEC3", 0f, 0f, 0f, 4.2f, 0f, 0f, 0f, 1f, 0f)
        clip(1, "translation", floats("VEC3", 0f, 0f, 0f, 7.3f, 0f, 0f))
        val json = model(
            """{"mesh":0}, {"mesh":0,"translation":[7.3,0,0]}""",
            """{"attributes":{"POSITION":$points}}""",
        ).json!!
        json.getJSONArray("buffers").getJSONObject(0).put("uri", "train.bin")
        val train = folder.newFile("train.gltf").apply { writeText(json.toString()) }
        val loader = loader()
        assertNull(loader.firstFrameBounds(train.absolutePath))
        folder.newFile("train.bin").writeBytes(bin.array().copyOf(bin.position()))
        val bounds = requireNotNull(loader.firstFrameBounds(train.absolutePath))
        assertEquals(4.2f, bounds.extents.x, 1e-6f)
        assertEquals(2.1f, bounds.center.x, 1e-6f)
    }

    @Test
    fun `real GLBs agree with independently transformed indexed vertices at time zero`() {
        fun check(path: String, vararg expected: Float) {
            val model = GltfLimits.parse(ByteBuffer.wrap(file(path).readBytes()))
            val rest = model.restPoseBounds()
            assertArrayEquals(path, expected, model.firstFrameBounds(), 1e-5f)
            assertArrayEquals("measuring autoplay leaves the rest pose intact", rest, model.restPoseBounds(), 0f)
        }
        check("samples/android-demo/src/main/assets/procedural/cobalt-butterfly.glb",
            -0.2260447f, -0.1718281f, -0.0581075f, 0.2260447f, 0.2015283f, 0.013f)
        check("samples/web-demo/site/models/animated_dragon.glb",
            -2.8096789f, 2.7250946f, -2.8381815f, 2.8821822f, 4.4855096f, 1.1653653f)
        check("sceneview/src/androidTest/assets/robot_expressive.glb",
            -1.3471643f, -0.0203044f, -1.281764f, 1.5787645f, 4.4765093f, 1.5658174f)
    }

    @Test
    fun `a part moved by its parent uses the last writer of each channel and only its own vertices`() {
        // The indices skip a fourth vertex. A 45 degree turn of the three others leaves the
        // upper left corner of the original box empty. The first key is later than zero.
        val points = floats("VEC3", -1f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f, 100f, 0f, 0f)
        val indices = bytes("SCALAR", 0, 1, 2)
        clip(0, "translation", floats("VEC3", 42f, 0f, 0f, 43f, 0f, 0f))
        clip(0, "rotation", floats("VEC4", 0f, 0f, 0.38268343f, 0.92387953f, 0f, 0f, 0f, 1f))
        clip(0, "translation", floats("VEC3", 2f, 0f, 0f, 50f, 0f, 0f), "STEP")
        val model = model("""{"children":[1]}, {"mesh":0}""", """{"attributes":{"POSITION":$points},"indices":$indices}""")
        val h = sqrt(0.5f)
        assertArrayEquals(floatArrayOf(2f - h, -h, 0f, 2f + h, h, 0f), model.firstFrameBounds(), 1e-6f)
    }

    @Test
    fun `sparse position morphs precede inverse binding and blended skinning on a centimeter rig`() {
        val points = floats("VEC3", -10f, 0f, 0f, 10f, 0f, 0f, 0f, 189f, 0f)
        val joints = bytes("VEC4", 0, 1, 0, 0, 0, 1, 0, 0, 0, 1, 0, 0)
        val weights = floats("VEC4", 0.5f, 0.5f, 0f, 0f, 0.5f, 0.5f, 0f, 0f, 0.5f, 0.5f, 0f, 0f)
        val bind = FloatArray(16) { if (it % 5 == 0) 1f else 0f }.apply { this[13] = -100f }
        val binds = floats("MAT4", *(bind + bind))
        val tip = bytes("SCALAR", 2)
        val delta = floats("VEC3", 0f, 100f, 0f)
        // In-tangent, weight, out-tangent. Half a meter on the tip and one meter on the
        // whole triangle (one joint moves two meters, the other stays where it is).
        clip(0, "weights", floats("SCALAR", 99f, 0.5f, 3f, 0f, 0f, 0f), "CUBICSPLINE")
        clip(2, "translation", floats("VEC3", 200f, 100f, 0f, 0f, 100f, 0f))
        val sparse = accessors.length()
        accessors.put(JSONObject("""{"count":3,"type":"VEC3","componentType":5126,"sparse":{
            "count":1,"indices":{"bufferView":$tip,"componentType":5121},"values":{"bufferView":$delta}}}"""))
        val model = model(
            """{"mesh":0,"skin":0}, {"scale":[0.01,0.01,0.01],"children":[2,3]},
                {"translation":[0,100,0]}, {"translation":[0,100,0]}""",
            """{"attributes":{"POSITION":$points,"JOINTS_0":$joints,"WEIGHTS_0":$weights},"targets":[{"POSITION":$sparse}]}""",
            ""","skins":[{"joints":[2,3],"inverseBindMatrices":$binds}]""",
        )
        val first = model.firstFrameBounds()
        val (rest, animation) = model.framingData()
        assertArrayEquals(floatArrayOf(-0.1f, 0f, 0f, 0.1f, 1.89f, 0f), rest, 1e-6f)
        assertArrayEquals(floatArrayOf(0.9f, 0f, 0f, 1.1f, 2.39f, 0f), first, 1e-6f)
        assertEquals(2f, animation!!.jointPositions(1, 0f).first()[0], 1e-6f)
    }

    @Test
    fun `a scale entrance only changes the requested dimensions`() {
        val points = floats("VEC3", -1f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f)
        clip(0, "scale", floats("VEC3", 0.01f, 0.01f, 0.01f, 1f, 1f, 1f))
        clip(0, "translation", floats("VEC3", 4f, 0f, 0f), input = floats("SCALAR", 0f))
        val model = model("""{"mesh":0}""", """{"attributes":{"POSITION":$points}}""")
        assertArrayEquals(floatArrayOf(-0.01f, 0f, 0f, 0.01f, 0.01f, 0f), model.firstFrameBounds(), 1e-6f)
        assertNull("a straight rigid mesh still uses Filament's box", model.framingData().first)
    }

    private val bin = ByteBuffer.allocate(1024).order(ByteOrder.LITTLE_ENDIAN)
    private val accessors = JSONArray()
    private val views = JSONArray()
    private val clips = JSONArray()
    private val times = floats("SCALAR", 1f, 2f)

    private fun floats(type: String, vararg values: Float) = accessor(type, 5126, values.size) {
        values.forEach { bin.putFloat(it) }
    }

    private fun bytes(type: String, vararg values: Int) = accessor(type, 5121, values.size) {
        values.forEach { bin.put(it.toByte()) }
    }

    private fun accessor(type: String, component: Int, size: Int, write: () -> Unit): Int {
        while (bin.position() % 4 != 0) bin.put(0)
        val offset = bin.position()
        write()
        val index = accessors.length()
        val width = when (type) { "MAT4" -> 16; "VEC4" -> 4; "VEC3" -> 3; else -> 1 }
        views.put(JSONObject("""{"buffer":0,"byteOffset":$offset,"byteLength":${bin.position()-offset}}"""))
        accessors.put(JSONObject("""{"bufferView":$index,"type":"$type","componentType":$component,"count":${size/width}}"""))
        return index
    }

    private fun clip(node: Int, path: String, output: Int, mode: String = "LINEAR", input: Int = times) {
        clips.put(JSONObject("""{"channels":[{"target":{"node":$node,"path":"$path"},"sampler":0}],
            "samplers":[{"input":$input,"output":$output,"interpolation":"$mode"}]}"""))
    }

    private fun model(nodes: String, primitive: String, extra: String = "") = GltfLimits.parse(glb("""
        {"asset":{"version":"2.0"},"nodes":[$nodes],"meshes":[{"primitives":[$primitive]}],
         "buffers":[{"byteLength":${bin.position()}}],"accessors":$accessors,
         "bufferViews":$views,"animations":$clips$extra}
    """, bin.array().copyOf(bin.position())))
}
