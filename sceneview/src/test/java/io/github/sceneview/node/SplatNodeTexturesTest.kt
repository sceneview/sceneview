package io.github.sceneview.node

import io.github.sceneview.core.splat.SplatCloud
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.node.TextNodeTextureUpdateTest.Gpu
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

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
        TextNodeTextureUpdateTest.GpuEntities::class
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
}
