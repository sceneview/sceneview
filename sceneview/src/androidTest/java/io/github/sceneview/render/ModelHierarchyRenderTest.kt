package io.github.sceneview.render

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.filament.Skybox
import dev.romainguy.kotlin.math.Quaternion
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.math.Position
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Transform
import io.github.sceneview.math.toColumnsFloatArray
import io.github.sceneview.model.ModelInstance
import io.github.sceneview.model.camerasEntities
import io.github.sceneview.model.engine
import io.github.sceneview.model.lightEntities
import io.github.sceneview.node.ModelNode
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * The camera and the light of a glTF model stand where its file puts them: the global transform of a
 * node is the one of its parent times its own (glTF 2.0, Transformations).
 *
 * The file has a floor, and a rig that is moved, turned, scaled and animated. The rig carries a camera,
 * a light and a lamp, a cube just above the light. The instance is drawn from its own camera, by its
 * own light, as gltfio loads it, then again once a [ModelNode] holds it.
 */
@RunWith(AndroidJUnit4::class)
class ModelHierarchyRenderTest {
    private lateinit var harness: RenderTestHarness
    private lateinit var models: ModelLoader
    private lateinit var instance: ModelInstance
    private val comparator = GoldenImageComparator()

    @Before
    fun setup() {
        RenderTestCapabilities.assumeGpuReadbackAvailable()
        harness = RenderTestHarness(SIDE, SIDE)
        harness.runOnMain {
            models = ModelLoader(harness.engine, InstrumentationRegistry.getInstrumentation().context)
            instance = models.createModelInstance(rig())
            // Without it, each picture would be drawn over the one before.
            harness.scene.skybox = Skybox.Builder().color(0.01f, 0.02f, 0.06f, 1f).build(harness.engine)
            harness.scene.addEntities(instance.entities)
            harness.view.camera = harness.engine.getCameraComponent(instance.camerasEntities.single())!!
        }
    }

    @After
    fun teardown() {
        if (!::harness.isInitialized) return
        harness.runOnMain {
            harness.scene.removeEntities(instance.entities)
            models.destroy()
        }
        harness.destroy()
    }

    @Test
    fun a_camera_and_a_light_under_a_moved_node_stand_where_the_file_puts_them() {
        val file = listOf(0f, 0.5f).map { time -> drawn(time, "rig_file_$time") }
        // The rig is where the file has it at first: its transform times those of what it carries.
        val rig = Transform(Position(1.2f, 0f, 0.4f), Quaternion(0f, 0.8660254f, 0f, 0.5f), Scale(0.5f))
        val camera = Transform(Position(0f, 10f, 8f), Quaternion(-0.4331855f, 0f, 0f, 0.9013073f))
        val light = Transform(Position(2f, 1.2f, 0f))
        assertArrayEquals((rig * camera).toColumnsFloatArray(), file[0].camera, 1e-4f)
        assertArrayEquals((rig * light).toColumnsFloatArray(), file[0].light, 1e-4f)
        assertFalse("the rig does not move", StageScreen.same(file[0].picture, file[1].picture))

        harness.runOnMain {
            val model = ModelNode(instance, autoAnimate = false)
            assertEquals(1, model.cameraNodes.size)
            assertEquals(1, model.lightNodes.size)
            assertEquals("Rig", model.cameraNodes.single().parent?.name)
        }
        for ((expected, time) in file.zip(listOf(0f, 0.5f))) {
            val held = drawn(time, "rig_node_$time")
            assertArrayEquals("the camera at $time s", expected.camera, held.camera, 1e-4f)
            assertArrayEquals("the light at $time s", expected.light, held.light, 1e-4f)
            assertTrue("another picture at $time s", StageScreen.same(expected.picture, held.picture))
        }
    }

    private class Drawn(val camera: FloatArray, val light: FloatArray, val picture: Bitmap)

    /** What the scene shows [time] seconds into the animation, and where Filament has the two. */
    private fun drawn(time: Float, name: String): Drawn {
        lateinit var drawn: Drawn
        harness.runOnMain {
            instance.animator.applyAnimation(0, time)
            harness.renderFrames(3)
            val transforms = instance.engine.transformManager
            fun world(entity: Int) = transforms.getWorldTransform(transforms.getInstance(entity), null as FloatArray?)
            drawn = Drawn(
                world(instance.camerasEntities.single()), world(instance.lightEntities.single()), harness.capturePixels()
            )
        }
        comparator.saveToDisk(drawn.picture, name)
        return drawn
    }

    internal companion object {
        const val SIDE = 256

        /** Kept as text, to be read as a glTF file: the buffer is written by [rig]. */
        const val RIG = """{
          "asset": {"version": "2.0"},
          "extensionsUsed": ["KHR_lights_punctual", "KHR_materials_unlit"],
          "extensions": {"KHR_lights_punctual": {"lights": [{"type": "point", "intensity": 50000, "range": 10}]}},
          "scene": 0,
          "scenes": [{"nodes": [0, 1]}],
          "nodes": [
            {"name": "Floor", "mesh": 0},
            {"name": "Rig", "translation": [1.2, 0, 0.4], "rotation": [0, 0.8660254, 0, 0.5], "scale": [0.5, 0.5, 0.5],
             "children": [2, 3, 4]},
            {"name": "Lamp", "mesh": 1, "translation": [2, 1.8, 0]},
            {"name": "Light", "translation": [2, 1.2, 0], "extensions": {"KHR_lights_punctual": {"light": 0}}},
            {"name": "Camera", "camera": 0, "translation": [0, 10, 8], "rotation": [-0.4331855, 0, 0, 0.9013073]}
          ],
          "cameras": [
            {"type": "perspective", "perspective": {"yfov": 0.7853982, "aspectRatio": 1, "znear": 0.1, "zfar": 100}}
          ],
          "materials": [
            {"doubleSided": true, "pbrMetallicRoughness": {"baseColorFactor": [0.8, 0.8, 0.8, 1], "metallicFactor": 0}},
            {"doubleSided": true, "pbrMetallicRoughness": {"baseColorFactor": [1, 0.2, 0, 1]},
             "extensions": {"KHR_materials_unlit": {}}}
          ],
          "meshes": [
            {"primitives": [{"attributes": {"POSITION": 0, "NORMAL": 1}, "indices": 2, "material": 0}]},
            {"primitives": [{"attributes": {"POSITION": 3}, "indices": 4, "material": 1}]}
          ],
          "animations": [{
            "samplers": [{"input": 5, "output": 6}, {"input": 5, "output": 7}],
            "channels": [
              {"sampler": 0, "target": {"node": 1, "path": "translation"}},
              {"sampler": 1, "target": {"node": 1, "path": "rotation"}}
            ]
          }]
        }"""

        fun rig(): ByteBuffer {
            val binary = ByteArrayOutputStream()
            val views = JSONArray()
            val accessors = JSONArray()
            fun put(type: String, components: Int, bytes: ByteArray, isIndex: Boolean = false, bounds: String = "") {
                views.put(JSONObject("""{"buffer": 0, "byteOffset": ${binary.size()}, "byteLength": ${bytes.size}}"""))
                binary.write(bytes)
                repeat(-binary.size() and 3) { binary.write(0) }
                val count = bytes.size / components / (if (isIndex) 2 else 4)
                accessors.put(JSONObject("""{"bufferView": ${views.length() - 1}, "count": $count, "type": "$type",
                    "componentType": ${if (isIndex) 5123 else 5126} $bounds}"""))
            }
            fun floats(vararg values: Float) = little(values.size * 4) { values.forEach(::putFloat) }
            fun indices(vararg values: Int) = little(values.size * 2) { values.forEach { putShort(it.toShort()) } }

            put("VEC3", 3, floats(-3f, 0f, -3f, 3f, 0f, -3f, 3f, 0f, 3f, -3f, 0f, 3f),
                bounds = """, "min": [-3, 0, -3], "max": [3, 0, 3]""")
            put("VEC3", 3, floats(0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f, 0f))
            put("SCALAR", 1, indices(0, 2, 1, 0, 3, 2), isIndex = true)
            val corners = (0 until 8).flatMap { corner -> listOf(4, 2, 1).map { if (corner and it == 0) -0.2f else 0.2f } }
            put("VEC3", 3, floats(*corners.toFloatArray()),
                bounds = """, "min": [-0.2, -0.2, -0.2], "max": [0.2, 0.2, 0.2]""")
            put("SCALAR", 1, indices(
                0, 1, 3, 0, 3, 2, 4, 6, 7, 4, 7, 5, 0, 4, 5, 0, 5, 1, 2, 3, 7, 2, 7, 6, 0, 2, 6, 0, 6, 4, 1, 5, 7, 1, 7, 3,
            ), isIndex = true)
            put("SCALAR", 1, floats(0f, 1f), bounds = """, "min": [0], "max": [1]""")
            put("VEC3", 3, floats(1.2f, 0f, 0.4f, -1f, 0.5f, 1f))
            put("VEC4", 4, floats(0f, 0.8660254f, 0f, 0.5f, 0f, 0.258819f, 0f, 0.9659258f))

            val gltf = JSONObject(RIG).put("bufferViews", views).put("accessors", accessors)
                .put("buffers", JSONArray("""[{"byteLength": ${binary.size()}}]"""))
            val json = gltf.toString().let { it.padEnd(it.length + (-it.length and 3)) }.toByteArray()
            val size = 28 + json.size + binary.size()
            return ByteBuffer.allocateDirect(size).order(ByteOrder.LITTLE_ENDIAN).apply {
                putInt(0x46546C67).putInt(2).putInt(size)
                putInt(json.size).putInt(0x4E4F534A).put(json)
                putInt(binary.size()).putInt(0x004E4942).put(binary.toByteArray())
                rewind()
            }
        }

        fun little(size: Int, write: ByteBuffer.() -> Unit): ByteArray =
            ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).apply(write).array()
    }
}
