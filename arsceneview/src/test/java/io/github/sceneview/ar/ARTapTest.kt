package io.github.sceneview.ar

import android.hardware.display.DisplayManager
import android.os.Looper
import android.os.SystemClock
import android.view.Display
import android.view.MotionEvent
import android.view.WindowManager
import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composition
import androidx.compose.runtime.Recomposer
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.google.android.filament.Engine
import com.google.ar.core.Anchor
import com.google.ar.core.Camera
import com.google.ar.core.DepthPoint
import com.google.ar.core.Frame
import com.google.ar.core.HitResult
import com.google.ar.core.Plane
import com.google.ar.core.Point
import com.google.ar.core.Pose
import com.google.ar.core.Session
import com.google.ar.core.Trackable
import com.google.ar.core.TrackingState
import com.google.ar.core.exceptions.SessionPausedException
import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.Ray
import io.github.sceneview.ar.arcore.ARSession
import io.github.sceneview.collision.HitResult as NodeHit
import io.github.sceneview.collision.Vector3
import io.github.sceneview.gesture.GestureDetector
import io.github.sceneview.gesture.arTouchDispatcher
import io.github.sceneview.math.Position
import io.github.sceneview.node.Node
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.util.ReflectionHelpers
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(
    manifest = Config.NONE, sdk = [34],
    instrumentedPackages = ["com.google.ar.core", "com.google.android.filament"],
    shadows = [
        ARTapTest.Tracked::class,
        ARSessionResumeFailureTest.ResumeFailingSession::class,
        SessionDependencyShadows.EngineHandles::class,
        SessionDependencyShadows.EntityHandles::class,
    ],
)
class ARTapTest {
    @Implements(className = "com.google.ar.core.TrackableBase", isInAndroidSdk = false)
    class Tracked {
        @Implementation protected fun getTrackingState() = TrackingState.TRACKING
    }

    private class Floor(
        val inside: Boolean = true,
        val state: TrackingState = TrackingState.TRACKING,
    ) : Plane() {
        override fun getTrackingState() = state
        override fun isPoseInPolygon(pose: Pose) = inside
    }

    private class Hit(val surface: Trackable, val meters: Float = 1f) : HitResult() {
        var attempts = 0
        var refused = false
        val anchor = object : Anchor() {}
        override fun getTrackable() = surface
        override fun getHitPose(): Pose = Pose.makeTranslation(1f, 2f, 3f)
        override fun getDistance() = meters
        override fun createAnchor(): Anchor {
            attempts++
            if (refused) throw SessionPausedException()
            return anchor
        }
    }

    private class Room(vararg val hits: Hit) : Frame() {
        val pixels = mutableListOf<Pair<Float, Float>>()
        val rays = mutableListOf<Ray>()
        var tracking = TrackingState.TRACKING
        override fun getCamera() = object : Camera() {
            override fun getTrackingState() = tracking
        }
        override fun hitTest(x: Float, y: Float): List<HitResult> {
            pixels += x to y
            return hits.toList()
        }
        override fun hitTest(origin: FloatArray, from: Int, direction: FloatArray, start: Int): List<HitResult> {
            rays += Ray(Float3(origin[0], origin[1], origin[2]), Float3(direction[0], direction[1], direction[2]))
            return hits.toList()
        }
    }

    private val down = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 120f, 345f, 0)
    private val taps = mutableListOf<ARTap>()
    private val planes = mutableListOf<Pair<HitResult, Plane>>()

    private fun tap(frame: Frame?, hit: NodeHit? = null) {
        dispatchARTap(down, hit, frame, null, { taps += it }, { result, plane -> planes += result to plane })
    }

    @Test
    fun `one query skips depth features invalid planes and distant hits without creating anchors`() {
        val depth = DepthPoint::class.java.getDeclaredConstructor(Long::class.javaPrimitiveType, Session::class.java)
            .apply { isAccessible = true }.newInstance(0L, null)
        val point = object : Point() { override fun getTrackingState() = TrackingState.TRACKING }
        val floor = Floor()
        val target = Hit(floor)
        val room = Room(Hit(depth), Hit(point), Hit(Floor(inside = false)),
            Hit(Floor(state = TrackingState.PAUSED)), Hit(Floor(), 6f), target, Hit(Floor()))
        tap(room)

        assertEquals(listOf(120f to 345f), room.pixels)
        val tap = taps.single()
        assertNull(tap.node)
        assertSame(target, tap.planeHit)
        assertSame(floor, tap.plane)
        assertSame(target, planes.single().first)
        assertSame(floor, planes.single().second)
        assertEquals(Position(1f, 2f, 3f), tap.worldPosition)
        assertEquals(0, target.attempts)
        assertSame(target.anchor, tap.createAnchorOrNull())
        target.refused = true
        assertNull(tap.createAnchorOrNull())
    }

    @Test
    fun `a virtual node hides the floor and keeps its collision point`() {
        val engine = Engine::class.java.getDeclaredConstructor(Long::class.javaPrimitiveType, Engine.Config::class.java)
            .apply { isAccessible = true }.newInstance(1L, null)
        val node = Node(engine, 1)
        val room = Room(Hit(Floor()))
        tap(room, NodeHit(node).apply { setPoint(Vector3(4f, 5f, 6f)) })
        assertEquals(0, room.pixels.size)
        assertEquals(0, planes.size)
        assertSame(node, taps.single().node)
        assertEquals(Position(4f, 5f, 6f), taps.single().worldPosition)
        assertNull(taps.single().createAnchorOrNull())
    }

    private val gestures = GestureDetector(RuntimeEnvironment.getApplication(), null)
    private val host = object : LifecycleOwner {
        override val lifecycle = LifecycleRegistry(this).apply { currentState = Lifecycle.State.RESUMED }
    }
    private var phone: Ray? = null
    private val table = Hit(Floor())
    private val room = Room(table)
    private val session by lazy {
        val app = RuntimeEnvironment.getApplication()
        val display = app.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        val context = app.createWindowContext(display, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
        ARSession(context, onResumed = {}, onPaused = {}, onConfigChanged = { _, _ -> }).apply {
            resume()
            ReflectionHelpers.setField(this, "frame", room)
        }
    }

    private fun sendTap(model: Node? = null) {
        val dispatch = arTouchDispatcher(gestures, { listOfNotNull(model?.let(::NodeHit)) }, { _, _ -> false })
        val now = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(now, now, action, 120f, 345f, 0)
            dispatch(event)
            event.recycle()
        }
    }

    private fun confirm() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))

    private fun Composition.listen(
        tap: ((ARTap) -> Unit)? = { taps += it },
        plane: ((HitResult, Plane) -> Unit)? = { result, surface -> planes += result to surface },
    ) = setContent { ARTapEffect(gestures, host.lifecycle, { session }, { phone }, tap, plane) }

    private fun withScene(test: Composition.() -> Unit) = runTest {
        val recomposer = Recomposer(backgroundScope.coroutineContext)
        val composition = Composition(object : AbstractApplier<Unit>(Unit) {
            override fun insertTopDown(index: Int, instance: Unit) = Unit
            override fun insertBottomUp(index: Int, instance: Unit) = Unit
            override fun remove(index: Int, count: Int) = Unit
            override fun move(from: Int, to: Int, count: Int) = Unit
            override fun onClear() = Unit
        }, recomposer)
        try {
            composition.test()
        } finally {
            composition.dispose()
            recomposer.cancel()
            session.close()
        }
    }

    @Test
    fun `a hidden model lets the tap reach the table for both placement callbacks`() = withScene {
        val engine = Engine::class.java.getDeclaredConstructor(Long::class.javaPrimitiveType, Engine.Config::class.java)
            .apply { isAccessible = true }.newInstance(1L, null)
        val group = Node(engine, 1)
        val model = Node(engine, 2).apply { parent = group }
        listen()
        for (hidden in listOf(model, group)) {
            hidden.isVisible = false
            sendTap(model)
            hidden.isVisible = true
            confirm()
            assertNull(taps.last().node)
            assertSame(table, taps.last().planeHit)
            assertSame(table.anchor, taps.last().createAnchorOrNull())
        }
        assertEquals(listOf(table, table), planes.map { it.first })
        assertEquals(listOf(120f to 345f, 120f to 345f), room.pixels)
    }

    @Test
    fun `the plane is looked for where the finger pointed even if the phone moves before confirmation`() = withScene {
        val touched = Ray(Float3(0f, 1.5f, 0f), Float3(0f, -1f, -1f))
        phone = touched
        listen()
        sendTap()
        phone = Ray(Float3(0.3f, 1.4f, 0f), Float3(0.5f, -1f, -1f))
        val next = Room(table)
        ReflectionHelpers.setField(session, "frame", next)
        confirm()
        assertEquals("The ray of the touch, on the latest frame", listOf(touched), next.rays)
        assertEquals(0, next.pixels.size)
        assertEquals(0, room.rays.size)
        assertSame(table, taps.single().planeHit)
        assertSame(table, planes.single().first)

        // Without tracking the last known ray is not where the finger points.
        next.tracking = TrackingState.PAUSED
        sendTap()
        next.tracking = TrackingState.TRACKING
        confirm()
        assertEquals(1, next.rays.size)
        assertEquals(listOf(120f to 345f), next.pixels)
        sendTap()
        next.tracking = TrackingState.PAUSED
        confirm()
        assertEquals(1, next.rays.size)
        assertNull(taps.last().planeHit)
        assertEquals(2, planes.size)
    }

    @Test
    fun `each action must stay registered from finger down to confirmation`() = withScene {
        listen(plane = null)
        sendTap()
        listen()
        confirm()
        assertEquals(1, taps.size)
        assertEquals(0, planes.size)
        sendTap()
        listen(tap = null)
        listen()
        confirm()
        assertEquals(1, taps.size)
        assertEquals(1, planes.size)
        assertEquals(2, room.pixels.size)
    }

    @Test
    fun `a camera handover cancels a tap even if AR resumes before confirmation`() = withScene {
        listen()
        sendTap()
        session.pause()
        session.resume()
        confirm()
        assertEquals(0, taps.size)
        assertEquals(0, planes.size)
        session.pause()
        sendTap()
        session.resume()
        confirm()
        assertEquals(0, taps.size)
        sendTap()
        confirm()
        assertEquals(1, taps.size)
    }

    @Test
    fun `pausing inside onTap also cancels the second action`() = withScene {
        listen(tap = { session.pause() })
        sendTap()
        confirm()
        assertEquals(0, planes.size)
        session.resume()
        listen(tap = { host.lifecycle.currentState = Lifecycle.State.STARTED })
        sendTap()
        confirm()
        assertEquals(0, planes.size)
    }

    @Test
    fun `missing frame lost tracking and a miss keep screen coordinates without a plane`() {
        val paused = Room(Hit(Floor())).apply { tracking = TrackingState.PAUSED }
        tap(null)
        tap(paused)
        tap(Room())
        assertEquals(0, paused.pixels.size)
        assertEquals(0, planes.size)
        assertEquals(3, taps.size)
        for (tap in taps) {
            assertEquals(120f to 345f, tap.x to tap.y)
            assertNull(tap.worldPosition)
            assertNull(tap.plane)
            assertNull(tap.createAnchorOrNull())
        }
    }

    @Test
    fun `plane only callback has the gesture guard and does not swallow user errors`() {
        val room = Room(Hit(Floor()))
        dispatchARTap(down, null, room, null, null) { _, _ -> throw SessionPausedException() }
        assertThrows(IllegalStateException::class.java) {
            dispatchARTap(down, null, room, null, null) { _, _ -> error("app error") }
        }
    }
}
