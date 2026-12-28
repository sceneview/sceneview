package io.github.sceneview

import android.content.Context
import android.view.MotionEvent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.google.android.filament.gltfio.FilamentInstance
import io.github.sceneview.core.model.UnsupportedModelFormat
import io.github.sceneview.environment.rememberRetainedResource
import io.github.sceneview.gesture.ScaleGestureDetector
import io.github.sceneview.loaders.EnvironmentLoader
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.loaders.ModelLoaderResourceFailureTest
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.node.FilamentWithoutJni
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.ModelNodeAfterDestroyTest
import io.github.sceneview.node.ModelNodeAfterDestroyTest.Companion.allocateWithoutJni
import io.github.sceneview.node.ModelPartHit
import io.github.sceneview.testing.HeadlessComposition
import io.github.sceneview.utils.FileLoader
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowLog
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(
    instrumentedPackages = ["com.google.android.filament"],
    shadows = [
        ModelLoaderResourceFailureTest.ParsingAssetLoader::class,
        ModelLoaderResourceFailureTest.AnsweringResourceLoader::class,
        SceneScopeTransformTest.UnitBoxAsset::class,
        SceneScopeTransformTest.IdentityTransforms::class,
        PathNodeTest.AnimatedInstance::class,
        ModelNodeAfterDestroyTest.RecordingAnimator::class,
    ],
)
class PathNodeTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val engine = FilamentWithoutJni.engine()
    private val scene = SceneScope(
        engine, ModelLoader(engine, context), allocateWithoutJni(MaterialLoader::class.java),
        allocateWithoutJni(EnvironmentLoader::class.java), mutableStateListOf(),
    )

    @Test
    fun `only model content offers Hotspot`() {
        assertFalse(NodeScope::class.java.methods.any { it.name == "Hotspot" })
        val scope = Class.forName("io.github.sceneview.ModelScope")
        assertTrue(NodeScope::class.java.isAssignableFrom(scope))
        assertTrue(scope.methods.any { it.name == "Hotspot" })
    }

    private var visible by mutableStateOf(true)
    private var angle by mutableStateOf(0f)

    @Test
    fun `replacing an open hotspot in the same slot closes it for the original model`() = runTest {
        val selection = mutableStateOf<HotspotState?>(null)
        val first = HotspotState(selection, 48)
        var current by mutableStateOf(first)
        val events = mutableListOf<String>()
        val host = HeadlessComposition(this) {
            val product = if (current === first) "A" else "B"
            HotspotOpenEffect(current) { events += "$product($it)" }
        }
        try {
            selection.value = first
            host.frame()
            current = HotspotState(selection, 48)
            host.frame()
            assertEquals(listOf("A(true)", "A(false)"), events)
        } finally {
            host.dispose()
        }
    }

    @Test
    fun `a part listener installed in apply stops during a replacement and after failure`() {
        for (fail in listOf(false, true)) {
            val configured = mutableListOf<ModelNode>()
            withReplacement(
                fail = fail,
                apply = {
                    configured += this
                    onPartTap = {}
                },
                beforeSwitch = { assertTrue(it.onPartTap != null) },
            ) { _, model ->
                assertNull(model.onPartTap)
                assertEquals(listOf(model), configured)
            }
        }
    }

    @Test
    fun `hide takes effect while the replacement loads`() = withReplacement { host, model ->
        visible = false
        host.frame()
        assertFalse(model.isVisible)
    }

    @Test
    fun `hide takes effect after the replacement fails`() = withReplacement(fail = true) { host, model ->
        visible = false
        host.frame()
        assertFalse(model.isVisible)
    }

    private fun pinch(model: ModelNode) {
        val detector = ScaleGestureDetector(context, model)
        val event = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_MOVE, 0f, 0f, 0)
        try {
            assertTrue(model.onScaleBegin(detector, event))
            assertTrue(model.onScale(detector, event, 2f))
            model.onScaleEnd(detector, event)
        } finally {
            event.recycle()
        }
    }

    @Test
    fun `app rotation continues without undoing a pinch or using the replacement size`() =
        withReplacement(beforeSwitch = ::pinch) { host, model ->
            assertEquals(Scale(2f), model.scale)
            for (degrees in listOf(15f, 30f)) {
                angle = degrees
                host.frame()
                assertEquals(degrees, model.rotation.y, 0.001f)
                assertEquals(Scale(2f), model.scale)
            }
        }

    private fun withReplacement(
        fail: Boolean = false,
        apply: ModelNode.() -> Unit = {},
        beforeSwitch: (ModelNode) -> Unit = {},
        check: (HeadlessComposition, ModelNode) -> Unit,
    ) = runTest {
        val original = FileLoader.httpFetcher
        val pending = CompletableDeferred<ByteArray>()
        val events = mutableListOf<AssetLoadState>()
        var product by mutableStateOf("a")
        try {
            FileLoader.httpFetcher = FileLoader.HttpFetcher { url, _ ->
                if (url.endsWith("/b.gltf")) pending.await()
                else """{"asset":{"version":"2.0"}}""".toByteArray()
            }
            val host = HeadlessComposition(this) {
                scene.ModelNode(
                    "https://example.invalid/$product.gltf",
                    scaleToUnits = if (product == "a") null else 10f,
                    rotation = Rotation(y = angle),
                    isVisible = visible,
                    isEditable = true,
                    apply = apply,
                    onState = { events += it },
                )
            }
            host.settleUntil { events.size == 2 }
            host.frame()
            val model = scene._nodes.single() as ModelNode
            assertTrue(model.isVisible)
            beforeSwitch(model)
            product = "b"
            host.frame()
            assertSame(AssetLoadState.Loading, events.last())
            if (fail) {
                pending.completeExceptionally(IOException("offline"))
                host.settleUntil { events.size == 4 }
                host.frame()
                assertTrue(events.last() is AssetLoadState.Failed)
            }
            check(host, model)
            assertSame(model, scene._nodes.single())
            host.dispose()
        } finally {
            pending.cancel()
            FileLoader.httpFetcher = original
        }
    }

    @Test
    fun `the old model follows scene edits but keeps its own fit, animation and setup`() = runTest {
        val original = FileLoader.httpFetcher
        val pending = CompletableDeferred<ByteArray>()
        val events = mutableListOf<Pair<String, AssetLoadState>>()
        val notes = mutableListOf<String>()
        val taps = mutableListOf<String>()
        val configured = mutableListOf<String>()
        var product by mutableStateOf("a")
        var revision by mutableStateOf(1)
        val hit = allocateWithoutJni(ModelPartHit::class.java)
        try {
            FileLoader.httpFetcher = FileLoader.HttpFetcher { url, _ ->
                if (url.endsWith("/b.gltf")) pending.await()
                else """{"asset":{"version":"2.0"}}""".toByteArray()
            }
            val host = HeadlessComposition(this) {
                val file = product
                val label = "$file$revision"
                scene.ModelNode(
                    "https://example.invalid/$file.gltf",
                    autoAnimate = false,
                    animationName = if (file == "a") "walk" else null,
                    scaleToUnits = if (file == "a") null else 10f,
                    position = Position(x = revision.toFloat()),
                    scale = Scale(revision.toFloat()),
                    isEditable = file == "a",
                    apply = { configured += file },
                    onPartTap = { taps += label },
                    onState = { events += file to it },
                ) {
                    DisposableEffect(label) {
                        notes += label
                        onDispose { notes -= label }
                    }
                }
            }
            host.settleUntil { events.size == 2 }
            host.frame()
            val chair = scene._nodes.single() as ModelNode
            assertEquals(listOf("a1"), notes)
            revision = 2
            host.frame()
            chair.onPartTap!!(hit)
            assertEquals(listOf("a2"), taps)
            assertEquals(listOf("a2"), notes)
            assertEquals(Scale(2f), chair.scale)
            assertEquals(setOf(0), chair.playingAnimations.keys)

            fun assertWaiting() {
                assertSame(chair, scene._nodes.single())
                assertNull(chair.onPartTap)
                assertTrue(notes.isEmpty())
                assertEquals(listOf("a"), configured)
                assertEquals(Scale(3f), chair.scale)
                assertEquals(Position(x = 3f), chair.position)
                assertFalse(chair.isEditable)
                assertEquals(setOf(0), chair.playingAnimations.keys)
            }
            product = "b"
            revision = 3
            host.frame()
            assertEquals("b" to AssetLoadState.Loading, events.last())
            assertWaiting()
            chair.rotation = Rotation(y = 30f)
            pending.completeExceptionally(IOException("offline"))
            host.settleUntil { events.size == 4 }
            host.frame()
            assertTrue(events.last().second is AssetLoadState.Failed)
            assertEquals("b", events.last().first)
            assertWaiting()
            assertEquals(30f, chair.rotation.y, 0.001f)

            product = "b-retry"
            host.frame()
            revision = 4
            host.settleUntil { events.size == 6 }
            host.frame()
            val replacement = scene._nodes.single() as ModelNode
            assertEquals("b-retry" to AssetLoadState.Available, events.last())
            assertEquals(Scale(5f), replacement.scale) // A 2 m box fitted into 10 m.
            assertEquals(Position(x = 4f), replacement.position)
            assertEquals(listOf("a", "b-retry"), configured)
            assertTrue(replacement.playingAnimations.isEmpty())
            assertEquals(listOf("b-retry4"), notes)
            replacement.onPartTap!!(hit)
            assertEquals(listOf("a2", "b-retry4"), taps)
            host.dispose()
        } finally {
            pending.cancel()
            FileLoader.httpFetcher = original
        }
    }

    @Suppress("UnusedParameter", "FunctionOnlyReturningConstant") // Robolectric mirrors the native signature.
    @Implements(FilamentInstance::class)
    class AnimatedInstance {
        companion object {
            @JvmStatic
            @Implementation
            fun nGetAnimator(instance: Long): Long = 1L
        }
    }

    @Test
    fun `a dead link logs a safe path and reports failure without composing a child or retrying`() = runTest {
        val original = FileLoader.httpFetcher
        val events = mutableListOf<AssetLoadState>()
        val url = "https://example.invalid/missing.glb?signature=do-not-log"
        var visible by mutableStateOf(true)
        try {
            FileLoader.httpFetcher = FileLoader.HttpFetcher { _, _ -> throw IOException(url) }
            val host = HeadlessComposition(this) {
                scene.ModelNode(url, isVisible = visible, onState = { events += it }) {
                    error("No model to parent these children")
                }
            }
            host.settleUntil { events.lastOrNull() is AssetLoadState.Failed }
            visible = false
            repeat(3) { host.frame() }
            assertEquals(2, events.size)
            assertSame(AssetLoadState.Loading, events.first())
            // Coroutines copy the exception across dispatchers in debug, so it is not the same object.
            val error = (events.last() as AssetLoadState.Failed).error
            assertTrue(error is IOException && error.message == url)
            assertEquals("Failed(IOException)", events.last().toString())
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
    fun `a model rejected before Filament carries the format error`() = runTest {
        val original = FileLoader.httpFetcher
        val events = mutableListOf<AssetLoadState>()
        try {
            FileLoader.httpFetcher = FileLoader.HttpFetcher { _, _ -> "not a model".toByteArray() }
            val host = HeadlessComposition(this) {
                scene.ModelNode("https://example.invalid/bad.fbx", onState = { events += it })
            }
            host.settleUntil { events.lastOrNull() is AssetLoadState.Failed }
            assertTrue((events.last() as AssetLoadState.Failed).error is UnsupportedModelFormat)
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
        host.settleUntil { events.lastOrNull() is AssetLoadState.Failed }
        assertEquals(2, events.size)
        assertSame(AssetLoadState.Loading, events.first())
        assertTrue((events.last() as AssetLoadState.Failed).error is IOException)
        assertTrue(scene._nodes.isEmpty())
        host.dispose()
    }

    @Test
    fun `removal during a load sends no terminal event`() = runTest {
        val events = mutableListOf<AssetLoadState>()
        val pending = CompletableDeferred<String>()
        val host = HeadlessComposition(this) {
            rememberRetainedResource(this, release = {}, onState = { events += it }) { pending.await() }
        }
        host.dispose()
        pending.complete("too late")
        host.frame()
        assertEquals(listOf(AssetLoadState.Loading), events)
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
            listOf(AssetLoadState.Loading, AssetLoadState.Available, AssetLoadState.Loading, AssetLoadState.Loading),
            first,
        )
        assertTrue(latest.single() is AssetLoadState.Failed)
        assertEquals("model", displayed)
        assertTrue(released.isEmpty())
        host.dispose()
        assertEquals(listOf("model"), released)
    }
}
