package io.github.sceneview.render

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.filament.Scene
import com.google.android.filament.View
import io.github.sceneview.SceneStage
import io.github.sceneview.RenderQuality
import io.github.sceneview.SceneView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberScene
import io.github.sceneview.rememberView
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.render.StageScreen.Companion.distance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

/**
 * The first example, `SceneView { ModelNode(…) }`, on the screen of a real activity: the app shows
 * behind the model, the model stands clear of the edges, and a shadow grounds it. The same call
 * with [SceneStage.None] is the opaque black view of the versions before the stage.
 */
@RunWith(AndroidJUnit4::class)
class DefaultLookRenderTest {

    private val comparator = GoldenImageComparator()

    @Before
    fun requireRendering() = RenderTestCapabilities.assumeGpuReadbackAvailable()

    @Test
    fun a_scene_that_asks_for_the_studio_is_staged_in_the_app() {
        StageScreen(dark = false).use { screen ->
            val staged = screen.shoot("default_look_staged") { loaded ->
                SceneView(
                    Modifier.fillMaxSize(),
                    onFrame = shown(loaded),
                    stage = SceneStage.Studio
                ) { Cube(loaded) }
            }
            val shadowless = screen.shoot("default_look_no_shadow") { loaded ->
                SceneView(
                    Modifier.fillMaxSize(),
                    onFrame = shown(loaded),
                    stage = SceneStage(groundShadow = false)
                ) { Cube(loaded) }
            }
            val bare = screen.shoot("default_look_none") { loaded ->
                // No stage argument: the rendering of every version before stages.
                SceneView(Modifier.fillMaxSize(), onFrame = shown(loaded)) { Cube(loaded) }
            }
            val app = APP.toArgb()

            // The app shows through, up to the corners the model does not reach.
            for ((x, y) in listOf(0.03f to 0.03f, 0.97f to 0.03f, 0.03f to 0.97f)) {
                val pixel = staged.getPixel((x * staged.width).toInt(), (y * staged.height).toInt())
                assertTrue(
                    "corner ($x, $y) is #${Integer.toHexString(pixel)}, the app is behind it",
                    distance(pixel, app) <= 8
                )
            }
            val black = bare.getPixel(bare.width / 30, bare.height / 30)
            assertTrue(
                "a scene with no stage is opaque black, got #${Integer.toHexString(black)}",
                distance(black, Color.Black.toArgb()) <= 8
            )

            // The model is there, with air on every side.
            var left = staged.width
            var right = -1
            var top = staged.height
            var bottom = -1
            for (y in 0 until shadowless.height step 2) {
                for (x in 0 until shadowless.width step 2) {
                    if (distance(shadowless.getPixel(x, y), app) > 24) {
                        if (x < left) left = x
                        if (x > right) right = x
                        if (y < top) top = y
                        if (y > bottom) bottom = y
                    }
                }
            }
            assertTrue("nothing was drawn", right > left && bottom > top)
            val width = (right - left) / staged.width.toFloat()
            val marginX = minOf(left, staged.width - 1 - right) / staged.width.toFloat()
            val marginY = minOf(top, staged.height - 1 - bottom) / staged.height.toFloat()
            assertTrue("the model fills $width of the width", width in 0.35f..0.85f)
            assertTrue("margins $marginX × $marginY", marginX >= 0.05f && marginY >= 0.05f)

            // The shadow darkens the app around the model, where the shadowless view shows the app.
            var shadow = 0
            var sampled = 0
            for (y in 0 until staged.height step 2) {
                for (x in 0 until staged.width step 2) {
                    sampled++
                    if (distance(shadowless.getPixel(x, y), app) <= 8 &&
                        luminance(staged.getPixel(x, y)) < luminance(app) - 12
                    ) shadow++
                }
            }
            assertTrue("shadow on $shadow of $sampled samples", shadow * 400 > sampled)
        }
    }

    @Test
    fun a_model_scaled_after_it_loads_is_framed_at_its_size() {
        StageScreen(dark = false).use { screen ->
            val shot = screen.shoot("default_look_scaled") { loaded ->
                SceneView(
                    Modifier.fillMaxSize(),
                    onFrame = shown(loaded),
                    stage = SceneStage(groundShadow = false),
                ) {
                    rememberModelInstance(modelLoader, "unit_cube_1m.glb")?.let { instance ->
                        LaunchedEffect(instance) { loaded.incrementAndGet() }
                        // As the quickstart does: the node is scaled once the model is in.
                        ModelNode(modelInstance = instance, scaleToUnits = 30f)
                    }
                }
            }
            val app = APP.toArgb()
            var left = shot.width
            var right = -1
            for (y in 0 until shot.height step 2) {
                for (x in 0 until shot.width step 2) {
                    if (distance(shot.getPixel(x, y), app) > 24) {
                        if (x < left) left = x
                        if (x > right) right = x
                    }
                }
            }
            val width = (right - left) / shot.width.toFloat()
            assertTrue("the scaled model fills $width of the width", width in 0.35f..0.85f)
        }
    }

    @Test
    fun the_shadow_turns_with_the_model() {
        StageScreen(dark = false).use { screen ->
            val angle = mutableFloatStateOf(0f)
            val before = screen.shoot("default_look_turn_0") { loaded ->
                SceneView(
                    Modifier.fillMaxSize(),
                    onFrame = shown(loaded),
                    stage = SceneStage.Studio
                ) {
                    rememberModelInstance(modelLoader, "khronos_fox.glb")?.let { instance ->
                        LaunchedEffect(instance) { loaded.incrementAndGet() }
                        ModelNode(
                            modelInstance = instance,
                            autoAnimate = false,
                            rotation = Rotation(y = angle.floatValue),
                        )
                    }
                }
            }
            angle.floatValue = 90f
            Thread.sleep(1_000)
            val after = screen.captureWhenStill { true }
                .also { comparator.saveToDisk(it, "default_look_turn_90") }

            val (left0, right0) = shadowSpan(before)
            val (left90, right90) = shadowSpan(after)
            assertTrue("no shadow before the turn", right0 > left0)
            assertTrue("no shadow after the turn", right90 > left90)
            // A long animal seen from three-quarters: its shadow is not as wide on screen along
            // the view as across it. A shadow left where it was framed keeps its width.
            val wide = maxOf(right0 - left0, right90 - left90).toFloat()
            val narrow = minOf(right0 - left0, right90 - left90).toFloat()
            assertTrue(
                "the shadow spans $left0..$right0 then $left90..$right90 of ${before.width}",
                wide > narrow * 1.15f
            )
        }
    }

    @Test
    fun a_dark_object_on_a_see_through_scene_has_smooth_edges() {
        StageScreen(dark = false).use { screen ->
            // Multisampled, as the stage sets it.
            val smooth = screen.shoot("default_look_edges_staged") { loaded ->
                SceneView(
                    Modifier.fillMaxSize(),
                    onFrame = shown(loaded),
                    stage = SceneStage(groundShadow = false),
                ) { DarkCube(loaded) }
            }
            // What the stage replaces: the preset's FXAA alone, which a tweak after the preset
            // may still bring back.
            val stairs = screen.shoot("default_look_edges_fxaa") { loaded ->
                val engine = rememberEngine()
                val view = rememberView(engine)
                val quality = RenderQuality.Default
                SceneView(
                    Modifier.fillMaxSize(),
                    engine = engine,
                    view = view,
                    renderQuality = quality,
                    onFrame = shown(loaded),
                    stage = SceneStage(groundShadow = false),
                ) { DarkCube(loaded) }
                LaunchedEffect(view, quality) {
                    view.multiSampleAntiAliasingOptions =
                        view.multiSampleAntiAliasingOptions.apply { enabled = false }
                    view.antiAliasing = View.AntiAliasing.FXAA
                }
            }
            val (smoothEdge, smoothRows) = edgePixels(smooth)
            val (stairsEdge, _) = edgePixels(stairs)
            assertTrue("no dark object in the picture", smoothRows > 20)
            // A slanted edge crosses every row: multisampling leaves at least one pixel of
            // partial coverage per row there, FXAA against transparent black close to none.
            assertTrue(
                "$smoothEdge pixels of partial coverage on $smoothRows rows",
                smoothEdge >= smoothRows
            )
            assertTrue(
                "$smoothEdge pixels of partial coverage multisampled, $stairsEdge with FXAA",
                smoothEdge >= stairsEdge * 2
            )
        }
    }

    /** A framing nobody does any more must not keep the scene drawing. */
    @Test
    fun a_scene_the_person_moved_rests_when_a_model_joins_it() {
        StageScreen(dark = false).use { screen ->
            val frames = AtomicInteger()
            val second = mutableStateOf(false)
            val framed = screen.shoot("default_look_rest_framed") { loaded ->
                val count = shown(loaded)
                SceneView(
                    Modifier.fillMaxSize(),
                    autoFitContent = true,
                    onFrame = { frames.incrementAndGet(); count(it) },
                    stage = SceneStage.Studio,
                ) {
                    Cube(loaded)
                    if (second.value) {
                        val material = remember(materialLoader) {
                            materialLoader.createColorInstance(Color(0xFF050505))
                        }
                        CubeNode(materialInstance = material, position = Position(x = 1.2f))
                    }
                }
            }
            screen.swipe()
            val moved = screen.captureWhenStill { true }
                .also { comparator.saveToDisk(it, "default_look_rest_moved") }
            assertFalse("the swipe did not turn the scene", StageScreen.same(framed, moved))
            assertTrue("the scene draws on after the swipe", rests(frames))

            second.value = true
            val joined = screen.captureWhenStill { true }
                .also { comparator.saveToDisk(it, "default_look_rest_joined") }
            assertFalse("the second model is not there", StageScreen.same(moved, joined))
            assertTrue("the scene draws on after a second model", rests(frames))
        }
    }

    /** Whether [frames] stops growing: two seconds with no frame, within half a minute. */
    private fun rests(frames: AtomicInteger): Boolean = (0 until 15).any {
        val before = frames.get()
        Thread.sleep(2_000)
        frames.get() == before
    }

    @Test
    fun the_shadow_goes_with_the_model_to_another_scene() {
        StageScreen(dark = false).use { screen ->
            val swapped = mutableStateOf(false)
            lateinit var first: Scene
            val before = screen.shoot("default_look_scene_first") { loaded ->
                val engine = rememberEngine()
                first = rememberScene(engine)
                val other = rememberScene(engine)
                SceneView(
                    Modifier.fillMaxSize(),
                    engine = engine,
                    scene = if (swapped.value) other else first,
                    onFrame = shown(loaded),
                    stage = SceneStage.Studio,
                ) { Cube(loaded) }
            }
            swapped.value = true
            Thread.sleep(1_000)
            val after = screen.captureWhenStill { true }
                .also { comparator.saveToDisk(it, "default_look_scene_other") }

            var left = 0
            InstrumentationRegistry.getInstrumentation().runOnMainSync { left = first.renderableCount }
            assertEquals("still in the first scene", 0, left)
            assertTrue("the picture changed with the scene", StageScreen.same(before, after))
        }
    }

    /** Pixels between the app's colour and the dark object, and the rows the object is on. */
    private fun edgePixels(shot: Bitmap): Pair<Int, Int> {
        val light = luminance(APP.toArgb())
        var edge = 0
        var rows = 0
        for (y in 0 until shot.height) {
            var dark = false
            for (x in 0 until shot.width) {
                val value = luminance(shot.getPixel(x, y))
                if (value < DARK) dark = true else if (value in DARK + 30..light - 30) edge++
            }
            if (dark) rows++
        }
        return edge to rows
    }

    @Composable
    private fun io.github.sceneview.SceneScope.DarkCube(loaded: AtomicInteger) {
        val material = remember(materialLoader) {
            materialLoader.createColorInstance(Color(0xFF050505), metallic = 0f, roughness = 1f)
        }
        LaunchedEffect(material) { loaded.incrementAndGet() }
        // Turned on two axes: no edge of it runs along the pixel grid.
        CubeNode(materialInstance = material, rotation = Rotation(x = 17f, y = 23f, z = 11f))
    }

    /** First and last column where the app is darkened without changing hue: the shadow. */
    private fun shadowSpan(shot: Bitmap): Pair<Int, Int> {
        val app = APP.toArgb()
        var left = shot.width
        var right = -1
        for (y in 0 until shot.height step 2) {
            for (x in 0 until shot.width step 2) {
                val pixel = shot.getPixel(x, y)
                val dim = luminance(pixel) / luminance(app).toFloat()
                if (dim !in 0.6f..0.96f) continue
                val tinted = (0xFF shl 24) or
                    ((app shr 16 and 0xFF) * dim).toInt().shl(16) or
                    ((app shr 8 and 0xFF) * dim).toInt().shl(8) or
                    ((app and 0xFF) * dim).toInt()
                if (distance(pixel, tinted) > 6) continue
                if (x < left) left = x
                if (x > right) right = x
            }
        }
        return left to right
    }

    private fun StageScreen.shoot(
        name: String,
        scene: @Composable (loaded: AtomicInteger) -> Unit
    ): Bitmap {
        val loaded = AtomicInteger()
        show {
            Box(Modifier.fillMaxSize().background(APP)) { scene(loaded) }
        }
        // Frames presented with the model in the scene: a software GPU takes seconds to build
        // the model's programs, and until then the view is as still as an empty one.
        return captureWhenStill(timeoutMillis = 120_000) { loaded.get() >= MODEL_FRAMES }
            .also { comparator.saveToDisk(it, name) }
    }

    /** `onFrame` counting the frames presented once the model is in the scene. */
    private fun shown(loaded: AtomicInteger): (Long) -> Unit = {
        if (loaded.get() > 0) loaded.incrementAndGet()
    }

    @Composable
    private fun io.github.sceneview.SceneScope.Cube(loaded: AtomicInteger) {
        rememberModelInstance(modelLoader, "unit_cube_1m.glb")?.let { instance ->
            LaunchedEffect(instance) { loaded.incrementAndGet() }
            ModelNode(modelInstance = instance)
        }
    }

    private fun luminance(color: Int): Int =
        ((color shr 16 and 0xFF) * 3 + (color shr 8 and 0xFF) * 6 + (color and 0xFF)) / 10

    private companion object {
        /** A colour no default of the library paints. */
        val APP = Color(0xFFCFE3F5)

        /** One for the model, one for a frame presented with it: an on-demand scene then parks. */
        const val MODEL_FRAMES = 2

        /** Luminance under which a pixel is the dark cube, lit as it is. */
        const val DARK = 70
    }
}
