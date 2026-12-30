package io.github.sceneview.node

import com.google.android.filament.Camera
import com.google.android.filament.View
import com.google.android.filament.Viewport
import io.github.sceneview.SceneFrameDispatch
import io.github.sceneview.SplatNodeSizeTest
import io.github.sceneview.collision.CollisionSystem
import io.github.sceneview.core.splat.SplatCloud
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.math.Position
import io.github.sceneview.node.TextNodeTextureUpdateTest.Gpu
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow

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
