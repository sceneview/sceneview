package io.github.sceneview.node

import com.google.android.filament.Camera
import com.google.android.filament.RenderableManager
import com.google.android.filament.Renderer
import com.google.android.filament.View
import com.google.android.filament.Viewport
import io.github.sceneview.EngineDestroyQueue
import io.github.sceneview.FrameRateGate
import io.github.sceneview.RenderedFrames
import io.github.sceneview.SceneFrameDispatch
import io.github.sceneview.SplatNodeSizeTest
import io.github.sceneview.collision.CollisionSystem
import io.github.sceneview.core.splat.SplatCloud
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.UncaughtExceptions
import io.github.sceneview.loaders.pumpMainLooperUntil
import io.github.sceneview.math.Position
import io.github.sceneview.node.TextNodeTextureUpdateTest.Gpu
import io.github.sceneview.splat.BackendLatencyProbe
import io.github.sceneview.splat.SplatBuffers
import io.github.sceneview.splat.SplatDetailGovernor
import io.github.sceneview.splat.SplatLevels
import io.github.sceneview.splat.SplatOrderUpload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.util.ReflectionHelpers

/** What a [SplatNode] uploads fits the textures it made, and its materials read those. */
@RunWith(RobolectricTestRunner::class)
@Config(
    instrumentedPackages = ["com.google.android.filament"],
    shadows = [
        TextNodeTextureUpdateTest.GpuTextures::class,
        TextNodeTextureUpdateTest.GpuMaterials::class,
        TextNodeTextureUpdateTest.GpuMaterialInstances::class,
        TextNodeTextureUpdateTest.GpuSamplers::class,
        TextNodeTextureUpdateTest.GpuVertexBuffers::class,
        TextNodeTextureUpdateTest.GpuIndexBuffers::class,
        TextNodeTextureUpdateTest.GpuRenderables::class,
        TextNodeTextureUpdateTest.GpuEntities::class,
        SplatNodeSizeTest.KeptTransforms::class,
        ModelCameraTest.Lens::class,
    ]
)
class SplatNodeTexturesTest {

    @get:Rule val uncaught = UncaughtExceptions()
    private lateinit var materialLoader: MaterialLoader

    @Before
    fun setUp() {
        Gpu.reset()
        materialLoader = MaterialLoader(FilamentWithoutJni.engine(), RuntimeEnvironment.getApplication())
    }

    private fun cloud(count: Int) = SplatCloud(
        count, FloatArray(count * 3) { it.toFloat() }, FloatArray(count * 3) { 1f },
        FloatArray(count * 4) { if (it % 4 == 3) 1f else 0f }, FloatArray(count * 3), FloatArray(count) { 1f },
    )

    private fun assertDrawsAll(node: SplatNode) {
        val count = node.splatCloud.count
        assertEquals(count, node.drawnSplatCount)
        val textures = mapOf(
            "splatPositionScale" to node.positionScaleTexture,
            "splatColorOpacity" to node.colorOpacityTexture,
            "splatRotationScale" to node.rotationScaleTexture,
            "splatOrder" to node.orderTexture,
        )
        for ((name, texture) in textures) {
            val state = Gpu.textures.getValue(texture.nativeObject)
            assertTrue("$name of $count splats: ${state.rowsWritten} rows", state.rowsWritten * state.width >= count)
            node.materialInstances.forEach {
                assertEquals(name, texture.nativeObject, Gpu.textureBindings.getValue(it.nativeObject to name).texture)
            }
        }
    }

    @Test
    fun `a cloud drawn whole from the start fits its textures, whatever its size`() {
        // 4 970 splats take 70 rows of 71 texels: one less than the square.
        for (count in (1..120) + listOf(4_970, 8_192)) assertDrawsAll(SplatNode(materialLoader, cloud(count)))
    }

    @Test
    fun `a large cloud asked for whole before its first sort does too`() {
        for (count in listOf(8_193, 9_900, 40_000)) {
            val node = SplatNode(materialLoader, cloud(count))
            assertEquals("Not in one frame", 0, node.drawnSplatCount)

            node.adaptiveDetail = false

            assertDrawsAll(node)
        }
    }

    // Deliver a completed sort synchronously. The GPU shadow never releases the initial upload.
    private fun SplatNode.land(count: Int) {
        val levels = SplatLevels(splatCloud, textureSize)
        val level = checkNotNull(levels.of(count, null, null, LongArray(splatCloud.count)))
        val order = SplatBuffers.packOrder(IntArray(count) { it }, count, textureSize)
        val upload = SplatOrderUpload(order, count, level = level)
        SplatNode::class.java.getDeclaredMethod("uploadOrder", SplatOrderUpload::class.java, Function0::class.java)
            .apply { isAccessible = true }.invoke(this, upload, {})
    }

    @Test
    fun `textures cached by a material survive detail changes until the node is destroyed`() {
        val node = SplatNode(materialLoader, cloud(8_000))
        fun textures() = listOf(
            node.positionScaleTexture, node.colorOpacityTexture, node.rotationScaleTexture, node.orderTexture,
        )
        val cached = textures()
        val heights = cached.map { it.getHeight(0) }
        val queue = EngineDestroyQueue.of(node.engine)
        for (count in listOf(4_000, 2_000, 8_000)) {
            node.splatCount = count
            ReflectionHelpers.setField(node, "ownFrames", count.toLong())
            node.land(count)
            repeat(EngineDestroyQueue.GRACE_FRAMES) { queue.drain() }
            assertEquals(heights, cached.map { it.getHeight(0) })
            cached.zip(textures()).forEach { (before, after) -> assertSame(before, after) }
            assertEquals(count, node.drawnSplatCount)
        }
        node.destroy()
        repeat(EngineDestroyQueue.GRACE_FRAMES) { queue.drain() }
        cached.forEach { assertThrows(IllegalStateException::class.java) { it.getHeight(0) } }
    }

    @Test
    fun `only an external reader needs full textures before the first sort`() {
        val node = SplatNode(materialLoader, cloud(40_000))
        assertTrue(Gpu.textures.values.all { it.height < node.textureSize && it.rowsWritten == 0 })
        val cached = node.positionScaleTexture
        assertEquals(node.textureSize, Gpu.textures.getValue(cached.nativeObject).rowsWritten)
        node.land(8_192)
        assertEquals(8_192, node.drawnSplatCount)
        node.land(40_000)
        assertSame(cached, node.positionScaleTexture)
        assertDrawsAll(node)
        node.destroy()
    }

    @Test
    fun `a failed allocation on the sort worker keeps the last picture and lets the scene park`() {
        val node = SplatNode(materialLoader, cloud(40_000), cameraPositionProvider = { Position(0f) })
        try {
            node.onFrame(1L)
            pumpMainLooperUntil { node.drawnSplatCount > 0 }
            assertEquals(8_192, node.drawnSplatCount)
            val detail = ReflectionHelpers.getField<SplatDetailGovernor>(node, "detail")
            repeat(3) { detail.onSample(16_000_000L, true, it * 16_000_000L) }
            assertEquals(32_768, detail.budget)
            val pressure = SplatLevels(node.splatCloud, node.textureSize) { throw OutOfMemoryError() }
            ReflectionHelpers.setField(node, "levels", pressure)
            node.splatCount = 35_000
            node.onFrame(2L)
            pumpMainLooperUntil { !node.isFrameActive }
            uncaught.assertNone()
            assertFalse(node.isFrameActive)
            assertEquals(8_192, node.drawnSplatCount)
        } finally {
            node.destroy()
        }
    }

    @Test
    fun `two settled scans cannot keep one another rendering at five frames per second`() {
        // The second scan finished loading 800 ms later. Both already draw their full cloud.
        val nodes = List(2) { SplatNode(materialLoader, cloud(10_000)) }
        val governors = nodes.mapIndexed { i, node ->
            ReflectionHelpers.setField(node, "hasSortCamera", true)
            ReflectionHelpers.getField<SplatDetailGovernor>(node, "detail").apply {
                repeat(2) {
                    onDrawn(budget)
                    repeat(3) { onSample(16_000_000L, true, i * 800_000_000L) }
                }
                assertEquals(10_000, budget)
                assertFalse(node.isFrameActive)
            }
        }
        val gate = FrameRateGate()
        for (frame in 4..30) {
            val now = frame * 200_000_000L
            val sampling = governors.filter { it.wantsSample(now) }
            if (gate.shouldRender(nodes.any { it.isFrameActive }, now)) {
                gate.didRender(now)
                sampling.forEach { it.onSample(16_000_000L, true, now) }
            }
            if (gate.isSettled) break
        }
        assertTrue("The scene should have parked", gate.isSettled)
    }

    @Test
    fun `a two fps cap costs no GPU time but a refused frame still does`() {
        val node = SplatNode(materialLoader, cloud(10_000))
        val view = View.wrap(1L)
        node.collisionSystem = CollisionSystem(view)
        val frames = RenderedFrames(Renderer.wrap(1L, node.engine))
        RenderedFrames.register(view, frames)
        try {
            val probe = ReflectionHelpers.getField<BackendLatencyProbe<*>>(node, "backendLatency")
            val ms = 1_000_000L
            // Ticks continue. Nothing was submitted or refused for half a second.
            for (tick in 0..30) assertEquals(BackendLatencyProbe.NO_SAMPLE, probe.poll(tick * 16_666_667L))
            frames.submitted++
            assertEquals(16_666_667L, probe.poll(31 * 16_666_667L))
            frames.refused++
            assertEquals(BackendLatencyProbe.OVERDUE_NANOS, probe.poll(917 * ms))
        } finally {
            RenderedFrames.unregister(view, frames)
            node.destroy()
        }
    }

    @Test
    @Config(shadows = [BatchMasks::class])
    fun `a hidden parent masks every batch even when a new sort lands`() {
        val parent = Node(materialLoader.engine)
        val node = SplatNode(materialLoader, cloud(40_000)).apply {
            adaptiveDetail = false
            this.parent = parent
        }
        fun masks() = node.sceneEntities.drop(1).map { BatchMasks.layers.getValue(it) }
        parent.isVisible = false
        assertEquals(listOf(0, 0), masks())
        node.land(4_000)
        assertEquals(listOf(0, 0), masks())
        parent.isVisible = true
        assertEquals(listOf(255, 0), masks())
        node.isVisible = false
        assertEquals(listOf(0, 0), masks())
    }

    @Implements(RenderableManager::class)
    @Suppress("UnusedParameter")
    class BatchMasks {
        companion object {
            val layers = mutableMapOf<Int, Int>()
            @JvmStatic @Implementation fun nCreateBuilder(count: Int) = Gpu.handle()
            @JvmStatic @Implementation fun nBuilderBuild(builder: Long, engine: Long, entity: Int): Boolean {
                layers[entity] = 1
                return true
            }
            @JvmStatic @Implementation fun nGetInstance(manager: Long, entity: Int) = entity
            @JvmStatic @Implementation fun nSetLayerMask(manager: Long, instance: Int, select: Int, values: Int) {
                layers[instance] = values and select
            }
        }
    }

    @Test
    fun `zero lets the scene park even while a scan is sorting and waiting to measure the GPU`() {
        val node = SplatNode(materialLoader, cloud(8_193), cameraPositionProvider = { Position(0f) })
        try {
            node.onFrame(1L)
            assertTrue(node.isFrameActive)
            node.splatCount = 0
            node.onFrame(2L)
            assertFalse(node.isFrameActive)
            assertEquals(0, node.drawnSplatCount)

            node.splatCount = 500
            node.onFrame(3L)
            assertTrue(node.isFrameActive)
        } finally {
            node.destroy()
        }
    }

    @Test
    fun `the final camera pose ignores inherited scale and includes projection scaling`() {
        // The glTF camera at (1, 0, 2) inherits a 2x scale on X. Its view on screen is rigid.
        val lens = Camera.wrap(1L)
        val view = View.wrap(1L).apply {
            camera = lens
            viewport = Viewport(0, 0, 1000, 1000)
        }
        val scan = cloud(10_000).apply {
            for (i in positions.indices) positions[i] = if (i % 3 == 0) 1f else 0f
            scales.fill(0.02f)
        }
        val node = SplatNode(materialLoader, scan).apply {
            collisionSystem = CollisionSystem(view)
            // Upload the full cloud synchronously, then enable the pixel budget.
            adaptiveDetail = false
            adaptiveDetail = true
        }
        val dispatch = SceneFrameDispatch().apply { planOnly(listOf(node)) }
        val reach = node.materialInstances.single().nativeObject to "reach"
        dispatch.onCameraPlaced()
        // Each sigma spans five pixels. A full 30 x 30 quad per splat exceeds the first 3M pixels.
        assertEquals(1.73f, Gpu.finish.getValue(reach), 0.01f)
        Shadow.extract<ModelCameraTest.Lens>(lens).scaleX = 0.25
        dispatch.onCameraPlaced()
        assertEquals(3f, Gpu.finish.getValue(reach), 0f)
    }
}
