package io.github.sceneview.demo.ar

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.opengl.Matrix
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.util.Size
import android.view.InputDevice
import android.view.MotionEvent
import android.view.Surface
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.google.ar.core.Anchor
import com.google.ar.core.CameraConfigFilter
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import com.google.ar.core.PlaybackStatus
import com.google.ar.core.Pose
import com.google.ar.core.RecordingStatus
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.AutoPlacementNode
import io.github.sceneview.ar.AutoPlacementResult
import io.github.sceneview.ar.AutoPlacementScene
import io.github.sceneview.ar.AutoPlacementState
import io.github.sceneview.ar.PlacementPhase
import io.github.sceneview.ar.recording.ARRecorder
import io.github.sceneview.ar.rememberAutoPlacementState
import io.github.sceneview.ar.replay.withCameraResumeRefused
import io.github.sceneview.capture.SceneRecorder
import io.github.sceneview.capture.rememberSceneRecorder
import io.github.sceneview.demo.demoPackage
import io.github.sceneview.math.Position
import io.github.sceneview.node.Node
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt
import io.github.sceneview.ar.node.AnchorNode as AnchorNodeImpl

/**
 * The two things a person does in AR that a replayed recording never does: drag a placed object,
 * and record a take. And one that no demo does: give AR only a part of the page.
 * `.github/checks/ar-gestures.sh` runs it on the AR emulator bench.
 *
 * The drags run on the bundled recording. The takes run on the live camera, since ARCore refuses to
 * record while it plays a dataset back: on a phone, they film the room.
 *
 * Measure motion on ARCore's frames and log it under `ARGestures`. The pictures are for inspection
 * because the emulator can display a frame several seconds late.
 */
@RunWith(AndroidJUnit4::class)
class ARGesturesAndRecordingTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)
    private val folder = context.getExternalFilesDir("ar-gestures")!!
    private val live = LiveView()
    private lateinit var activity: ComponentActivity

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
        folder.deleteRecursively()
    }

    // ── Drag ────────────────────────────────────────────────────────────────

    @Test
    fun placedObject_followsTheFinger_andStaysWhereItIsLeft() = dragAside(ownAnchorNode = false)

    /**
     * The drag of an app's own `AnchorNode` detaches the anchor that the scene placed (#6041). In
     * the room of the recording, the level of the mattress passes between the finger and the floor.
     */
    @Test
    fun ownAnchorNode_followsTheFinger_andStaysWhereItIsLeft() = dragAside(ownAnchorNode = true)

    private var boxSize = io.github.sceneview.math.Size(0.3f, 0.3f, 0.3f)
    private val middle get() = Position(y = boxSize.y / 2f)
    private val hits = mutableListOf<Int>()

    @Test
    fun smallObject_movesEvenWhenTheFingerLeavesItBeforeSlop() {
        // An app's own anchor has no empty-space edit target to mask a missed drag.
        boxSize = TOY
        dragAside(ownAnchorNode = true)
    }

    private fun dragAside(ownAnchorNode: Boolean) {
        place(ownAnchorNode)
        if (boxSize == TOY) photo("toy-before")
        val (before, held, later, finger) =
            drag(untilAccepted = true) { it.copy(x = if (it.x > 0.5f) it.x - DRAG else it.x + DRAG) }

        if (boxSize == TOY) photo("toy-after")
        assertTrue("It moved", distance(before.position, held.position) > 0.08f)
        // The object keeps the distance to the finger that it had when the drag began: same distance
        // in the room, so a larger one in the view once the object is closer.
        val near = 0.1f + DRAG_BEGINS * before.cameraDistance / held.cameraDistance
        assertTrue("Under the finger", (held.grip - finger).getDistance() < near)
        // The toy goes from wherever the walk shows it, onto the chair too, which has depth but no plane.
        if (boxSize != TOY) assertTrue("On the floor or on real furniture, not in mid-air", held.isOnSurface)
        assertStays(held, later)
        assertSame("The dragged node is still the one drawn", before.node, later.node)
        assertNotSame("It has an anchor of its own there", before.anchor, later.anchor)
        assertEquals("Its anchor", TrackingState.TRACKING, later.anchor.trackingState)
        assertEquals(PlacementPhase.PLACED, later.phase)
    }

    @Test
    fun placedObject_draggedPastTheFloor_doesNotFlyAway() {
        place(ownAnchorNode = false)
        val (before, held, later) = drag(untilAccepted = false) { it.copy(y = 0.03f) }

        for (stand in listOf(held, later)) {
            assertEquals("On the floor", before.position.y, stand.position.y, LEVEL_M)
            // The drag's own limit is 5 m from the camera, which walks on.
            assertTrue("Within reach", stand.cameraDistance < 6f)
        }
        assertStays(held, later)
        assertEquals("Its anchor", TrackingState.TRACKING, later.anchor.trackingState)
        assertEquals(PlacementPhase.PLACED, later.phase)
    }

    /** What a "share" button saves: the room and the object in it, as a photo and as a video. */
    @Test
    fun photoAndVideo_holdTheRoomAndTheObject() {
        place(ownAnchorNode = false)
        // The camera of the recording walks on: the video has to run while the object is in view.
        val file = File(context.filesDir, "video.mp4")
        val started = onMain { sceneRecorder.startRecording(file) }
        assertTrue("It records: ${sceneRecorder.lastError}", started)
        // An emulator shows the object seconds after ARCore placed it, and a person taps once they see it.
        photo("photo")
        SystemClock.sleep(HOLD_MILLIS)
        val video = checkNotNull(onMain { sceneRecorder.stopRecording() }) { "No video: ${sceneRecorder.lastError}" }
        checkVideo(video.file)
    }

    private fun photo(name: String) {
        val deadline = SystemClock.uptimeMillis() + IMAGES_MILLIS
        do {
            SystemClock.sleep(200)
            val image = runBlocking { sceneRecorder.takePhoto() }
            val last = SystemClock.uptimeMillis() >= deadline
            try {
                if (image != null && showsTheRoomAndTheObject(name, image, last)) return
            } finally {
                image?.recycle()
            }
        } while (!last)
        throw AssertionError("No $name showed both the room and the object")
    }

    /**
     * The encoder can receive its first frame seconds after startRecording(). Seeking by the photo's
     * elapsed time can then land past the end of the MP4 over and over. Read the actual frames in
     * order, including the ones recorded after the photo, a few bitmaps at a time.
     */
    private fun checkVideo(file: File) {
        val reader = MediaMetadataRetriever()
        try {
            reader.setDataSource(file.path)
            val count = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toIntOrNull()
            check(count != null && count > 0) { "No video frames in ${file.length()} bytes" }
            val duration = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            Log.i(TAG, "Video: $count frames, $duration ms")
            val deadline = SystemClock.uptimeMillis() + PLAYBACK_MILLIS
            var next = 0
            while (next < count) {
                check(SystemClock.uptimeMillis() < deadline) { "Timed out after $next of $count video frames" }
                val frames = reader.readFrames(next, count)
                try {
                    // A decoder can return a short batch. Advance only by what it delivered.
                    for (image in frames) {
                        next++
                        if (showsTheRoomAndTheObject("video", image, last = next == count)) {
                            Log.i(TAG, "Found the room and the object in video frame $next of $count")
                            return
                        }
                    }
                } finally {
                    frames.forEach(Bitmap::recycle)
                }
            }
            throw AssertionError("None of $count video frames showed both the room and the object")
        } finally {
            reader.release()
        }
    }

    private fun MediaMetadataRetriever.readFrames(start: Int, count: Int): List<Bitmap> {
        // The bench decoder occasionally reports WOULD_BLOCK. Retry the same frame once.
        val batch = try {
            getFramesAtIndex(start, minOf(4, count - start))
        } catch (failure: IllegalStateException) {
            Log.w(TAG, "Retrying video frame ${start + 1} of $count", failure)
            emptyList()
        }
        return batch.ifEmpty { getFramesAtIndex(start, 1) }.also {
            check(it.isNotEmpty()) { "Could not decode video frame ${start + 1} of $count" }
        }
    }

    /** The box is the only thing this red in the recording, whose room is neither black nor plain. */
    private fun showsTheRoomAndTheObject(name: String, image: Bitmap, last: Boolean): Boolean {
        val pixels = IntArray(image.width * image.height)
        image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
        // Avoid allocating several lists of boxed values for every frame on the software renderer.
        var box = 0
        var sum = 0.0
        var sumSquares = 0.0
        for (pixel in pixels) {
            val color = Color(pixel)
            if (color.red > 0.25f && color.red > 3 * maxOf(color.green, color.blue)) {
                box++
            } else {
                val light = ((color.red + color.green + color.blue) / 3).toDouble()
                sum += light
                sumSquares += light * light
            }
        }
        val room = pixels.size - box
        val mean = if (room == 0) 0.0 else sum / room
        val contrast = if (room == 0) 0.0 else sqrt((sumSquares / room - mean * mean).coerceAtLeast(0.0))
        Log.i(TAG, "$name: ${image.width} x ${image.height}, box $box px, room $mean +- $contrast")
        val minimum = if (boxSize == TOY) 40 else pixels.size / 500
        val match = box > minimum && mean > 0.05 && contrast > 0.03
        if (match || last) {
            File(context.filesDir, "$name.png").outputStream().use {
                image.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        return match
    }

    // ── In a page ───────────────────────────────────────────────────────────

    /**
     * Up to Android 11, a `SurfaceView` that nothing clips erases what the window drew before it.
     * The page is compared with the same page where a black box stands for the camera.
     */
    @Test
    fun sceneInAPage_leavesThePageAroundIt() {
        val clip = bundledClip()
        var page = Rect.Zero
        fun show(scene: @Composable (Modifier) -> Unit) = onMain {
            activity.setContent {
                Column(
                    Modifier.fillMaxSize().onGloballyPositioned { page = it.boundsInWindow() }
                        .background(Color(0xFFCFE3F5)).padding(48.dp),
                ) {
                    BasicText("Drawn before the scene")
                    scene(
                        Modifier.fillMaxWidth().weight(1f).padding(vertical = 24.dp)
                            .onGloballyPositioned { viewport = it.boundsInWindow() },
                    )
                    BasicText("Drawn after the scene")
                }
            }
        }
        show { Box(it.background(Color.Black)) }
        SystemClock.sleep(3_000)
        val expected = screen()

        show { modifier ->
            ARSceneView(
                modifier = modifier,
                playbackDataset = clip,
                onSessionFailed = { live.failure = it.toString() },
                onSessionUpdated = live::onFrame,
            )
        }
        awaitImages(5, "in the page")
        // An emulator shows the camera seconds after ARCore delivered it.
        val deadline = SystemClock.uptimeMillis() + IMAGES_MILLIS
        var shot = screen()
        while (!showsTheRoom(shot) && SystemClock.uptimeMillis() < deadline) {
            SystemClock.sleep(500)
            shot = screen()
        }
        File(context.filesDir, "page.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue("The room is in the view", showsTheRoom(shot))

        val scene = viewport.inflate(1f)
        // Below the status bar, whose clock moves on.
        val top = page.top.toInt() + 32
        var sampled = 0
        var lost = 0
        for (y in top until page.bottom.toInt() step 2) for (x in page.left.toInt() until page.right.toInt() step 2) {
            if (scene.contains(Offset(x + 0.5f, y + 0.5f))) continue
            sampled++
            val seen = Color(shot.getPixel(x, y))
            val drawn = Color(expected.getPixel(x, y))
            if (maxOf(abs(seen.red - drawn.red), abs(seen.green - drawn.green), abs(seen.blue - drawn.blue)) > 0.04f) lost++
        }
        Log.i(TAG, "page: $lost of $sampled samples changed around $viewport")
        assertTrue("The page is $sampled samples", sampled > 1_000)
        assertTrue("$lost of $sampled samples of the page changed", lost * 100 <= sampled)
    }

    private fun screen(): Bitmap =
        checkNotNull(instrumentation.uiAutomation.takeScreenshot()) { "No screenshot" }
            .copy(Bitmap.Config.ARGB_8888, false)

    /** Neither black nor plain: the startup cover is gone and the camera is drawn. */
    private fun showsTheRoom(shot: Bitmap): Boolean {
        val inside = viewport.deflate(4f)
        val light = buildList {
            for (y in inside.top.toInt() until inside.bottom.toInt() step 4) {
                for (x in inside.left.toInt() until inside.right.toInt() step 4) {
                    add(Color(shot.getPixel(x, y)).run { (red + green + blue) / 3 })
                }
            }
        }
        val mean = light.average()
        return mean > 0.05 && sqrt(light.sumOf { (it - mean) * (it - mean) } / light.size) > 0.03
    }

    /** An object placed on a guessed floor comes down on the real one once the finger is gone. */
    private fun assertStays(held: Stand, later: Stand) {
        val move = later.position - held.position
        assertTrue("It stays where it was left: $move", hypot(move.x, move.z) < STILL_M && abs(move.y) < LEVEL_M)
    }

    // What the scene composed. Main thread only.
    private var sceneState: AutoPlacementState? = null
    private lateinit var sceneRecorder: SceneRecorder
    private var placed: AutoPlacementResult? = null
    private var anchorNode: AnchorNodeImpl? = null
    private var box: Node? = null
    private var isMoveRefused = false

    @Volatile private var viewport = Rect.Zero

    private class Stand(
        val position: Position,
        /** The middle of the box in the view, both axes from 0 to 1. */
        val grip: Offset,
        val cameraDistance: Float,
        val node: Node,
        val anchor: Anchor,
        val phase: PlacementPhase,
        val isOnSurface: Boolean,
    ) {
        val isInView get() = grip.x in 0.1f..0.9f && grip.y in 0.1f..0.9f
    }

    private fun standOrNull(): Stand? = onMain {
        val node = box ?: return@onMain null
        val anchor = anchorNode?.anchor ?: placed?.anchor ?: return@onMain null
        val position = node.worldPosition
        val grip = live.project(position + middle) ?: return@onMain null
        val phase = sceneState?.phase ?: return@onMain null
        Stand(position, grip, distance(position, live.camera), node, anchor, phase, live.isOnSurface(position))
    }

    private fun stand(moment: String) = checkNotNull(standOrNull()) { "$moment: nothing in front of the camera" }.also {
        Log.i(
            TAG,
            "$moment: at ${it.position}, in the view ${it.grip}, ${it.cameraDistance} m away, " +
                "anchor ${it.anchor.trackingState}, ${it.phase}, on a surface=${it.isOnSurface}, " +
                "move refused=$isMoveRefused",
        )
    }

    private fun bundledClip() = File(folder, "clip.mp4").also { clip ->
        context.assets.open("ar-recordings/bundled-pixel9-sample.mp4").use { input ->
            clip.outputStream().use { input.copyTo(it) }
        }
    }

    private fun place(ownAnchorNode: Boolean) {
        val clip = bundledClip()
        onMain { activity.setContent { PlacementUnderTest(clip, ownAnchorNode) } }
        val deadline = SystemClock.uptimeMillis() + PLACEMENT_MILLIS
        while (true) {
            val stand = standOrNull()
            if (stand != null && live.isTracking && stand.phase == PlacementPhase.PLACED &&
                stand.anchor.trackingState == TrackingState.TRACKING && stand.isInView
            ) {
                return awaitImages(2, "after the placement")
            }
            if (SystemClock.uptimeMillis() > deadline) {
                throw AssertionError("Nothing placed in view: ${live.images} images, ${live.failure}")
            }
            SystemClock.sleep(50)
        }
    }

    @Composable
    private fun PlacementUnderTest(clip: File, ownAnchorNode: Boolean) {
        val state = rememberAutoPlacementState()
        val recorder = rememberSceneRecorder()
        AutoPlacementScene(
            assetReady = true,
            modifier = Modifier.fillMaxSize().onGloballyPositioned { viewport = it.boundsInWindow() },
            state = state,
            coaching = false,
            playbackDataset = clip,
            onSessionFailed = { live.failure = it.toString() },
            onSessionUpdated = live::onFrame,
            surfaceMirrorer = recorder.surfaceMirrorer,
        ) { placement ->
            val red = remember(materialLoader) { materialLoader.createColorInstance(Color.Red) }
            // The box takes the touch, its parent does the moving.
            val handOver: Node.() -> Unit = {
                isEditable = true
                isPositionEditable = false
                isRotationEditable = false
                isScaleEditable = false
                box = this
                if (boxSize == TOY) onTouch = { event, _ ->
                    hits += event.actionMasked
                    false
                }
            }
            SideEffect {
                sceneState = state
                sceneRecorder = recorder
                placed = placement
            }
            if (ownAnchorNode) {
                key(placement.anchor) {
                    AnchorNode(
                        anchor = placement.anchor,
                        apply = {
                            isEditable = true
                            anchorNode = this
                            val surface = moveHitTest
                            moveHitTest = { frame, e -> surface(this, frame, e).also { isMoveRefused = it == null } }
                        },
                    ) {
                        CubeNode(size = boxSize, center = middle, materialInstance = red, apply = handOver)
                    }
                }
            } else {
                AutoPlacementNode(placement, state, size = boxSize, onInvalidMove = { isMoveRefused = it }) {
                    CubeNode(size = boxSize, center = middle, materialInstance = red, apply = handOver)
                }
            }
        }
    }

    private data class Drag(val before: Stand, val held: Stand, val later: Stand, val finger: Offset)

    /**
     * The finger takes the object, slides to [to], stays there five seconds, and lets go. With
     * [untilAccepted], it lets go on an image where the scene accepts the move: the phone walks on,
     * and the finger can point past the floor, where the object waits.
     */
    private fun drag(untilAccepted: Boolean, to: (Offset) -> Offset): Drag {
        var from = Offset.Zero
        var end = Offset.Zero
        var before: Stand? = null
        val deadline = SystemClock.uptimeMillis() + IMAGES_MILLIS
        while (before == null) {
            SystemClock.sleep(20)
            before = onMain {
                // A photo is a moment old, and the phone walked on: the box may have left the view.
                if (standOrNull()?.isInView != true && SystemClock.uptimeMillis() < deadline) return@onMain null
                // In one turn of the main thread: on the next image, the box is elsewhere in the view.
                stand("placed").also {
                    end = to(it.grip)
                    from = it.grip + (end - it.grip) * (DRAG_BEGINS / (end - it.grip).getDistance())
                    touch(MotionEvent.ACTION_DOWN, it.grip)
                    if (boxSize == TOY) {
                        val dx = if (end.x > it.grip.x) 30f else -30f
                        touch(MotionEvent.ACTION_MOVE, it.grip.copy(x = it.grip.x + dx / viewport.width))
                        assertEquals("Down hit the toy but 30 px already missed", listOf(MotionEvent.ACTION_DOWN), hits)
                    }
                    touch(MotionEvent.ACTION_MOVE, from)
                }
            }
        }
        for (step in 1..4) {
            awaitImages(1, "during the drag")
            touch(MotionEvent.ACTION_MOVE, from + (end - from) * (step / 4f))
        }
        // A finger at rest trembles, and each move drags the object again. Long enough for the scene
        // to take a detached anchor for one that ARCore lost.
        val release = SystemClock.uptimeMillis() + HOLD_MILLIS
        var tremble = 0.005f
        var held: Stand? = null
        while (held == null) {
            awaitImages(1, "with the finger down")
            tremble = -tremble
            held = onMain {
                touch(MotionEvent.ACTION_MOVE, end.copy(x = end.x + tremble))
                if (SystemClock.uptimeMillis() < release || untilAccepted && isMoveRefused) return@onMain null
                stand("held").also { touch(MotionEvent.ACTION_UP, end) }
            }
            check(SystemClock.uptimeMillis() < release + IMAGES_MILLIS) { "The scene refuses each move to $end" }
        }
        awaitImages(8, "once released")
        return Drag(before, held, stand("later"), end)
    }

    private fun touch(action: Int, at: Offset) =
        touchPixel(action, viewport.left + at.x * viewport.width, viewport.top + at.y * viewport.height)

    private var downTime = 0L

    /**
     * Straight to the window. Injected events wait for the main thread, which draws in software on
     * an emulator, and Android ends an app that keeps one waiting for five seconds.
     */
    private fun touchPixel(action: Int, x: Float, y: Float) = onMain {
        val now = SystemClock.uptimeMillis()
        if (action == MotionEvent.ACTION_DOWN) downTime = now
        val event = MotionEvent.obtain(downTime, now, action, x, y, 0)
        event.source = InputDevice.SOURCE_TOUCHSCREEN
        activity.dispatchTouchEvent(event)
        event.recycle()
    }

    // ── Record ──────────────────────────────────────────────────────────────

    private val recorder = ARRecorder()
    private val playback = mutableStateOf<File?>(null)
    private var stoppedAt = 0L

    @Test
    fun take_keepsTheCameraOn_andPlaysBack() = take(atAnotherSize = false)

    /** Another image size changes the camera config of the running session (#5970, #6042). */
    @Test
    fun takeAtAnotherImageSize_keepsTheCameraOn_andPlaysBack() = take(atAnotherSize = true)

    private fun take(atAnotherSize: Boolean) {
        showCamera()
        val original = imageSize()
        val file = start(if (atAnotherSize) anotherImageSize() else null)
        val size = imageSize()
        film()
        val error = stop(file)
        if (atAnotherSize && error?.contains("did not restart") == true) {
            // ARCore now and then refuses the camera of an emulator after a change of image size,
            // with no image held by anyone. The take is then judged on the way back.
            instrumentation.sendStatus(0, Bundle().apply { putString("limit", "camera refused, no image held") })
            tryAgain()
        } else {
            assertNull(error)
            awaitImages(8, "after stop()")
        }
        assertEquals("The image size of before the take", original, imageSize())
        assertEquals("The image size in the file", size, playBack(file))
    }

    /** A fatal resume failure after restoring the camera config must leave the take playable (#6109). */
    @Test
    fun takeWhoseCameraIsRefused_isKept_andTryAgainBringsTheCameraBack() {
        showCamera()
        val file = start(anotherImageSize())
        film()
        // CPU images are optional even when the camera is recording. Fail at resume
        // instead of trying to acquire an image from a frame after its callback.
        withCameraResumeRefused(checkNotNull(live.session)) {
            assertNotNull("The recorder reports the refusal", stop(file))
            assertEquals(ARRecorder.State.ERROR, onMain { recorder.state })
            tryAgain()
        }
        playBack(file)
    }

    @Test
    fun takeCutByHome_isReturned_andPlaysBack() {
        val paused = CountDownLatch(1)
        showCamera(onSessionPaused = { paused.countDown() })
        val file = start(size = null)
        film()
        val taskId = onMain { activity.taskId }
        // It returns false when the launcher takes over a second to draw. The pause below is the proof.
        device.pressHome()
        assertTrue("Home must pause the AR session", paused.await(IMAGES_MILLIS, TimeUnit.MILLISECONDS))
        assertEquals("Pause must end the native take", RecordingStatus.NONE, onMain { live.session!!.recordingStatus })
        // Bring this task back from the shell. Android throttles app-initiated switches after Home.
        device.executeShellCommand("am task focus $taskId")
        awaitImages(4, "back from the launcher")
        assertEquals("Stop must still be available", ARRecorder.State.RECORDING, onMain { recorder.state })
        assertNull(stop(file))
        awaitImages(4, "after stop()")
        playBack(file)
    }

    /** At ARCore's own default image size, the smallest: an emulator encodes 1080p too slowly. */
    private fun showCamera(onSessionPaused: ((Session) -> Unit)? = null) {
        onMain {
            activity.setContent {
                val clip = playback.value
                // ARCore binds a session to its playback source for life.
                key(clip) {
                    ARSceneView(
                        modifier = Modifier.fillMaxSize(),
                        playbackDataset = clip,
                        sessionCameraConfig = null,
                        planeRenderer = false,
                        onSessionPaused = onSessionPaused,
                        onSessionFailed = { live.failure = it.toString() },
                        onSessionUpdated = { session, frame ->
                            if (clip == null) recorder.recordFrame(session)
                            live.onFrame(session, frame)
                        },
                    )
                }
            }
        }
        awaitImages(5, "from the live camera")
    }

    private fun imageSize(): Size = onMain { live.session!!.cameraConfig.imageSize }

    private fun anotherImageSize(): Size = onMain {
        val session = live.session!!
        session.getSupportedCameraConfigs(CameraConfigFilter(session)).map { it.imageSize }
            .filter { it.width > session.cameraConfig.imageSize.width }
            .minBy { it.width * it.height }
    }

    private fun start(size: Size?): File {
        val file = File(folder, "take.mp4")
        val started = onMain { recorder.start(file, Surface.ROTATION_90, size) }
        assertTrue("start(): ${onMain { recorder.errorMessage }}", started)
        if (size != null) assertEquals("Image size of the take", size, imageSize())
        return file
    }

    private fun film() {
        val before = live.images
        val deadline = SystemClock.uptimeMillis() + IMAGES_MILLIS
        awaitImages(1, "at the start of the take")
        val firstImageAt = live.lastImageAt
        val firstTimestamp = live.timestamp
        fun progress() = "${live.images - before} images spanning ${live.lastImageAt - firstImageAt} ms " +
            "during the take (Frame.timestamp delta ${live.timestamp - firstTimestamp})"
        while (live.images - before < PLAYBACK_IMAGES || live.lastImageAt - firstImageAt < TAKE_MILLIS) {
            check(SystemClock.uptimeMillis() < deadline) {
                "Timed out with ${progress()}" + (live.failure?.let { " ($it)" } ?: "")
            }
            SystemClock.sleep(10)
        }
        Log.i(TAG, progress())
        assertEquals("While recording", ARRecorder.State.RECORDING, onMain { recorder.state })
        assertEquals("ARCore is recording", RecordingStatus.OK, onMain { live.session!!.recordingStatus })
    }

    /** Returns what the recorder complains about. */
    private fun stop(file: File): String? {
        val (result, error) = onMain { recorder.stop() to recorder.errorMessage }
        stoppedAt = SystemClock.uptimeMillis()
        Log.i(TAG, "stop() = $result, ${result?.length()} bytes, error $error")
        assertEquals("The file", file, result)
        return error
    }

    /** ARCore refused the camera: the app hears of it soon, and the built-in card brings it back. */
    private fun tryAgain() {
        val refused = live.session
        while (live.failure == null && SystemClock.uptimeMillis() - stoppedAt < IMAGES_MILLIS) SystemClock.sleep(5)
        val heard = SystemClock.uptimeMillis() - stoppedAt
        Log.i(TAG, "camera refused, ${live.failure} heard $heard ms after stop()")
        assertNotNull("The app is never told that the camera is off", live.failure)
        assertTrue("The app hears of it only $heard ms after stop()", heard < REFUSAL_MILLIS)

        val label = context.getString(io.github.sceneview.ar.R.string.sceneview_arcore_retry)
        val button = checkNotNull(device.wait(Until.findObject(By.text(label)), IMAGES_MILLIS)) { "No \"$label\"" }
        val at = button.visibleCenter
        live.failure = null
        touchPixel(MotionEvent.ACTION_DOWN, at.x.toFloat(), at.y.toFloat())
        touchPixel(MotionEvent.ACTION_UP, at.x.toFloat(), at.y.toFloat())
        awaitImages(8, "after \"$label\"", replaced = refused)
    }

    /** The file opens, and ARCore replays it to its end. Returns the image size it holds. */
    private fun playBack(file: File): Size {
        val size = MediaMetadataRetriever().run {
            try {
                setDataSource(file.path) // Throws on an MP4 whose end was never written.
                fun number(key: Int) = checkNotNull(extractMetadata(key)) { "No video in the file" }.toInt()
                Log.i(TAG, "Recorded ${extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)} ms before playback")
                Size(
                    number(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH),
                    number(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT),
                )
            } finally {
                release()
            }
        }
        val camera = live.session
        onMain { playback.value = file }
        awaitImages(PLAYBACK_IMAGES, "from the recording", replaced = camera)
        fun status() = onMain { live.session?.playbackStatus }
        val deadline = SystemClock.uptimeMillis() + PLAYBACK_MILLIS
        while (status() == PlaybackStatus.OK && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(200)
        Log.i(TAG, "${file.length()} bytes at $size, played back to ${status()} after ${live.images} images")
        assertEquals("ARCore's playback", PlaybackStatus.FINISHED, status())
        assertNull(live.failure)
        return size
    }

    // ── What the view delivers ──────────────────────────────────────────────

    /** Written on the main thread, once per AR frame. */
    private class LiveView {
        @Volatile var session: Session? = null
            private set
        @Volatile var timestamp = 0L
            private set

        /** Distinct camera images of [session]: a frozen camera repeats the last one. */
        @Volatile var images = 0
            private set
        @Volatile var lastImageAt = 0L
            private set
        @Volatile var isTracking = false
            private set
        @Volatile var failure: String? = null
        var camera = Position()
            private set
        private val viewProjection = FloatArray(16)

        fun onFrame(session: Session, frame: Frame) {
            if (session !== this.session) {
                images = 0
                timestamp = 0L
                lastImageAt = 0L
                this.session = session
            }
            isTracking = frame.camera.trackingState == TrackingState.TRACKING
            camera = frame.camera.pose.run { Position(tx(), ty(), tz()) }
            val view = FloatArray(16).also { frame.camera.getViewMatrix(it, 0) }
            val projection = FloatArray(16).also { frame.camera.getProjectionMatrix(it, 0, 0.1f, 100f) }
            Matrix.multiplyMM(viewProjection, 0, projection, 0, view, 0)
            // Camera3 on the emulator logs repeated timestamps and about a million ticks
            // per second. Use timestamps to identify images and uptime to time their arrival.
            val current = frame.timestamp
            if (current != 0L && current != timestamp) {
                timestamp = current
                lastImageAt = SystemClock.uptimeMillis()
                images++
            }
        }

        /** Within the edges of a detected plane, at its height. The floor goes on past its edges. */
        fun isOnSurface(point: Position): Boolean {
            val planes = session!!.getAllTrackables(Plane::class.java).filter {
                it.trackingState == TrackingState.TRACKING && it.subsumedBy == null &&
                    it.type == Plane.Type.HORIZONTAL_UPWARD_FACING
            }
            val floor = planes.minOfOrNull { it.centerPose.ty() } ?: return false
            return planes.any {
                val height = it.centerPose.ty()
                abs(height - point.y) < LEVEL_M && (height - floor < LEVEL_M ||
                    it.isPoseInPolygon(Pose.makeTranslation(point.x, height, point.z)))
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

    /** Fails unless [count] new camera images come, from another session than [replaced] if given. */
    private fun awaitImages(count: Int, moment: String, replaced: Session? = null) {
        val start = SystemClock.uptimeMillis()
        var first = if (replaced == null) live.images else 0
        while (replaced != null && live.session === replaced || live.images - first < count) {
            if (SystemClock.uptimeMillis() - start > IMAGES_MILLIS) {
                throw AssertionError("Fewer than $count camera images $moment in $IMAGES_MILLIS ms, ${live.failure}")
            }
            SystemClock.sleep(10)
        }
        if (count > 1) Log.i(TAG, "$count images $moment in ${SystemClock.uptimeMillis() - start} ms")
    }

    private fun <T> onMain(block: () -> T): T {
        if (Looper.myLooper() == Looper.getMainLooper()) return block()
        var result: Result<T>? = null
        instrumentation.runOnMainSync { result = runCatching(block) }
        return result!!.getOrThrow()
    }

    private companion object {
        const val TAG = "ARGestures"

        val TOY = io.github.sceneview.math.Size(0.06f, 0.06f, 0.06f)

        /** Shares of the view. `MoveGestureDetector` waits for 32 pixels before a drag begins. */
        const val DRAG = 0.25f
        const val DRAG_BEGINS = 0.1f
        const val STILL_M = 0.06f

        /** Two planes of one floor can be this far apart, and a guessed floor from the real one. */
        const val LEVEL_M = 0.15f

        const val HOLD_MILLIS = 5_000L

        // On the bench six live images arrived in 303 ms, but three at playback took 5.8 s at 720p.
        const val PLAYBACK_IMAGES = 3
        const val TAKE_MILLIS = 8_000L

        const val PLACEMENT_MILLIS = 120_000L
        const val PLAYBACK_MILLIS = 180_000L
        const val IMAGES_MILLIS = 45_000L

        /** Two seconds of attempts, the last one, and the slowness of an emulator. */
        const val REFUSAL_MILLIS = 10_000L

        fun distance(a: Position, b: Position): Float = (a - b).run { sqrt(x * x + y * y + z * z) }
    }
}
