package io.github.sceneview.node

import android.graphics.Bitmap
import io.github.sceneview.loaders.MaterialLoader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.math.sqrt

/** Exercises the real constructor and bitmap setter with Filament's native side shadowed. */
@RunWith(RobolectricTestRunner::class)
@Config(
    instrumentedPackages = ["com.google.android.filament"],
    shadows = [
        TextNodeTextureUpdateTest.GpuTextures::class,
        TextNodeTextureUpdateTest.GpuUploads::class,
        TextNodeTextureUpdateTest.GpuMaterials::class,
        TextNodeTextureUpdateTest.GpuMaterialInstances::class,
        TextNodeTextureUpdateTest.GpuSamplers::class,
        TextNodeTextureUpdateTest.GpuVertexBuffers::class,
        TextNodeTextureUpdateTest.GpuIndexBuffers::class,
        TextNodeTextureUpdateTest.GpuRenderables::class,
        TextNodeTextureUpdateTest.GpuEntities::class
    ]
)
class BillboardNodeSizingTest {
    private lateinit var materialLoader: MaterialLoader

    @Before
    fun setUp() {
        TextNodeTextureUpdateTest.Gpu.reset()
        materialLoader = MaterialLoader(
            FilamentWithoutJni.engine(),
            RuntimeEnvironment.getApplication()
        )
    }

    @Test
    fun `constructor applies each sizing mode to landscape portrait and square images`() {
        for ((width, height) in listOf(64 to 32, 32 to 64, 32 to 32)) {
            val bitmap = bitmap(width, height)
            val aspectRatio = width.toFloat() / height
            assertSize(
                0.12f, 0.12f / aspectRatio,
                BillboardNode(materialLoader, bitmap, widthMeters = 0.12f)
            )
            assertSize(
                0.08f * aspectRatio, 0.08f,
                BillboardNode(materialLoader, bitmap, heightMeters = 0.08f)
            )
            assertSize(
                0.12f, 0.08f,
                BillboardNode(materialLoader, bitmap, widthMeters = 0.12f, heightMeters = 0.08f)
            )
            val length = sqrt((width * width + height * height).toFloat())
            assertSize(width / length, height / length, BillboardNode(materialLoader, bitmap))
        }
    }

    @Test
    fun `updateBitmap applies supplied dimensions on auto-sized and explicitly sized nodes`() {
        for (initialWidth in listOf(null, 0.2f)) {
            val node = BillboardNode(materialLoader, bitmap(32, 64), widthMeters = initialWidth)
            val replacement = bitmap(64, 32)

            node.updateBitmap(replacement, widthMeters = 0.12f)
            assertSize(0.12f, 0.06f, node)

            node.updateBitmap(replacement, heightMeters = 0.08f)
            assertSize(0.16f, 0.08f, node)

            node.updateBitmap(replacement, widthMeters = 0.12f, heightMeters = 0.08f)
            assertSize(0.12f, 0.08f, node)
        }
    }

    @Test
    fun `updateBitmap without dimensions preserves explicit constructor sizing`() {
        val node = BillboardNode(materialLoader, bitmap(64, 32), widthMeters = 0.12f)

        node.updateBitmap(bitmap(64, 32))

        assertSize(0.12f, 0.06f, node)
    }

    @Test
    fun `updateBitmap without dimensions keeps existing auto-sizing behavior`() {
        val node = BillboardNode(materialLoader, bitmap(32, 64))
        node.updateBitmap(bitmap(64, 32), widthMeters = 0.12f)
        assertSize(0.12f, 0.06f, node)

        node.updateBitmap(bitmap(64, 32))

        assertSize(2f / sqrt(5f), 1f / sqrt(5f), node)
    }

    @Test
    fun `a bitmap of another size is uploaded at the size of the texture`() {
        // Filament reads a 64 x 32 level from whatever it is handed: 16 x 16 pixels ended the
        // process, and 32 x 64 came out sheared.
        for ((width, height) in listOf(16 to 16, 32 to 64, 128 to 128)) {
            val node = ImageNode(materialLoader, bitmap(64, 32))

            node.bitmap = bitmap(width, height)

            val uploaded = uploadedTo(node)!!
            assertEquals("uploaded width for $width x $height", 64, uploaded.width)
            assertEquals("uploaded height for $width x $height", 32, uploaded.height)
        }
    }

    @Test
    fun `a bitmap of the same size is uploaded as it is`() {
        val node = ImageNode(materialLoader, bitmap(64, 32))
        val replacement = bitmap(64, 32)

        node.bitmap = replacement

        assertTrue(uploadedTo(node) === replacement)
    }

    private fun uploadedTo(node: ImageNode) =
        TextNodeTextureUpdateTest.Gpu.textures.getValue(node.texture.nativeObject).levelSource[0]

    private fun bitmap(width: Int, height: Int) =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)

    private fun assertSize(width: Float, height: Float, node: BillboardNode) {
        assertEquals("quad width", width, node.geometry.size.x, 1e-6f)
        assertEquals("quad height", height, node.geometry.size.y, 1e-6f)
        assertEquals("quad depth", 0f, node.geometry.size.z, 1e-6f)
    }
}
