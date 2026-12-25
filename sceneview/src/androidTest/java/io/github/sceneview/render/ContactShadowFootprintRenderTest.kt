package io.github.sceneview.render

import android.graphics.Bitmap
import android.os.Looper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.math.Position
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
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Exercises real standalone rendering, depth sampling and readback without ARCore. */
@RunWith(AndroidJUnit4::class)
class ContactShadowFootprintRenderTest {
    @Test
    fun asymmetricChairHasFourContactsAndAHighSeat() = captureFixture(false)

    @Test
    fun thinLegsAtYawSurviveBlendedTop() = captureFixture(true)

    private fun captureFixture(thin: Boolean) = runBlocking {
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
                model = ModelNode(models!!.createModelInstance(chairFixture(thin)), autoAnimate = false).apply {
                    if (thin) rotation = Rotation(y = 45f)
                }
                parent!!.addChildNode(model!!)
                harness.scene.addEntities(model!!.modelInstance.renderableEntities.toIntArray())
            }
            val capture = async(Dispatchers.Main) {
                val decoder = materials!!.createMaterial(ContactShadowCapture.MATERIAL)
                ContactShadowCapture.compileShaders(model!!, decoder)
                ContactShadowCapture.capture(model!!, materials!!, decoder)
            }
            // In a scene the next frames collect the readback. Here nothing else draws: ask for it
            // until the capture answers, leaving the main thread free to receive it in between.
            while (!capture.isCompleted) {
                delay(100)
                withContext(Dispatchers.Main) { harness.engine.flushAndWait() }
            }
            val map = requireNotNull(capture.await()) { "No capture, see the ContactShadowNode tag in logcat" }
            fun height(x: Float, z: Float): Float {
                val n = ContactShadowHeightMap.SIZE
                val u = ((x / map.width + 0.5f) * n).toInt().coerceIn(0, n - 1)
                val v = ((-z / map.depth + 0.5f) * n).toInt().coerceIn(0, n - 1)
                return map.heights[v * n + u]
            }
            if (thin) {
                val mask = requireNotNull(map.mask(1f))
                for (x in listOf(-0.78f, 0.78f)) for (z in listOf(-0.38f, 0.38f)) {
                    val point = withContext(Dispatchers.Main) { model!!.quaternion * Position(x, 0f, z) }
                    val n = ContactShadowHeightMap.SIZE
                    val u = ((point.x / map.width + 0.5f) * n).toInt()
                    val v = ((-point.z / map.depth + 0.5f) * n).toInt()
                    assertTrue("Missing thin leg at $point", (-1..1).any { dy ->
                        (-1..1).any { dx ->
                            val row = (v + dy).coerceIn(0, n - 1)
                            val column = (u + dx).coerceIn(0, n - 1)
                            map.heights[row * n + column] < 0.02f
                        }
                    })
                    val m = ContactShadowHeightMap.MASK_SIZE
                    val mx = ((point.x / mask.width + 0.5f) * m).toInt().coerceIn(0, m - 1)
                    val mz = ((-point.z / mask.depth + 0.5f) * m).toInt().coerceIn(0, m - 1)
                    assertTrue("Missing baked leg at $point", (mask.pixels[mz * m + mx].toInt() and 255) > 160)
                }
                assertTrue("Blended tabletop must not write height", height(0f, 0f).isInfinite())
                val bitmap = Bitmap.createBitmap(ContactShadowHeightMap.MASK_SIZE,
                    ContactShadowHeightMap.MASK_SIZE, Bitmap.Config.ARGB_8888)
                for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) {
                    val alpha = mask.pixels[y * bitmap.width + x].toInt() and 255
                    bitmap.setPixel(x, bitmap.height - 1 - y, android.graphics.Color.rgb(alpha, alpha, alpha))
                }
                val directory = requireNotNull(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null))
                File(directory, "contact-shadow-thin-legs.png").outputStream().use {
                    assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                }
                bitmap.recycle()
            } else {
                assertEquals(0f, height(-0.15f, 0.24f), 0.02f)
                assertEquals(0f, height(0.35f, 0.24f), 0.02f)
                assertEquals(0f, height(-0.35f, -0.24f), 0.02f)
                assertEquals(0f, height(0.35f, -0.24f), 0.02f)
                assertEquals(0.42f, height(0f, 0f), 0.02f)
                assertEquals(0.42f, height(-0.35f, 0.24f), 0.02f)
            }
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
    private fun chairFixture(thin: Boolean): ByteBuffer {
        val original = InstrumentationRegistry.getInstrumentation().context.assets
            .open("unit_cube_1m.glb").use { it.readBytes() }
        val source = ByteBuffer.wrap(original).order(ByteOrder.LITTLE_ENDIAN)
        val jsonLength = source.getInt(12)
        val gltf = JSONObject(String(original, 20, jsonLength, Charsets.UTF_8))
        val nodes = JSONArray()
        fun box(x: Float, y: Float, z: Float, w: Float, h: Float, d: Float, mesh: Int = 0) {
            nodes.put(JSONObject().put("mesh", mesh)
                .put("translation", JSONArray(listOf(x, y, z)))
                .put("scale", JSONArray(listOf(w, h, d))))
        }
        if (thin) {
            val materials = JSONArray().also { gltf.put("materials", it) }
            materials.put(JSONObject().put("alphaMode", "OPAQUE"))
            gltf.getJSONArray("meshes").getJSONObject(0).getJSONArray("primitives").getJSONObject(0).put("material", 0)
            val blendMaterial = materials.length()
            materials.put(JSONObject().put("alphaMode", "BLEND").put("pbrMetallicRoughness",
                JSONObject().put("baseColorFactor", JSONArray(listOf(1f, 1f, 1f, 0.3f)))))
            val meshes = gltf.getJSONArray("meshes")
            val blendMesh = JSONObject(meshes.getJSONObject(0).toString())
            blendMesh.getJSONArray("primitives").getJSONObject(0).put("material", blendMaterial)
            meshes.put(blendMesh)
            for (x in listOf(-0.78f, 0.78f)) for (z in listOf(-0.38f, 0.38f)) {
                box(x, 0f, z, 0.012f, 0.72f, 0.016f)
            }
            box(0f, 0.72f, 0f, 1.6f, 0.04f, 0.8f, mesh = 1)
        } else {
            box(-0.15f, 0f, 0.24f, 0.08f, 0.42f, 0.08f)
            box(0.35f, 0f, 0.24f, 0.08f, 0.42f, 0.08f)
            box(-0.35f, 0f, -0.24f, 0.08f, 0.42f, 0.08f)
            box(0.35f, 0f, -0.24f, 0.08f, 0.42f, 0.08f)
            box(0f, 0.42f, 0f, 0.86f, 0.08f, 0.64f)
        }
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
