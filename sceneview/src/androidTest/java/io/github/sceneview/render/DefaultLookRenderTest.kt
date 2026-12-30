package io.github.sceneview.render

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.filament.Scene
import com.google.android.filament.Skybox
import com.google.android.filament.View
import io.github.sceneview.SceneStage
import io.github.sceneview.StageGround
import io.github.sceneview.RenderQuality
import io.github.sceneview.SceneView
import io.github.sceneview.SurfaceType
import io.github.sceneview.core.splat.SplatCloud
import io.github.sceneview.createEnvironment
import io.github.sceneview.geometries.Geometry
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberMainLightNode
import io.github.sceneview.rememberScene
import io.github.sceneview.rememberView
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Size
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.Node
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.render.StageScreen.Companion.distance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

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
    fun a_custom_triangle_becomes_a_square_in_another_color() {
        StageScreen(dark = false).use { screen ->
            var square by mutableStateOf(false)
            val before = screen.shoot("geometry_node_triangle") { loaded ->
                SceneView(Modifier.fillMaxSize(), autoFitContent = true, onFrame = shown(loaded)) {
                    val vertices = listOf(
                        Geometry.Vertex(Position(-0.5f, -0.5f, 0f)),
                        Geometry.Vertex(Position(0.5f, -0.5f, 0f)),
                        Geometry.Vertex(Position(0.5f, 0.5f, 0f)),
                        Geometry.Vertex(Position(-0.5f, 0.5f, 0f)),
                    )
                    val shape = if (square) {
                        rememberGeometry(vertices, listOf(0, 1, 2, 0, 2, 3))
                    } else {
                        rememberGeometry(vertices.take(3), listOf(0, 1, 2))
                    }
                    val paint = remember(materialLoader, square) {
                        materialLoader.createUnlitColorInstance(if (square) Color.Blue else Color.Red)
                    }
                    LaunchedEffect(Unit) { loaded.incrementAndGet() }
                    GeometryNode(geometry = shape, materialInstance = paint)
                }
            }
            square = true
            val after = screen.captureWhenStill { true }
                .also { comparator.saveToDisk(it, "geometry_node_square") }

            // Same bounds and camera. Repainting without replacing the mesh would leave half a square.
            var red = 0
            var blue = 0
            for (y in 0 until before.height step 3) for (x in 0 until before.width step 3) {
                val a = before.getPixel(x, y)
                val b = after.getPixel(x, y)
                if (android.graphics.Color.red(a) > android.graphics.Color.blue(a) + 60) red++
                if (android.graphics.Color.blue(b) > android.graphics.Color.red(b) + 60) blue++
            }
            assertTrue("red triangle covers $red samples", red > 100)
            assertTrue("red triangle $red, blue square $blue", blue.toFloat() / red in 1.8f..2.2f)
        }
    }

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
            val fill = maxOf(width, (bottom - top) / staged.height.toFloat())
            assertTrue("the model fills $fill of the view", fill in 0.78f..0.90f)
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
    fun a_camera_and_a_light_of_the_callers_keep_the_app_and_the_shadow() {
        StageScreen(dark = false).use { screen ->
            fun shoot(name: String, stage: SceneStage) = screen.shoot(name) { loaded ->
                val engine = rememberEngine()
                SceneView(
                    Modifier.fillMaxSize(),
                    engine = engine,
                    // From the left and close, where the stage does not stand.
                    cameraNode = rememberCameraNode(engine) {
                        position = Position(x = -2.2f, y = 1.2f, z = 2.6f)
                        lookAt(Position())
                    },
                    mainLightNode = rememberMainLightNode(engine) { intensity = 40_000f },
                    fillLightNode = null,
                    onFrame = shown(loaded),
                    stage = stage,
                ) { Cube(loaded) }
            }
            val shot = shoot("default_look_own_camera", SceneStage.Studio)
            val shadowless = shoot("default_look_own_camera_no_shadow", SceneStage(groundShadow = false))
            assertAppInTheCorners(shot)
            assertTrue("no shadow", shadowSamples(shot, shadowless) * 400 > shot.width * shot.height / 4)
        }
    }

    @Test
    fun a_camera_passed_to_be_read_is_framed_with_or_without_gestures() {
        StageScreen(dark = false).use { screen ->
            val staged = screen.shoot("default_look_read_none") { loaded ->
                SceneView(Modifier.fillMaxSize(), onFrame = shown(loaded), stage = SceneStage.Studio) { Cube(loaded) }
            }
            val read = screen.shoot("default_look_read_camera") { loaded ->
                val engine = rememberEngine()
                SceneView(
                    Modifier.fillMaxSize(),
                    engine = engine,
                    cameraNode = rememberCameraNode(engine),
                    onFrame = shown(loaded),
                    stage = SceneStage.Studio,
                ) { Cube(loaded) }
            }
            val still = screen.shoot("default_look_read_no_manipulator") { loaded ->
                SceneView(
                    Modifier.fillMaxSize(),
                    cameraManipulator = null,
                    onFrame = shown(loaded),
                    stage = SceneStage.Studio,
                ) { Cube(loaded) }
            }
            // The silhouette of the shadow may still be fading in: the framing is what is compared.
            val box = modelBox(staged)
            assertTrue("nothing was drawn", box[2] > box[0])
            for ((name, shot) in listOf("read" to read, "without gestures" to still)) {
                val other = modelBox(shot)
                assertTrue("$name: $other, staged: $box", box.zip(other).all { (a, b) -> kotlin.math.abs(a - b) <= 2 })
            }
        }
    }

    @Test
    fun a_sky_is_a_background_and_the_built_in_black_is_not() {
        StageScreen(dark = false).use { screen ->
            fun shoot(name: String, sky: Boolean) = screen.shoot(name) { loaded ->
                val engine = rememberEngine()
                val environmentLoader = rememberEnvironmentLoader(engine)
                SceneView(
                    Modifier.fillMaxSize(),
                    engine = engine,
                    environmentLoader = environmentLoader,
                    environment = if (sky) {
                        rememberEnvironment(engine) {
                            createEnvironment(
                                engine,
                                skybox = Skybox.Builder().color(0f, 0.4f, 0f, 1f).build(engine),
                            )
                        }
                    } else {
                        rememberEnvironment(environmentLoader)
                    },
                    onFrame = shown(loaded),
                    stage = SceneStage.Studio,
                ) { Cube(loaded) }
            }
            assertAppInTheCorners(shoot("default_look_environment", sky = false))
            val sky = shoot("default_look_sky", sky = true)
            val corner = sky.getPixel(sky.width / 30, sky.height / 30)
            assertTrue(
                "the green sky is #${Integer.toHexString(corner)}",
                android.graphics.Color.green(corner) > android.graphics.Color.blue(corner) + 60
            )
        }
    }

    @Test
    fun another_camera_takes_over_the_framing_and_the_shadow() {
        StageScreen(dark = false).use { screen ->
            var second by mutableStateOf(false)
            screen.shoot("default_look_first_camera") { loaded ->
                val engine = rememberEngine()
                val cameras = listOf(rememberCameraNode(engine), rememberCameraNode(engine))
                SceneView(
                    Modifier.fillMaxSize(),
                    engine = engine,
                    cameraNode = cameras[if (second) 1 else 0],
                    onFrame = shown(loaded),
                    stage = SceneStage.Studio,
                ) { Cube(loaded) }
            }
            val before = screen.captureSettled()
            second = true
            // The new camera reaches the scene on the next frame.
            Thread.sleep(1_000)
            val after = screen.captureSettled().also { comparator.saveToDisk(it, "default_look_second_camera") }
            assertTrue("the second camera shows another picture", StageScreen.same(before, after))
        }
    }

    private fun assertAppInTheCorners(shot: Bitmap) {
        for ((x, y) in listOf(0.03f to 0.03f, 0.97f to 0.03f, 0.03f to 0.97f)) {
            val pixel = shot.getPixel((x * shot.width).toInt(), (y * shot.height).toInt())
            assertTrue(
                "corner ($x, $y) is #${Integer.toHexString(pixel)}, the app is behind it",
                distance(pixel, APP.toArgb()) <= 8
            )
        }
    }

    /** Samples, one pixel in four, where the app is darker than in the same view with no shadow. */
    private fun shadowSamples(shot: Bitmap, shadowless: Bitmap): Int {
        val app = APP.toArgb()
        var shadow = 0
        for (y in 0 until shot.height step 2) for (x in 0 until shot.width step 2) {
            if (distance(shadowless.getPixel(x, y), app) <= 8 &&
                luminance(shot.getPixel(x, y)) < luminance(app) - 12
            ) shadow++
        }
        return shadow
    }

    /** Left, top, right and bottom of the grey cube: what is far from any shade of the app. */
    private fun modelBox(shot: Bitmap): List<Int> {
        val shaded = APP.toArgb()
        var left = shot.width
        var right = -1
        var top = shot.height
        var bottom = -1
        for (y in 0 until shot.height) for (x in 0 until shot.width) {
            val pixel = shot.getPixel(x, y)
            // The app is blue, in the shadow too; the cube is grey.
            val blue = android.graphics.Color.blue(pixel) - android.graphics.Color.red(pixel)
            val expected = (android.graphics.Color.blue(shaded) - android.graphics.Color.red(shaded)) *
                luminance(pixel) / luminance(shaded)
            if (blue * 2 < expected) {
                left = minOf(left, x); right = maxOf(right, x)
                top = minOf(top, y); bottom = maxOf(bottom, y)
            }
        }
        return listOf(left, top, right, bottom)
    }

    @Test
    fun asking_for_a_see_through_scene_is_enough() {
        StageScreen(dark = false).use { screen ->
            assertAppInTheCorners(screen.shoot("default_look_see_through") { loaded ->
                SceneView(Modifier.fillMaxSize(), isOpaque = false, onFrame = shown(loaded)) { Cube(loaded) }
            })
        }
    }

    /** On the default surface, the model covers it: the KDoc of `surfaceType` says so. */
    @Test
    fun a_label_in_front_of_a_see_through_texture_scene_shows() {
        StageScreen(dark = false).use { screen ->
            fun shoot(name: String, surfaceType: SurfaceType) = screen.shoot(name) { loaded ->
                SceneView(
                    Modifier.fillMaxSize(), surfaceType = surfaceType, isOpaque = false,
                    onFrame = shown(loaded),
                ) { Cube(loaded) }
                Box(Modifier.align(Alignment.Center).size(48.dp).background(Color.Magenta))
            }
            shoot("default_look_label_on_surface", SurfaceType.Surface) // Look at it.
            val shot = shoot("default_look_label_on_texture", SurfaceType.TextureSurface)
            assertAppInTheCorners(shot)
            val label = shot.getPixel(shot.width / 2, shot.height / 2)
            assertTrue(
                "the label is #${Integer.toHexString(label)}",
                distance(label, Color.Magenta.toArgb()) <= 8
            )
        }
    }

    @Test
    fun a_path_model_is_fitted_on_the_first_presented_frame_that_contains_it() {
        StageScreen(dark = false).use { screen ->
            for (stage in listOf(SceneStage.Studio, SceneStage.None)) {
                var cube: Node? = null
                val firstEye = CompletableFuture<Position>()
                screen.show {
                    val engine = rememberEngine()
                    val camera = rememberCameraNode(engine)
                    SceneView(
                        Modifier.fillMaxSize(),
                        engine = engine,
                        cameraNode = camera,
                        cameraManipulator = null,
                        stage = stage,
                        autoFitContent = stage == SceneStage.None,
                        onFrame = {
                            // Loading can finish before the node manager attaches the model.
                            if (!firstEye.isDone && cube?.attachedScene != null) {
                                firstEye.complete(camera.worldPosition)
                            }
                        },
                    ) {
                        ModelNode("unit_cube_1m.glb", scaleToUnits = 30f) {
                            SideEffect { cube = parentNode }
                        }
                    }
                }
                // The initial camera is inside a centered 30 m cube. Any valid framing is outside.
                val eye = firstEye.get(120, TimeUnit.SECONDS)
                assertTrue("first frame of $stage at $eye", maxOf(abs(eye.x), abs(eye.y), abs(eye.z)) > 15f)
            }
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
                    ModelNode("unit_cube_1m.glb", scaleToUnits = 30f) {
                        LaunchedEffect(parentNode) { loaded.incrementAndGet() }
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
            val minimum = if (shot.width < shot.height) 0.78f else 0.35f
            assertTrue("the scaled model fills $width of the width", width in minimum..0.90f)
        }
    }

    @Test
    fun the_shadow_turns_with_the_model() {
        StageScreen(dark = false).use { screen ->
            val angle = mutableFloatStateOf(0f)
            screen.shoot("default_look_turn_loaded") { loaded ->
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
            val before = screen.captureSettled().also { comparator.saveToDisk(it, "default_look_turn_0") }
            angle.floatValue = 90f
            // The turn reaches the scene on the next frame.
            Thread.sleep(1_000)
            val after = screen.captureSettled().also { comparator.saveToDisk(it, "default_look_turn_90") }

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
    fun the_shadow_goes_with_a_model_moved_inside_its_node() {
        StageScreen(dark = false).use { screen ->
            lateinit var cube: ModelNode
            screen.shoot("default_look_origin_loaded") { loaded ->
                SceneView(
                    Modifier.fillMaxSize(),
                    onFrame = shown(loaded),
                    stage = SceneStage.Studio
                ) {
                    rememberModelInstance(modelLoader, "unit_cube_1m.glb")?.let { instance ->
                        LaunchedEffect(instance) { loaded.incrementAndGet() }
                        ModelNode(modelInstance = instance, apply = { cube = this })
                    }
                }
            }
            val before = screen.captureSettled()
                .also { comparator.saveToDisk(it, "default_look_origin_before") }
            // The cube goes 30 cm to the left; its node, its size and the camera stay.
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                cube.centerOrigin(Position(x = 0.6f, y = -1f))
            }
            // The move reaches the shadow on the next frame.
            Thread.sleep(1_000)
            val after = screen.captureSettled()
                .also { comparator.saveToDisk(it, "default_look_origin_after") }

            val (_, right0) = shadowSpan(before)
            val (_, right1) = shadowSpan(after)
            assertTrue("no shadow", right0 > 0 && right1 > 0)
            assertTrue(
                "the shadow ended at $right0 and now at $right1 of ${before.width}: it stayed behind",
                right0 - right1 > before.width / 14
            )
        }
    }

    @Test
    fun an_object_that_turns_without_a_pause_gets_the_shadow_of_its_shape() {
        StageScreen(dark = false).use { screen ->
            val turning = mutableStateOf(true)
            screen.show {
                Box(Modifier.fillMaxSize().background(APP)) {
                    var angle by remember { mutableFloatStateOf(20f) }
                    if (turning.value) LaunchedEffect(Unit) {
                        val start = withFrameNanos { it }
                        // A plate: a turn every nine seconds, a new angle on every frame.
                        while (true) angle = 20f + (withFrameNanos { it } - start) / 1e9f * 40f
                    }
                    SceneView(Modifier.fillMaxSize(), stage = SceneStage.Studio) {
                        // One object of twelve thin bars. The ellipse under its box is darkest
                        // in the middle of the floor; its own shadow leaves the middle clear.
                        Node(rotation = Rotation(y = angle)) {
                            val t = 0.03f
                            for (a in listOf(-0.5f, 0.5f)) for (b in listOf(-0.5f, 0.5f)) {
                                CubeNode(size = Size(1f, t, t), position = Position(0f, a + 0.5f, b))
                                CubeNode(size = Size(t, 1f, t), position = Position(a, 0.5f, b))
                                CubeNode(size = Size(t, t, 1f), position = Position(a, b + 0.5f, 0f))
                            }
                        }
                    }
                }
            }
            // It never stands still: a silhouette is taken on the way, if one can be.
            awaitShadows(timeoutMillis = 60_000)
            // The frame that shows it has still to reach the screen of a software GPU.
            Thread.sleep(1_500)
            val turned = screen.capture().also { comparator.saveToDisk(it, "default_look_wire_turning") }
            turning.value = false
            Thread.sleep(1_000)
            val still = screen.captureSettled()
                .also { comparator.saveToDisk(it, "default_look_wire_still") }
            val onThePlate = floorMiddle(turned)
            val atRest = floorMiddle(still)
            assertTrue(
                "the middle of the floor keeps $onThePlate of its light under the turning object " +
                    "and $atRest once it stands: it had the ellipse, not its shadow",
                kotlin.math.abs(onThePlate - atRest) < 0.06f
            )
        }
    }

    @Test
    fun an_object_moved_inside_its_group_keeps_the_shadow_of_its_shape() {
        StageScreen(dark = false).use { screen ->
            val moving = mutableStateOf(true)
            screen.show {
                Box(Modifier.fillMaxSize().background(APP)) {
                    var depth by remember { mutableFloatStateOf(0f) }
                    if (moving.value) LaunchedEffect(Unit) {
                        val start = withFrameNanos { it }
                        // Dragged to and fro along the depth, a new place on every frame.
                        while (true) {
                            depth = 0.3f * kotlin.math.sin((withFrameNanos { it } - start) / 1e9f)
                        }
                    }
                    SceneView(Modifier.fillMaxSize(), stage = SceneStage.Studio) {
                        // The object is put away in a node that stays where it is, as an app
                        // groups what it places: `Node { ModelNode(isEditable = true) }`.
                        Node {
                            Node(position = Position(z = depth)) {
                                val t = 0.03f
                                for (a in listOf(-0.5f, 0.5f)) for (b in listOf(-0.5f, 0.5f)) {
                                    CubeNode(size = Size(1f, t, t), position = Position(0f, a + 0.5f, b))
                                    CubeNode(size = Size(t, 1f, t), position = Position(a, 0.5f, b))
                                    CubeNode(size = Size(t, t, 1f), position = Position(a, b + 0.5f, 0f))
                                }
                            }
                        }
                    }
                }
            }
            awaitShadows(timeoutMillis = 60_000)
            // The frame that shows it has still to reach the screen of a software GPU.
            Thread.sleep(1_500)
            val moved = screen.capture().also { comparator.saveToDisk(it, "default_look_group_moving") }
            moving.value = false
            Thread.sleep(1_000)
            val still = screen.captureSettled()
                .also { comparator.saveToDisk(it, "default_look_group_still") }
            val onTheWay = floorMiddle(moved)
            val atRest = floorMiddle(still)
            assertTrue(
                "the middle of the floor keeps $onTheWay of its light under the object while it " +
                    "moves and $atRest once it stands: it had the ellipse, not its shadow",
                kotlin.math.abs(onTheWay - atRest) < 0.06f
            )
        }
    }

    @Test
    fun a_marker_animated_beside_an_object_leaves_it_the_shadow_of_its_shape() {
        StageScreen(dark = false).use { screen ->
            val moving = mutableStateOf(true)
            screen.show {
                Box(Modifier.fillMaxSize().background(APP)) {
                    var along by remember { mutableFloatStateOf(0f) }
                    if (moving.value) LaunchedEffect(Unit) {
                        val start = withFrameNanos { it }
                        while (true) {
                            along = 0.3f * kotlin.math.sin((withFrameNanos { it } - start) / 1e9f)
                        }
                    }
                    SceneView(Modifier.fillMaxSize(), stage = SceneStage.Studio) {
                        Node {
                            // The object stands still.
                            Node {
                                val t = 0.03f
                                for (a in listOf(-0.5f, 0.5f)) for (b in listOf(-0.5f, 0.5f)) {
                                    CubeNode(size = Size(1f, t, t), position = Position(0f, a + 0.5f, b))
                                    CubeNode(size = Size(t, 1f, t), position = Position(a, 0.5f, b))
                                    CubeNode(size = Size(t, t, 1f), position = Position(a, b + 0.5f, 0f))
                                }
                            }
                            // A node with nothing to see, moved on every frame: a marker, a
                            // pivot, the target of a camera.
                            Node(position = Position(x = along, y = 0.5f))
                        }
                    }
                }
            }
            awaitShadows(timeoutMillis = 60_000)
            // The frame that shows it has still to reach the screen of a software GPU.
            Thread.sleep(1_500)
            val animated = screen.capture().also { comparator.saveToDisk(it, "default_look_marker_moving") }
            moving.value = false
            Thread.sleep(1_000)
            val still = screen.captureSettled()
                .also { comparator.saveToDisk(it, "default_look_marker_still") }
            val beside = floorMiddle(animated)
            val atRest = floorMiddle(still)
            assertTrue(
                "the middle of the floor keeps $beside of its light while the marker moves and " +
                    "$atRest once it stands: the object had the ellipse, not its shadow",
                kotlin.math.abs(beside - atRest) < 0.06f
            )
        }
    }

    /**
     * How much of the app's light is left in the middle of the shadow, about the screen's middle
     * column: the object turns about it. The upper quartile of a small window, so that the line
     * of a bar's shadow crossing it, or a bar in front of it, does not count.
     */
    private fun floorMiddle(shot: Bitmap): Float {
        val app = APP.toArgb()
        fun light(x: Int, y: Int): Float? {
            val pixel = shot.getPixel(x, y)
            val dim = luminance(pixel) / luminance(app).toFloat()
            val tinted = (0xFF shl 24) or
                ((app shr 16 and 0xFF) * dim).toInt().shl(16) or
                ((app shr 8 and 0xFF) * dim).toInt().shl(8) or
                ((app and 0xFF) * dim).toInt()
            return dim.takeIf { it in 0.3f..1.02f && distance(pixel, tinted) <= 6 }
        }
        val x = shot.width / 2
        val reach = shot.width / 30
        val shaded = (0 until shot.height).filter { y ->
            (x - reach..x + reach).any { column -> light(column, y)?.let { it < 0.93f } == true }
        }
        assertTrue("no shadow about the middle column", shaded.isNotEmpty())
        val y = (shaded.first() + shaded.last()) / 2
        val around = buildList {
            for (dy in -reach / 3..reach / 3) for (dx in -reach..reach) light(x + dx, y + dy)?.let { add(it) }
        }.sorted()
        assertTrue("the middle of the shadow is hidden", around.isNotEmpty())
        return around[around.size * 3 / 4]
    }

    @Test
    fun two_objects_apart_each_have_their_shadow() {
        StageScreen(dark = false).use { screen ->
            screen.shoot("default_look_two_apart_before") { loaded ->
                SceneView(
                    Modifier.fillMaxSize(),
                    onFrame = shown(loaded),
                    stage = SceneStage.Studio
                ) {
                    LaunchedEffect(Unit) { loaded.incrementAndGet() }
                    CubeNode(size = Size(0.4f), position = Position(x = -1.2f, y = 0.2f))
                    CubeNode(size = Size(0.4f), position = Position(x = 1.2f, y = 0.2f))
                }
            }
            val shot = screen.captureSettled()
                .also { comparator.saveToDisk(it, "default_look_two_apart") }
            // Under one box of the whole scene, the ground between the cubes is in shadow.
            val shaded = shadowColumns(shot)
            val first = shaded.indexOf(true)
            val last = shaded.lastIndexOf(true)
            assertTrue("no shadow", first >= 0)
            var gap = 0
            var widest = 0
            for (x in first..last) {
                gap = if (shaded[x]) 0 else gap + 1
                widest = maxOf(widest, gap)
            }
            assertTrue(
                "the shadow runs from $first to $last of ${shot.width} with no more than $widest clear",
                widest > shot.width / 10
            )
        }
    }

    @Test
    fun a_scan_given_a_size_stands_on_the_ground_with_the_rest() {
        StageScreen(dark = false).use { screen ->
            var cube: Node? = null
            var scan: Node? = null
            val first = CompletableFuture<Boolean>()
            val shot = screen.shoot("default_look_scan") { loaded ->
                val count = shown(loaded)
                SceneView(
                    Modifier.fillMaxSize(),
                    onFrame = {
                        if (!first.isDone) {
                            val scene = cube?.attachedScene
                            first.complete(
                                scene != null && scene === scan?.attachedScene &&
                                    scene === cube?.collisionSystem?.view?.scene
                            )
                        }
                        count(it)
                    },
                    stage = SceneStage.Studio
                ) {
                    LaunchedEffect(Unit) { loaded.incrementAndGet() }
                    // Held in the air on the left: the ground is under the foot of the scan.
                    CubeNode(
                        size = Size(0.4f), position = Position(x = -0.9f, y = 0.7f),
                        apply = { cube = this },
                    )
                    SplatNode(
                        splatCloud = remember { vase() },
                        scaleToUnits = 1f,
                        centerOrigin = Position(0f, -1f, 0f),
                        position = Position(x = 0.5f),
                        apply = {
                            scan = this
                            adaptiveDetail = false
                        },
                    )
                }
            }
            screen.assertPicture("default_look_scan", shot, first.getNow(false)) { cube?.collisionSystem?.view }
            val shaded = shadowColumns(shot)
            val underTheScan = (shot.width / 2 until shot.width).count { shaded[it] }
            assertTrue(
                "the scan, on the right, has a shadow on $underTheScan columns of ${shot.width}",
                underTheScan > shot.width / 10
            )
        }
    }

    /** The scan of an orange vase, narrow at its foot, 2 m high in its file. */
    private fun vase(): SplatCloud {
        val around = 40
        val rows = 60
        val count = around * rows
        val positions = FloatArray(count * 3)
        for (i in 0 until count) {
            val angle = 2 * Math.PI * (i % around) / around
            val height = i / around / (rows - 1f)
            val radius = 0.15 + 0.35 * height
            positions[3 * i] = (radius * kotlin.math.cos(angle)).toFloat()
            positions[3 * i + 1] = 2f * height
            positions[3 * i + 2] = (radius * kotlin.math.sin(angle)).toFloat()
        }
        return SplatCloud(
            count = count,
            positions = positions,
            scales = FloatArray(count * 3) { 0.03f },
            rotations = FloatArray(count * 4) { if (it % 4 == 3) 1f else 0f },
            colors = FloatArray(count * 3) { floatArrayOf(1f, 0.35f, 0.05f)[it % 3] },
            opacities = FloatArray(count) { 0.95f },
        )
    }

    @Test
    fun on_a_dark_screen_the_shadow_grounds_the_object_on_its_floor_pool() {
        StageScreen(dark = false).use { screen ->
            val app = Color(0xFF14161B)
            fun shoot(name: String, ground: Boolean) = screen.shoot(name, app) { loaded ->
                SceneView(
                    Modifier.fillMaxSize(),
                    onFrame = shown(loaded),
                    stage = SceneStage(groundShadow = ground, darkBackground = true),
                ) {
                    LaunchedEffect(Unit) { loaded.incrementAndGet() }
                    // A bar lying on the floor: the light shows around a narrow shadow. Under a
                    // wide object, or one in the air, the shadow covers nearly all of it.
                    CubeNode(size = Size(0.9f, 0.16f, 0.16f))
                }
            }
            val bare = shoot("default_look_dark_bare", ground = false)
            shoot("default_look_dark_loaded", ground = true)
            val shot = screen.captureSettled()
                .also { comparator.saveToDisk(it, "default_look_dark_grounded") }

            val floor = floorLevels(shot, bare, app.toArgb())
            assertTrue("the object moved between the two views", floor.max() < 40f)
            // Measured: 55 squares of shadow and 644 of light, and none of the one taken away.
            val shadow = floor.count { it < -2f }
            val light = floor.count { it > 2f }
            assertTrue("the shadow darkens $shadow squares of floor", shadow > 20)
            assertTrue("the light brightens $light squares of floor", light > 200)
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
            val firstDraw = AtomicInteger()
            val firstDrawAfterSwap = AtomicInteger()
            lateinit var first: Scene
            screen.shoot("default_look_scene_loaded") { loaded ->
                val engine = rememberEngine()
                first = rememberScene(engine)
                val other = rememberScene(engine)
                val scene = if (swapped.value) other else first
                val count = if (swapped.value) firstDrawAfterSwap else firstDraw
                SceneView(
                    Modifier.fillMaxSize(),
                    engine = engine,
                    scene = scene,
                    onFrame = {
                        if (loaded.get() > 0) loaded.incrementAndGet()
                        if (count.get() == 0) count.compareAndSet(0, scene.renderableCount)
                    },
                    stage = SceneStage.Studio,
                ) { Cube(loaded) }
            }
            // The first nonempty frame needs both the cube and its ground quad.
            assertEquals("first frame", 2, firstDraw.get())
            // Compare the pictures once the ellipse has given way to the cube's silhouette.
            val before = screen.captureSettled()
                .also { comparator.saveToDisk(it, "default_look_scene_first") }
            swapped.value = true
            // The swap reaches the scene on the next frame.
            Thread.sleep(1_000)
            val after = screen.captureSettled()
                .also { comparator.saveToDisk(it, "default_look_scene_other") }

            var left = 0
            InstrumentationRegistry.getInstrumentation().runOnMainSync { left = first.renderableCount }
            assertEquals("first frame after the swap", 2, firstDrawAfterSwap.get())
            assertEquals("still in the first scene", 0, left)
            assertTrue("the picture changed with the scene", StageScreen.same(before, after))
        }
    }

    @Test
    fun a_stage_taken_away_and_given_back_is_the_same() {
        StageScreen(dark = false).use { screen ->
            val staged = mutableStateOf(true)
            screen.shoot("default_look_back_loaded") { loaded ->
                SceneView(
                    Modifier.fillMaxSize(),
                    onFrame = shown(loaded),
                    // The see-through view stays: only the camera and the shadow go.
                    stage = if (staged.value) SceneStage.Studio
                    else SceneStage(groundShadow = false, framing = false),
                ) { Cube(loaded) }
            }
            val before = screen.captureSettled()
                .also { comparator.saveToDisk(it, "default_look_back_first") }
            staged.value = false
            Thread.sleep(1_000)
            val without = screen.captureWhenStill { true }
                .also { comparator.saveToDisk(it, "default_look_back_without") }
            assertFalse("the stage is still there", StageScreen.same(before, without))

            staged.value = true
            assertTrue("the shadow did not come back", awaitShadows())
            val after = screen.captureSettled()
                .also { comparator.saveToDisk(it, "default_look_back_again") }
            assertTrue("another picture once it is back", StageScreen.same(before, after))
        }
    }

    /** The camera gets its own lens back with the stage gone: asking for the fit again changes nothing. */
    @Test
    fun a_stage_taken_away_leaves_the_content_framed() {
        StageScreen(dark = false).use { screen ->
            val staged = mutableStateOf(true)
            val fit = mutableStateOf(true)
            screen.shoot("default_look_left_loaded") { loaded ->
                SceneView(
                    Modifier.fillMaxSize(),
                    onFrame = shown(loaded),
                    stage = if (staged.value) SceneStage.Studio
                    else SceneStage(groundShadow = false, framing = false),
                    autoFitContent = fit.value,
                    cameraManipulator = null,
                ) { Cube(loaded) }
            }
            staged.value = false
            Thread.sleep(1_000)
            val left = screen.captureWhenStill { true }
                .also { comparator.saveToDisk(it, "default_look_left") }
            fit.value = false
            Thread.sleep(500)
            fit.value = true
            Thread.sleep(1_000)
            val refit = screen.captureWhenStill { true }
                .also { comparator.saveToDisk(it, "default_look_left_refit") }
            assertTrue("the content kept the framing of the stage's lens", StageScreen.same(left, refit))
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
        val shaded = shadowColumns(shot)
        return (shaded.indexOf(true).takeIf { it >= 0 } ?: shot.width) to shaded.lastIndexOf(true)
    }

    /** For each column, whether the app is darkened there without changing hue: the shadow. */
    private fun shadowColumns(shot: Bitmap): BooleanArray {
        val app = APP.toArgb()
        val shaded = BooleanArray(shot.width)
        for (y in 0 until shot.height step 2) {
            for (x in 0 until shot.width) {
                val pixel = shot.getPixel(x, y)
                val dim = luminance(pixel) / luminance(app).toFloat()
                if (dim !in 0.6f..0.96f) continue
                val tinted = (0xFF shl 24) or
                    ((app shr 16 and 0xFF) * dim).toInt().shl(16) or
                    ((app shr 8 and 0xFF) * dim).toInt().shl(8) or
                    ((app and 0xFF) * dim).toInt()
                if (distance(pixel, tinted) > 6) continue
                shaded[x] = true
            }
        }
        return shaded
    }

    /**
     * Waits until every shadow is the one that stays: the silhouette is taken a quarter of a
     * second after the object's shape holds and fades in, which a slow emulator stretches past
     * two captures that look the same. False when it did not come in [timeoutMillis].
     */
    private fun awaitShadows(timeoutMillis: Long = 120_000): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (System.currentTimeMillis() < deadline) {
            if (shadowsSettled()) return true
            Thread.sleep(250)
        }
        return false
    }

    private fun shadowsSettled(): Boolean {
        var settled = false
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            settled = StageGround.live.isNotEmpty() && StageGround.live.all { it.settled }
        }
        return settled
    }

    /**
     * What the ground adds to each square of floor, in levels of 255: the shadow is below zero and
     * the light of a dark floor above. The floor is where [bare], the same view with no ground,
     * shows the [app]. The mean of a square leaves out the noise of a level or two in each pixel.
     */
    private fun floorLevels(shot: Bitmap, bare: Bitmap, app: Int): List<Float> {
        val side = 4
        val levels = ArrayList<Float>()
        for (top in 0..shot.height - side step side) for (left in 0..shot.width - side step side) {
            var sum = 0
            var isFloor = true
            for (y in top until top + side) for (x in left until left + side) {
                val empty = bare.getPixel(x, y)
                if (distance(empty, app) > 3) isFloor = false
                sum += channels(shot.getPixel(x, y)) - channels(empty)
            }
            if (isFloor) levels += sum / (3f * side * side)
        }
        return levels
    }

    private fun channels(color: Int): Int =
        (color shr 16 and 0xFF) + (color shr 8 and 0xFF) + (color and 0xFF)

    /** The picture once every shadow is the one that stays and the scene has parked. */
    private fun StageScreen.captureSettled(): Bitmap =
        captureWhenStill(timeoutMillis = 120_000) { shadowsSettled() }

    private fun StageScreen.shoot(
        name: String,
        app: Color = APP,
        scene: @Composable BoxScope.(loaded: AtomicInteger) -> Unit
    ): Bitmap {
        val loaded = AtomicInteger()
        show {
            Box(Modifier.fillMaxSize().background(app)) { scene(loaded) }
        }
        // Frames presented with the model in the scene: a software GPU takes seconds to build
        // the model's programs, and until then the view is as still as an empty one.
        return captureWhenStill(timeoutMillis = 120_000) {
            loaded.get() >= MODEL_FRAMES && drawsMoreThan(app)
        }
            .also { comparator.saveToDisk(it, name) }
    }

    /** Whether there is something on the [app]'s background: a mesh built in code loads at once. */
    private fun StageScreen.drawsMoreThan(app: Color): Boolean {
        val shot = capture()
        return (0 until shot.height step 8).any { y ->
            (0 until shot.width step 8).any { x -> distance(shot.getPixel(x, y), app.toArgb()) > 24 }
        }
    }

    /** `onFrame` counting the frames presented once the model is in the scene. */
    private fun shown(loaded: AtomicInteger): (Long) -> Unit = {
        if (loaded.get() > 0) loaded.incrementAndGet()
    }

    @Composable
    private fun io.github.sceneview.SceneScope.Cube(loaded: AtomicInteger) {
        ModelNode("unit_cube_1m.glb") {
            LaunchedEffect(parentNode) { loaded.incrementAndGet() }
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
