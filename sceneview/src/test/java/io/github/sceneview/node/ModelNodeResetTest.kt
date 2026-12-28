package io.github.sceneview.node

import com.google.android.filament.Box
import com.google.android.filament.Engine
import com.google.android.filament.LightManager
import com.google.android.filament.RenderableManager
import com.google.android.filament.TransformManager
import com.google.android.filament.gltfio.FilamentInstance
import com.google.android.filament.gltfio.FilamentAsset
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Transform
import io.github.sceneview.math.quaternion
import io.github.sceneview.math.toColumnsFloatArray
import io.github.sceneview.testing.ShadowFilamentEngine
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

/** Real model nodes over persistent, instrumented Filament components. */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34],
    instrumentedPackages = ["com.google.android.filament"],
    shadows = [
        ModelNodeResetTest.Instance::class,
        ModelNodeResetTest.AssetBounds::class,
        ModelNodeResetTest.Transforms::class,
        ModelNodeResetTest.Renderables::class,
        ModelNodeResetTest.Lights::class,
        ModelNodeResetTest.EngineDestruction::class,
    ],
)
class ModelNodeResetTest {
    private lateinit var engine: Engine

    @Before
    fun setUp() {
        engine = FilamentWithoutJni.engine()
        parents.clear()
        transforms.clear()
        reads.clear()
        parents.putAll(mapOf(7 to 9, 9 to 100, 8 to 100))
        destroyed.clear()
    }

    @Test
    fun `a part reads its local pose once on demand and keeps it through repeated turns`() {
        val rest = Transform(Position(1f, 2f, 3f), Rotation(y = 30f), Scale(2f, 3f, 4f))
        transforms[7] = rest.toColumnsFloatArray()
        val model = ModelNode(FilamentWithoutJni.modelInstance(engine))
        val part = model.renderableNodes.single()
        assertEquals("only the model root", listOf(100), reads)
        assertEquals(rest, part.transform)
        assertEquals(rest.position, part.position)
        assertEquals(rest.quaternion, part.quaternion)
        assertEquals(rest.quaternion.toEulerAngles(), part.rotation)
        repeat(1_000) { part.rotation = Rotation(y = it * 0.3f) }
        assertEquals(rest.scale, part.scale)
        assertEquals(listOf(100, 7), reads)

        // A clip that animates a sibling also invalidates this part on every frame.
        val scale = part.scale
        part.invalidateTransformCache()
        assertSame(scale, part.scale)
    }

    @Test
    fun `first write picks up the other components even after an external change`() {
        val position = Position(1f, 2f, 3f)
        val rotation = Rotation(z = 45f)
        transforms[7] = Transform(position, rotation).toColumnsFloatArray()
        val part = Node(engine, 7)
        part.scale = Scale(3f)
        assertArrayEquals(Transform(position, rotation, Scale(3f)).toColumnsFloatArray(), transforms[7], 1e-5f)

        part.shiftOrigin(Position(x = 2f))
        transforms[7] = Transform(Position(x = 9f), scale = Scale(4f)).toColumnsFloatArray()
        part.invalidateTransformCache()
        part.invalidateTransformCache()
        assertEquals(listOf(7), reads)
        part.rotation = rotation
        assertEquals(Position(x = 1f), part.position)
        assertEquals(Scale(4f), part.scale)
        assertEquals(listOf(7, 7), reads)
    }

    @Test
    fun `moving preserves shear and turning preserves a reflection`() {
        val mirror = Scale(-2f, 3f, 4f)
        val sheared = Transform(scale = mirror).apply { y.x = 1f }
        transforms[7] = sheared.toColumnsFloatArray()
        val part = Node(engine, 7)
        part.position = Position(z = 5f)
        assertArrayEquals(sheared.toColumnsFloatArray().apply { this[14] = 5f }, transforms[7], 0f)

        part.transform = Transform(scale = mirror)
        part.rotation = Rotation(y = 40f)
        assertEquals(Transform(rotation = Rotation(y = 40f), scale = mirror), part.transform)

        part.transform(position = Position(z = 1f), smooth = true)
        part.onFrame(0L)
        part.onFrame(16_666_667L)
        assertTrue(part.position.z > 0f && part.position.z < 1f)
        assertEquals(-2f, part.scale.x, 1e-5f)
    }

    @Test
    fun `reset destroys each placement tree and reuses the same model five times`() {
        val instance = FilamentWithoutJni.modelInstance(engine)
        repeat(5) { cycle ->
            val pivot = Node(engine, 500 + cycle)
            val model = ModelNode(instance).apply { parent = pivot }
            val wrappers = model.nodes + model
            assertEquals(1, model.renderableNodes.size)
            assertSame(instance, model.modelInstance)
            assertEquals(9, model.renderableNodes.single().parent?.entity)

            // Anchor/pivot teardown may precede the model composable's own disposal.
            pivot.destroy()
            model.destroy()

            assertTrue(pivot.isDestroyed)
            assertTrue(pivot.childNodes.isEmpty())
            assertTrue(wrappers.all { it.isDestroyed && it.childNodes.isEmpty() })
            assertNull(model.parent)
            assertEquals(9, parents[7])
            assertEquals(100, parents[9])
            assertEquals(0, parents[100])
            assertFalse(destroyed.any { it.second in setOf(7, 8, 9, 100) })
            assertTrue(destroyed.contains("entity" to pivot.entity))
        }
    }

    @Test
    fun `origin correction does not accumulate across resets or a same-frame replacement`() {
        val instance = FilamentWithoutJni.modelInstance(engine)
        repeat(5) {
            // The model is moved inside the node: the node stays put, the matrix has the move.
            val old = ModelNode(instance, centerOrigin = Position(y = -1f))
            assertEquals(0f, old.position.y, 0f)
            assertEquals(1f, transforms.getValue(100)[13], 0f)
            old.position = Position(y = 5f)
            assertEquals(6f, transforms.getValue(100)[13], 0f)

            // Compose constructs the replacement before disposing the previous node.
            val replacement = ModelNode(instance, centerOrigin = Position(y = -1f))
            old.destroy()
            assertEquals(0f, replacement.position.y, 0f)
            assertEquals(1f, transforms.getValue(100)[13], 0f)
            replacement.destroy()
        }
    }

    @Test
    fun `disposing the model before its pivot also preserves the instance`() {
        val pivot = Node(engine, 500)
        val model = ModelNode(FilamentWithoutJni.modelInstance(engine)).apply { parent = pivot }
        model.destroy()
        pivot.destroy()
        assertEquals(listOf("transform" to 500, "entity" to 500), destroyed)
        assertTrue(model.isDestroyed)
        assertTrue(pivot.childNodes.isEmpty())
    }

    @Test
    fun `ordinary nodes still release their components exactly once`() {
        val nodes = listOf(
            Node(engine, 501),
            RenderableNode(engine, 502),
            LightNode(engine, 503),
            CameraNode(engine, 504),
        )
        nodes.forEach { it.destroy(); it.destroy() }
        assertEquals(listOf(501, 502, 503, 504), destroyed.filter { it.first == "entity" }.map { it.second })
        assertTrue(destroyed.contains("renderable" to 502))
        assertTrue(destroyed.contains("light" to 503))
        assertTrue(destroyed.contains("camera" to 504))
    }

    @Test
    fun `a tree releases its children before their parent`() {
        val root = Node(engine, 501)
        val child = Node(engine, 502).apply { parent = root }
        Node(engine, 503).parent = child

        root.destroy()

        assertEquals(listOf(503, 502, 501), destroyed.filter { it.first == "entity" }.map { it.second })
    }

    @Test
    fun `an embedded light still moves when the model is hidden`() {
        val model = ModelNode(FilamentWithoutJni.modelInstance(engine))
        assertEquals(1, model.lightNodes.size)
        model.isVisible = false
        model.playingAnimations[0] = ModelNode.PlayingAnimation(loop = false)
        assertTrue(model.isFrameActive)
        model.onFrame(System.nanoTime())
        assertTrue(model.playingAnimations.isEmpty())
    }

    @Test
    fun `a model camera wrapper leaves its component to the asset owner`() {
        val model = ModelNode(FilamentWithoutJni.modelInstance(engine))
        val camera = model.CameraNode(model.modelInstance, 10).apply {
            parent = model
        }
        model.destroy()
        assertTrue(camera.isDestroyed)
        assertTrue(destroyed.isEmpty())
    }

    @Suppress("FunctionOnlyReturningConstant")
    @Implements(FilamentInstance::class)
    class Instance {
        @Implementation fun getRoot(): Int = 100
        @Implementation fun getEntities(): IntArray = intArrayOf(7, 8, 9)
    }

    @Implements(FilamentAsset::class)
    class AssetBounds {
        @Implementation fun getBoundingBox(): Box = Box(0f, 0f, 0f, 1f, 1f, 1f)
    }

    @Suppress("UnusedParameter", "FunctionOnlyReturningConstant")
    @Implements(TransformManager::class)
    class Transforms {
        @Implementation fun hasComponent(entity: Int): Boolean = true
        @Implementation fun getInstance(entity: Int): Int = entity
        @Implementation fun getParent(instance: Int): Int = parents[instance] ?: 0
        @Implementation fun setParent(instance: Int, parent: Int) { parents[instance] = parent }
        @Implementation fun destroy(entity: Int) { destroyed += "transform" to entity }
        @Implementation fun getTransform(instance: Int, out: FloatArray?): FloatArray = identity(out).apply {
            reads += instance
            transforms[instance]?.copyInto(this)
        }
        @Implementation fun setTransform(instance: Int, value: FloatArray) { transforms[instance] = value.copyOf() }
        @Implementation fun getWorldTransform(instance: Int, out: FloatArray?) = identity(out)
    }

    @Suppress("UnusedParameter", "FunctionOnlyReturningConstant")
    @Implements(RenderableManager::class)
    class Renderables {
        @Implementation fun hasComponent(entity: Int): Boolean = entity == 7
        @Implementation fun getInstance(entity: Int): Int = entity
        @Implementation fun getMorphTargetCount(instance: Int): Int = 0
        @Implementation fun getAxisAlignedBoundingBox(instance: Int, out: Box?): Box =
            (out ?: Box()).apply { setHalfExtent(1f, 1f, 1f) }
        @Implementation fun destroy(entity: Int) { destroyed += "renderable" to entity }
    }

    @Implements(LightManager::class)
    class Lights {
        @Implementation fun hasComponent(entity: Int): Boolean = entity == 8
        @Implementation fun getInstance(entity: Int): Int = entity
        @Implementation fun destroy(entity: Int) { destroyed += "light" to entity }
    }

    @Implements(Engine::class)
    class EngineDestruction : ShadowFilamentEngine() {
        @Implementation fun destroyEntity(entity: Int) { destroyed += "entity" to entity }
        @Implementation fun destroyCameraComponent(entity: Int) { destroyed += "camera" to entity }
    }

    companion object {
        private val parents = mutableMapOf<Int, Int>()
        private val transforms = mutableMapOf<Int, FloatArray>()
        private val reads = mutableListOf<Int>()
        private val destroyed = mutableListOf<Pair<String, Int>>()

        private fun identity(out: FloatArray?): FloatArray = (out ?: FloatArray(16)).apply {
            fill(0f)
            for (i in 0..3) this[i * 5] = 1f
        }
    }
}
