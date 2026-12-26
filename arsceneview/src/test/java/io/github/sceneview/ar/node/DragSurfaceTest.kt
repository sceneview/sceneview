package io.github.sceneview.ar.node

import com.google.ar.core.HitResult
import com.google.ar.core.Plane
import com.google.ar.core.Point
import com.google.ar.core.Pose
import com.google.ar.core.Trackable
import com.google.ar.core.TrackingState
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import java.nio.FloatBuffer
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Where a drag puts a node, in a bedroom: the finger is on the floor, and ARCore answers with the
 * level of the mattress first. Heights and distances come from the replay bench.
 */
class DragSurfaceTest {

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

    private fun pointHit(y: Float, meters: Float) = Hit(
        object : Point() {
            override fun getTrackingState() = TrackingState.TRACKING
        },
        Pose.makeTranslation(0f, y, 0f), meters,
    )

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
    fun `past the edge of a table, the object waits`() {
        val onBed = Pose.makeTranslation(-3f, -0.70f, 0f)
        assertNull(drag(bed.hit(0f, 0.77f), pointHit(-1.19f, 1.37f), floor.hit(2f, 1.45f), from = onBed))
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

        val near = wallHit(1.6f)
        assertSame(near, drag(pointHit(0f, 1.8f), near, from = onWall(0f), planes = planes))
        assertNull(drag(pointHit(0f, 1.8f), wallHit(2.5f), from = onWall(0f), planes = planes))
        val target = floor.hit(0f, 1.45f)
        assertSame(target, drag(target, from = onWall(0f), planes = planes))
    }
}
