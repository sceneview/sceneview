package io.github.sceneview.compose

import android.content.res.AssetManager
import androidx.compose.runtime.mutableStateOf
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.RenderableManager
import com.google.android.filament.TransformManager
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.ResourceLoader
import io.github.sceneview.core.model.UnsupportedModelFormat
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.model.ModelInstance
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowArscAssetManager14
import org.robolectric.shadows.ShadowLog
import org.robolectric.util.ReflectionHelpers
import java.io.FileNotFoundException
import java.io.InputStream
import java.nio.Buffer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [35], instrumentedPackages = ["com.google.android.filament"])
class SceneViewerAssetTest {
    @Test
    @Config(shadows = [ViewerAssets::class, Entities::class, Parser::class, Textures::class])
    fun acceptedAssetWithRequiredExtensionStillLoads() = runTest {
        assertShownWhileTexturesLoad("models/volume.gltf")
    }

    @Test
    @Config(shadows = [ViewerAssets::class, Entities::class, Parser::class, Textures::class])
    fun ordinaryAssetDoesNotWaitForTextures() = runTest {
        assertShownWhileTexturesLoad("models/plain.gltf")
    }

    @Test
    @Config(shadows = [ViewerAssets::class, Entities::class, Parser::class, Textures::class])
    fun replacementKeepsTheFirstInstanceUntilUploadFinishes() = runTest {
        withLoader { loader ->
            val shown = mutableStateOf<ModelInstance?>(null)
            val fail: (SceneViewerError) -> Unit = { error(it.message) }
            shown.loadViewerSource(loader, ModelSource.Asset("models/plain.gltf"), fail)
            val first = assertNotNull(shown.value)
            assertTrue(loader.isLoading)
            loader.updateLoad()
            Textures.hold = true
            try {
                val replacement = ModelSource.Bytes("""{"asset":{"version":"2.0"}}""".toByteArray())
                val swap = launch { shown.loadViewerSource(loader, replacement, fail) }
                testScheduler.runCurrent()
                assertTrue(swap.isActive)
                assertTrue(loader.isLoading)
                assertSame(first, shown.value)
                Textures.hold = false
                swap.join()
                assertTrue(assertNotNull(shown.value) !== first)
            } finally {
                Textures.hold = false
            }
        }
    }

    private suspend fun TestScope.assertShownWhileTexturesLoad(path: String) {
        withLoader { loader ->
            val asset = ModelSource.Asset(path)
            val instance = loader.loadViewerAsset(asset) { throw AssertionError(it.message, it.cause) }
            assertNotNull(instance)
            assertTrue(loader.isLoading, "The viewer waited for textures")
            assertEquals(1, assetReads())
        }
    }

    @Test
    fun missingAssetKeepsTheReadError() = runTest {
        assertIs<FileNotFoundException>(loadError("models/missing.glb").cause)
    }

    @Test
    @Config(shadows = [ViewerAssets::class])
    fun onlyTheCallbackGetsTheFullAssetFailure() = runTest {
        val path = "models/missing.glb?session=DEMO#part"
        val cause = assertIs<FileNotFoundException>(loadError(path).cause)
        assertEquals(path, cause.message)
        val log = ShadowLog.getLogsForTag("SceneViewer").single()
        assertTrue("missing.glb" in log.msg && "FileNotFoundException" in log.msg)
        assertTrue("DEMO" !in log.msg && "#part" !in log.msg)
        assertNull(log.throwable)
    }

    @Test
    @Config(shadows = [ViewerAssets::class])
    fun rejectedAssetKeepsTheFormatError() = runTest {
        val cause = assertIs<UnsupportedModelFormat>(loadError("models/unsupported.fbx").cause)
        assertEquals("fbx", cause.extension)
        assertEquals(2, assetReads())
    }

    @Test
    @Config(shadows = [ViewerAssets::class])
    fun cancelledAssetIsNeitherRetriedNorReported() = runTest {
        withLoader { loader ->
            assertFailsWith<CancellationException> {
                loader.loadViewerAsset(ModelSource.Asset("models/cancelled.glb")) {
                    error("Unexpected error callback: $it")
                }
            }
            assertEquals(1, assetReads())
        }
    }

    private fun assetReads() = Shadow.extract<ViewerAssets>(RuntimeEnvironment.getApplication().assets).reads

    @Implements(AssetManager::class)
    class ViewerAssets : ShadowArscAssetManager14() {
        var reads = 0

        @Implementation
        fun open(path: String): InputStream {
            reads++
            return when (path) {
                "models/cancelled.glb" -> throw CancellationException(path)
                "models/unsupported.fbx" -> "Kaydara FBX Binary"
                "models/plain.gltf" -> """{"asset":{"version":"2.0"}}"""
                "models/volume.gltf" -> """{"asset":{"version":"2.0"},
                    "extensionsUsed":["KHR_materials_volume"],"extensionsRequired":["KHR_materials_volume"],
                    "materials":[{"extensions":{"KHR_materials_volume":{"thicknessFactor":1}}}]}"""
                else -> throw FileNotFoundException(path)
            }.byteInputStream()
        }
    }

    // Let gltfio accept the asset. Its first texture upload would happen on the next frame.
    @Implements(EntityManager::class)
    @Suppress("FunctionOnlyReturningConstant") // Robolectric calls the native method by name.
    class Entities {
        companion object {
            @JvmStatic
            @Implementation
            fun nGet(): Long = 1L
        }
    }

    @Implements(AssetLoader::class)
    @Suppress("UnusedParameter", "FunctionOnlyReturningConstant") // Match gltfio's native signatures.
    class Parser {
        companion object {
            @JvmStatic
            @Implementation
            fun nCreateAssetLoader(engine: Long, provider: Any?, entities: Long): Long = 1L

            @JvmStatic
            @Implementation
            fun nCreateAsset(loader: Long, buffer: Buffer, remaining: Int): Long = 1L
        }
    }

    @Implements(ResourceLoader::class)
    @Suppress("UnusedParameter")
    class Textures {
        companion object {
            var hold = false
            private var progress = 0f

            @JvmStatic
            @Implementation
            fun nAsyncBeginLoad(loader: Long, asset: Long): Boolean {
                progress = 0f
                return true
            }

            @JvmStatic
            @Implementation
            fun nAsyncGetLoadProgress(loader: Long): Float = progress

            @JvmStatic
            @Implementation
            fun nAsyncUpdateLoad(loader: Long) {
                if (!hold) progress = 1f
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun TestScope.withLoader(block: suspend (ModelLoader) -> Unit) {
        val engine = Shadow.newInstanceOf(Engine::class.java)
        ReflectionHelpers.setField(engine, "mNativeObject", 1L)
        // Picking looks up both managers even for a model with no entities.
        ReflectionHelpers.setField(engine, "mTransformManager", Shadow.newInstanceOf(TransformManager::class.java))
        ReflectionHelpers.setField(engine, "mRenderableManager", Shadow.newInstanceOf(RenderableManager::class.java))
        val loader = ModelLoader(engine, RuntimeEnvironment.getApplication())

        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            block(loader)
        } finally {
            Dispatchers.resetMain()
        }
    }

    private suspend fun TestScope.loadError(path: String): SceneViewerError {
        val asset = ModelSource.Asset(path)
        val errors = mutableListOf<SceneViewerError>()
        withLoader { loader -> assertNull(loader.loadViewerAsset(asset) { errors += it }) }
        val error = errors.single()
        assertEquals(asset.loadDescription(), error.message)
        return error
    }
}
