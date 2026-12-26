package io.github.sceneview.compose

import android.content.res.AssetManager
import com.google.android.filament.Engine
import io.github.sceneview.core.model.UnsupportedModelFormat
import io.github.sceneview.loaders.ModelLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import org.robolectric.util.ReflectionHelpers
import java.io.FileNotFoundException
import java.io.InputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [35], instrumentedPackages = ["com.google.android.filament"])
class SceneViewerAssetTest {
    @Test
    fun missingAssetKeepsTheReadError() = runTest {
        assertIs<FileNotFoundException>(loadError("models/missing.glb").cause)
    }

    @Test
    @Config(shadows = [ViewerAssets::class])
    fun rejectedAssetKeepsTheFormatError() = runTest {
        val cause = assertIs<UnsupportedModelFormat>(loadError("models/unsupported.fbx").cause)
        assertEquals("fbx", cause.extension)
    }

    @Implements(AssetManager::class)
    class ViewerAssets : ShadowArscAssetManager14() {
        @Implementation
        fun open(path: String): InputStream {
            if (path != "models/unsupported.fbx") throw FileNotFoundException(path)
            return "Kaydara FBX Binary".byteInputStream()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun TestScope.loadError(path: String): SceneViewerError {
        // The loader needs a live engine handle. Both failures occur before native parsing.
        val engine = Shadow.newInstanceOf(Engine::class.java)
        ReflectionHelpers.setField(engine, "mNativeObject", 1L)
        val loader = ModelLoader(engine, RuntimeEnvironment.getApplication())
        val asset = ModelSource.Asset(path)
        val errors = mutableListOf<SceneViewerError>()

        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            assertNull(loader.loadViewerAsset(asset) { errors += it })
        } finally {
            Dispatchers.resetMain()
        }

        val error = errors.single()
        assertEquals(asset.loadDescription(), error.message)
        return error
    }
}
