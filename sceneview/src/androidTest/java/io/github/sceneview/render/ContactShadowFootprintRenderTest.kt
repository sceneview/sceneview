package io.github.sceneview.render

import android.os.Looper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.model.renderableEntities
import io.github.sceneview.node.ContactShadowCapture
import io.github.sceneview.node.ContactShadowHeightMap
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.Node
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Exercises real standalone rendering, depth sampling and readback without ARCore. */
@RunWith(AndroidJUnit4::class)
class ContactShadowFootprintRenderTest {
    @Test
    fun asymmetricChairHasFourContactsAndAHighSeat() = runBlocking {
        assertFalse(Looper.myLooper() == Looper.getMainLooper())
        RenderTestCapabilities.assumeGpuReadbackAvailable()
        val harness = RenderTestHarness(96, 96)
        var models: ModelLoader? = null
        var materials: MaterialLoader? = null
        var parent: Node? = null
        var model: ModelNode? = null
        try {
            harness.runOnMain {
                val context = InstrumentationRegistry.getInstrumentation().context
                models = ModelLoader(harness.engine, context)
                materials = MaterialLoader(harness.engine, InstrumentationRegistry.getInstrumentation().targetContext)
                parent = Node(harness.engine).apply {
                    rotation = Rotation(y = 37f)
                    scale = Scale(0.7f)
                }
                model = ModelNode(models!!.createModelInstance(chairFixture()), autoAnimate = false)
                parent!!.addChildNode(model!!)
                harness.scene.addEntities(model!!.modelInstance.renderableEntities.toIntArray())
            }
            val capture = async(Dispatchers.Main) { ContactShadowCapture.capture(model!!, materials!!) }
            // Submit the pending readback while its coroutine is suspended. In the actual scene
            // the next AR/3D frames do this without a blocking fence.
            delay(100)
            withContext(Dispatchers.Main) { harness.engine.flushAndWait() }
            val map = requireNotNull(capture.await()) { "The sampleable depth pass was empty" }
            fun height(x: Float, z: Float): Float {
                val n = ContactShadowHeightMap.SIZE
                val u = ((x / map.width + 0.5f) * n).toInt().coerceIn(0, n - 1)
                val v = ((-z / map.depth + 0.5f) * n).toInt().coerceIn(0, n - 1)
                return map.heights[v * n + u]
            }
            assertEquals(0f, height(-0.15f, 0.24f), 0.02f)
            assertEquals(0f, height(0.35f, 0.24f), 0.02f)
            assertEquals(0f, height(-0.35f, -0.24f), 0.02f)
            assertEquals(0f, height(0.35f, -0.24f), 0.02f)
            assertEquals(0.42f, height(0f, 0f), 0.02f)
            assertEquals(0.42f, height(-0.35f, 0.24f), 0.02f)
            harness.runOnMain {
                // The capture must not detach any model entity from the visible scene.
                model!!.modelInstance.renderableEntities.forEach { assertTrue(harness.scene.hasEntity(it)) }
            }
        } finally {
            harness.runOnMain {
                if (model != null) {
                    harness.scene.removeEntities(model!!.modelInstance.renderableEntities.toIntArray())
                    model!!.destroy()
                }
                parent?.destroy()
                models?.destroy()
                materials?.destroy()
            }
            harness.destroy()
        }
    }

    /** Instance the existing one-metre cube mesh as four legs and a seat in a single glTF. */
    private fun chairFixture(): ByteBuffer {
        val original = InstrumentationRegistry.getInstrumentation().context.assets
            .open("unit_cube_1m.glb").use { it.readBytes() }
        val source = ByteBuffer.wrap(original).order(ByteOrder.LITTLE_ENDIAN)
        val jsonLength = source.getInt(12)
        val gltf = JSONObject(String(original, 20, jsonLength, Charsets.UTF_8))
        val nodes = JSONArray()
        fun box(x: Float, y: Float, z: Float, w: Float, h: Float, d: Float) {
            nodes.put(JSONObject().put("mesh", 0)
                .put("translation", JSONArray(listOf(x, y, z)))
                .put("scale", JSONArray(listOf(w, h, d))))
        }
        box(-0.15f, 0f, 0.24f, 0.08f, 0.42f, 0.08f)
        box(0.35f, 0f, 0.24f, 0.08f, 0.42f, 0.08f)
        box(-0.35f, 0f, -0.24f, 0.08f, 0.42f, 0.08f)
        box(0.35f, 0f, -0.24f, 0.08f, 0.42f, 0.08f)
        box(0f, 0.42f, 0f, 0.86f, 0.08f, 0.64f)
        gltf.put("nodes", nodes)
        gltf.getJSONArray("scenes").getJSONObject(0).put("nodes", JSONArray((0..4).toList()))
        val json = gltf.toString().toByteArray(Charsets.UTF_8)
        val padding = (4 - json.size % 4) % 4
        val binStart = 20 + jsonLength
        val size = 20 + json.size + padding + original.size - binStart
        return ByteBuffer.allocateDirect(size).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(0x46546C67).putInt(2).putInt(size)
            putInt(json.size + padding).putInt(0x4E4F534A).put(json)
            repeat(padding) { put(0x20.toByte()) }
            put(original, binStart, original.size - binStart)
            flip()
        }
    }
}
