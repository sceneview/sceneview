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
import io.github.sceneview.collision.PartAim
import io.github.sceneview.collision.PickMesh
import io.github.sceneview.createEglContext
import io.github.sceneview.createEngine
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.model.ModelInstance
import io.github.sceneview.model.PickGeometries
import io.github.sceneview.model.camerasEntities
import io.github.sceneview.model.lightEntities
import io.github.sceneview.model.model
import io.github.sceneview.safeDestroy
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * #4386: gltfio takes the roots of a glTF out of a hash map. Each entity still gets the triangles of
 * its own node, in every instance, even when they are read once the app has moved them.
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
        // A buffer of the app cannot be read again.
        loader.keepPartTriangles = true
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

    @Test
    fun aFileIsReadAgainOnceAPartIsAskedFor() {
        val folder = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir.resolve("model-parts").apply { mkdirs() }
        val glb = folder.resolve("two faces.glb").apply { writeBytes(twoFaces().array()) }
        val bytes = glb.readBytes()
        val binary = 28 + ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt(12)
        folder.resolve("faces.bin").writeBytes(bytes.copyOfRange(binary, bytes.size))
        val gltf = folder.resolve("two faces.gltf").apply {
            val json = JSONObject(String(bytes, 20, binary - 28, Charsets.UTF_8))
            json.getJSONArray("buffers").getJSONObject(0).put("uri", "faces.bin")
            writeText(json.toString())
        }
        try {
            lateinit var created: List<ModelInstance>
            onMain { created = listOf(glb, gltf).map { loader.createModelInstance(it) } }
            val loaded = runBlocking { listOf(glb, gltf).map { loader.loadModelInstance(it.absolutePath)!! } }
            for (instance in created + loaded) assertReadOnceAsked(instance)
        } finally {
            folder.deleteRecursively()
        }
    }

    /** Both halves of the front of a cube have the box of the cube: only a name tells which is which once moved. */
    @Test
    fun twoPiecesWithTheSameBoxAreNotMistakenOnceExchanged() {
        for (isNamed in listOf(true, false)) {
            val file = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir.resolve("halves-$isNamed.glb")
            try {
                file.writeBytes(twoHalves(isNamed).array())
                lateinit var model: ModelNode
                onMain {
                    model = ModelNode(loader.createModelInstance(file), autoAnimate = false).also(nodes::addNode)
                    // Each now stands where the file has the other.
                    val (one, other) = model.renderableNodes
                    val place = one.transform
                    one.transform = other.transform
                    other.transform = place
                    model.onPartTap = { }
                }
                awaitRead(model.modelInstance)
                onMain {
                    if (isNamed) {
                        assertHit("lower", Position(2.3f, 0.2f, 0.5f))
                        assertNull(part(1.7f, 0.8f))
                        assertHit("upper", Position(-0.3f, 0.8f, 0.5f))
                        assertNull(part(0.3f, 0.2f))
                    } else {
                        for (x in listOf(2.3f, -0.3f)) assertFalse(collisions.nearestPart(down(x, 0.5f))!!.isExact)
                    }
                    nodes.removeNode(model)
                    model.destroy()
                }
            } finally {
                file.delete()
            }
        }
    }

    /** `ModelNode` takes them out of their tree, and `Duck.glb` has one: it still has a single root. */
    @Test
    fun aNestedCameraOrLightDoesNotHideTheTriangles() {
        val file = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir.resolve("nested.glb")
        try {
            file.writeBytes(twoFaces(withCameraAndLight = true).array())
            lateinit var instance: ModelInstance
            onMain {
                instance = loader.createModelInstance(file)
                assertEquals(1, instance.camerasEntities.size)
                assertEquals(1, instance.lightEntities.size)
            }
            assertReadOnceAsked(instance)
        } finally {
            file.delete()
        }
    }

    private fun assertReadOnceAsked(instance: ModelInstance) {
        lateinit var model: ModelNode
        lateinit var release: CountDownLatch
        onMain {
            release = holdReads()
            model = ModelNode(instance, autoAnimate = false).also(nodes::addNode)
            // Only their boxes still tell which is which.
            model.renderableNodes.single { it.name == "left" }.position = Position(y = 10f)
            model.renderableNodes.single { it.name == "right" }.position = Position(y = -10f)
            assertNull(PickGeometries[instance.model])
            // Answered at once, on the box of the part.
            val first = collisions.nearestPart(across(10.3f))!!
            assertEquals("left", first.part.name)
            assertFalse(first.isExact)
            assertNull(PickGeometries[instance.model])
        }
        release.countDown()
        awaitRead(instance)
        onMain {
            for ((name, position) in listOf("left" to Position(-0.5f, 10.3f), "right" to Position(0.5f, -9.7f))) {
                val hit = collisions.nearestPart(across(position.y))!!
                assertEquals(name, hit.part.name)
                assertTrue(name, hit.isExact)
                assertEquals("$name at ${hit.worldPosition}", 0f, length(hit.worldPosition - position), 1e-4f)
            }
            nodes.removeNode(model)
            model.destroy()
        }
    }

    @Test
    fun aBufferOfTheAppIsToldByItsBoxes() {
        lateinit var model: ModelNode
        onMain {
            model = ModelNode(loader.createModelInstance(twoFaces()), autoAnimate = false).also(nodes::addNode)
            model.onPartTap = { }
        }
        awaitRead(model.modelInstance)
        onMain {
            assertNull(PickGeometries[model.model])
            val hit = collisions.nearestPart(across(0.3f))!!
            assertEquals("left", hit.part.name)
            assertFalse(hit.isExact)
        }
    }

    @Test
    fun aTapWaitsForTheModelsUnderItOnly() {
        val file = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir.resolve("target.glb")
        val release = CountDownLatch(1)
        val told = mutableListOf<ModelPartHit>()
        lateinit var target: ModelNode
        lateinit var front: ModelNode
        fun tap(vararg models: ModelNode) =
            PartAim(across(0.3f), models.asList(), PickMesh.MISS).hold().whenKnown { told += it }
        try {
            file.writeBytes(twoFaces().array())
            onMain {
                target = ModelNode(loader.createModelInstance(file), autoAnimate = false)
                target.onPartTap = { }
            }
            awaitRead(target.modelInstance)
            onMain {
                fun slow(position: Position) = ModelNode(loader.createModelInstance(twoFaces()), autoAnimate = false).also {
                    it.position = position
                    PickGeometries.record(it.model) { release.await(); null }
                }
                val aside = slow(Position(y = 20f))
                tap(target, aside)
                assertEquals("nothing else is under the finger", 1, told.size)
                assertFalse("so nothing else is read", PickGeometries.isReading(aside.model))

                front = slow(Position(x = -3f))
                tap(target, front, aside)
                assertTrue(PickGeometries.isReading(front.model))
                assertEquals("it may hide the target", 1, told.size)
            }
            release.countDown()
            awaitRead(front.modelInstance)
            onMain {
                assertEquals("nobody listens to it, and only its box is known", 2, told.size)
                for (hit in told) {
                    assertSame(target, hit.part.node)
                    assertTrue(hit.isExact)
                }
                loader.keepPartTriangles = true
                val drawn = ModelNode(loader.createModelInstance(twoFaces()), autoAnimate = false).apply { position = Position(x = -3f) }
                tap(target, drawn)
                assertEquals("it is drawn there", 2, told.size)
                drawn.onPartTap = { }
                tap(target, drawn)
                assertSame(drawn, told.last().part.node)
            }
        } finally {
            release.countDown()
            file.delete()
        }
    }

    /** Files are read one at a time: no other one is until the latch opens. */
    private fun holdReads() = CountDownLatch(1).also { release ->
        val slow = loader.createModel(twoFaces())
        PickGeometries.record(slow) { release.await(5, TimeUnit.SECONDS); null }
        PickGeometries.request(slow)
    }

    private fun awaitRead(instance: ModelInstance) {
        val read = CountDownLatch(1)
        onMain { PickGeometries.whenRead({ listOf(instance.model) }) { read.countDown() } }
        assertTrue(read.await(5, TimeUnit.SECONDS))
    }

    /** A screen closed right after a tap: nothing left to look at, and nothing to tell. */
    @Test
    fun aHeldTapEndsWithItsModel() {
        var told = false
        onMain {
            val release = holdReads()
            val engine = createEngine(createEglContext())
            val loader = ModelLoader(engine, InstrumentationRegistry.getInstrumentation().context)
            val model = ModelNode(loader.createModelInstance(twoFaces()), autoAnimate = false)
            val held = PartAim(across(0.3f), listOf(model), PickMesh.MISS).hold()
            assertTrue(PickGeometries.isReading(model.model))
            held.whenKnown { told = true }
            loader.destroy()
            engine.safeDestroy()
            // The finger is known to have tapped, not swiped, only later.
            held.whenKnown { told = true }
            release.countDown()
        }
        // For the answer that must not come.
        Thread.sleep(300)
        onMain { assertFalse(told) }
    }

    private fun across(y: Float) = Ray(origin = Position(-5f, y, 0f), direction = Direction(x = 1f))

    private fun assertHit(name: String, worldPosition: Position) {
        val hit = collisions.nearestPart(down(worldPosition.x, worldPosition.y))!!
        assertEquals(name, hit.part.name)
        assertTrue(name, hit.isExact)
        assertEquals("$name at ${hit.worldPosition}", 0f, length(hit.worldPosition - worldPosition), 1e-4f)
    }

    private fun part(x: Float, y: Float) = collisions.nearestPart(down(x, y))?.part

    // Twice as long as a unit: distances are in metres all the same.
    private fun down(x: Float, y: Float) = Ray(origin = Position(x, y, 5f), direction = Direction(z = -2f))

    /** `unit_cube_1m.glb` with six roots, four of them alike: a half of the front of the cube. */
    private fun sixRoots(): ByteBuffer = cube { gltf ->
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
    }

    /** The left and the right side of the cube, both seen from the left: two roots alike but for their boxes. */
    private fun twoFaces(withCameraAndLight: Boolean = false): ByteBuffer = cube { gltf ->
        val accessors = gltf.getJSONArray("accessors")
        for ((x, offset) in listOf(-0.5 to 0, 0.5 to 48)) accessors.put(
            JSONObject(
                """{"bufferView": 0, "byteOffset": $offset, "componentType": 5126, "count": 4, "type": "VEC3",
                    "min": [$x, 0, -0.5], "max": [$x, 1, 0.5]}""",
            )
        )
        // Triangles 2 and 3 of the cube: its left side, of its first four vertices.
        accessors.put(JSONObject("""{"bufferView": 1, "byteOffset": 12, "componentType": 5123, "count": 6, "type": "SCALAR"}"""))
        fun mesh(positions: Int) = """{"primitives": [{"attributes": {"POSITION": $positions}, "indices": 4}]}"""
        gltf.put("meshes", JSONArray("[${mesh(2)}, ${mesh(3)}]"))
        gltf.put("nodes", JSONArray("""[{"name": "left", "mesh": 0}, {"name": "right", "mesh": 1}]"""))
        gltf.getJSONArray("scenes").getJSONObject(0).put("nodes", JSONArray("[0, 1]"))
        if (withCameraAndLight) {
            gltf.put("cameras", JSONArray("""[{"type": "perspective", "perspective": {"yfov": 0.8, "znear": 0.1}}]"""))
            gltf.put("extensionsUsed", JSONArray("""["KHR_lights_punctual"]"""))
            gltf.put("extensions", JSONObject("""{"KHR_lights_punctual": {"lights": [{"type": "point"}]}}"""))
            val nodes = gltf.getJSONArray("nodes")
            nodes.put(JSONObject("""{"camera": 0}"""))
            nodes.put(JSONObject("""{"extensions": {"KHR_lights_punctual": {"light": 0}}}"""))
            nodes.getJSONObject(0).put("children", JSONArray("[2]"))
            nodes.getJSONObject(1).put("children", JSONArray("[3]"))
        }
    }

    /** The lower and the upper half of the front of the cube, 2 apart: two roots alike, boxes included. */
    private fun twoHalves(isNamed: Boolean): ByteBuffer = cube { gltf ->
        for (offset in listOf(48, 54)) gltf.getJSONArray("accessors").put(
            JSONObject("""{"bufferView": 1, "byteOffset": $offset, "componentType": 5123, "count": 3, "type": "SCALAR"}""")
        )
        fun mesh(indices: Int) = """{"primitives": [{"attributes": {"POSITION": 0}, "indices": $indices}]}"""
        gltf.put("meshes", JSONArray("[${mesh(2)}, ${mesh(3)}]"))
        fun name(name: String) = if (isNamed) """"name": "$name", """ else ""
        gltf.put("nodes", JSONArray("""[{${name("lower")}"mesh": 0}, {${name("upper")}"mesh": 1, "translation": [2, 0, 0]}]"""))
        gltf.getJSONArray("scenes").getJSONObject(0).put("nodes", JSONArray("[0, 1]"))
    }

    /** `unit_cube_1m.glb` with its JSON changed by [edit]. */
    private fun cube(edit: (gltf: JSONObject) -> Unit): ByteBuffer {
        val original = InstrumentationRegistry.getInstrumentation().context.assets
            .open("unit_cube_1m.glb").use { it.readBytes() }
        val header = ByteBuffer.wrap(original).order(ByteOrder.LITTLE_ENDIAN)
        val gltf = JSONObject(String(original, 20, header.getInt(12), Charsets.UTF_8)).also(edit)
        val json = gltf.toString().toByteArray()
        val padding = (4 - json.size % 4) % 4
        val binary = 20 + header.getInt(12)
        val size = 20 + json.size + padding + original.size - binary
        return ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(0x46546C67).putInt(2).putInt(size)
            putInt(json.size + padding).putInt(0x4E4F534A).put(json)
            repeat(padding) { put(0x20) }
            put(original, binary, original.size - binary)
            flip()
        }
    }
}
