package io.github.sceneview.demo.ar

import android.app.ActivityManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.Image
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.opengl.Matrix
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import android.util.Size
import android.view.InputDevice
import android.view.MotionEvent
import android.view.Surface
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.google.ar.core.Anchor
import com.google.ar.core.CameraConfig
import com.google.ar.core.CameraConfigFilter
import com.google.ar.core.Frame
import com.google.ar.core.PlaybackStatus
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import com.google.ar.core.exceptions.NotYetAvailableException
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.AutoPlacementNode
import io.github.sceneview.ar.AutoPlacementResult
import io.github.sceneview.ar.AutoPlacementScene
import io.github.sceneview.ar.AutoPlacementState
import io.github.sceneview.ar.PlacementPhase
import io.github.sceneview.ar.arcore.ARSession
import io.github.sceneview.ar.recording.ARRecorder
import io.github.sceneview.ar.rememberAutoPlacementState
import io.github.sceneview.demo.demoPackage
import io.github.sceneview.math.Position
import io.github.sceneview.node.Node
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.EnumSet
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.sqrt
import io.github.sceneview.ar.node.AnchorNode as AnchorNodeImpl

/**
 * The two things a person does in AR that replaying a recording never does: drag a placed object,
 * and record a take.
 *
 * - **Drag**: on the bundled recording, a finger (touch events sent to the window) takes the placed
 *   object, holds it, and lets go. The object follows the finger and stays where it was left.
 *   Dragged past the floor, it does not fly away. Both ways of drawing the object are played: the
 *   SDK's own [AutoPlacementNode], and an `AnchorNode` of the app, whose drag detaches the anchor
 *   (#6041).
 * - **Record**: on the live camera, since ARCore refuses to record while it plays a dataset back.
 *   The camera must go on during and after the take, and the file must be complete: it opens as an
 *   MP4 and ARCore plays it to its end. Same with a take at another image size, which changes the
 *   camera config of the running session (#5970, #6042), and with a take cut by the Home button.
 *   When ARCore refuses the camera after the take, the app hears of it within seconds and "Try
 *   again" brings the picture back. None of it needs ARCore to track, which an emulator's virtual
 *   scene does not allow. That the camera comes back by itself once the app closes the image it
 *   held needs a phone: an emulator's camera stops for good as soon as an app holds one, so that
 *   test says so and is skipped there.
 *
 * Captures go to `Download/SceneView/ar-gestures/`, with a white ring where the finger is; the
 * measures go to logcat under `ARGestures`. `.claude/scripts/ar-emulator-gestures.sh` runs it all
 * on the replay bench. On a phone, run the drags alone: the takes film the room.
 */
@RunWith(AndroidJUnit4::class)
class ARGesturesAndRecordingTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)
    private lateinit var activity: ComponentActivity
    private val files = mutableListOf<File>()

    private val live = LiveView()
    private val finger = mutableStateOf<Offset?>(null)
    @Volatile private var viewport = Rect.Zero

    @Before
    fun setUp() {
        device.executeShellCommand("pm grant $demoPackage android.permission.CAMERA")
        device.wakeUp()
        device.executeShellCommand("wm dismiss-keyguard")
        activity = instrumentation.startActivitySync(
            Intent(context, ComponentActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        ) as ComponentActivity
    }

    @After
    fun tearDown() {
        onMain { activity.finish() }
        instrumentation.waitForIdleSync()
        shots.forEach { (name, picture) -> publish(name, picture) }
        files.forEach { it.delete() }
    }

    // ── Drag ────────────────────────────────────────────────────────────────

    @Test
    fun placedObject_followsTheFinger_andStaysWhereItIsLeft() =
        dragAndRelease(ownAnchorNode = false)

    @Test
    fun ownAnchorNode_followsTheFinger_andStaysWhereItIsLeft() =
        dragAndRelease(ownAnchorNode = true)

    private fun dragAndRelease(ownAnchorNode: Boolean) {
        val name = if (ownAnchorNode) "own-node" else "object"
        val placed = place(ownAnchorNode)
        val before = grab(placed, name) { if (it.x > 0.5f) Offset(-1f, 0f) else Offset(1f, 0f) }
        val from = finger.value!!
        val to = Offset(if (from.x < before.grip.x) before.grip.x - DRAG else before.grip.x + DRAG, from.y)
        slide(from, to)
        // Long enough for the scene to take the detached anchor for one that ARCore lost.
        hold(to, HOLD_MILLIS)
        holdUntilDrawn(to)
        val held = holdWhereAccepted(to, name)
        shot("$name-1-held")
        val left = hold(to, 0) { placed.stand("$name about to be released").also { release(to) } }
        awaitImages(2, "after the release")
        val released = placed.stand("$name released")
        awaitImages(8, "once released")
        val later = placed.stand("$name later")
        shot("$name-2-released")

        assertTrue("It moved ${before.position to held.position}", distance(before.position, held.position) > 0.08f)
        // The object keeps the distance to the finger that it had when the drag began: same distance
        // in the room, so a larger one on the screen once the object is closer.
        val near = NEAR_THE_FINGER + DRAG_BEGINS * before.cameraDistance / held.cameraDistance
        assertTrue("Under the finger: ${held.grip}, finger $to, $near allowed", (held.grip - to).getDistance() < near)
        assertTrue("Left where it was released", distance(left.position, released.position) < STILL_M)
        assertTrue("Still there later", distance(released.position, later.position) < STILL_M)
        assertSame("The dragged node is still the one drawn", before.node, later.node)
        assertNotSame("It has an anchor of its own there", before.anchor, later.anchor)
        assertEquals("Its anchor", TrackingState.TRACKING, later.anchorState)
        if (!ownAnchorNode) assertEquals(PlacementPhase.PLACED, later.phase)
    }

    @Test
    fun placedObject_draggedPastTheFloor_doesNotFlyAway() {
        val placed = place(ownAnchorNode = false)
        val before = grab(placed, "edge") { Offset(0f, -1f) }
        val from = finger.value!!
        val top = Offset(from.x, 0.03f)
        slide(from, top)
        hold(top, 1_000)
        holdUntilDrawn(top)
        shot("edge-1-held")
        val held = hold(top, 0) { placed.stand("edge held").also { release(top) } }
        awaitImages(8, "once released")
        val later = placed.stand("edge later")
        shot("edge-2-released")

        listOf(held, later).forEach {
            assertEquals("On the floor", before.position.y, it.position.y, STILL_M)
            assertTrue("Within reach: ${it.cameraDistance} m", it.cameraDistance < REACH_M)
        }
        assertTrue("Still there later", distance(held.position, later.position) < STILL_M)
        assertEquals("Its anchor", TrackingState.TRACKING, later.anchorState)
        assertEquals(PlacementPhase.PLACED, later.phase)
    }

    private val placed = Placed()

    /** What the scene under test composed. Main thread only. */
    private class Placed {
        var state: AutoPlacementState? = null
        var result: AutoPlacementResult? = null
        var anchorNode: AnchorNodeImpl? = null
        var box: Node? = null
        var isMoveRefused = false

        /** Turns of the scene's render loop. */
        var turns = 0
    }

    private class Stand(
        val position: Position,
        /** The middle of the box in the view, both axes from 0 to 1. */
        val grip: Offset,
        val cameraDistance: Float,
        val node: Node,
        val anchor: Anchor,
        val anchorState: TrackingState,
        val phase: PlacementPhase,
    )

    private fun Placed.standOrNull(): Stand? = onMain {
        val node = box ?: return@onMain null
        val anchor = anchorNode?.anchor ?: result?.anchor ?: return@onMain null
        val position = node.worldPosition
        val grip = live.project(position + Position(y = BOX.y / 2f)) ?: return@onMain null
        Stand(
            position, grip, distance(position, live.camera), node, anchor, anchor.trackingState,
            state?.phase ?: return@onMain null,
        )
    }

    private fun Placed.stand(moment: String): Stand {
        val stand = checkNotNull(standOrNull()) { "$moment: nothing in front of the camera" }
        Log.i(
            TAG,
            "$moment: at ${stand.position.shown()}, in the view ${stand.grip}, ${stand.cameraDistance} m away, " +
                "shown ${generateSequence(stand.node) { it.parent }.all { it.isVisible }} x${stand.node.worldScale.x}, " +
                "anchor ${stand.anchorState}, ${stand.phase}, move refused=$isMoveRefused, " +
                "camera tracking=${live.tracking}, image ${live.images}",
        )
        return stand
    }

    private fun place(ownAnchorNode: Boolean): Placed {
        val clip = deployClip()
        onMain { activity.setContent { PlacementUnderTest(clip, ownAnchorNode, placed) } }
        val deadline = SystemClock.uptimeMillis() + PLACEMENT_MILLIS
        while (SystemClock.uptimeMillis() < deadline) {
            val stand = placed.standOrNull()
            if (stand != null && live.tracking && stand.phase == PlacementPhase.PLACED &&
                stand.anchorState == TrackingState.TRACKING && stand.grip.x in GRIP_RANGE && stand.grip.y in GRIP_RANGE
            ) {
                awaitImages(2, "after the placement")
                return placed
            }
            SystemClock.sleep(50)
        }
        throw AssertionError("Nothing placed in view: ${live.images} images, ${playbackStatus()}, ${live.failure}")
    }

    @Composable
    private fun PlacementUnderTest(clip: File, ownAnchorNode: Boolean, placed: Placed) {
        val state = rememberAutoPlacementState()
        SideEffect { placed.state = state }
        Box(Modifier.fillMaxSize().onGloballyPositioned { viewport = it.boundsInWindow() }) {
            AutoPlacementScene(
                assetReady = true,
                modifier = Modifier.fillMaxSize(),
                state = state,
                coaching = false,
                playbackDataset = clip,
                onSessionFailed = { live.failure = it.toString() },
                onSessionUpdated = live::onFrame,
            ) { placement ->
                LaunchedEffect(Unit) {
                    while (true) withFrameNanos { placed.turns++ }
                }
                val red = remember(materialLoader) { materialLoader.createColorInstance(Color.Red) }
                SideEffect { placed.result = placement }
                if (ownAnchorNode) {
                    key(placement.anchor) {
                        AnchorNode(
                            anchor = placement.anchor,
                            apply = {
                                isEditable = true
                                placed.anchorNode = this
                            },
                        ) {
                            CubeNode(
                                size = BOX,
                                center = Position(y = BOX.y / 2f),
                                materialInstance = red,
                                apply = { handOverGestures(placed) },
                            )
                        }
                    }
                } else {
                    AutoPlacementNode(placement, state, size = BOX, onInvalidMove = { placed.isMoveRefused = it }) {
                        CubeNode(
                            size = BOX,
                            center = Position(y = BOX.y / 2f),
                            materialInstance = red,
                            apply = { handOverGestures(placed) },
                        )
                    }
                }
            }
            Finger()
        }
    }

    /** The box takes the touch, its parent does the moving. */
    private fun Node.handOverGestures(placed: Placed) {
        isEditable = true
        isPositionEditable = false
        isRotationEditable = false
        isScaleEditable = false
        placed.box = this
    }

    @Composable
    private fun Finger() = Canvas(Modifier.fillMaxSize()) {
        finger.value?.let {
            val centre = Offset(it.x * size.width, it.y * size.height)
            drawCircle(Color.Black, 20.dp.toPx(), centre, style = Stroke(6.dp.toPx()))
            drawCircle(Color.White, 20.dp.toPx(), centre, style = Stroke(3.dp.toPx()))
        }
    }

    // ── The finger ──────────────────────────────────────────────────────────

    private var downTime = 0L

    /**
     * The finger lands on the object and slides past the distance where a drag begins, in one turn
     * of the main thread: the camera walks, and the box is elsewhere on the next image.
     */
    private fun grab(placed: Placed, name: String, towards: (Offset) -> Offset): Stand = onMain {
        placed.stand("$name placed").also {
            downTime = SystemClock.uptimeMillis()
            touch(MotionEvent.ACTION_DOWN, it.grip)
            touch(MotionEvent.ACTION_MOVE, it.grip + towards(it.grip) * DRAG_BEGINS)
        }
    }

    /** One step per camera image: a drag hit-tests the image on screen. */
    private fun slide(from: Offset, to: Offset) = repeat(STEPS) { step ->
        awaitImages(1, "during the drag")
        touch(MotionEvent.ACTION_MOVE, from + (to - from) * ((step + 1f) / STEPS))
    }

    private fun hold(at: Offset, millis: Long) = hold(at, millis) {}

    /** The phone walks on: the finger can point past the floor, and the object then waits where it was. */
    private fun holdWhereAccepted(at: Offset, name: String): Stand {
        val deadline = SystemClock.uptimeMillis() + ACCEPTED_MILLIS
        while (true) {
            val (stand, refused) = hold(at, 0) { placed.stand("$name held") to placed.isMoveRefused }
            if (!refused) return stand
            if (SystemClock.uptimeMillis() > deadline) throw AssertionError("The scene refuses each move to $at")
        }
    }

    /** The finger stays until the screen shows what the drag did: an emulator draws seconds late. */
    private fun holdUntilDrawn(at: Offset) {
        val from = onMain { placed.turns }
        val deadline = SystemClock.uptimeMillis() + DRAWN_MILLIS
        while (onMain { placed.turns } < from + DRAWN_TURNS && SystemClock.uptimeMillis() < deadline) hold(at, 0)
    }

    /**
     * A finger at rest trembles: each move drags the object again, while the phone walks on.
     * [then] runs right after the last move, on the same image.
     */
    private fun <T> hold(at: Offset, millis: Long, then: () -> T): T {
        val end = SystemClock.uptimeMillis() + millis
        while (true) {
            awaitImages(1, "with the finger down")
            tremble = -tremble
            val last = SystemClock.uptimeMillis() >= end
            onMain {
                touch(MotionEvent.ACTION_MOVE, at.copy(x = at.x + tremble))
                if (last) then() else null
            }?.let { return it }
        }
    }

    private var tremble = 0.005f

    private fun release(at: Offset) = onMain {
        touch(MotionEvent.ACTION_UP, at)
        finger.value = null
    }

    /**
     * Straight to the window. Injected events wait for the main thread, which draws in software on
     * an emulator, and Android ends an app that keeps one waiting for five seconds.
     */
    private fun touch(action: Int, at: Offset) = onMain {
        val x = viewport.left + at.x * viewport.width
        val y = viewport.top + at.y * viewport.height
        val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x, y, 0)
        event.source = InputDevice.SOURCE_TOUCHSCREEN
        activity.dispatchTouchEvent(event)
        event.recycle()
        finger.value = at
    }

    // ── Record ──────────────────────────────────────────────────────────────

    private val recorder = ARRecorder()
    private val playback = mutableStateOf<File?>(null)

    @Test
    fun take_keepsTheCameraOn_andPlaysBack() {
        showCamera()
        val file = take("take", size = null)
        playBack("take", file)
    }

    @Test
    fun takeAtAnotherImageSize_keepsTheCameraOn_andPlaysBack() {
        showCamera()
        val size = anotherImageSize()
        val file = take("resized", size)
        assertEquals("Image size in the file", size, playBack("resized", file))
    }

    @Test
    fun takeAtAnotherImageSize_stoppedWithAnImageHeld_givesTheCameraBack() {
        showCamera()
        val size = anotherImageSize()
        val original = onMain { live.imageSize }
        // The camera of an emulator stops for good once the app has held one image, without any recorder.
        val control = holdAnImage()
        SystemClock.sleep(1_000)
        val before = live.images
        onMain { control.close() }
        SystemClock.sleep(10_000)
        Log.i(TAG, "held: ${live.images - before} images in 10 s once an image was held, before any take")
        assumeTrue("This camera does not survive a held image, recorder or not", live.images - before >= 30)

        val file = start("held", size)
        awaitImages(6, "during the take")
        val image = holdAnImage()
        val result = onMain { recorder.stop() }
        Log.i(TAG, "held: stop() with an image held: $result, error ${onMain { recorder.errorMessage }}")
        val atStop = live.images
        SystemClock.sleep(3_000)
        Log.i(TAG, "held: ${live.images - atStop} images while the app holds one")
        onMain { image.close() }
        awaitImages(8, "once the held image is closed")
        shot("held-camera-back")
        assertEquals("The file", file, result)
        assertEquals("The image size of before the take", original, onMain { live.imageSize })
        playBack("held", file)
    }

    /** The image stays open, so ARCore refuses the camera each time. */
    @Test
    fun takeWhoseCameraIsRefused_isKept_andTryAgainBringsTheCameraBack() {
        showCamera()
        val size = anotherImageSize()
        val file = start("refused", size)
        film()
        val image = holdAnImage()
        val result = stop("refused")
        assertEquals("The file", file, result)
        assertNotNull("The recorder says so", onMain { recorder.errorMessage })
        tryAgain("refused")
        onMain { image.close() }
        assertEquals("Image size in the file", size, playBack("refused", file))
    }

    @Test
    fun takeCutByHome_isReturned_andPlaysBack() {
        showCamera()
        val file = start("home", size = null)
        awaitImages(6, "during the take")
        leaveAndComeBack()
        assertEquals("The file", file, onMain { recorder.stop() })
        awaitImages(4, "after stop()")
        shot("home-camera-back")
        playBack("home", file)
    }

    private fun leaveAndComeBack() {
        device.pressHome()
        SystemClock.sleep(AWAY_MILLIS)
        val away = live.images
        val deadline = SystemClock.uptimeMillis() + IMAGES_MILLIS
        while (live.images == away && SystemClock.uptimeMillis() < deadline) {
            onMain { context.getSystemService(ActivityManager::class.java).appTasks.first().moveToFront() }
            SystemClock.sleep(1_000)
        }
        awaitImages(4, "back from the launcher")
    }

    /**
     * The live camera, at ARCore's own default image size: the smallest one. An emulator encodes
     * 1080p too slowly, and ARCore then gives the take up after five seconds (`IO_ERROR`).
     */
    private fun showCamera() {
        onMain {
            activity.setContent {
                val clip = playback.value
                Box(Modifier.fillMaxSize().onGloballyPositioned { viewport = it.boundsInWindow() }) {
                    // ARCore binds a session to its playback source for life.
                    key(clip) {
                        ARSceneView(
                            modifier = Modifier.fillMaxSize(),
                            playbackDataset = clip,
                            sessionCameraConfig = null,
                            planeRenderer = false,
                            onSessionFailed = { live.failure = it.toString() },
                            onSessionUpdated = { session, frame ->
                                if (clip == null) recorder.recordFrame(session)
                                live.onFrame(session, frame)
                            },
                        )
                    }
                }
            }
        }
        awaitImages(5, "from the live camera")
        Log.i(TAG, "live camera: ${onMain { live.session?.cameraConfig?.shown() }}")
    }

    /** An image size this camera also offers, or a skipped test. */
    private fun anotherImageSize(): Size {
        val (current, sizes) = onMain {
            val session = checkNotNull(live.session)
            val current = session.cameraConfig
            val filter = CameraConfigFilter(session)
                .setFacingDirection(current.facingDirection)
                .setTargetFps(EnumSet.of(CameraConfig.TargetFps.TARGET_FPS_30))
            val all = session.getSupportedCameraConfigs(filter)
            Log.i(TAG, "camera configs: ${all.joinToString { it.shown() }}")
            current.imageSize to all.map { it.imageSize }.filter { it != current.imageSize }
        }
        assumeTrue("ARCore offers a single image size on this camera", sizes.isNotEmpty())
        return sizes.filter { it.width > current.width }.minByOrNull { it.width * it.height } ?: sizes.first()
    }

    private fun start(name: String, size: Size?): File {
        val file = File(context.getExternalFilesDir("ar-recordings"), "gestures-$name.mp4").also { files += it }
        file.delete()
        val started = onMain { recorder.start(file, Surface.ROTATION_90, size) }
        Log.i(TAG, "$name: start = $started ${onMain { recorder.errorMessage }}, ${onMain { live.session?.cameraConfig?.shown() }}")
        assertTrue("start(): ${onMain { recorder.errorMessage }}", started)
        if (size != null) assertEquals("Image size of the take", size, onMain { live.imageSize })
        return file
    }

    private fun take(name: String, size: Size?): File {
        val original = onMain { live.imageSize }
        val file = start(name, size)
        film()
        shot("$name-1-recording")
        assertEquals("While recording", ARRecorder.State.RECORDING, onMain { recorder.state })
        val result = stop(name)
        assertEquals("The file", file, result)
        // ARCore now and then refuses the camera of an emulator after a change of image size, with
        // no image held by anyone here. The take is then judged on the way back.
        val refused = size != null && onMain { recorder.errorMessage }?.contains("did not restart") == true
        if (refused) {
            Log.w(TAG, "limit: ARCore refused the camera after the take, with no image held")
            tryAgain(name)
        } else {
            awaitImages(8, "after stop()")
            assertNull(onMain { recorder.errorMessage })
            assertEquals(ARRecorder.State.IDLE, onMain { recorder.state })
        }
        shot("$name-2-stopped")
        assertEquals("The image size of before the take", original, onMain { live.imageSize })
        return file
    }

    private fun film() {
        val until = SystemClock.uptimeMillis() + TAKE_MILLIS
        awaitImages(6, "during the take")
        while (SystemClock.uptimeMillis() < until) awaitImages(1, "during the take")
    }

    private var stoppedAt = 0L

    private fun stop(name: String): File? {
        val start = SystemClock.uptimeMillis()
        val result = onMain { recorder.stop() }
        stoppedAt = SystemClock.uptimeMillis()
        Log.i(
            TAG,
            "$name: stop() = $result in ${stoppedAt - start} ms, ${result?.length()} bytes, " +
                "error ${onMain { recorder.errorMessage }}",
        )
        return result
    }

    /** ARCore refused the camera: the app hears of it soon, and the built-in card brings it back. */
    private fun tryAgain(name: String) {
        val refused = live.session
        val main = Handler(Looper.getMainLooper())
        var longest = 0L
        while (live.failure == null && SystemClock.uptimeMillis() - stoppedAt < IMAGES_MILLIS) {
            val asked = SystemClock.uptimeMillis()
            val answered = CountDownLatch(1)
            main.post(answered::countDown)
            answered.await(IMAGES_MILLIS, TimeUnit.MILLISECONDS)
            longest = maxOf(longest, SystemClock.uptimeMillis() - asked)
            SystemClock.sleep(5)
        }
        val heard = SystemClock.uptimeMillis() - stoppedAt
        Log.i(TAG, "$name: camera refused, ${live.failure} heard $heard ms after stop(), main thread busy up to $longest ms")
        assertNotNull("The app is never told that the camera is off", live.failure)
        assertTrue("The app hears of it $heard ms after stop()", heard < REFUSAL_MILLIS)

        val label = context.getString(io.github.sceneview.ar.R.string.sceneview_arcore_retry)
        val button = checkNotNull(device.wait(Until.findObject(By.text(label)), IMAGES_MILLIS)) { "No \"$label\"" }
        shot("$name-refused")
        val at = button.visibleCenter
        live.failure = null
        onMain {
            downTime = SystemClock.uptimeMillis()
            for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                val now = SystemClock.uptimeMillis()
                val event = MotionEvent.obtain(downTime, now, action, at.x.toFloat(), at.y.toFloat(), 0)
                event.source = InputDevice.SOURCE_TOUCHSCREEN
                activity.dispatchTouchEvent(event)
                event.recycle()
            }
        }
        awaitImages(8, "after \"$label\"") { live.session !== refused }
        shot("$name-back")
    }

    private fun holdAnImage(): Image {
        val deadline = SystemClock.uptimeMillis() + IMAGES_MILLIS
        while (SystemClock.uptimeMillis() < deadline) {
            onMain {
                try {
                    live.session?.frame?.acquireCameraImage()
                } catch (_: NotYetAvailableException) {
                    null
                }
            }?.let { return it }
            SystemClock.sleep(50)
        }
        throw AssertionError("No camera image to hold")
    }

    /** The file opens, and ARCore replays it to its end. Returns the image size it holds. */
    private fun playBack(name: String, file: File): Size {
        assertTrue("$name is empty", file.length() > 0)
        val tracks = MediaExtractor().run {
            try {
                setDataSource(file.path) // Throws on an MP4 whose end was never written.
                List(trackCount) { getTrackFormat(it).getString(MediaFormat.KEY_MIME) }
            } finally {
                release()
            }
        }
        val size: Size
        val seconds: Float
        MediaMetadataRetriever().run {
            try {
                setDataSource(file.path)
                fun number(key: Int) = checkNotNull(extractMetadata(key)).toInt()
                size = Size(
                    number(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH),
                    number(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT),
                )
                seconds = number(MediaMetadataRetriever.METADATA_KEY_DURATION) / 1000f
                getFrameAtTime((seconds * 500_000L).toLong())?.let { shots += "$name-3-in-the-file" to it }
            } finally {
                release()
            }
        }
        Log.i(TAG, "$name: ${file.length()} bytes, $seconds s, $size, tracks $tracks")
        assertTrue("A video track: $tracks", tracks.any { it?.startsWith("video/") == true })

        val camera = live.session
        onMain { playback.value = file }
        awaitImages(3, "from the recording") { live.session !== camera }
        assertNotSame("A session of its own", camera, live.session)
        val deadline = SystemClock.uptimeMillis() + PLAYBACK_MILLIS
        var seen = false
        while (playbackStatus() == PlaybackStatus.OK && SystemClock.uptimeMillis() < deadline) {
            if (!seen && live.images >= 10) shot("$name-4-played-back").also { seen = true }
            SystemClock.sleep(200)
        }
        Log.i(TAG, "$name: played back to ${playbackStatus()} after ${live.images} images")
        assertEquals("ARCore's playback", PlaybackStatus.FINISHED, playbackStatus())
        assertNull(live.failure)
        return size
    }

    private fun playbackStatus(): PlaybackStatus? = onMain { live.session?.playbackStatus }

    private fun CameraConfig.shown() = "$imageSize texture $textureSize $fpsRange $facingDirection camera $cameraId"

    // ── What the view delivers ──────────────────────────────────────────────

    /** Written on the main thread, once per AR frame. */
    private class LiveView {
        @Volatile var session: ARSession? = null
            private set

        /** Distinct camera images of [session]: a frozen camera repeats the last one. */
        @Volatile var images = 0
            private set
        @Volatile var tracking = false
            private set
        @Volatile var failure: String? = null
        var camera = Position()
            private set
        val imageSize: Size? get() = session?.cameraConfig?.imageSize
        private var timestamp = 0L
        private val view = FloatArray(16)
        private val projection = FloatArray(16)
        private val viewProjection = FloatArray(16)

        fun onFrame(session: Session, frame: Frame) {
            if (session !== this.session) {
                images = 0
                timestamp = 0L
                this.session = session as ARSession
            }
            tracking = frame.camera.trackingState == TrackingState.TRACKING
            frame.camera.getViewMatrix(view, 0)
            frame.camera.getProjectionMatrix(projection, 0, 0.1f, 100f)
            Matrix.multiplyMM(viewProjection, 0, projection, 0, view, 0)
            camera = frame.camera.pose.run { Position(tx(), ty(), tz()) }
            if (frame.timestamp != 0L && frame.timestamp != timestamp) {
                timestamp = frame.timestamp
                images++
            }
        }

        /** Where [point] shows in the view, both axes from 0 to 1; `null` behind the camera. */
        fun project(point: Position): Offset? {
            val clip = FloatArray(4)
            Matrix.multiplyMV(clip, 0, viewProjection, 0, floatArrayOf(point.x, point.y, point.z, 1f), 0)
            if (clip[3] <= 0f) return null
            return Offset((clip[0] / clip[3] + 1f) / 2f, (1f - clip[1] / clip[3]) / 2f)
        }
    }

    /** Fails unless [count] new camera images come: a camera that stays on delivers them. */
    private fun awaitImages(count: Int, moment: String, ready: () -> Boolean = { true }) {
        val start = SystemClock.uptimeMillis()
        while (!ready()) {
            check(SystemClock.uptimeMillis() - start < IMAGES_MILLIS) { "No new session $moment: ${live.failure}" }
            SystemClock.sleep(20)
        }
        val first = live.images
        while (live.images - first < count) {
            if (SystemClock.uptimeMillis() - start > IMAGES_MILLIS) {
                throw AssertionError(
                    "${live.images - first} camera images of $count $moment in $IMAGES_MILLIS ms, " +
                        "playback ${playbackStatus()}, ${live.failure}",
                )
            }
            SystemClock.sleep(10)
        }
        if (count > 1) Log.i(TAG, "$count images $moment in ${SystemClock.uptimeMillis() - start} ms")
    }

    private fun deployClip(): File {
        val target = File(context.getExternalFilesDir("ar-recordings"), "gestures.mp4").also { files += it }
        context.assets.open("ar-recordings/$BUNDLED_RECORDING").use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
        return target
    }

    private val shots = mutableListOf<Pair<String, Bitmap>>()

    /** What the screen shows now. Written at the end: a file takes longer than the gesture. */
    private fun shot(name: String) {
        instrumentation.uiAutomation.takeScreenshot()?.let { shots += name to it }
    }

    private fun publish(name: String, picture: Bitmap) {
        val resolver = context.contentResolver
        val uri = resolver.insert(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, "$name.png")
                put(MediaStore.Downloads.MIME_TYPE, "image/png")
                put(MediaStore.Downloads.RELATIVE_PATH, "Download/SceneView/ar-gestures/")
            },
        )
        assertNotNull(uri)
        resolver.openOutputStream(uri!!)?.use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun <T> onMain(block: () -> T): T {
        if (Looper.myLooper() == Looper.getMainLooper()) return block()
        var result: Result<T>? = null
        instrumentation.runOnMainSync { result = runCatching(block) }
        return result!!.getOrThrow()
    }

    private companion object {
        const val TAG = "ARGestures"
        const val BUNDLED_RECORDING = "bundled-pixel9-sample.mp4"

        /** Wide enough on a small screen for the finger to be still on it when the drag begins. */
        val BOX = io.github.sceneview.math.Size(0.3f, 0.3f, 0.3f)
        val GRIP_RANGE = 0.1f..0.9f

        const val DRAG = 0.25f
        const val STEPS = 4

        /** Share of the view's width. `MoveGestureDetector` waits for 32 pixels. */
        const val DRAG_BEGINS = 0.1f

        const val HOLD_MILLIS = 5_000L

        /** More than an emulator's screen buffers: the last ones drawn are not on it yet. */
        const val DRAWN_TURNS = 8
        const val DRAWN_MILLIS = 20_000L
        const val ACCEPTED_MILLIS = 15_000L

        /** Share of the view between the object and the finger that moves it, besides [DRAG_BEGINS]. */
        const val NEAR_THE_FINGER = 0.1f
        const val STILL_M = 0.06f

        /** The drag's own limit is 5 m from the camera, which walks on. */
        const val REACH_M = 6f

        const val PLACEMENT_MILLIS = 120_000L
        const val IMAGES_MILLIS = 45_000L
        const val TAKE_MILLIS = 15_000L

        /** Android refuses to bring an app back within five seconds of the Home button. */
        const val AWAY_MILLIS = 6_000L
        const val PLAYBACK_MILLIS = 180_000L

        /** Two seconds of attempts, the last one, and the slowness of an emulator. */
        const val REFUSAL_MILLIS = 10_000L

        fun distance(a: Position, b: Position): Float {
            val d = a - b
            return sqrt(d.x * d.x + d.y * d.y + d.z * d.z)
        }

        fun Position.shown() = "(%.3f, %.3f, %.3f)".format(x, y, z)
    }
}
