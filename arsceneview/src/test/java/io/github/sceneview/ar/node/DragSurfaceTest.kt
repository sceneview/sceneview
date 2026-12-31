package io.github.sceneview.ar.node

import com.google.ar.core.DepthPoint
import com.google.ar.core.HitResult
import com.google.ar.core.Plane
import com.google.ar.core.Point
import com.google.ar.core.Pose
import com.google.ar.core.Session
import com.google.ar.core.Trackable
import com.google.ar.core.TrackingState
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import java.nio.FloatBuffer
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Where a drag puts a node, in a bedroom: the finger is on the floor, and ARCore answers with the
 * level of the mattress first. Heights and distances come from the replay bench.
 */
@RunWith(RobolectricTestRunner::class)
@Config(
    manifest = Config.NONE, sdk = [34], instrumentedPackages = ["com.google.ar.core"],
    shadows = [DragSurfaceTest.Tracked::class],
)
class DragSurfaceTest {

    /** A `DepthPoint` cannot be subclassed: it asks this native call for its state. */
    @Implements(className = "com.google.ar.core.TrackableBase", isInAndroidSdk = false)
    class Tracked {
        @Implementation protected fun getTrackingState(): TrackingState = TrackingState.TRACKING
    }

    /** A detected plane, one meter around its center. */
    private class Patch(val center: Pose, private val kind: Plane.Type) : Plane() {
        var isTracked = true
        var parent: Plane? = null
        override fun getTrackingState() = if (isTracked) TrackingState.TRACKING else TrackingState.PAUSED
        override fun getSubsumedBy() = parent
        override fun getType() = kind
        override fun getCenterPose() = center
        override fun getPolygon(): FloatBuffer = FloatBuffer.wrap(floatArrayOf(-1f, -1f, 1f, -1f, 1f, 1f, -1f, 1f))
        override fun isPoseInPolygon(pose: Pose) =
            center.inverse().transformPoint(pose.translation).let { abs(it[0]) <= 1f && abs(it[2]) <= 1f }
    }

    private fun level(y: Float, x: Float = 0f) =
        Patch(Pose.makeTranslation(x, y, 0f), Plane.Type.HORIZONTAL_UPWARD_FACING)

    private class Hit(private val on: Trackable, private val pose: Pose, private val meters: Float) : HitResult() {
        override fun getTrackable() = on
        override fun getHitPose() = pose
        override fun getDistance() = meters
    }

    private fun Patch.hit(x: Float, meters: Float) = Hit(this, Pose.makeTranslation(x, center.ty(), 0f), meters)

    private fun pointHit(y: Float, meters: Float, x: Float = 0f) = Hit(
        object : Point() {
            override fun getTrackingState() = TrackingState.TRACKING
        },
        Pose.makeTranslation(x, y, 0f), meters,
    )

    private fun depthHit(pose: Pose, meters: Float) = Hit(
        DepthPoint::class.java.getDeclaredConstructor(Long::class.javaPrimitiveType, Session::class.java)
            .apply { isAccessible = true }.newInstance(0L, null),
        pose, meters,
    )

    private fun depthHit(x: Float, y: Float, meters: Float) = depthHit(Pose.makeTranslation(x, y, 0f), meters)

    private val floor = level(-1.26f)
    private val bed = level(-0.70f, x = -3f)
    private val onFloor = Pose.makeTranslation(0.5f, -1.23f, 0f)

    private fun drag(vararg hits: HitResult, from: Pose = onFloor, planes: List<Plane> = listOf(bed, floor)) =
        dragSurface(hits.toList(), from, cameraY = 0f) { planes }

    @Test
    fun `an object on the floor passes under the level of the bed`() {
        val target = floor.hit(0f, 1.45f)
        assertSame(target, drag(bed.hit(0f, 0.77f), pointHit(-1.19f, 1.37f), target))
    }

    @Test
    fun `an object goes up on the bed and comes down again`() {
        val mattress = bed.hit(-3f, 0.77f)
        assertSame(mattress, drag(mattress, floor.hit(-3f, 1.45f)))
        val target = floor.hit(0f, 1.45f)
        assertSame(target, drag(bed.hit(0f, 0.77f), target, from = Pose.makeTranslation(-3f, -0.70f, 0f)))
    }

    @Test
    fun `the floor goes on past its edges, as far as five meters`() {
        val target = floor.hit(2f, 1.45f)
        assertSame(target, drag(bed.hit(2f, 0.77f), pointHit(-1.19f, 1.37f), target))
        assertNull(drag(bed.hit(6f, 3f), floor.hit(6f, 5.2f)))
    }

    @Test
    fun `on a table larger than its detected part, the object follows what ARCore sees of it`() {
        val onTable = Pose.makeTranslation(-3f, -0.70f, 0f)
        for (seen in listOf(depthHit(-1.5f, -0.66f, 0.8f), pointHit(-0.75f, 0.8f, x = -1.5f))) {
            assertSame(seen, drag(bed.hit(-1.5f, 0.77f), seen, from = onTable))
        }
        // The same crouched next to an object on the floor, where the floor could be a table.
        val seen = depthHit(1.5f, -1.24f, 0.9f)
        val crouched = dragSurface(listOf(floor.hit(1.5f, 0.88f), seen), onFloor, cameraY = -0.6f) { listOf(floor) }
        assertSame(seen, crouched)
    }

    @Test
    fun `the wall is no part of the table that stands against it`() {
        val onTable = Pose.makeTranslation(-3f, -0.70f, 0f)
        val half = sqrt(0.5f)
        val behind = depthHit(Pose(floatArrayOf(-1.8f, -0.62f, 0f), floatArrayOf(half, 0f, 0f, half)), 1f)
        assertNull(drag(bed.hit(-1.8f, 0.9f), behind, from = onTable))
        // Across the room, points have the height of the table too.
        assertNull(drag(bed.hit(0f, 2f), pointHit(-0.72f, 3f, x = 1f), from = onTable))
    }

    @Test
    fun `an object does not go under a bed that only the depth shows`() {
        val mattress = depthHit(0f, -0.72f, 0.8f)
        assertSame(mattress, drag(mattress, floor.hit(0f, 1.45f), planes = listOf(floor)))
        // Nor past the edges of the floor.
        val further = depthHit(2f, -0.72f, 0.8f)
        assertSame(further, drag(further, floor.hit(2f, 1.45f), planes = listOf(floor)))
    }

    @Test
    fun `depth a little above a plane is that plane`() {
        val target = floor.hit(0f, 1.45f)
        assertSame(target, drag(depthHit(0f, -1.14f, 1.3f), target))
        assertSame(target, drag(bed.hit(0f, 0.77f), depthHit(0f, -1.20f, 1.4f), target))
    }

    @Test
    fun `past the edge of a table, the object waits`() {
        val onBed = Pose.makeTranslation(-3f, -0.70f, 0f)
        assertNull(drag(bed.hit(0f, 0.77f), pointHit(-1.19f, 1.37f), floor.hit(2f, 1.45f), from = onBed))
        assertNull(drag(bed.hit(0f, 0.77f), depthHit(0f, -1.25f, 1.44f), floor.hit(2f, 1.45f), from = onBed))
        // The same for the only plane there is, too close to the camera for a floor.
        assertNull(drag(bed.hit(0f, 0.77f), from = onBed, planes = listOf(bed)))
    }

    @Test
    fun `a merged or paused plane holds nothing`() {
        val target = floor.hit(0f, 1.45f)
        val merged = level(-1.0f).apply { parent = floor }
        val paused = level(-0.9f).apply { isTracked = false }
        assertSame(target, drag(paused.hit(0f, 1f), merged.hit(0f, 1.2f), target, planes = listOf(paused, merged, floor)))
    }

    @Test
    fun `an object on no plane follows the geometry ARCore knows`() {
        val detail = pointHit(-0.5f, 1.1f)
        assertSame(detail, drag(detail, planes = emptyList()))
        // Put in mid-air by the app: the level of the bed is no better there.
        assertSame(detail, drag(bed.hit(0f, 0.77f), detail, from = Pose.makeTranslation(0f, -0.2f, 0f)))
    }

    @Test
    fun `an object on a wall stays on it past the edges, and never on a point behind`() {
        val half = sqrt(0.5f)
        // A quarter turn around X: the normal, +Y, points into the room.
        fun onWall(x: Float) = Pose(floatArrayOf(x, 0f, -2f), floatArrayOf(half, 0f, 0f, half))
        val wall = Patch(onWall(0f), Plane.Type.VERTICAL)
        fun wallHit(x: Float) = Hit(wall, onWall(x), 2f)
        val planes = listOf(floor, wall)

        val lamp = depthHit(Pose.makeTranslation(0.5f, 0f, -1f), 1f)
        val inside = wallHit(0.5f)
        assertSame(inside, drag(lamp, inside, from = onWall(0f), planes = planes))
        assertSame("From the floor, the lamp hides the wall", lamp, drag(lamp, inside, planes = planes))

        val near = wallHit(1.6f)
        assertSame(near, drag(pointHit(0f, 1.8f), near, from = onWall(0f), planes = planes))
        assertNull(drag(pointHit(0f, 1.8f), wallHit(2.5f), from = onWall(0f), planes = planes))
        val target = floor.hit(0f, 1.45f)
        assertSame(target, drag(target, from = onWall(0f), planes = planes))
    }
}
