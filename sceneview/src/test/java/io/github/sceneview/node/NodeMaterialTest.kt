package io.github.sceneview.node

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.view.View
import com.google.android.filament.Stream
import com.google.android.filament.utils.TextureType
import io.github.sceneview.EngineDestroyQueue
import io.github.sceneview.loaders.MaterialLoader
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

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
        TextNodeTextureUpdateTest.GpuEntities::class,
        NodeMaterialTest.Streams::class,
        NodeMaterialTest.Decoder::class,
    ]
)
class NodeMaterialTest {
    private val engine = FilamentWithoutJni.engine()
    private val context = RuntimeEnvironment.getApplication()
    private val loader = MaterialLoader(engine, context)

    @Test
    fun `assigning a view its own material keeps the bound instance alive`() {
        FilamentWithoutJni.installFallbackMaterial(loader)
        val node = ViewNode(engine, ViewNode.WindowManager(context), loader, View(context))
        val material = node.materialInstance
        node.materialInstance = material
        try {
            assertTrue(loader.tracks(material))
        } finally {
            node.destroy()
            EngineDestroyQueue.of(engine).drainAll()
        }
    }

    @Suppress("UnusedParameter", "FunctionOnlyReturningConstant") // Robolectric mirrors the native signature.
    @Implements(Stream::class)
    class Streams {
        companion object {
            @JvmStatic
            @Implementation
            fun nBuilderBuild(builder: Long, engine: Long): Long = 1L
        }
    }

    @Test
    fun `image asset and resource constructors decode normal maps without premultiplication`() {
        // The decoder records the options and supplies the pixels, so any bundled asset works.
        ImageNode(loader, imageFileLocation = "materials/image_texture.filamat", type = TextureType.NORMAL)
        assertFalse(Decoder.premultiplied)
        ImageNode(loader, imageResId = android.R.drawable.ic_delete, type = TextureType.NORMAL)
        assertFalse(Decoder.premultiplied)
    }

    @Suppress("UnusedParameter")
    @Implements(BitmapFactory::class)
    class Decoder {
        companion object {
            var premultiplied = true

            @JvmStatic
            @Implementation
            fun decodeByteArray(bytes: ByteArray, offset: Int, length: Int, options: BitmapFactory.Options) =
                decoded(options)

            @JvmStatic
            @Implementation
            fun decodeResource(resources: Resources, id: Int, options: BitmapFactory.Options) = decoded(options)

            private fun decoded(options: BitmapFactory.Options): Bitmap {
                premultiplied = options.inPremultiplied
                return Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
            }
        }
    }
}
