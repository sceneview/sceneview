package io.github.sceneview

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import io.github.sceneview.environment.rememberRetainedResource
import io.github.sceneview.loaders.EnvironmentLoader
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.node.FilamentWithoutJni
import io.github.sceneview.node.ModelNodeAfterDestroyTest.Companion.allocateWithoutJni
import io.github.sceneview.testing.HeadlessComposition
import io.github.sceneview.utils.FileLoader
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(instrumentedPackages = ["com.google.android.filament"])
class PathNodeTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val engine = FilamentWithoutJni.engine()
    private val scene = SceneScope(
        engine, ModelLoader(engine, context), allocateWithoutJni(MaterialLoader::class.java),
        allocateWithoutJni(EnvironmentLoader::class.java), mutableStateListOf(),
    )

    @Test
    fun `a dead link logs a safe path and reports failure without composing a child or retrying`() = runTest {
        val original = FileLoader.httpFetcher
        val events = mutableListOf<AssetLoadState>()
        val url = "https://example.invalid/missing.glb?signature=do-not-log"
        var visible by mutableStateOf(true)
        try {
            FileLoader.httpFetcher = FileLoader.HttpFetcher { path, _ -> throw IOException(path) }
            val host = HeadlessComposition(this) {
                scene.ModelNode(url, isVisible = visible, onState = { events += it }) {
                    error("No model to parent these children")
                }
            }
            host.settleUntil { events.lastOrNull() == AssetLoadState.Failed }
            visible = false
            repeat(3) { host.frame() }
            assertEquals(listOf(AssetLoadState.Loading, AssetLoadState.Failed), events)
            assertTrue(scene._nodes.isEmpty())
            val logs = ShadowLog.getLogsForTag("ModelLoader").map { it.msg.orEmpty() }
            assertTrue(logs.any { "missing.glb" in it })
            assertFalse(logs.any { "do-not-log" in it })
            host.dispose()
        } finally {
            FileLoader.httpFetcher = original
        }
    }

    @Test
    fun `a missing scan reports the same states as a missing model`() = runTest {
        val events = mutableListOf<AssetLoadState>()
        val host = HeadlessComposition(this) {
            CompositionLocalProvider(LocalContext provides context) {
                scene.SplatNode("missing.splat", onState = { events += it }) { error("No scan") }
            }
        }
        host.settleUntil { events.lastOrNull() == AssetLoadState.Failed }
        assertEquals(listOf(AssetLoadState.Loading, AssetLoadState.Failed), events)
        assertTrue(scene._nodes.isEmpty())
        host.dispose()
    }

    @Test
    fun `a replacement reports its own outcome to the latest observer and keeps the previous success`() = runTest {
        var path by mutableStateOf("a")
        val first = mutableListOf<AssetLoadState>()
        val latest = mutableListOf<AssetLoadState>()
        var listener by mutableStateOf<(AssetLoadState) -> Unit>({ first += it })
        val released = mutableListOf<String>()
        val requests = listOf("a", "b", "c").associateWith { CompletableDeferred<String?>() }
        var displayed: String? = null
        val host = HeadlessComposition(this) {
            val file = path
            displayed = rememberRetainedResource(this, file, release = { released += it }, onState = listener) {
                requests.getValue(file).await()
            }
        }
        requests.getValue("a").complete("model")
        host.frame()
        path = "b"
        host.frame()
        path = "c"
        host.frame()
        listener = { latest += it }
        host.frame()
        requests.getValue("b").complete("obsolete")
        requests.getValue("c").complete(null)
        host.frame()
        assertEquals(
            listOf(AssetLoadState.Loading, AssetLoadState.Ready, AssetLoadState.Loading, AssetLoadState.Loading),
            first,
        )
        assertEquals(listOf(AssetLoadState.Failed), latest)
        assertEquals("model", displayed)
        assertTrue(released.isEmpty())
        host.dispose()
        assertEquals(listOf("model"), released)
    }
}
