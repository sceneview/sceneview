package io.github.sceneview.compose

import com.google.android.filament.Engine
import io.github.sceneview.loaders.ModelLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.util.ReflectionHelpers
import java.io.FileNotFoundException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [35], instrumentedPackages = ["com.google.android.filament"])
class SceneViewerAssetTest {
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun missingAssetKeepsTheReadError() = runTest {
        // The real loader needs a live engine handle, but a missing file never reaches Filament.
        val engine = Shadow.newInstanceOf(Engine::class.java)
        ReflectionHelpers.setField(engine, "mNativeObject", 1L)
        val loader = ModelLoader(engine, RuntimeEnvironment.getApplication())
        val asset = ModelSource.Asset("models/missing.glb")
        val errors = mutableListOf<SceneViewerError>()

        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            assertNull(loader.loadViewerAsset(asset) { errors += it })
        } finally {
            Dispatchers.resetMain()
        }

        assertEquals(asset.loadDescription(), errors.single().message)
        assertIs<FileNotFoundException>(errors.single().cause)
    }
}
