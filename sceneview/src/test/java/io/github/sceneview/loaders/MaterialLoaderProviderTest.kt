package io.github.sceneview.loaders

import androidx.compose.ui.graphics.Color
import com.google.android.filament.gltfio.MaterialProvider.MaterialKey
import com.google.android.filament.gltfio.UbershaderProvider
import io.github.sceneview.node.FilamentWithoutJni
import io.github.sceneview.node.TextNodeTextureUpdateTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowTrace
import kotlin.concurrent.thread

/** Count the provider's JNI calls at the boundary, including those made during disposal. */
@RunWith(RobolectricTestRunner::class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(
    instrumentedPackages = ["com.google.android.filament"],
    shadows = [
        MaterialLoaderProviderTest.Provider::class,
        TextNodeTextureUpdateTest.GpuMaterials::class,
        ModelLoaderResourceFailureTest.ParsingAssetLoader::class,
    ],
)
class MaterialLoaderProviderTest {
    private lateinit var loader: MaterialLoader

    @Before
    fun setUp() {
        calls.clear()
        loader = MaterialLoader(FilamentWithoutJni.engine(), RuntimeEnvironment.getApplication())
    }

    @Test
    fun `closing an unused loader never creates a provider even on a late read`() {
        loader.destroy()
        loader.destroy()
        assertEquals(emptyList<String>(), calls)
        assertThrows(IllegalStateException::class.java) { loader.ubershaderProvider }
        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun `a bundled color material never needs a gltfio provider`() {
        val instance = loader.createColorInstance(Color.Red)
        assertTrue(loader.tracks(instance))
        loader.destroy()
        assertFalse(loader.tracks(instance))
        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun `the model loader alone owns the provider needed by a model`() {
        val models = ModelLoader(loader.engine, loader.context)
        val provider = models.materialProvider
        loader.destroy()
        assertEquals(listOf("create"), calls)
        assertSame(provider, models.materialProvider)
        models.destroy()
        assertEquals(listOf("create", "destroyMaterials", "destroy"), calls)
    }

    @Test
    fun `both material methods and direct access share one provider until disposal`() {
        assertEquals(emptyList<String>(), calls)
        loader.getUbershaderMaterial(MaterialKey())
        assertEquals(listOf("create"), calls)
        val provider = loader.ubershaderProvider
        loader.createUbershaderInstance(MaterialKey())
        assertSame(provider, loader.ubershaderProvider)
        assertEquals(1, ShadowTrace.getPreviousSections().count { it == "SceneView.materialProvider" })
        loader.destroy()
        loader.destroy()
        assertThrows(IllegalStateException::class.java) { loader.ubershaderProvider }
        assertThrows(IllegalStateException::class.java) { loader.getUbershaderMaterial(MaterialKey()) }
        assertThrows(IllegalStateException::class.java) { loader.createUbershaderInstance(MaterialKey()) }
        assertEquals(listOf("create", "destroyMaterials", "destroy"), calls)
    }

    @Test
    fun `a first read on a worker cannot enter JNI and main can still create the provider`() {
        var failure: Throwable? = null
        thread { failure = runCatching { loader.ubershaderProvider }.exceptionOrNull() }.join()
        assertTrue("got $failure", failure is IllegalStateException)
        assertEquals(emptyList<String>(), calls)
        loader.ubershaderProvider
        assertEquals(listOf("create"), calls)
        loader.destroy()
    }

    private companion object {
        val calls = mutableListOf<String>()
    }

    @Implements(UbershaderProvider::class)
    @Suppress("UnusedParameter") // Robolectric mirrors the native signatures.
    class Provider {
        companion object {
            @JvmStatic
            @Implementation
            fun nCreateUbershaderProvider(engine: Long): Long {
                calls += "create"
                return engine + 1
            }

            @JvmStatic
            @Implementation
            fun nDestroyMaterials(provider: Long) {
                calls += "destroyMaterials"
            }

            @JvmStatic
            @Implementation
            fun nDestroyUbershaderProvider(provider: Long) {
                calls += "destroy"
            }
        }
    }
}
