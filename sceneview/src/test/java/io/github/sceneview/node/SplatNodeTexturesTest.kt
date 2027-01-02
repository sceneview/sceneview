package io.github.sceneview.node

import android.os.Looper
import com.google.android.filament.Camera
import com.google.android.filament.RenderableManager
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.View
import com.google.android.filament.Viewport
import io.github.sceneview.FrameRateGate
import io.github.sceneview.HotspotPresentationTest
import io.github.sceneview.RenderInvalidator
import io.github.sceneview.RenderedFrames
import io.github.sceneview.SceneFrameDispatch
import io.github.sceneview.SceneRenderInvalidators
import io.github.sceneview.SplatNodeSizeTest
import io.github.sceneview.collision.CollisionSystem
import io.github.sceneview.core.splat.SplatCloud
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.UncaughtExceptions
import io.github.sceneview.loaders.pumpMainLooperUntil
import io.github.sceneview.math.Position
import io.github.sceneview.node.TextNodeTextureUpdateTest.Gpu
import io.github.sceneview.splat.SplatBuffers
import io.github.sceneview.splat.SplatDetailGovernor
import io.github.sceneview.splat.SplatLevel
import io.github.sceneview.splat.SplatLevels
import io.github.sceneview.splat.SplatOrderUpload
import kotlinx.coroutines.Job
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.util.ReflectionHelpers
import java.time.Duration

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
        HotspotPresentationTest.Frames::class,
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
        for (name in listOf("splatPositionScale", "splatColorOpacity", "splatRotationScale", "splatOrder")) {
            val bound = node.materialInstances.map { Gpu.textureBindings.getValue(it.nativeObject to name).texture }
            val state = Gpu.textures.getValue(bound.distinct().single())
            assertTrue("$name of $count splats: ${state.rowsWritten} rows", state.rowsWritten * state.width >= count)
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
        val upload = SplatOrderUpload(order, count, detailBudget = count, level = level)
        ReflectionHelpers.setField(this, "level", level)
        SplatNode::class.java.getDeclaredMethod("uploadOrder", SplatOrderUpload::class.java, Function0::class.java)
            .apply { isAccessible = true }.invoke(this, upload, {})
    }

    private fun SplatNode.sort(time: Long = 1L, headroom: () -> Long) {
        ReflectionHelpers.setField(this, "levels", SplatLevels(splatCloud, textureSize, headroom))
        onFrame(time)
        pumpMainLooperUntil { ReflectionHelpers.getField<Job?>(this, "sortJob")?.isActive != true }
        uncaught.assertNone()
    }

    @Test
    fun `the first sort retries without a camera move and starts smaller if necessary`() {
        val node = SplatNode(materialLoader, cloud(40_000), { Position(0f) })
        node.sort { 0 }
        assertFalse(node.isFrameActive)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
        node.sort(2_000_000_000L) { 1_500_000 }
        assertEquals(4_096, node.drawnSplatCount)
        node.destroy()
    }

    @Test
    fun `even when a smaller merge cannot fit the camera gets a new order with the lower count`() {
        val node = SplatNode(materialLoader, cloud(40_000), { Position(0f) })
        node.land(8_192)
        node.adaptiveDetail = false
        val key = node.materialInstances.first().nativeObject to "splatOrder"
        val first = Gpu.textureBindings.getValue(key).texture
        node.splatCount = 2_000
        node.cameraPositionProvider = { Position(200_000f) }
        node.sort { 0 }
        assertEquals(2_000, node.drawnSplatCount)
        assertTrue(first != Gpu.textureBindings.getValue(key).texture)
        node.destroy()
    }

    @Test
    fun `a filter hides splats even when the whole cloud no longer fits`() {
        for (kept in listOf(10, 0)) {
            val node = SplatNode(materialLoader, cloud(40_000), { Position(0f) })
            node.land(8_192)
            node.adaptiveDetail = false
            node.shownSplats = BooleanArray(40_000) { it < kept }
            node.sort { 1_000_000 }
            assertEquals(kept, node.drawnSplatCount)
            node.destroy()
        }
    }

    @Test
    fun `a first filter never lets an order sorted without it through`() {
        val node = SplatNode(materialLoader, cloud(20_000), { Position(0f) })
        node.onFrame(1L)
        node.shownSplats = BooleanArray(20_000) { it < 1_000 }
        pumpMainLooperUntil { ReflectionHelpers.getField<Job?>(node, "sortJob")?.isActive != true }
        assertEquals("The hidden splats must not flash", 0, node.drawnSplatCount)
        node.sort(2L) { 100_000_000 }
        assertEquals(1_000, node.drawnSplatCount)
        node.destroy()
    }

    @Test
    fun `a filter nothing could be drawn for wakes a resting scene, less and less often`() {
        val node = SplatNode(materialLoader, cloud(40_000), { Position(0f) })
        node.land(8_192)
        node.adaptiveDetail = false
        val scene = Scene.wrap(63L)
        val gate = FrameRateGate()
        val invalidator = RenderInvalidator().apply { attach(gate) }
        SceneRenderInvalidators.register(scene, invalidator)
        node.attachedScene = scene
        fun rest() {
            var now = 1L
            while (!gate.isSettled) if (gate.shouldRender(false, now++)) gate.didRender(now)
        }
        fun wakesWithin(seconds: Long): Boolean {
            rest()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(seconds))
            return !gate.isSettled
        }
        try {
            // A fallback picture lands and plans a retry. The filter that follows gets nothing.
            node.splatCount = 2_000
            node.sort(1L) { 0 }
            node.shownSplats = BooleanArray(40_000) { it < 10 }
            node.sort(2L) { 0 }
            assertTrue("The picture still shows what the filter hides", wakesWithin(2))
            repeat(3) { node.sort(3L + it) { 0 }; wakesWithin(9) }
            node.sort(6L) { 0 }
            assertFalse("Nothing fits for long: once a second is too often", wakesWithin(2))
            assertTrue(wakesWithin(7))
        } finally {
            SceneRenderInvalidators.unregister(scene, invalidator)
            node.attachedScene = null
            node.destroy()
        }
    }

    // Filament reports frame N only after N+1. The first frame can still be busy by then.
    private fun capped(
        firstMs: Int, periodMs: Int = 200, refuse: Boolean = false, pressure: (() -> Long)? = null,
    ): Int {
        val node = SplatNode(materialLoader, cloud(60_000))
        val detail = ReflectionHelpers.getField<SplatDetailGovernor>(node, "detail")
        fun grow() = repeat(3) { detail.onSample(16_000_000L, true, 0) }
        detail.onDrawn(detail.budget)
        grow()
        node.land(detail.budget)
        if (pressure != null) {
            grow()
            node.cameraPositionProvider = { Position(0f) }
            node.sort(headroom = pressure)
            assertFalse(node.isFrameActive)
            assertEquals(32_768, node.drawnSplatCount)
            assertEquals(32_768, detail.budget)
            node.cameraPositionProvider = null
            if (firstMs <= periodMs) shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
        }
        ReflectionHelpers.setField(node, "wantedPixels", 10_000_000.0)
        val view = View.wrap(1L)
        node.collisionSystem = CollisionSystem(view)
        val renderer = Renderer.wrap(1L, node.engine)
        val gpu = Shadow.extract<HotspotPresentationTest.Frames>(renderer)
        val frames = RenderedFrames(renderer)
        RenderedFrames.register(view, frames)
        var done = 0
        repeat(3) { i ->
            val start = 2_000 + i * periodMs
            node.onFrame(start * 1_000_000L)
            if (refuse && i > 0) frames.refused++ else frames.submitted++
            for (ms in 17 until periodMs step 17) {
                if (refuse && i > 0 && ms == 34) frames.submitted++
                gpu.behind = done > start + ms
                node.onFrame((start + ms) * 1_000_000L)
            }
            done = maxOf(start, done) + if (i == 0) firstMs else periodMs
        }
        if (firstMs > periodMs) assertTrue(detail.pixelBudget < SplatDetailGovernor.START_PIXELS)
        if (pressure != null) {
            node.cameraPositionProvider = { Position(0f) }
            node.sort(5_000_000_000L) { 10_000_000 }
            assertEquals(detail.budget, ReflectionHelpers.getField<SplatLevel>(node, "level").splats.count)
        }
        RenderedFrames.unregister(view, frames)
        node.destroy()
        return detail.budget
    }

    @Test
    fun `a cap allows cautious growth and a busy GPU still costs detail before a refusal`() {
        assertEquals(40_960, capped(180))
        assertEquals(40_960, capped(16, periodMs = 500))
        assertTrue(capped(320) < 32_768)
        assertTrue(capped(16, refuse = true) < 32_768)
    }

    /**
     * The budget after each tick, when a budget brings the next tick [tickMs] later. A Galaxy A05s
     * orbiting a scan: 166 ms between two ticks, and no frame ever refused.
     */
    private fun late(isGpuBusy: Boolean = false, tickMs: (budget: Int) -> Int): List<Int> {
        val node = SplatNode(materialLoader, cloud(60_000))
        val detail = ReflectionHelpers.getField<SplatDetailGovernor>(node, "detail")
        detail.onDrawn(detail.budget)
        repeat(3) { detail.onSample(16_000_000L, true, 0) }
        assertEquals(32_768, detail.budget)
        node.land(detail.budget)
        val view = View.wrap(1L)
        node.collisionSystem = CollisionSystem(view)
        val renderer = Renderer.wrap(1L, node.engine)
        val gpu = Shadow.extract<HotspotPresentationTest.Frames>(renderer)
        val frames = RenderedFrames(renderer)
        RenderedFrames.register(view, frames)
        var time = 2_000L
        val budgets = List(80) { i ->
            gpu.behind = isGpuBusy && i % 2 == 1
            node.onFrame(time * 1_000_000L)
            if (gpu.behind) frames.refused++ else frames.submitted++
            if (node.drawnSplatCount != detail.budget) node.land(detail.budget)
            time += tickMs(detail.budget)
            detail.budget
        }
        RenderedFrames.unregister(view, frames)
        node.destroy()
        return budgets
    }

    @Test
    fun `ticks that come late cost no detail when the GPU keeps up`() {
        // It may try more splats: only a cut would be wrong.
        val late = late { 166 }
        assertTrue("$late", late.min() >= 32_768)
        val busy = late(isGpuBusy = true) { 83 }
        assertTrue("$busy", busy.min() < 32_768)
    }

    @Test
    fun `more splats that make the ticks later are taken back, though no frame was refused`() {
        val budgets = late { budget -> budget / 250 } // 131 ms at first, 240 ms for the whole cloud.
        assertTrue("$budgets", budgets.max() > 32_768)
        assertEquals("Settles instead of trying for ever: $budgets", setOf(32_768), budgets.takeLast(40).toSet())
    }

    @Test
    fun `an unaffordable raise allows cuts and later growth`() {
        assertTrue(capped(320) { throw OutOfMemoryError() } < 32_768)
        assertTrue(capped(16) { 0 } > 32_768)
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

    // What a Compose reveal does: the frame sorts, then the same frame recomposes with a new value.
    private fun animated(count: Int, change: SplatNode.(frame: Int) -> Unit) {
        val node = SplatNode(materialLoader, cloud(count), cameraPositionProvider = { Position(0f) })
        fun hasLanded() = ReflectionHelpers.getField<Boolean>(node, "hasSortLanded")
        fun frame(index: Int, change: SplatNode.(frame: Int) -> Unit) {
            node.onFrame(index * 16_666_667L)
            node.change(index)
            pumpMainLooperUntil { ReflectionHelpers.getField<Job?>(node, "sortJob")?.isActive != true }
            uncaught.assertNone()
        }
        try {
            val landedAt = (1..10).firstOrNull { frame(it, change); hasLanded() }
            // Control: the same node, once the value rests, lands on the next frame.
            if (landedAt == null) {
                frame(11) {}
                assertTrue("The control frame must land", hasLanded())
            }
            assertTrue("No sort reached the screen in 10 animated frames of $count splats", landedAt != null)
        } finally {
            node.destroy()
        }
    }

    @Test
    fun `a reveal that changes shownSplats every frame shows up while it runs`() =
        animated(20_000) { frame -> shownSplats = BooleanArray(splatCloud.count) { it < frame * 1_000 } }

    @Test
    fun `a count that changes every frame shows up while it runs`() =
        animated(20_000) { frame -> splatCount = frame * 1_000 }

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
