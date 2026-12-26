package io.github.sceneview.node

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.filament.Engine
import com.google.android.filament.Filament
import com.google.android.filament.Scene
import com.google.android.filament.View
import com.google.android.filament.gltfio.Gltfio
import com.google.android.filament.utils.Utils
import dev.romainguy.kotlin.math.Ray
import dev.romainguy.kotlin.math.length
import io.github.sceneview.SceneNodeManager
import io.github.sceneview.collision.CollisionSystem
import io.github.sceneview.createEglContext
import io.github.sceneview.createEngine
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.safeDestroy
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * #4386: gltfio takes the roots of a glTF out of a hash map. Each entity still gets the triangles of
 * its own node, in every instance.
 */
@RunWith(AndroidJUnit4::class)
class ModelPartPickingTest {

    private lateinit var engine: Engine
    private lateinit var scene: Scene
    private lateinit var view: View
    private lateinit var loader: ModelLoader
    private lateinit var collisions: CollisionSystem
    private lateinit var nodes: SceneNodeManager

    @Before
    fun setup() = onMain {
        Gltfio.init(); Filament.init(); Utils.init()
        engine = createEngine(createEglContext())
        scene = engine.createScene()
        view = engine.createView()
        loader = ModelLoader(engine, InstrumentationRegistry.getInstrumentation().context)
        collisions = CollisionSystem(view)
        nodes = SceneNodeManager(scene, collisions)
    }

    @After
    fun teardown() = onMain {
        loader.destroy()
        engine.destroyView(view)
        engine.destroyScene(scene)
        engine.safeDestroy()
    }

    private fun onMain(block: () -> Unit) =
        InstrumentationRegistry.getInstrumentation().runOnMainSync(block)

    @Test
    fun eachRootKeepsItsOwnTriangles() = onMain {
        val instances = loader.createInstancedModel(sixRoots(), 2)
        val models = instances.mapIndexed { row, instance ->
            ModelNode(instance, autoAnimate = false).apply { position = Position(y = row * -5f) }
        }
        models.forEach(nodes::addNode)

        for ((row, model) in models.withIndex()) {
            // Each half of the front of a cube, the box of which holds both.
            fun lower(x: Float) = part(x + 0.3f, 0.2f - row * 5f)
            fun upper(x: Float) = part(x - 0.3f, 0.8f - row * 5f)
            for ((name, x) in listOf("a" to 0f, "b" to 2f, "c" to 4f)) {
                assertEquals(name, lower(x)?.name)
                assertNull("$name has only the lower half", upper(x))
                assertEquals(model, lower(x)?.node)
            }
            // The front of the cube is 0.5 in front of its center.
            assertHit("b", Position(2.3f, 0.2f - row * 5f, 0.5f))
            assertEquals("a child", "c.child", part(4f, 2.5f - row * 5f)?.name)
            assertEquals("two materials", listOf(0, 1), listOf(lower(6f), upper(6f)).map { it?.primitiveIndex })
            assertEquals("d", upper(6f)?.name)
            assertNull("turned over", lower(8f))
            assertEquals("f", upper(8f)?.name)
        }

        // The node moves, and what is under the finger with it.
        models[0].rotation = Rotation(z = 180f)
        assertEquals("a", part(-0.3f, -0.2f)?.name)
        assertNull(part(0.3f, -0.8f))
        assertHit("a", Position(-0.3f, -0.2f, 0.5f))
        models[0].isVisible = false
        assertNull(part(-0.3f, -0.2f))
        // Twice as large, its front is 1 in front of its center.
        models[1].scale = Scale(2f)
        assertHit("a", Position(0.6f, -4.6f, 1f))
    }

    private fun assertHit(name: String, worldPosition: Position) {
        val hit = collisions.nearestPart(down(worldPosition.x, worldPosition.y))!!
        assertEquals(name, hit.part.name)
        assertEquals("$name at ${hit.worldPosition}", 0f, length(hit.worldPosition - worldPosition), 1e-4f)
    }

    private fun part(x: Float, y: Float) = collisions.nearestPart(down(x, y))?.part

    // Twice as long as a unit: distances are in metres all the same.
    private fun down(x: Float, y: Float) = Ray(origin = Position(x, y, 5f), direction = Direction(z = -2f))

    /** `unit_cube_1m.glb` with six roots, four of them alike: a half of the front of the cube. */
    private fun sixRoots(): ByteBuffer {
        val original = InstrumentationRegistry.getInstrumentation().context.assets
            .open("unit_cube_1m.glb").use { it.readBytes() }
        val header = ByteBuffer.wrap(original).order(ByteOrder.LITTLE_ENDIAN)
        val gltf = JSONObject(String(original, 20, header.getInt(12), Charsets.UTF_8))
        // Triangles 8 and 9 of the cube: the lower right and the upper left of its front.
        for (offset in listOf(48, 54)) gltf.getJSONArray("accessors").put(
            JSONObject("""{"bufferView": 1, "byteOffset": $offset, "componentType": 5123, "count": 3, "type": "SCALAR"}""")
        )
        gltf.put("materials", JSONArray("""[{"name": "first"}, {"name": "second"}]"""))
        fun primitive(indices: Int, material: Int) =
            """{"attributes": {"POSITION": 0}, "indices": $indices, "material": $material}"""
        gltf.put("meshes", JSONArray("""[
            {"primitives": [${primitive(1, 0)}]},
            {"primitives": [${primitive(2, 0)}]},
            {"primitives": [${primitive(2, 0)}, ${primitive(3, 1)}]}
        ]"""))
        gltf.put("nodes", JSONArray("""[
            {"name": "a", "mesh": 1},
            {"name": "b", "mesh": 1, "translation": [2, 0, 0]},
            {"name": "c", "mesh": 1, "translation": [4, 0, 0], "children": [3]},
            {"name": "c.child", "mesh": 0, "translation": [0, 2, 0]},
            {"name": "d", "mesh": 2, "translation": [6, 0, 0]},
            {"name": "e", "translation": [7, 0, 0]},
            {"name": "f", "mesh": 1, "translation": [8, 1, 0], "rotation": [0, 0, 1, 0]}
        ]"""))
        gltf.getJSONArray("scenes").getJSONObject(0).put("nodes", JSONArray("[6, 0, 4, 2, 5, 1]"))
        val json = gltf.toString().toByteArray()
        val padding = (4 - json.size % 4) % 4
        val binary = 20 + header.getInt(12)
        val size = 20 + json.size + padding + original.size - binary
        return ByteBuffer.allocateDirect(size).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(0x46546C67).putInt(2).putInt(size)
            putInt(json.size + padding).putInt(0x4E4F534A).put(json)
            repeat(padding) { put(0x20) }
            put(original, binary, original.size - binary)
            flip()
        }
    }
}
