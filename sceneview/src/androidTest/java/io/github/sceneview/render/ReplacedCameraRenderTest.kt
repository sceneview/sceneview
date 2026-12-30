package io.github.sceneview.render

import android.graphics.Bitmap
import android.view.MotionEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.filament.Engine
import dev.romainguy.kotlin.math.distance
import io.github.sceneview.SceneScope
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Size
import io.github.sceneview.node.CameraNode
import io.github.sceneview.node.Node
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberNode
import io.github.sceneview.rememberScene
import io.github.sceneview.rememberSceneCameraState
import io.github.sceneview.SceneCameraState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/** A scene that goes from a camera to another: what it shows, and what the fingers move. */
@RunWith(AndroidJUnit4::class)
class ReplacedCameraRenderTest {
    private val comparator = GoldenImageComparator()
    private var second by mutableStateOf(false)
    private lateinit var cameras: List<CameraNode>
    private lateinit var state: SceneCameraState

    /** No stage here: the default orbit goes to the camera on screen, and each camera has its own. */
    @Test
    fun a_finger_turns_the_camera_that_replaced_another() {
        StageScreen(dark = false).use { screen ->
            second = true
            val fromTheStart = screen.shoot("swap_second_from_the_start") { Orbited(it) }
            second = false
            val first = screen.shoot("swap_first") { Orbited(it) }
            second = true
            val replaced = screen.next("swap_second")
            assertTrue("not the view of a scene that starts with it", StageScreen.same(fromTheStart, replaced))
            screen.swipe()
            val turned = screen.next("swap_second_turned")
            assertFalse("the finger does not turn the camera on screen", StageScreen.same(replaced, turned))
            second = false
            assertTrue("the finger turned the other camera", StageScreen.same(first, screen.next("swap_back")))
            second = true
            assertTrue("the camera lost its orbit", StageScreen.same(turned, screen.next("swap_again")))
        }
    }

    @Test
    fun a_camera_that_replaces_another_is_fitted_moved_or_left_as_the_first_one() {
        StageScreen(dark = false).use { screen ->
            // The one manipulator of the app moves the camera on screen: the same view through both.
            val (orbit, orbitNext) = screen.swap("swap_own_orbit") { loaded, engine, camera ->
                SceneView(
                    Modifier.fillMaxSize(), engine = engine, cameraNode = camera, onFrame = shown(loaded),
                    cameraManipulator = rememberCameraManipulator(orbitRadius = 3f),
                ) { Bar(loaded) }
            }
            assertTrue("the manipulator stayed on the first camera", StageScreen.same(orbit, orbitNext))
            // Without one, the camera stands where the app placed it...
            val (still, stillNext) = screen.swap("swap_no_orbit") { loaded, engine, camera ->
                SceneView(
                    Modifier.fillMaxSize(), engine = engine, cameraNode = camera, onFrame = shown(loaded),
                    cameraManipulator = null,
                ) { Bar(loaded) }
            }
            assertFalse("the second camera was moved", StageScreen.same(still, stillNext))
            // ...unless the scene fits its camera to the content.
            val (_, fitNext) = screen.swap("swap_fit") { loaded, engine, camera ->
                SceneView(
                    Modifier.fillMaxSize(), engine = engine, cameraNode = camera, onFrame = shown(loaded),
                    cameraManipulator = null, autoFitContent = true,
                ) { Bar(loaded) }
            }
            assertFalse("the second camera was not fitted", StageScreen.same(stillNext, fitNext))
        }
    }

    /** An app that adds the example to keep its second camera still has the pictures it had. */
    @Test
    fun the_example_of_the_migration_guide_shows_what_the_scene_showed() {
        StageScreen(dark = false).use { screen ->
            val first = AtomicInteger(-1)
            val free = screen.shoot("guide_free_default") { loaded ->
                val count = shown(loaded)
                Orbited(loaded, onFrame = {
                    if (first.get() < 0) first.set(cameras[0].view?.scene?.renderableCount ?: 0)
                    count(it)
                })
            }
            screen.assertPicture("guide_free_default", free, first.get() > 0) { cameras[0].view }
            val film = screen.shoot("guide_film_alone") { loaded ->
                val engine = rememberEngine()
                SceneView(
                    Modifier.fillMaxSize(),
                    engine = engine,
                    cameraNode = rememberCameraNode(engine) { fromTheLeft() },
                    cameraManipulator = null,
                    onFrame = shown(loaded),
                ) { Bar(loaded) }
            }
            val guided = screen.shoot("guide_free") { loaded ->
                val engine = rememberEngine()
                val freeCamera = rememberCameraNode(engine)
                val filmCamera = rememberCameraNode(engine) { fromTheLeft() }
                val home = remember(freeCamera) { freeCamera.worldPosition }
                val orbit = rememberCameraManipulator(orbitHomePosition = home)
                SceneView(
                    Modifier.fillMaxSize(),
                    engine = engine,
                    cameraNode = if (second) filmCamera else freeCamera,
                    cameraManipulator = if (second) null else orbit,
                    onFrame = shown(loaded),
                ) { Bar(loaded) }
            }
            assertTrue("not the orbit it had", StageScreen.same(free, guided))
            second = true
            assertTrue("the second camera moved", StageScreen.same(film, screen.next("guide_film")))
            second = false
            assertTrue("the first one lost its view", StageScreen.same(free, screen.next("guide_free_again")))
        }
    }

    /** The finger was turning the first camera: it does not throw the second one. */
    @Test
    fun a_finger_on_the_screen_starts_anew_on_the_camera_that_arrives() {
        StageScreen(dark = false).use { screen ->
            second = true
            val fromTheStart = screen.shoot("finger_second_from_the_start") { Orbited(it) }
            second = false
            screen.shoot("finger_first") { Orbited(it) }
            val home = eye(0)
            screen.touch(MotionEvent.ACTION_DOWN, 0.3f to 0.5f)
            screen.drag(listOf(0.3f to 0.5f), dx = 0.2f)
            val left = eye(0)
            assertTrue("the finger does not turn the first camera", distance(home, left) > 0.1f)

            second = true
            Thread.sleep(1_000)
            // By two pixels of this screen: a finger that rests moves as much.
            repeat(5) { screen.touch(MotionEvent.ACTION_MOVE, 0.506f to 0.5f) }
            val arrived = screen.next("finger_second")
            assertTrue("the finger threw the camera that arrives", StageScreen.same(fromTheStart, arrived))

            val before = eye(1)
            screen.drag(listOf(0.506f to 0.5f), dx = 0.2f)
            screen.touch(MotionEvent.ACTION_UP, 0.706f to 0.5f)
            Thread.sleep(1_000)
            assertTrue("the finger does not turn the camera on screen", distance(before, eye(1)) > 0.1f)
            second = false
            Thread.sleep(1_000)
            assertEquals("the first camera moved after it left", 0f, distance(left, eye(0)), 1e-3f)
        }
    }

    /** As above on a stage, which frames the camera that arrives without waiting for the finger. */
    @Test
    fun a_stage_frames_the_camera_that_arrives_under_a_finger() {
        StageScreen(dark = false).use { screen ->
            second = true
            val fromTheStart = screen.shoot("finger_stage_from_the_start") { Orbited(it, STAGE) { focalLength = 50.0 } }
            second = false
            screen.shoot("finger_stage_first") { Orbited(it, STAGE) { focalLength = 50.0 } }
            screen.touch(MotionEvent.ACTION_DOWN, 0.3f to 0.5f)
            screen.drag(listOf(0.3f to 0.5f), dx = 0.2f)
            second = true
            val arrived = screen.next("finger_stage_second")
            screen.touch(MotionEvent.ACTION_UP, 0.5f to 0.5f)
            assertTrue("not framed until the finger lifts", StageScreen.same(fromTheStart, arrived))
        }
    }

    /**
     * An object comes with the camera: the stage frames once it has centred both, and gives the
     * camera another orbit while the finger turns the first.
     */
    @Test
    fun a_finger_that_never_rests_goes_on_to_the_orbit_of_the_stage() {
        StageScreen(dark = false).use { screen ->
            second = true
            val placed: CameraNode.() -> Unit = { focalLength = 50.0 }
            screen.shoot("moving_second_from_the_start") { Orbited(it, STAGE, joined = true, placed = placed) }
            val framed = eye(1)
            second = false
            screen.shoot("moving_first") { Orbited(it, STAGE, joined = true, placed = placed) }
            screen.touch(MotionEvent.ACTION_DOWN, 0.5f to 0.5f)
            screen.drag(listOf(0.5f to 0.5f), dx = 0.06f)
            second = true
            // To and fro by 20 pixels, so that the camera ends near where the stage put it.
            repeat(40) {
                for (x in listOf(0.54f, 0.52f, 0.5f, 0.52f, 0.54f, 0.56f)) {
                    screen.touch(MotionEvent.ACTION_MOVE, x to 0.5f)
                }
            }
            val arrived = eye(1)
            screen.next("moving_second")
            assertTrue(
                "the finger threw the camera from $framed to $arrived",
                distance(framed, arrived) < distance(framed, Position()) * 0.3f
            )
            screen.drag(listOf(0.56f to 0.5f), dx = 0.2f)
            screen.touch(MotionEvent.ACTION_UP, 0.76f to 0.5f)
            Thread.sleep(1_000)
            assertTrue("the finger does not turn the camera on screen", distance(arrived, eye(1)) > 0.1f)
        }
    }

    @Test
    fun a_camera_comes_back_as_the_person_left_it() = comesBack("back", SceneStage.None)

    @Test
    fun a_camera_comes_back_on_a_stage_as_the_person_left_it() = comesBack("back_stage", STAGE)

    private fun comesBack(name: String, stage: SceneStage) {
        StageScreen(dark = false).use { screen ->
            val home = screen.shoot("${name}_home") { Orbited(it, stage) }
            second = true
            screen.next("${name}_other_first")
            second = false
            assertTrue("a camera nobody moved has another view", StageScreen.same(home, screen.next("${name}_untouched")))

            val fingers = listOf(0.4f to 0.5f, 0.6f to 0.5f)
            val secondFinger = 1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT
            screen.touch(MotionEvent.ACTION_DOWN, fingers[0])
            screen.touch(MotionEvent.ACTION_POINTER_DOWN or secondFinger, *fingers.toTypedArray())
            repeat(15) { screen.touch(MotionEvent.ACTION_MOVE, *fingers.toTypedArray()) }
            screen.drag(fingers, dx = 0.15f, dy = 0.1f)
            screen.touch(MotionEvent.ACTION_POINTER_UP or secondFinger, 0.55f to 0.6f, 0.75f to 0.6f)
            screen.touch(MotionEvent.ACTION_UP, 0.55f to 0.6f)
            // The app cuts the object open, once the scene has framed it.
            val near = onMain { cameras[0].run { near.also { near = distance(worldPosition, Position()) - 0.15f } } }
            val panned = screen.next("${name}_panned")
            assertFalse("the fingers do not move the view", StageScreen.same(home, panned))

            second = true
            assertFalse("the other camera has the same view", StageScreen.same(panned, screen.next("${name}_other")))
            second = false
            assertTrue("the camera lost its view", StageScreen.same(panned, screen.next("${name}_back")))
            onMain {
                cameras[0].near = near
                state.recenter()
            }
            assertTrue("the camera lost its home", StageScreen.same(home, screen.next("${name}_recentered")))
        }
    }

    /** A camera of a glTF model is under the node of the model: placed, turned and scaled with it. */
    @Test
    fun a_camera_under_a_moved_node_shows_what_it_sees_from_where_it_stands() {
        StageScreen(dark = false).use { screen ->
            val carried = screen.shoot("carried_first") { loaded ->
                val engine = rememberEngine()
                val carrier = rememberNode(engine) {
                    position = Position(x = 1.2f, y = -0.4f, z = 0.5f)
                    rotation = Rotation(y = 40f)
                    scale = Scale(0.5f)
                }
                cameras = listOf(
                    rememberCameraNode(engine) { fromTheLeft() }.under(carrier),
                    rememberCameraNode(engine) { fromTheLeft() },
                    rememberCameraNode(engine) { fromTheLeft() }.under(carrier),
                )
                SceneView(
                    Modifier.fillMaxSize(),
                    engine = engine,
                    cameraNode = cameras[shownCamera],
                    onFrame = shown(loaded),
                ) { Bar(loaded) }
            }
            shownCamera = 1
            val free = screen.next("carried_free")
            assertTrue("the first camera is not where it was placed", StageScreen.same(free, carried))
            shownCamera = 2
            val next = screen.next("carried_second")
            assertTrue("the camera that arrives is not where it was placed", StageScreen.same(free, next))

            val before = eye(2)
            screen.touch(MotionEvent.ACTION_DOWN, 0.3f to 0.5f)
            screen.drag(listOf(0.3f to 0.5f), dx = 0.3f)
            screen.touch(MotionEvent.ACTION_UP, 0.6f to 0.5f)
            Thread.sleep(1_000)
            val after = eye(2)
            assertTrue("the finger does not turn it", distance(before, after) > 0.1f)
            assertEquals("not around the origin", distance(before, Position()), distance(after, Position()), 0.02f)
        }
    }

    private var shownCamera by mutableStateOf(0)

    /** Everything changes at once, and the manipulator does not start where its camera stands. */
    @Test
    fun a_camera_that_comes_with_another_scene_is_there_at_once() {
        StageScreen(dark = false).use { screen ->
            val eyes = CopyOnWriteArrayList<Position>()
            screen.shoot("scene_first") { loaded ->
                val engine = rememberEngine()
                val scenes = listOf(rememberScene(engine), rememberScene(engine))
                cameras = listOf(rememberCameraNode(engine), rememberCameraNode(engine))
                val orbits = listOf(
                    rememberCameraManipulator(orbitRadius = 3f),
                    rememberCameraManipulator(orbitHomePosition = Position(x = -2.2f, y = 1.2f, z = 2.6f)),
                )
                val shown = if (second) 1 else 0
                SceneView(
                    Modifier.fillMaxSize(),
                    engine = engine,
                    scene = scenes[shown],
                    cameraNode = cameras[shown],
                    cameraManipulator = orbits[shown],
                    onFrame = {
                        if (loaded.get() > 0) loaded.incrementAndGet()
                        if (second) eyes += cameras[1].worldPosition
                    },
                ) { Bar(loaded) }
            }
            second = true
            screen.next("scene_second")
            assertTrue("no frame with the second camera", eyes.isNotEmpty())
            val farthest = eyes.maxOf { distance(it, eyes.last()) }
            assertEquals("the camera came gliding", 0f, farthest, 1e-3f)
        }
    }

    /** The scene of an app with two cameras: the default one, and one the app placed on the left. */
    @Composable
    private fun Orbited(
        loaded: AtomicInteger,
        stage: SceneStage = SceneStage.None,
        onFrame: (Long) -> Unit = shown(loaded),
        joined: Boolean = false,
        placed: CameraNode.() -> Unit = { fromTheLeft() },
    ) {
        val engine = rememberEngine()
        cameras = listOf(rememberCameraNode(engine), rememberCameraNode(engine, placed))
        state = rememberSceneCameraState()
        SceneView(
            Modifier.fillMaxSize(),
            engine = engine,
            cameraNode = cameras[if (second) 1 else 0],
            cameraState = state,
            onFrame = onFrame,
            stage = stage,
        ) {
            Bar(loaded)
            if (joined && second) CubeNode(size = Size(0.3f), position = Position(x = 0.8f))
        }
    }

    /** No two sides of it look alike: a turn, a pan and a zoom all change the picture. */
    @Composable
    private fun SceneScope.Bar(loaded: AtomicInteger) {
        LaunchedEffect(Unit) { loaded.incrementAndGet() }
        CubeNode(size = Size(0.9f, 0.5f, 0.3f))
    }

    private fun CameraNode.fromTheLeft() {
        position = Position(x = -2.2f, y = 1.2f, z = 2.6f)
        lookAt(Position())
    }

    /** Moves this camera under [carrier] without moving it in the world. */
    @Composable
    private fun CameraNode.under(carrier: Node): CameraNode = remember(this, carrier) {
        val pose = worldTransform
        parent = carrier
        worldTransform = pose
        this
    }

    private fun eye(camera: Int): Position = onMain { cameras[camera].worldPosition }

    private fun <T : Any> onMain(read: () -> T): T {
        lateinit var value: T
        InstrumentationRegistry.getInstrumentation().runOnMainSync { value = read() }
        return value
    }

    /** What the scene shows with its first camera, then with one that stands on the left. */
    private fun StageScreen.swap(
        name: String,
        scene: @Composable (AtomicInteger, Engine, CameraNode) -> Unit,
    ): Pair<Bitmap, Bitmap> {
        second = false
        val first = shoot(name) { loaded ->
            val engine = rememberEngine()
            val cameras = listOf(rememberCameraNode(engine), rememberCameraNode(engine) { fromTheLeft() })
            scene(loaded, engine, cameras[if (second) 1 else 0])
        }
        second = true
        return first to next("${name}_second")
    }

    private fun StageScreen.shoot(name: String, scene: @Composable (loaded: AtomicInteger) -> Unit): Bitmap {
        val loaded = AtomicInteger()
        show { Box(Modifier.fillMaxSize().background(APP)) { scene(loaded) } }
        return captureWhenStill(timeoutMillis = 120_000) { loaded.get() >= 3 && drawsABar() }
            .also { comparator.saveToDisk(it, name) }
    }

    /** A software GPU takes seconds to build the material: until then the view is still, and empty. */
    private fun StageScreen.drawsABar(): Boolean {
        val shot = capture()
        val corner = shot.getPixel(4, 4)
        return (0 until shot.height step 8).any { y ->
            // On a stage the bar is 19 levels from the color of the app.
            (0 until shot.width step 8).any { x -> StageScreen.distance(shot.getPixel(x, y), corner) > 12 }
        }
    }

    /** What is on screen once a change made just before has reached it. */
    private fun StageScreen.next(name: String): Bitmap {
        Thread.sleep(1_000)
        return captureWhenStill { true }.also { comparator.saveToDisk(it, name) }
    }

    /** `onFrame` counting the frames presented once the model is in the scene. */
    private fun shown(loaded: AtomicInteger): (Long) -> Unit = {
        if (loaded.get() > 0) loaded.incrementAndGet()
    }

    private companion object {
        val APP = Color(0xFFCFE3F5)

        /** Without its shadow, which would come after two pictures that look the same. */
        val STAGE = SceneStage(groundShadow = false)
    }
}
