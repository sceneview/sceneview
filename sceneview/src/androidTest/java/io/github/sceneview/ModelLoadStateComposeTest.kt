package io.github.sceneview

import android.content.ContextWrapper
import android.net.Uri
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.filament.Camera
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.loaders.UnsupportedGltfExtensionException
import io.github.sceneview.loaders.texturedGlb
import io.github.sceneview.math.Direction
import io.github.sceneview.model.ModelInstance
import io.github.sceneview.node.ModelNode as ModelNodeImpl
import io.github.sceneview.node.Node
import io.github.sceneview.render.GoldenImageComparator
import io.github.sceneview.render.RenderTestCapabilities
import io.github.sceneview.render.RenderTestHarness
import io.github.sceneview.utils.FileLoader
import kotlinx.coroutines.CompletableDeferred
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/**
 * [rememberModelLoadState] in a real composition: `Loading` steps up to `Ready` once the textures
 * are final, `Failed` for a model gltfio cannot load, and the model it owns is destroyed when it
 * leaves the composition.
 */
@RunWith(AndroidJUnit4::class)
class ModelLoadStateComposeTest {

    companion object {
        private lateinit var harness: RenderTestHarness

        @JvmStatic
        @BeforeClass
        fun setupClass() {
            harness = RenderTestHarness(width = 64, height = 64)
        }

        @JvmStatic
        @AfterClass
        fun teardownClass() {
            harness.destroy()
        }
    }

    @get:Rule
    val compose = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun file(name: String, glb: ByteArray): String =
        Uri.fromFile(File(context.cacheDir, name).apply { writeBytes(glb) }).toString()

    @Test
    fun first_frame_of_a_model_added_to_a_lit_scene_has_its_texture() {
        RenderTestCapabilities.assumeGpuReadbackAvailable()
        val assets = InstrumentationRegistry.getInstrumentation().context
        val nodes = mutableStateListOf<Node>()
        lateinit var models: ModelLoader
        var place by mutableStateOf(false)
        compose.setContent {
            val engine = harness.engine
            val loader = rememberModelLoader(engine, assets)
            val scope = SceneScope(
                engine, loader, rememberMaterialLoader(engine), rememberEnvironmentLoader(engine), nodes,
            )
            DisposableEffect(loader) {
                models = loader
                // webp_quad is a lit, textured square from (0,0) to (1,1) facing +Z.
                val camera = createCameraNode(engine)
                camera.camera.lookAt(0.5, 0.5, 2.0, 0.5, 0.5, 0.0, 0.0, 1.0, 0.0)
                camera.camera.setProjection(Camera.Projection.ORTHO, -0.5, 0.5, -0.5, 0.5, 0.1, 10.0)
                harness.view.camera = camera.camera
                val light = createMainLightNode(engine).apply {
                    lightDirection = Direction(0f, 0f, -1f)
                    isShadowCaster = false
                }
                harness.scene.addEntity(light.entity)
                val gate = FrameRateGate()
                val screen = RenderInvalidator().apply { attach(gate, harness.view, loader) }
                EngineRenderInvalidators.register(engine, screen)
                repeat(2) {
                    harness.renderFrames(1)
                    engine.flushAndWait()
                    gate.didRender(System.nanoTime())
                }
                onDispose {
                    EngineRenderInvalidators.unregister(engine, screen)
                    harness.scene.remove(light.entity)
                    harness.view.camera = null
                    light.destroy()
                    camera.destroy()
                }
            }
            val existing = remember(loader) { loader.createModelInstance("unit_cube_1m.glb") }
            scope.ModelNode(existing)
            if (place) scope.ModelNode("webp_quad.glb")
        }
        compose.runOnIdle { place = true }
        compose.waitUntil(30_000) { nodes.size == 2 }
        compose.runOnIdle {
            val entities = (nodes.last() as ModelNodeImpl).modelInstance.entities
            harness.scene.addEntities(entities)
            try {
                // capturePixels submits the first draw. No warm-up draw or extra updateLoad:
                // the parked scene would otherwise hide an early attachment (#4363).
                val first = harness.capturePixels()
                val comparator = GoldenImageComparator()
                comparator.saveToDisk(first, "late_model_first")
                repeat(3) {
                    models.updateLoad()
                    harness.renderFrames(1)
                }
                val settled = harness.capturePixels()
                comparator.saveToDisk(settled, "late_model_settled")
                // The interior of a uniformly lit, flat quad can vary only through its texture.
                val reds = (12..51).flatMap { y ->
                    (12..51).map { x -> android.graphics.Color.red(first.getPixel(x, y)) }
                }
                assertTrue("First frame red range ${reds.min()}..${reds.max()}", reds.max() - reds.min() > 20)
                val difference = comparator.compare(first, settled)
                assertTrue(difference.message, difference.passed)
            } finally {
                harness.scene.removeEntities(entities)
            }
        }
    }

    @Test
    fun a_path_plays_only_the_named_clip_and_applies_the_material_once_per_node() {
        val assets = InstrumentationRegistry.getInstrumentation().context
        val nodes = mutableStateListOf<Node>()
        var clip by mutableStateOf("Walk")
        var applications = 0
        var paintHandle = 0L
        compose.setContent {
            val engine = harness.engine
            val materials = rememberMaterialLoader(engine)
            val paint = remember(materials) { materials.createUnlitColorInstance(Color.Red) }
            val scope = SceneScope(
                engine, rememberModelLoader(engine, assets), materials, rememberEnvironmentLoader(engine), nodes,
            )
            scope.ModelNode(
                "khronos_fox.glb",
                animationName = clip,
                animationLoop = false,
                animationSpeed = 1.5f,
                apply = {
                    applications++
                    setMaterialInstance(paint)
                    paintHandle = paint.nativeObject
                },
            )
        }
        compose.waitUntil(30_000) { nodes.isNotEmpty() }
        fun checkClip(expected: String) {
            val model = nodes.single() as ModelNodeImpl
            val (index, animation) = model.playingAnimations.entries.single()
            assertEquals(expected, model.animator.getAnimationName(index))
            assertEquals(false, animation.loop)
            assertEquals(1.5f, animation.speed, 0f)
            assertEquals(1, applications)
            assertEquals(paintHandle, model.materialInstances.first().first().nativeObject)
        }
        compose.runOnIdle {
            checkClip("Walk")
            clip = "Run"
        }
        compose.runOnIdle { checkClip("Run") }
    }

    @Test
    fun two_path_nodes_share_the_download_but_replace_and_release_their_own_models() {
        val url = "https://example.invalid/cube-${System.nanoTime()}.glb"
        val bytes = InstrumentationRegistry.getInstrumentation().context.assets
            .open("unit_cube_1m.glb").use { it.readBytes() }
        val previous = FileLoader.httpFetcher
        val downloads = AtomicInteger()
        val nodes = mutableStateListOf<Node>()
        val states = CopyOnWriteArrayList<AssetLoadState>()
        var path by mutableStateOf(url)
        var shown by mutableStateOf(true)
        lateinit var loader: ModelLoader
        try {
            FileLoader.httpFetcher = FileLoader.HttpFetcher { location, _ ->
                if (location != url) throw IOException("Missing model")
                downloads.incrementAndGet()
                bytes
            }
            compose.setContent {
                val engine = harness.engine
                val models = rememberModelLoader(engine)
                SideEffect { loader = models }
                val scope = SceneScope(
                    engine, models, rememberMaterialLoader(engine), rememberEnvironmentLoader(engine), nodes,
                )
                if (shown) {
                    scope.ModelNode(path, onState = { states += it })
                    scope.ModelNode(url)
                }
            }
            compose.waitUntil(30_000) { nodes.size == 2 }
            val original = compose.runOnIdle {
                assertEquals(1, downloads.get())
                assertEquals(2, loader.registeredModels())
                assertNotSame((nodes[0] as ModelNodeImpl).modelInstance, (nodes[1] as ModelNodeImpl).modelInstance)
                path = "$url.missing"
                nodes.toList()
            }
            compose.waitUntil(30_000) { states.lastOrNull() is AssetLoadState.Failed }
            compose.runOnIdle {
                assertTrue((states.last() as AssetLoadState.Failed).error is IOException)
                assertEquals(original, nodes.toList())
                assertEquals(2, loader.registeredModels())
                shown = false
            }
            compose.runOnIdle {
                assertTrue(nodes.isEmpty())
                assertEquals(0, loader.registeredModels())
            }
        } finally {
            FileLoader.httpFetcher = previous
        }
    }

    @Test
    fun an_asset_stays_visible_through_a_blocked_url_and_only_the_last_pick_replaces_it() {
        // The GLBs are test assets. The HTTP cache belongs to the target app.
        val loader = ModelLoader(harness.engine, object : ContextWrapper(context) {
            override fun getAssets() = InstrumentationRegistry.getInstrumentation().context.assets
        })
        val previous = FileLoader.httpFetcher
        val started = CompletableDeferred<Unit>()
        val response = CompletableDeferred<ByteArray>()
        val frames = CopyOnWriteArrayList<ModelInstance?>()
        var path by mutableStateOf("unit_cube_1m.glb")
        var shown by mutableStateOf(true)
        try {
            FileLoader.httpFetcher = FileLoader.HttpFetcher { _, _ ->
                started.complete(Unit)
                response.await()
            }
            compose.setContent {
                if (shown) {
                    val instance = rememberModelInstance(loader, path)
                    SideEffect { frames += instance }
                }
            }
            compose.waitUntil(30_000) { frames.lastOrNull() != null }
            val first = requireNotNull(frames.last())
            compose.runOnIdle {
                frames.clear()
                path = "https://example.invalid/blocked-${System.nanoTime()}.glb"
            }
            compose.waitUntil(30_000) { started.isCompleted && frames.isNotEmpty() }
            // Switching schemes used to move the producer to a different composition slot.
            compose.runOnIdle {
                assertSame(first, frames.last())
                assertEquals(1, loader.registeredModels())
                path = "khronos_fox.glb"
            }
            compose.waitUntil(30_000) { frames.lastOrNull()?.let { it !== first } == true }
            val third = requireNotNull(frames.last())
            response.complete(texturedGlb(textures = 1, size = 64))
            repeat(2) { compose.mainClock.advanceTimeByFrame() }
            compose.waitForIdle()
            assertTrue(frames.all { it === first || it === third })
            assertSame(third, frames.last())
            compose.runOnIdle {
                assertEquals(1, loader.registeredModels())
                shown = false
            }
            compose.waitForIdle()
            assertEquals(0, loader.registeredModels())
        } finally {
            response.cancel()
            FileLoader.httpFetcher = previous
            harness.runOnMain { loader.destroy() }
        }
    }

    @Test
    fun loading_steps_end_ready_and_leaving_the_composition_destroys_the_model() {
        val location = file("compose_textured.glb", texturedGlb(textures = 4, size = 1024))
        val modelLoader = ModelLoader(harness.engine, context)
        val states = CopyOnWriteArrayList<ModelLoadState>()
        var shown by mutableStateOf(true)
        try {
            compose.setContent {
                if (shown) {
                    val state = rememberModelLoadState(modelLoader, location)
                    SideEffect { states += state }
                }
            }
            compose.waitUntil(30_000) { states.lastOrNull() is ModelLoadState.Ready }

            assertTrue("first state ${states.first()}", states.first() is ModelLoadState.Loading)
            val loading = states.filterIsInstance<ModelLoadState.Loading>().map { it.progress.fraction }
            assertEquals("progress went back: $states", loading.sorted(), loading)
            // Not asserted here: that the composition saw a Textures step. Progress writes within
            // one frame are conflated, and four plain 1024 px textures can decode in a single
            // frame on a fast CI emulator (Creating -> Ready). LargeModelLoadTest checks the
            // Textures reports on the loader's own callback, which sees every one of them.
            assertEquals(1, modelLoader.registeredModels())
            harness.runOnMain { assertTrue("textures still loading when Ready", !modelLoader.isLoading) }

            compose.runOnIdle { shown = false }
            compose.waitForIdle()
            assertEquals("the model outlived the composition", 0, modelLoader.registeredModels())
        } finally {
            harness.runOnMain { modelLoader.destroy() }
        }
    }

    @Test
    fun a_new_fileLocation_loads_again_and_destroys_the_previous_model() {
        val first = file("compose_first.glb", texturedGlb(textures = 1, size = 64))
        val second = file("compose_second.glb", texturedGlb(textures = 2, size = 64))
        val modelLoader = ModelLoader(harness.engine, context)
        val states = CopyOnWriteArrayList<ModelLoadState>()
        var location by mutableStateOf(first)
        var shown by mutableStateOf(true)
        try {
            compose.setContent {
                if (shown) {
                    val state = rememberModelLoadState(modelLoader, location)
                    SideEffect { states += state }
                }
            }
            compose.waitUntil(30_000) { states.lastOrNull() is ModelLoadState.Ready }
            val firstInstance = (states.last() as ModelLoadState.Ready).instance

            // Counted on the UI thread with the switch itself: a recomposition that repeats the first
            // Ready can still land after waitUntil returns, and it is not a state of the second file.
            val switchedAt = compose.runOnIdle {
                location = second
                states.size
            }
            compose.waitUntil(30_000) {
                (states.lastOrNull() as? ModelLoadState.Ready)?.instance?.let { it !== firstInstance } == true
            }

            val afterSwitch = states.drop(switchedAt)
            assertTrue("no Loading after the switch: $afterSwitch", afterSwitch.first() is ModelLoadState.Loading)
            assertEquals("the first model outlived its fileLocation", 1, modelLoader.registeredModels())

            compose.runOnIdle { shown = false }
            compose.waitForIdle()
            assertEquals("the second model outlived the composition", 0, modelLoader.registeredModels())
        } finally {
            harness.runOnMain { modelLoader.destroy() }
        }
    }

    @Test
    fun a_model_gltfio_cannot_load_is_failed_with_the_typed_error() {
        val location = file(
            "compose_avif.glb",
            texturedGlb(textures = 1, size = 64, extensionsRequired = listOf("EXT_texture_avif")),
        )
        val modelLoader = ModelLoader(harness.engine, context)
        val states = CopyOnWriteArrayList<ModelLoadState>()
        try {
            compose.setContent {
                val current = rememberModelLoadState(modelLoader, location)
                SideEffect { states += current }
            }
            compose.waitUntil(30_000) { states.lastOrNull() is ModelLoadState.Failed }

            val error = (states.last() as ModelLoadState.Failed).error
            assertTrue("failed with $error", error is UnsupportedGltfExtensionException)
            assertEquals(listOf("EXT_texture_avif"), (error as UnsupportedGltfExtensionException).extensions)
            assertEquals(0, modelLoader.registeredModels())
        } finally {
            harness.runOnMain { modelLoader.destroy() }
        }
    }

    private fun ModelLoader.registeredModels(): Int =
        (ModelLoader::class.java.getDeclaredField("models").apply { isAccessible = true }.get(this) as List<*>).size
}
