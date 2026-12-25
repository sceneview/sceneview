package io.github.sceneview.ar

import com.google.ar.core.FakeDepthPoint
import com.google.ar.core.HitResult
import com.google.ar.core.Plane
import com.google.ar.core.Pose
import com.google.ar.core.Trackable
import com.google.ar.core.TrackingState
import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.Quaternion
import dev.romainguy.kotlin.math.dot
import dev.romainguy.kotlin.math.normalize
import dev.romainguy.kotlin.math.rotation
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-JVM regression tests for the wall-placement geometry + state machine landed by #2740
 * ([WallPlacement.kt]). Filament / ARCore are JNI-only and off the unit-test classpath, so — like
 * [PlacementSceneHitFilterTest] and `BillboardNodeMathTest` — this exercises the extracted pure
 * functions directly, verifying rotations by reading the `dev.romainguy.kotlin.math` matrix columns.
 */
class WallPlacementMathTest {

    @Test
    fun `direct wall placement preserves hit height and faces either camera side`() {
        val point = Position(0.4f, 1.7f, -2f)
        for (raw in listOf(Direction(0f, 0f, 1f), Direction(0f, 0f, -1f),
            normalize(Direction(1f, 0.08f, 1f)))) {
            for (side in listOf(-1f, 1f)) {
                val viewer = raw * side
                val pose = directWallPose(point, raw, viewer)
                assertEquals(point, pose.position) // No floor height or mount-height input.
                assertVecEquals(viewer, pose.rotation * Direction(0f, 0f, 1f))
                val up = pose.rotation * Direction(0f, 1f, 0f)
                assertTrue(up.y > 0.99f)
                assertEquals(0f, dev.romainguy.kotlin.math.dot(up, viewer), eps)
            }
        }
    }

    @Test
    fun `grab offset uses contact plane even when finger is beyond detected boundary`() {
        val contact = Position(0f, 1f, -2f)
        val offset = wallGrabOffset(contact, Direction(0f, 0f, 1f), Position(0f, 1f, 0f),
            normalize(Direction(0.5f, 0.25f, -2f)))!!
        assertVecEquals(Position(-0.5f, -0.25f, 0f), offset)
        assertNull(wallGrabOffset(contact, Direction(0f, 0f, 1f), Position(0f), Direction(1f, 0f, 0f)))
        assertNull(wallGrabOffset(contact, Direction(0f, 0f, 1f), Position(0f), Direction(0f, 0f, 1f)))
    }

    @Test
    fun `floor drag off every polygon slides at the object's height under the finger`() {
        // The slide a floor drag falls back on once the finger leaves every tracked polygon:
        // the finger ray against the horizontal plane through the object's contact point.
        val contact = Position(0.2f, -1.4f, -1.5f)
        val up = Direction(0f, 1f, 0f)
        val eye = Position(0f, 0f, 0f)
        val grab = wallGrabOffset(contact, up, eye, normalize(contact - eye))!!
        assertVecEquals(Position(0f, 0f, 0f), grab) // Grabbed at its contact point.
        // The finger moves to a spot 4 m away on the same floor, past any detected polygon.
        val far = Position(-1f, -1.4f, -4f)
        val toRay = wallGrabOffset(contact, up, eye, normalize(far - eye))!!
        val target = contact - toRay + wallTangentOffset(grab, up)
        assertVecEquals(far, target)
        assertEquals(contact.y, target.y, eps) // Height never follows the finger.
        // Finger above the horizon: no floor under it, the move is refused.
        assertNull(wallGrabOffset(contact, up, eye, normalize(Direction(0f, 0.2f, -1f))))
        // Only a floor object slides off its polygon; a table top ends at its edge.
        assertTrue(standsOnFloor(objectY = -1.4f, floorY = -1.42f, cameraY = 0f))
        assertFalse(standsOnFloor(objectY = -0.7f, floorY = -1.42f, cameraY = 0f))
        assertFalse(standsOnFloor(objectY = -1.4f, floorY = null, cameraY = 0f))
        // Only a table tracked so far: it is the lowest plane, but 0.6 m under the phone.
        assertFalse(standsOnFloor(objectY = -0.6f, floorY = -0.6f, cameraY = 0f))
        assertFalse(standsOnFloor(objectY = -1.4f, floorY = -1.42f, cameraY = null))
        // A drag reaches further than the first automatic placement, as in ARMV.
        assertTrue(MAX_DRAG_DISTANCE_M > UsableSurfacePolicy.MAX_DISTANCE_M)
    }

    @Test
    fun `an ambiguous low table stays polygon-bound unless the host opts in`() {
        // Height alone cannot distinguish a 40 cm coffee table from the floor under a phone at
        // 1.50 m. The safe default therefore keeps that ambiguous support polygon-bound.
        assertTrue(standsOnFloor(objectY = 0.4f, floorY = 0.4f, cameraY = 1.5f))
        assertFalse(AutoPlacementState().allowsOffPolygonFloorDrag)
        assertFalse(canDragOffPolygon(false, objectY = 0.4f, floorY = 0.4f, cameraY = 1.5f))
        assertTrue(canDragOffPolygon(true, objectY = 0.4f, floorY = 0.4f, cameraY = 1.5f))
    }

    @Test
    fun `an off-polygon move still rejects a plane merged before release`() {
        val floor = object : Plane() {
            var parent: Plane? = null
            override fun getTrackingState() = TrackingState.TRACKING
            override fun getSubsumedBy(): Plane? = parent
        }
        val move = AutoPlacementCandidate(floor, Pose.IDENTITY, kind = null, offPolygonFloor = true)
        assertTrue(move.accepts(move.pose))
        floor.parent = object : Plane() {}
        assertFalse(move.accepts(move.pose))
    }

    @Test
    fun `a floor drag keeps its range when the user crouches before release`() {
        val state = AutoPlacementState()
        state.onFloor(0f)
        state.onCamera(Position(y = 1.5f))
        assertEquals(3f, DragRange(state, isWall = false).distanceLimit(0f), eps)
        state.allowsOffPolygonFloorDrag = true
        assertEquals(3f, DragRange(state, isWall = true).distanceLimit(0f), eps)
        val drag = DragRange(state, isWall = false)
        state.onCamera(Position(y = 0.7f))
        assertEquals(5f, drag.distanceLimit(0f), eps)
        assertEquals(3f, drag.distanceLimit(0.75f), eps)
        assertEquals(3f, DragRange(state, isWall = false).distanceLimit(0f), eps)
    }

    @Test
    fun `wall contact survives combined twist scale and transfer to another wall`() {
        for (normal in listOf(Direction(0f, 0f, 1f), Direction(-1f, 0f, 0f),
            normalize(Direction(1f, 0.1f, -1f)))) {
            assertWallContactSurvivesTwist(Position(1f, 1.6f, -2f), normal)
        }
    }

    /** Every twist/scale combination keeps the bottom-back origin and both back corners on the wall. */
    private fun assertWallContactSurvivesTwist(point: Position, normal: Direction) {
        val wall = directWallPose(point, normal, normal)
        val delta = wallTangentOffset(Position(0.2f, -0.1f, 0.3f), normal)
        assertEquals(0f, dot(delta, normal), eps)
        val origin = point + delta
        for ((orientation, scale) in twistedOrientations(wall.rotation)) {
            for (corner in BACK_CORNERS) {
                val back = origin + orientation * (corner * scale)
                assertEquals(0f, dot(back - point, normal), eps)
                val front = origin + orientation * ((corner + Position(0f, 0f, 0.012f)) * scale)
                assertTrue(dot(front - point, normal) > 0f)
            }
            assertVecEquals(origin, origin + orientation * Position(0f))
        }
    }

    /** The authored rotation twisted around its own facing axis, paired with a uniform scale. */
    private fun twistedOrientations(base: Quaternion): List<Pair<Quaternion, Float>> =
        listOf(-135f, 0f, 35f, 180f).flatMap { angle ->
            val twisted = base * Quaternion.fromAxisAngle(Direction(0f, 0f, 1f), angle)
            listOf(0.25f, 1f, 4f).map { scale -> twisted to scale }
        }

    @Test
    fun `wall-only candidate consumes one request and recovers without scanning again`() {
        val state = AutoPlacementState()
        state.requestPlacement()
        val usableWall = UsableSurfacePolicy.accept(PlacementSurface.WALL,
            isUpwardHorizontalPlane = false, isVerticalPlane = true,
            isTrackableTracking = true, isPoseInPolygon = true, distanceMeters = 1f)
        assertTrue(usableWall)
        assertEquals(FrameEffect.NONE, state.onFrame(FrameInput(0, true, usableWall)) { false })
        assertFalse(state.hasPlacement) // Failed anchor creation is never a successful placement.
        assertEquals(FrameEffect.PLACE, state.onFrame(FrameInput(1, true, usableWall)))
        repeat(30) { state.onFrame(FrameInput(2L + it, true, true, true)) }
        assertEquals(1, state.placementsCreated)
        assertEquals(FrameEffect.NONE, state.onBackgroundTap())
        state.beginAdjustment()
        state.onFrame(FrameInput(40, false, false, false))
        assertEquals(PlacementPhase.TRACKING_LOST, state.phase)
        assertFalse(state.isAdjusting)
        state.onFrame(FrameInput(41, true, true, false))
        assertEquals(PlacementPhase.RECOVERING, state.phase)
        assertFalse(state.wantsSurface)
        state.onFrame(FrameInput(10_041, true, true, false))
        assertEquals(PlacementPhase.RECOVERY_FAILED, state.phase)
        state.onFrame(FrameInput(10_042, true, true, true))
        assertEquals(PlacementPhase.PLACED, state.phase)
        assertEquals(1, state.placementsCreated)
    }

    @Test
    fun `vertical policy rejects floors invalid geometry paused planes and out of range`() {
        assertFalse(UsableSurfacePolicy.accept(PlacementSurface.WALL, true, false, true, true, 1f))
        assertFalse(UsableSurfacePolicy.accept(PlacementSurface.SURFACE, false, true, true, true, 1f))
        assertFalse(UsableSurfacePolicy.accept(PlacementSurface.WALL, false, true, false, true, 1f))
        assertFalse(UsableSurfacePolicy.accept(PlacementSurface.WALL, false, true, true, false, 1f))
        for (distance in listOf(0.249f, 3.001f, Float.NaN, Float.POSITIVE_INFINITY)) {
            assertFalse(UsableSurfacePolicy.accept(PlacementSurface.WALL, false, true, true, true, distance))
        }
        for (distance in listOf(0.25f, 3f)) {
            assertTrue(UsableSurfacePolicy.accept(PlacementSurface.WALL, false, true, true, true, distance))
        }
    }

    @Test
    fun `accessibility transforms require selection and tracking and clamp size`() {
        val state = AutoPlacementState()
        var moves = 0
        var rotation = 0f
        var scale = 1f
        state.moveAction = { _, _ -> moves++; true }
        state.rotateAction = { rotation += it }
        state.scaleAction = { scale = it }
        assertFalse(state.moveBy(1f, 0f))
        state.requestPlacement()
        state.onFrame(FrameInput(1, true, true))
        assertTrue(state.moveBy(0.02f, 0f))
        state.rotateBy(2f)
        state.scaleTo(8f)
        assertEquals(4f, scale, eps)
        state.scaleTo(0f)
        assertEquals(0.25f, scale, eps)
        state.scaleTo(Float.NaN)
        assertEquals(0.25f, scale, eps)
        state.deselectPlacement()
        assertFalse(state.moveBy(1f, 0f))
        state.selectPlacement()
        state.onFrame(FrameInput(2, false, false, false))
        assertFalse(state.moveBy(1f, 0f))
        state.rotateBy(20f)
        state.scaleTo(2f)
        assertEquals(1, moves)
        assertEquals(2f, rotation, eps)
        assertEquals(0.25f, scale, eps)
    }

    private val eps = 1e-5f

    // ── wallYaw / wallFacingRotation ──────────────────────────────────────────────────────────

    @Test
    fun `wall facing +Z normal is zero yaw`() {
        assertEquals(0f, wallYaw(Direction(0f, 0f, 1f)), eps)
    }

    @Test
    fun `wall facing +X normal is a quarter turn`() {
        assertEquals((PI / 2).toFloat(), wallYaw(Direction(1f, 0f, 0f)), eps)
    }

    @Test
    fun `wall normal vertical component is ignored`() {
        // A slightly-off ARCore normal with a vertical component must still yield the +X heading.
        assertEquals((PI / 2).toFloat(), wallYaw(Direction(1f, 0.15f, 0f)), 1e-3f)
    }

    @Test
    fun `degenerate straight-up normal falls back to zero yaw, no NaN`() {
        val yaw = wallYaw(Direction(0f, 1f, 0f))
        assertEquals(0f, yaw, eps)
        assertFalse(yaw.isNaN())
    }

    @Test
    fun `facing rotation maps local +Z onto the wall normal`() {
        listOf(
            Direction(0f, 0f, 1f),
            Direction(1f, 0f, 0f),
            Direction(0f, 0f, -1f),
            normalize(Float3(1f, 0f, 1f)).let { Direction(it.x, it.y, it.z) },
        ).forEach { normal ->
            val q = wallFacingRotation(normal)
            // Local +Z basis in world = third column of the rotation matrix.
            val m = rotation(q)
            val zInWorld = Float3(m.z.x, m.z.y, m.z.z)
            val expected = normalize(Float3(normal.x, 0f, normal.z))
            assertVecEquals(expected, zInWorld)
            // A rotation quaternion is unit-length.
            val len = sqrt(q.x * q.x + q.y * q.y + q.z * q.z + q.w * q.w)
            assertEquals("quaternion must be unit-length", 1f, len, eps)
        }
    }

    @Test
    fun `facing rotation keeps the object upright (local +Y stays world up)`() {
        val q = wallFacingRotation(Direction(1f, 0f, 0f))
        val m = rotation(q)
        assertVecEquals(Float3(0f, 1f, 0f), Float3(m.y.x, m.y.y, m.y.z))
    }

    // ── floorWallSeam ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `seam point sits at floor height under the wall point`() {
        val seam = floorWallSeam(
            wallNormal = Direction(0f, 0f, 1f),
            wallPoint = Position(2f, 1.5f, -3f),
            floorY = 0.2f,
        )
        assertEquals(2f, seam.point.x, eps)
        assertEquals(0.2f, seam.point.y, eps)
        assertEquals(-3f, seam.point.z, eps)
    }

    @Test
    fun `seam direction is horizontal, unit-length and perpendicular to the wall normal`() {
        val normal = normalize(Float3(0.6f, 0f, 0.8f)).let { Direction(it.x, it.y, it.z) }
        val seam = floorWallSeam(normal, Position(0f, 0f, 0f), 0f)
        val d = seam.direction
        assertEquals("seam runs horizontally", 0f, d.y, eps)
        assertEquals("seam direction is unit-length", 1f, sqrt(d.x * d.x + d.z * d.z), eps)
        // Perpendicular to the wall normal → dot product ~ 0.
        assertEquals(0f, d.x * normal.x + d.z * normal.z, eps)
    }

    // ── wallAnchorPose ────────────────────────────────────────────────────────────────────────

    @Test
    fun `anchor keeps the tapped X-Z and seats at floor plus mount height`() {
        val pose = wallAnchorPose(
            wallHit = Position(1f, 2f, 3f),
            wallNormal = Direction(0f, 0f, 1f),
            floorY = 0.1f,
            mountHeight = 1.2f,
        )
        assertEquals(1f, pose.position.x, eps)
        assertEquals(1.3f, pose.position.y, eps) // 0.1 + 1.2, decoupled from the hit's own Y (2f)
        assertEquals(3f, pose.position.z, eps)
    }

    // ── nextWallPlacementPhase ────────────────────────────────────────────────────────────────

    @Test
    fun `phase progresses floor then wall then edge`() {
        assertEquals(
            WallPlacementPhase.FINDING_FLOOR,
            nextWallPlacementPhase(floorFound = false, wallFound = false, placed = false),
        )
        assertEquals(
            WallPlacementPhase.FINDING_WALL,
            nextWallPlacementPhase(floorFound = true, wallFound = false, placed = false),
        )
        assertEquals(
            WallPlacementPhase.ALIGNING_EDGE,
            nextWallPlacementPhase(floorFound = true, wallFound = true, placed = false),
        )
    }

    @Test
    fun `placed is terminal even if tracking is momentarily lost`() {
        assertEquals(
            WallPlacementPhase.PLACED,
            nextWallPlacementPhase(floorFound = false, wallFound = false, placed = true),
        )
    }

    // ── isWallPlacementHit ────────────────────────────────────────────────────────────────────

    private fun hitOn(support: Trackable, pose: Pose, metres: Float) = object : HitResult() {
        override fun getTrackable() = support
        override fun getHitPose() = pose
        override fun getDistance() = metres
    }

    /** Whether a tap accepts a hit on a 2 x 2 m plane, [outside] metres past its edge. */
    private fun acceptsPlane(
        kind: Plane.Type = Plane.Type.VERTICAL,
        state: TrackingState = TrackingState.TRACKING,
        distance: Float = 1.5f,
        outside: Float = 0f,
    ): Boolean {
        val plane = object : Plane() {
            override fun getType() = kind
            override fun getTrackingState() = state
            override fun getSubsumedBy(): Plane? = null
            override fun getCenterPose() = Pose.IDENTITY
            override fun getPolygon() = FloatBuffer.wrap(square)
            override fun isPoseInPolygon(pose: Pose) = outside == 0f
        }
        return isWallPlacementHit(hitOn(plane, Pose.makeTranslation(1f + outside, 0f, 0f), distance))
    }

    /** Whether a tap accepts a depth hit whose surface normal has [normalY] as its world-Y. */
    private fun acceptsDepthPoint(normalY: Float, distance: Float): Boolean {
        val halfAngle = acos(normalY) / 2f
        val pose = Pose.makeRotation(sin(halfAngle), 0f, 0f, cos(halfAngle))
        return isWallPlacementHit(hitOn(FakeDepthPoint(), pose, distance))
    }

    @Test
    fun `vertical plane hit inside polygon while tracking is accepted`() {
        assertTrue(acceptsPlane())
    }

    @Test
    fun `non-vertical or out-of-polygon hit is rejected`() {
        assertFalse(acceptsPlane(kind = Plane.Type.HORIZONTAL_UPWARD_FACING))
        assertFalse(acceptsPlane(outside = 5f))
    }

    @Test
    fun `non-tracking or too-far wall hit is rejected`() {
        assertFalse(acceptsPlane(state = TrackingState.PAUSED))
        assertFalse(acceptsPlane(distance = MAX_WALL_PLACEMENT_DISTANCE + 0.01f))
    }

    @Test
    fun `wall hit accepts a vertical plane just outside its polygon`() {
        assertTrue(acceptsPlane(outside = 0.8f))
        assertFalse(acceptsPlane(outside = 1.2f))
    }

    @Test
    fun `wall hit accepts a depth point facing sideways, up to the tap range`() {
        // 3.5 m is past the auto-placement band, inside the tap range.
        assertTrue(acceptsDepthPoint(normalY = 0.05f, distance = 3.5f))
        assertFalse(acceptsDepthPoint(normalY = 0.9f, distance = 1.5f))
    }

    // ── Polygon geometry ──────────────────────────────────────────────────────────────────────

    private val square = floatArrayOf(-1f, -1f, 1f, -1f, 1f, 1f, -1f, 1f)

    @Test
    fun `point in polygon is even-odd`() {
        assertTrue(isInsidePolygon(0f, 0f, square))
        assertTrue(isInsidePolygon(0.9f, -0.9f, square))
        assertFalse(isInsidePolygon(1.5f, 0f, square))
        assertFalse("under three vertices", isInsidePolygon(0f, 0f, floatArrayOf(0f, 0f, 1f, 1f)))
    }

    @Test
    fun `outside distance is zero inside and the edge distance outside`() {
        assertEquals(0f, polygonOutsideDistance(0.2f, 0.3f, square), eps)
        assertEquals(0.5f, polygonOutsideDistance(1.5f, 0f, square), eps)
        assertEquals(sqrt(0.5f), polygonOutsideDistance(1.5f, 1.5f, square), eps) // corner
        assertEquals(Float.POSITIVE_INFINITY, polygonOutsideDistance(0f, 0f, floatArrayOf()), 0f)
    }

    @Test
    fun `nearest edge gives its distance and unit direction`() {
        val edge = nearestPolygonEdge(0.2f, 0.9f, square)!!
        assertEquals(0.1f, edge.distance, eps)
        // Edge (1,1) -> (-1,1): along -X.
        assertEquals(-1f, edge.dx, eps)
        assertEquals(0f, edge.dz, eps)
        assertNull(nearestPolygonEdge(0f, 0f, floatArrayOf(0f, 0f, 1f, 0f)))
    }

    // ── seamWallCandidate ─────────────────────────────────────────────────────────────────────

    /** Camera 1.4 m above the floor, 1.8 m back from a wall base along +Z (wall at z = -2). */
    private val camera = Position(0f, 1.4f, -0.2f)
    private val floorHit = Position(0.1f, 0f, -1.95f)

    @Test
    fun `a floor point at the far edge infers a wall facing the camera, based on the floor`() {
        val wall = seamWallCandidate(
            floorY = 0f,
            rayHitOnFloor = floorHit,
            cameraPosition = camera,
            floorEdgeDistance = 0.05f,
            edgeDirection = Direction(1f, 0f, 0f),
        )!!
        assertVecEquals(Direction(0f, 0f, 1f), wall.normal)
        assertEquals(0f, wall.point.y, eps)
        assertEquals(floorHit.x, wall.point.x, eps)
        assertEquals(floorHit.z, wall.point.z, eps)
    }

    @Test
    fun `seam wall works without depth or edge, facing straight back at the camera`() {
        val wall = seamWallCandidate(
            floorY = 0f,
            rayHitOnFloor = Position(0f, 0f, -2f),
            cameraPosition = Position(0f, 1.4f, 0f),
            floorEdgeDistance = 0.1f,
        )!!
        assertVecEquals(Direction(0f, 0f, 1f), wall.normal)
    }

    @Test
    fun `a sideways depth normal wins over the edge, flattened and turned to the room`() {
        val wall = seamWallCandidate(
            floorY = 0f,
            rayHitOnFloor = floorHit,
            cameraPosition = camera,
            floorEdgeDistance = 0.05f,
            edgeDirection = Direction(1f, 0f, 0f),
            depthNormal = normalize(Direction(0.3f, 0.1f, -1f)), // into the wall: flipped
        )!!
        assertEquals(0f, wall.normal.y, eps)
        assertTrue(wall.normal.z > 0.9f)
        assertTrue(wall.normal.x < 0f)
    }

    @Test
    fun `an edge running toward the camera is not a wall base`() {
        // Edge along Z: its perpendicular is sideways, not facing the camera -> fall back.
        val wall = seamWallCandidate(
            floorY = 0f,
            rayHitOnFloor = floorHit,
            cameraPosition = camera,
            floorEdgeDistance = 0.05f,
            edgeDirection = Direction(0f, 0f, 1f),
        )!!
        val toward = normalize(Direction(camera.x - floorHit.x, 0f, camera.z - floorHit.z))
        assertVecEquals(toward, wall.normal)
    }

    @Test
    fun `seam is rejected far from the edge, at the feet, looking down, or on the near edge`() {
        fun seam(
            hit: Position = floorHit,
            cam: Position = camera,
            edge: Float = 0.05f,
            endsBeyond: Boolean = true,
        ) = seamWallCandidate(
            floorY = 0f,
            rayHitOnFloor = hit,
            cameraPosition = cam,
            floorEdgeDistance = edge,
            floorEndsBeyond = endsBeyond,
        )
        assertTrue(seam() != null)
        assertNull("mid-floor", seam(edge = SEAM_EDGE_TOLERANCE_M + 0.01f))
        assertNull("no edge", seam(edge = Float.POSITIVE_INFINITY))
        assertNull("at the feet", seam(hit = Position(0f, 0f, -0.5f)))
        assertNull("steep look down", seam(cam = Position(0f, 3.5f, -0.2f)))
        assertNull("camera under the floor", seam(cam = Position(0f, -0.2f, -0.2f)))
        assertNull("near edge: the floor goes on beyond", seam(endsBeyond = false))
    }

    // ── roomFacingNormal ──────────────────────────────────────────────────────────────────────

    @Test
    fun `wall-ward normal is flipped toward the viewer`() {
        // Wall at origin, camera at z=2 (in front). ARCore handed us a normal pointing INTO the
        // wall (-Z): it must be negated so the placed object faces the room.
        val flipped = roomFacingNormal(
            wallNormal = Direction(0f, 0f, -1f),
            towardViewer = Direction(0f, 0f, 2f),
        )
        assertVecEquals(Direction(0f, 0f, 1f), flipped)
    }

    @Test
    fun `room-facing normal is kept as-is`() {
        val kept = roomFacingNormal(
            wallNormal = Direction(0f, 0f, 1f),
            towardViewer = Direction(0.5f, -0.2f, 2f),
        )
        assertVecEquals(Direction(0f, 0f, 1f), kept)
    }

    // ── computeSeam null-gating ───────────────────────────────────────────────────────────────

    @Test
    fun `seam is null until both a wall and a floor are known`() {
        assertNull(computeSeam(null, Position(0f, 0f, 0f), 0f))
        assertNull(computeSeam(Direction(0f, 0f, 1f), null, 0f))
        assertNull(computeSeam(Direction(0f, 0f, 1f), Position(0f, 0f, 0f), null))
        assertTrue(
            computeSeam(Direction(0f, 0f, 1f), Position(0f, 0f, 0f), 0f) != null
        )
    }

    // ── A wall rises above the furniture (#4199 device proof) ─────────────────────────────────
    // Camera 1.4 m above the floor at the origin, looking down -Z; the upright surface faces +Z.

    @Test
    fun `bed front 0_45 m high is not a wall`() {
        // Seam at the base of a bed's front, 2 m away; the bed is 2 m long, mattress at 0.45 m.
        val seam = Position(0f, 0f, -2f)
        val probe = wallRiseProbe(seam, floorY = 0f)!!
        assertEquals(WALL_MIN_RISE_M, probe.y, eps)
        // The ray from (0, 1.4, 0) toward (0, 0.8, -2) clears the bed front and meets the
        // mattress top at y = 0.45, z ≈ -3.17: 1.17 m behind the front, off its plane.
        val mattressTop = Position(0f, 0.45f, -3.17f)
        assertFalse(wallRisesAboveFurniture(seam, Direction(0f, 0f, 1f), 0f, mattressTop))
    }

    @Test
    fun `depth hit on a bed's side panel is not a wall`() {
        // The centre ray meets the side panel at 0.3 m; above it the probe reaches the real
        // wall 1.6 m behind (the bed's width).
        val panel = Position(0f, 0.3f, -2f)
        assertFalse(wallRisesAboveFurniture(panel, Direction(0f, 0f, 1f), 0f, Position(0f, 0.75f, -3.6f)))
    }

    @Test
    fun `cabinet front 0_45 m deep is not a wall`() {
        val front = Position(0f, 0f, -2f)
        assertFalse(wallRisesAboveFurniture(front, Direction(0f, 0f, -1f), 0f, Position(0f, 0.8f, -2.45f)))
    }

    @Test
    fun `wall continuing to 2 m is a wall`() {
        // Seam at the base of a plain wall; the probe at 0.8 m lands on the same wall, depth
        // noise putting it 3 cm in front.
        val seam = Position(0f, 0f, -2f)
        val probe = wallRiseProbe(seam, floorY = 0f)!!
        val onWall = Position(probe.x, probe.y + 0.02f, probe.z + 0.03f)
        assertTrue(wallRisesAboveFurniture(seam, Direction(0f, 0f, 1f), 0f, onWall))
        // Same wall, a depth hit at 0.5 m: the probe at 0.8 m is on it too.
        assertTrue(wallRisesAboveFurniture(Position(0f, 0.5f, -2f), Direction(0f, 0f, 1f), 0f, onWall))
    }

    @Test
    fun `a hit already above the furniture needs no probe`() {
        val high = Position(0.4f, 1.2f, -2f)
        assertNull(wallRiseProbe(high, floorY = 0f))
        assertTrue(wallRisesAboveFurniture(high, Direction(0f, 0f, 1f), 0f, probeHit = null))
    }

    @Test
    fun `no probe hit is no proof`() {
        assertFalse(wallRisesAboveFurniture(Position(0f, 0f, -2f), Direction(0f, 0f, 1f), 0f, probeHit = null))
    }

    @Test
    fun `a probe hit on the plane but at bed height is no proof`() {
        val seam = Position(0f, 0f, -2f)
        assertFalse(wallRisesAboveFurniture(seam, Direction(0f, 0f, 1f), 0f, Position(0f, 0.45f, -2f)))
    }

    private fun assertVecEquals(expected: Float3, actual: Float3) {
        assertEquals("x", expected.x, actual.x, eps)
        assertEquals("y", expected.y, actual.y, eps)
        assertEquals("z", expected.z, actual.z, eps)
    }

    private companion object {
        /** The two bottom-back corners of the authored 0.30 m wide, 0.176 m tall reference box. */
        val BACK_CORNERS = listOf(-0.15f, 0.15f).flatMap { x ->
            listOf(0f, 0.176f).map { y -> Position(x, y, 0f) }
        }
    }
}
