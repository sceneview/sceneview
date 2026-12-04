package io.github.sceneview.demo.common

import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class ShowcaseBoundsTest {
    @Test
    fun `signed normalized bounds include parent rotation translation and nonuniform scale`() {
        val json = JSONObject("""{
            "accessors":[{"componentType":5122,"normalized":true,"min":[-32768,-16384,0],"max":[32767,16384,32767]}],
            "meshes":[{"primitives":[{"attributes":{"POSITION":0}}]}],
            "nodes":[{"translation":[3,4,5],"rotation":[0,0,1,0],"children":[1]},
                {"scale":[2,4,6],"mesh":0}],"scenes":[{"nodes":[0]}]
        }""")
        assertArrayEquals(floatArrayOf(1f, 4f-4f*16384f/32767f, 5f, 5f, 4f+4f*16384f/32767f, 11f),
            showcaseBounds(json), 0.0001f)
    }

    @Test
    fun `float coordinates are never clamped to normalized ranges`() {
        val json = JSONObject("""{
            "accessors":[{"componentType":5126,"min":[-5,2,-3],"max":[7,4,9]}],
            "meshes":[{"primitives":[{"attributes":{"POSITION":0}}]}],
            "nodes":[{"mesh":0}],"scenes":[{"nodes":[0]}]
        }""")
        assertArrayEquals(floatArrayOf(-5f,2f,-3f,7f,4f,9f), showcaseBounds(json), 0f)
    }

    @Test
    fun `real quantized models have metre bounds rather than raw short bounds`() {
        val root = listOf(File("src/main/assets/models"), File("samples/android-demo/src/main/assets/models"))
            .first { it.isDirectory }
        for (name in listOf("khronos_car_concept", "khronos_diffuse_transmission_plant")) {
            val bytes = File(root, "$name.glb").readBytes()
            val length = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt(12)
            val bounds = showcaseBounds(JSONObject(String(bytes, 20, length, Charsets.UTF_8)))
            val longest = (0..2).maxOf { bounds[it+3]-bounds[it] }
            assertTrue("$name corrected longest dimension = $longest", longest in 0.1f..10f)
        }
    }
}
