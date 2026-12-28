package io.github.sceneview.gesture

import android.view.MotionEvent
import com.google.android.filament.Engine
import io.github.sceneview.math.Transform
import io.github.sceneview.node.Node
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Two gestures in a row, the first one robbed of its `UP`: the app consumed it in `onTouchEvent`,
 * a node took it, or a parent stole the stream without a `CANCEL`. The second `DOWN` starts a new
 * gesture all the same, in every detector.
 */
@RunWith(RobolectricTestRunner::class)
@Config(instrumentedPackages = ["com.google.android.filament"])
class AbandonedTouchStreamTest {
    private var clock = 1_000L

    private fun event(action: Int, x: Float, y: Float = 500f): MotionEvent {
        clock += 16L
        return MotionEvent.obtain(clock, clock, action, x, y, 0)
    }

    private fun twoFingers(action: Int, x: Float, y: Float): MotionEvent {
        clock += 16L
        val pointers = Array(2) { MotionEvent.PointerProperties().apply { id = it } }
        val coords = arrayOf(
            MotionEvent.PointerCoords().apply { this.x = 300f; this.y = 500f; pressure = 1f },
            MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = 1f },
        )
        return MotionEvent.obtain(clock, clock, action, 2, pointers, coords, 0, 0, 1f, 1f, 0, 0, 0, 0)
    }

    // ── Camera ───────────────────────────────────────────────────────────────────────────────────

    private val manipulator = RecordingManipulator()
    private val camera = CameraGestureDetector({ 1_000 }, manipulator).apply { orbitTouchSlop = 24f }

    private fun camera(action: Int, x: Float) = event(action, x).let {
        camera.onTouchEvent(it)
        it.recycle()
    }

    /** An orbit from x = 100 to x = 160 whose `UP` never comes. */
    private fun orbitWithoutUp() {
        camera(MotionEvent.ACTION_DOWN, 100f)
        for (x in 110..160 step 10) camera(MotionEvent.ACTION_MOVE, x.toFloat())
        assertEquals(
            listOf(
                "stopInertia", "grabBegin(124)", "grabUpdate(130)", "grabUpdate(140)",
                "grabUpdate(150)", "grabUpdate(160)",
            ),
            manipulator.calls,
        )
        manipulator.calls.clear()
    }

    @Test
    fun `the next touch does not move the camera by the distance from the abandoned orbit`() {
        orbitWithoutUp()

        camera(MotionEvent.ACTION_DOWN, 700f)
        camera(MotionEvent.ACTION_MOVE, 702f)

        // Before: [stopInertia, grabUpdate(702)], the old grab dragged 542 px by a finger that
        // moved 2.
        assertEquals(listOf("grabEnd", "stopInertia"), manipulator.calls)
    }

    @Test
    fun `the next touch orbits from where it landed`() {
        orbitWithoutUp()

        camera(MotionEvent.ACTION_DOWN, 700f)
        for (x in 710..750 step 10) camera(MotionEvent.ACTION_MOVE, x.toFloat())
        camera(MotionEvent.ACTION_UP, 750f)

        assertEquals(
            listOf(
                "grabEnd", "stopInertia", "grabBegin(724)", "grabUpdate(730)", "grabUpdate(740)",
                "grabUpdate(750)", "grabEnd",
            ),
            manipulator.calls,
        )
    }

    @Test
    fun `moves weighed by an abandoned touch do not start the orbit of the next one`() {
        camera(MotionEvent.ACTION_DOWN, 100f)
        camera(MotionEvent.ACTION_MOVE, 103f)
        manipulator.calls.clear()

        camera(MotionEvent.ACTION_DOWN, 700f)
        for (x in 702..706 step 2) camera(MotionEvent.ACTION_MOVE, x.toFloat())

        // Before: [stopInertia, grabBegin(704), grabUpdate(706)], the travel measured from the
        // previous touch.
        assertEquals(listOf("stopInertia"), manipulator.calls)
    }

    @Test
    fun `a touch whose DOWN the app kept does not move the camera from the touch before`() {
        camera(MotionEvent.ACTION_DOWN, 100f)
        camera(MotionEvent.ACTION_UP, 100f)
        manipulator.calls.clear()

        // The app took the DOWN at 700.
        camera(MotionEvent.ACTION_MOVE, 702f)
        camera(MotionEvent.ACTION_MOVE, 704f)

        assertEquals(emptyList<String>(), manipulator.calls)
    }

    @Test
    fun `a double tap after an abandoned orbit keeps its zoom`() {
        orbitWithoutUp()

        val secondDown = event(MotionEvent.ACTION_DOWN, 700f)
        camera.onDoubleTap(secondDown)
        camera.onTouchEvent(secondDown)
        secondDown.recycle()

        assertEquals(listOf("grabEnd", "stopInertia", "doubleTapZoom"), manipulator.calls)
    }

    @Test
    fun `an abandoned pinch ends before the next touch`() {
        fun pinch(action: Int, x: Float) = twoFingers(action, x, 500f).let {
            camera.onTouchEvent(it)
            it.recycle()
        }
        camera(MotionEvent.ACTION_DOWN, 300f)
        pinch(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), 400f)
        for (x in 420..500 step 20) pinch(MotionEvent.ACTION_MOVE, x.toFloat())
        assertEquals("scrollBegin", manipulator.calls.last { it != "scrollUpdate" })
        manipulator.calls.clear()

        camera(MotionEvent.ACTION_DOWN, 700f)

        assertEquals(listOf("scrollEnd", "grabEnd", "stopInertia"), manipulator.calls)
    }

    // ── Another camera takes the scene, with its manipulator ─────────────────────────────────────

    @Test
    fun `another camera takes the finger from where it is`() {
        orbitWithoutUp()

        val next = RecordingManipulator()
        camera.handOver(next)
        // Without a momentum to resume when it comes back.
        assertEquals(listOf("grabEnd", "stopInertia"), manipulator.calls)
        manipulator.calls.clear()
        camera(MotionEvent.ACTION_MOVE, 162f)
        camera(MotionEvent.ACTION_MOVE, 170f)

        // Before: [grabUpdate(162), grabUpdate(170)], from a grab it never had.
        assertEquals(emptyList<String>(), next.calls)
        for (x in 180..200 step 10) camera(MotionEvent.ACTION_MOVE, x.toFloat())
        assertEquals(listOf("grabBegin(186)", "grabUpdate(190)", "grabUpdate(200)"), next.calls)
        assertEquals(emptyList<String>(), manipulator.calls)
    }

    @Test
    fun `a manipulator released with its camera does not stop the next one`() {
        val released = object : CameraGestureDetector.CameraManipulator by manipulator {
            override fun grabEnd() = error("released")
            override fun scrollEnd() = error("released")
            override fun stopInertia() = error("released")
        }
        orbitWithoutUp()
        camera.cameraManipulator = released

        val next = RecordingManipulator()
        camera.handOver(next)
        for (x in listOf(162f, 190f, 200f)) camera(MotionEvent.ACTION_MOVE, x)

        assertEquals(listOf("grabBegin(186)", "grabUpdate(190)", "grabUpdate(200)"), next.calls)
    }

    @Test
    fun `one manipulator for both cameras keeps its gesture`() {
        orbitWithoutUp()

        camera.handOver(manipulator)
        camera(MotionEvent.ACTION_MOVE, 170f)

        assertEquals(listOf("grabUpdate(170)"), manipulator.calls)
    }

    @Test
    fun `an orbit wrapped anew on the same camera keeps its gesture`() {
        orbitWithoutUp()

        camera.cameraManipulator = object : CameraGestureDetector.CameraManipulator by manipulator {}
        camera(MotionEvent.ACTION_MOVE, 170f)

        assertEquals(listOf("grabUpdate(170)"), manipulator.calls)
    }

    @Test
    fun `a momentum ends with the manipulator it moves`() {
        orbitWithoutUp()
        camera(MotionEvent.ACTION_UP, 160f)
        manipulator.calls.clear()

        camera.handOver(null)

        assertEquals(listOf("stopInertia"), manipulator.calls)
    }

    @Test
    fun `enabling the camera midway through a drag ignores travel while disabled`() {
        orbitWithoutUp()
        camera.cameraManipulator = null
        assertEquals(listOf("grabEnd", "stopInertia"), manipulator.calls)
        camera(MotionEvent.ACTION_MOVE, 300f)
        camera(MotionEvent.ACTION_MOVE, 400f)
        camera.cameraManipulator = manipulator
        manipulator.calls.clear()
        camera(MotionEvent.ACTION_MOVE, 402f)
        camera(MotionEvent.ACTION_MOVE, 430f)
        assertEquals(listOf("grabBegin(426)", "grabUpdate(430)"), manipulator.calls)
    }

    // ── Editable nodes ───────────────────────────────────────────────────────────────────────────

    private class RecordingNode(private val label: String, private val calls: MutableList<String>) :
        Node(fakeEngine(), 1) {
        init {
            isEditable = true
        }

        override fun onMoveBegin(detector: MoveGestureDetector, e: MotionEvent): Boolean {
            calls += "$label.moveBegin"
            return true
        }

        override fun onMove(detector: MoveGestureDetector, e: MotionEvent): Boolean {
            if (calls.last() != "$label.move") calls += "$label.move"
            return true
        }

        override fun onMoveEnd(detector: MoveGestureDetector, e: MotionEvent) {
            calls += "$label.moveEnd"
        }

        override fun onRotateBegin(detector: RotateGestureDetector, e: MotionEvent): Boolean {
            calls += "$label.rotateBegin"
            return true
        }

        override fun onRotateEnd(detector: RotateGestureDetector, e: MotionEvent) {
            calls += "$label.rotateEnd"
        }
    }

    private val nodeCalls = mutableListOf<String>()
    private var target: Node? = null
    private val nodes = GestureDetector(RuntimeEnvironment.getApplication(), null).apply {
        emptySpaceEditTarget = { target }
    }

    private fun nodes(event: MotionEvent) {
        nodes.onTouchEvent(event, null)
        event.recycle()
    }

    @Test
    fun `the next drag moves the node it began on, not the one of the abandoned drag`() {
        target = RecordingNode("first", nodeCalls)
        nodes(event(MotionEvent.ACTION_DOWN, 100f))
        for (x in 120..200 step 20) nodes(event(MotionEvent.ACTION_MOVE, x.toFloat()))

        target = RecordingNode("second", nodeCalls)
        nodes(event(MotionEvent.ACTION_DOWN, 700f))
        for (x in 720..800 step 20) nodes(event(MotionEvent.ACTION_MOVE, x.toFloat()))
        clock += 500L // The finger rests before lifting: the drag ends there, without a coast.
        nodes(event(MotionEvent.ACTION_UP, 800f))

        // Before: [first.moveBegin, first.move, first.moveEnd], the first node followed the
        // second finger and the second node never moved.
        assertEquals(
            listOf(
                "first.moveBegin", "first.move", "first.moveEnd",
                "second.moveBegin", "second.move", "second.moveEnd",
            ),
            nodeCalls,
        )
    }

    @Test
    fun `a one-finger touch after an abandoned twist ends the twist`() {
        target = RecordingNode("twisted", nodeCalls)
        nodes(event(MotionEvent.ACTION_DOWN, 300f))
        nodes(
            twoFingers(
                MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                500f, 500f,
            )
        )
        for (y in 520..600 step 20) nodes(twoFingers(MotionEvent.ACTION_MOVE, 500f, y.toFloat()))
        assertEquals(listOf("twisted.rotateBegin"), nodeCalls.filter { "rotate" in it })

        // Before: "pointerIndex out of range", the open twist read the second pointer of a
        // one-finger event.
        nodes(event(MotionEvent.ACTION_DOWN, 700f))
        nodes(event(MotionEvent.ACTION_MOVE, 702f))

        assertEquals(
            listOf("twisted.rotateBegin", "twisted.rotateEnd"),
            nodeCalls.filter { "rotate" in it },
        )
    }

    private class RecordingManipulator : CameraGestureDetector.CameraManipulator {
        val calls = mutableListOf<String>()

        override fun setViewport(width: Int, height: Int) = Unit
        override fun getTransform(): Transform = Transform()
        override fun grabBegin(x: Int, y: Int, strafe: Boolean) { calls += "grabBegin($x)" }
        override fun grabUpdate(x: Int, y: Int) { calls += "grabUpdate($x)" }
        override fun grabEnd() { calls += "grabEnd" }
        override fun scrollBegin(x: Int, y: Int, separation: Float) { calls += "scrollBegin" }
        override fun scrollUpdate(x: Int, y: Int, prevSeparation: Float, currSeparation: Float) {
            calls += "scrollUpdate"
        }
        override fun scrollEnd() { calls += "scrollEnd" }
        override fun update(deltaTime: Float) = Unit
        override fun doubleTapZoom(x: Int, y: Int, zoomIn: Boolean) { calls += "doubleTapZoom" }
        override fun stopInertia() { calls += "stopInertia" }
    }

    private companion object {
        /** A JVM-only [Engine] handle: nodes need one, these tests never render. */
        fun fakeEngine(): Engine = Engine::class.java
            .getDeclaredConstructor(Long::class.javaPrimitiveType, Engine.Config::class.java)
            .apply { isAccessible = true }
            .newInstance(1L, null)
    }
}
