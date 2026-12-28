package io.github.sceneview.ar

import android.view.MotionEvent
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
import io.github.sceneview.collision.HitResult as NodeHit
import io.github.sceneview.collision.Vector3
import io.github.sceneview.math.Position
import io.github.sceneview.node.Node
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

@RunWith(RobolectricTestRunner::class)
@Config(
    manifest = Config.NONE, sdk = [34],
    instrumentedPackages = ["com.google.ar.core", "com.google.android.filament"],
    shadows = [
        ARTapTest.Tracked::class,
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
        var tracking = TrackingState.TRACKING
        override fun getCamera() = object : Camera() {
            override fun getTrackingState() = tracking
        }
        override fun hitTest(x: Float, y: Float): List<HitResult> {
            pixels += x to y
            return hits.toList()
        }
    }

    private val down = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 120f, 345f, 0)
    private val taps = mutableListOf<ARTap>()
    private val planes = mutableListOf<Pair<HitResult, Plane>>()

    private fun tap(frame: Frame?, hit: NodeHit? = null) {
        dispatchARTap(down, hit, frame, { taps += it }, { result, plane -> planes += result to plane })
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
        dispatchARTap(down, null, room, null) { _, _ -> throw SessionPausedException() }
        assertThrows(IllegalStateException::class.java) {
            dispatchARTap(down, null, room, null) { _, _ -> error("app error") }
        }
    }
}
