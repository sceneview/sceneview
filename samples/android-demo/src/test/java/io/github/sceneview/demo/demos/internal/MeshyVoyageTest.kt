package io.github.sceneview.demo.demos.internal

import io.github.sceneview.demo.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/** No Android or Filament calls: schedule, camera table, captions and metre-scale maths. */
class MeshyVoyageTest {
    @Test
    fun `capture fallback requires 2500 ms of tracking rather than wall time`() {
        var wait = MeshyVoyage.advancePlacementWait(MeshyVoyage.PlacementWait(), 3_000L, false)
        assertEquals(3_000L, wait.elapsedMillis)
        assertEquals(0L, wait.trackingMillis)
        assertFalse(MeshyVoyage.instantPlacementDue(wait, true, false, false, false))
        wait = MeshyVoyage.advancePlacementWait(wait, 2_499L, true)
        assertFalse(MeshyVoyage.instantPlacementDue(wait, true, false, true, false))
        // Tracking interruptions pause the allowance; they do not reset accumulated time.
        wait = MeshyVoyage.advancePlacementWait(wait, 500L, false)
        assertEquals(2_499L, wait.trackingMillis)
        assertFalse(MeshyVoyage.instantPlacementDue(wait, true, false, false, false))
        wait = MeshyVoyage.advancePlacementWait(wait, 1L, true)
        assertEquals(6_000L, wait.elapsedMillis)
        assertEquals(2_500L, wait.trackingMillis)
        assertTrue(MeshyVoyage.instantPlacementDue(wait, true, false, true, false))
        assertFalse(MeshyVoyage.instantPlacementDue(wait, true, false, false, false))
        assertEquals(1.1f, MeshyVoyage.INSTANT_DISTANCE_METERS, 0f)
    }

    @Test
    fun `interactive fallback is immediate on a tracking tap and never automatic`() {
        val initial = MeshyVoyage.PlacementWait()
        val late = MeshyVoyage.advancePlacementWait(initial, 30_000L, true)
        assertTrue(MeshyVoyage.instantPlacementDue(initial, false, true, true, false))
        assertFalse(MeshyVoyage.instantPlacementDue(initial, false, true, false, false))
        assertFalse(MeshyVoyage.instantPlacementDue(late, false, false, true, false))
        // A tap cannot bypass capture mode's tracking allowance.
        assertFalse(MeshyVoyage.instantPlacementDue(initial, true, true, true, false))
        assertFalse(MeshyVoyage.placementExpired(late, false, false))
    }

    @Test
    fun `capture closes after eight seconds even if tracking or instant hits never arrive`() {
        for (tracking in listOf(false, true)) {
            var wait = MeshyVoyage.advancePlacementWait(MeshyVoyage.PlacementWait(), 7_999L, tracking)
            assertFalse(MeshyVoyage.placementExpired(wait, true, false))
            wait = MeshyVoyage.advancePlacementWait(wait, 1L, tracking)
            assertTrue(MeshyVoyage.placementExpired(wait, true, false))
            wait = MeshyVoyage.advancePlacementWait(wait, 1_000L, tracking)
            assertTrue(MeshyVoyage.placementExpired(wait, true, false))
        }
    }

    @Test
    fun `an existing anchor disables fallback and timeout for the whole performance`() {
        val wait = MeshyVoyage.PlacementWait(60_000L, 60_000L)
        for (capture in listOf(false, true)) for (tracking in listOf(false, true)) {
            assertFalse(MeshyVoyage.instantPlacementDue(wait, capture, true, tracking, true))
            assertFalse(MeshyVoyage.placementExpired(wait, capture, true))
        }
    }

    @Test
    fun `placement clock ignores backwards deltas`() {
        val wait = MeshyVoyage.PlacementWait(3_000L, 2_000L)
        assertEquals(wait, MeshyVoyage.advancePlacementWait(wait, -100L, true))
        assertEquals(wait, MeshyVoyage.advancePlacementWait(wait, 0L, false))
    }

    @Test
    fun `acts meet at 12 and 16 seconds while the floor has its own schedule`() {
        assertEquals(MeshyVoyage.Act.Orbit, MeshyVoyage.act(0f))
        assertEquals(MeshyVoyage.Act.Orbit, MeshyVoyage.act(11.999f))
        assertEquals(MeshyVoyage.Act.Warp, MeshyVoyage.act(12f))
        assertEquals(MeshyVoyage.Act.Warp, MeshyVoyage.act(15.999f))
        assertEquals(MeshyVoyage.Act.Floor, MeshyVoyage.act(16f))
        assertEquals(MeshyVoyage.Act.Floor, MeshyVoyage.act(35f))
        assertEquals(R.string.demo_meshy_voyage_act_orbit, MeshyVoyage.Act.Orbit.titleRes)
        assertEquals(R.string.demo_meshy_voyage_act_warp, MeshyVoyage.Act.Warp.titleRes)
        assertEquals(R.string.demo_meshy_voyage_act_floor, MeshyVoyage.Act.Floor.titleRes)
        val card = MeshyVoyage.cardStart(1.8f, 2.4f)
        assertEquals(12f, card, 0f)
        assertFalse(MeshyVoyage.showCard(-1f, card))
        assertFalse(MeshyVoyage.showCard(card - 0.001f, card))
        assertTrue(MeshyVoyage.showCard(card, card))
        assertTrue(MeshyVoyage.showCard(card + MeshyVoyage.CARD_SECONDS, card))
        assertEquals(3f, MeshyVoyage.CARD_SECONDS, 0f)
    }

    @Test
    fun `captions lead their keys and reality caption waits for placement`() {
        assertEquals(R.string.demo_meshy_voyage_caption_generated, MeshyVoyage.captionRes(0f, -1f))
        assertEquals(R.string.demo_meshy_voyage_caption_generated, MeshyVoyage.captionRes(4.999f, -1f))
        assertEquals(R.string.demo_meshy_voyage_caption_lit, MeshyVoyage.captionRes(5f, -1f))
        assertEquals(R.string.demo_meshy_voyage_caption_lit, MeshyVoyage.captionRes(10.999f, -1f))
        assertEquals(R.string.demo_meshy_voyage_caption_arriving, MeshyVoyage.captionRes(11f, -1f))
        assertEquals(R.string.demo_meshy_voyage_caption_arriving, MeshyVoyage.captionRes(15.999f, -1f))
        assertEquals(R.string.demo_meshy_voyage_caption_arriving, MeshyVoyage.captionRes(16f, -1f))
        assertEquals(R.string.demo_meshy_voyage_caption_arriving, MeshyVoyage.captionRes(100f, -1f))
        assertEquals(R.string.demo_meshy_voyage_caption_real_scale, MeshyVoyage.captionRes(100f, 0f))
    }

    @Test
    fun `table has two macro glides and a wide rover orbit covering act one`() {
        val shots = MeshyVoyage.shots
        assertEquals(3, shots.size)
        assertEquals(MeshyVoyage.ORBIT_END, shots.sumOf { it.seconds.toDouble() }.toFloat(), 0f)
        for (shot in shots.take(2)) {
            assertEquals(28f, shot.keys.first().focal, 0f)
            assertEquals(46f, shot.keys.last().focal, 0f)
            assertTrue(shot.keys.all { kotlin.math.abs(it.roll) <= 4f })
            assertTrue(shot.keys.all { it.anchor == VoyageAnchor.World })
        }
        assertTrue(shots.last().keys.first().eye[0] > 0f)
        assertTrue(shots.last().keys.last().eye[0] < 0f)
        assertEquals(0, MeshyVoyage.shotIndex(-1f))
        assertEquals(1, MeshyVoyage.shotIndex(4f))
        assertEquals(2, MeshyVoyage.shotIndex(12f))
    }

    @Test
    fun `existing Cosmos evaluator produces finite camera poses across portrait aspects`() {
        val camera = CosmosVoyageCamera()
        for (aspect in listOf(0.40f, 9f / 16f, 1f, 16f / 9f)) {
            for (shot in MeshyVoyage.shots) {
                for (frame in 0..240) {
                    camera.evaluate(shot, frame / 60f, frame / 60f, aspect, false)
                    assertTrue(camera.pose.all { it.isFinite() })
                    assertTrue(camera.focal.isFinite() && camera.focal > 0f)
                }
            }
        }
    }

    @Test
    fun `macro subjects stay whole with margin and the wide shot separates all three`() {
        val camera = CosmosVoyageCamera()
        for (aspect in listOf(0.40f, 0.45f, 9f / 16f, 1f, 16f / 9f)) {
            MeshyVoyage.shots.forEachIndexed { index, shot ->
                for (frame in 0..240) {
                    val t = frame / 60f
                    val sceneTime = index * 4f + t
                    camera.evaluate(shot, t, sceneTime, aspect, false)
                    if (index == 0) camera.pose[4] += MeshyVoyage.drift(sceneTime)
                    val subjects = if (index < 2) listOf(index) else listOf(0, 1, 2)
                    val bounds = subjects.associateWith { projectedBounds(camera, aspect, it, sceneTime) }
                    bounds.forEach { (subject, box) ->
                        val at = "subject=$subject shot=$index t=$t aspect=$aspect"
                        assertTrue("clipped sides: $at", box[0] > -0.92f && box[1] < 0.92f)
                        // The measured 12% top / 18% bottom social caption band stays clear.
                        assertTrue("clipped top/bottom: $at", box[2] > -0.64f && box[3] < 0.76f)
                    }
                    if (index == 2) {
                        val explorer = bounds.getValue(0)
                        val beacon = bounds.getValue(1)
                        val rover = bounds.getValue(2)
                        assertTrue("rover covers explorer at $t ($aspect)", explorer[1] < rover[0])
                        assertTrue("rover covers beacon at $t ($aspect)", rover[1] < beacon[0])
                    }
                }
            }
        }
    }

    /** Conservative envelopes around release bounds, including float/animation headroom. */
    private fun projectedBounds(camera: CosmosVoyageCamera, aspect: Float, subject: Int, time: Float): FloatArray {
        val x = when (subject) { 0 -> MeshyVoyage.EXPLORER_X; 1 -> MeshyVoyage.BEACON_X; else -> 0f }
        val y = when (subject) {
            0 -> MeshyVoyage.drift(time)
            1 -> 0.008f * kotlin.math.sin(time * 0.3f + 1f)
            else -> 0.01f * kotlin.math.sin(time * 0.25f)
        }
        val z = when (subject) { 0 -> 0f; 1 -> MeshyVoyage.BEACON_Z; else -> MeshyVoyage.ROVER_Z }
        val radiusX = when (subject) { 0 -> 0.16f; 1 -> 0.10f; else -> MeshyVoyage.ROVER_SIZE / 2f }
        val radiusZ = when (subject) { 0 -> 0.12f; 1 -> 0.10f; else -> MeshyVoyage.ROVER_SIZE / 2f }
        val height = if (subject == 1) 0.32f else 0.30f
        val pose = camera.pose
        fun dot(a: FloatArray, b: FloatArray) = a.indices.sumOf { (a[it] * b[it]).toDouble() }.toFloat()
        fun normalized(a: FloatArray): FloatArray {
            val length = sqrt(dot(a, a))
            return FloatArray(3) { a[it] / length }
        }
        fun cross(a: FloatArray, b: FloatArray) = floatArrayOf(
            a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0],
        )
        val forward = normalized(FloatArray(3) { pose[3 + it] - pose[it] })
        val right = normalized(cross(forward, pose.copyOfRange(6, 9)))
        val up = cross(right, forward)
        val box = floatArrayOf(Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY,
            Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)
        for (sx in listOf(-1f, 1f)) for (sy in listOf(0f, 1f)) for (sz in listOf(-1f, 1f)) {
            val delta = floatArrayOf(x + sx * radiusX - pose[0], y + sy * height - pose[1], z + sz * radiusZ - pose[2])
            val depth = dot(delta, forward)
            assertTrue("subject must stay in front of camera", depth > 0f)
            val nx = dot(delta, right) * camera.focal / (12f * aspect * depth)
            val ny = dot(delta, up) * camera.focal / (12f * depth)
            box[0] = minOf(box[0], nx); box[1] = maxOf(box[1], nx)
            box[2] = minOf(box[2], ny); box[3] = maxOf(box[3], ny)
        }
        return box
    }

    @Test
    fun `Cosmos warp widens the lens raises streaks and ends in black`() {
        val camera = CosmosVoyageCamera()
        val pose = floatArrayOf(0f, 0.4f, 2f, 0f, 0f, 0f, 0f, 1f, 0f)
        camera.warpAway(pose, 32f, 0f)
        assertEquals(32f, camera.focal, 0f)
        assertEquals(0f, camera.streaks, 0f)
        assertEquals(1f, camera.fade, 0f)
        camera.warpAway(pose, 32f, 1f)
        assertEquals(16f, camera.focal, 0f)
        assertEquals(1f, camera.streaks, 0f)
        assertEquals(0f, camera.fade, 0f)
    }

    @Test
    fun `landing finishes before three seconds of walking then a full wave and idle`() {
        val landing = 1.8f
        val wave = 2.4f
        assertEquals("Swim_Idle", MeshyVoyage.animation(-1f, landing, wave))
        assertEquals("Jumping_Down", MeshyVoyage.animation(0f, landing, wave))
        assertEquals("Casual_Walk", MeshyVoyage.animation(landing, landing, wave))
        assertEquals("Big_Wave_Hello", MeshyVoyage.animation(landing + 3f, landing, wave))
        assertEquals("Idle", MeshyVoyage.animation(landing + 3f + wave, landing, wave))
        assertEquals(0f, MeshyVoyage.animationTime(0f, landing, wave), 0f)
        assertEquals(0f, MeshyVoyage.animationTime(landing, landing, wave), 0.00001f)
        assertEquals(1f, MeshyVoyage.animationTime(landing + 1f, landing, wave), 0.00001f)
        assertEquals(0f, MeshyVoyage.animationTime(landing + 3f, landing, wave), 0.00001f)
        assertEquals(0f, MeshyVoyage.animationTime(landing + 3f + wave, landing, wave), 0.00001f)
        assertEquals(0f, MeshyVoyage.walkDistance(-10f, landing), 0f)
        assertEquals(0f, MeshyVoyage.walkDistance(landing, landing), 0f)
        assertEquals(0.06f, MeshyVoyage.walkDistance(landing + 1.5f, landing), 0.00001f)
        assertEquals(0.12f, MeshyVoyage.walkDistance(landing + 3f, landing), 0.00001f)
        assertEquals(0.12f, MeshyVoyage.walkDistance(100f, landing), 0f)
        assertFalse(MeshyVoyage.beaconDue(landing + 3f + wave + MeshyVoyage.BEACON_DELAY - 0.01f, landing, wave))
        assertTrue(MeshyVoyage.beaconDue(landing + 3f + wave + MeshyVoyage.BEACON_DELAY, landing, wave))
    }

    @Test
    fun `floor landing targets the middle of the frame above the caption band`() {
        assertEquals(0.5f, MeshyVoyage.LANDING_SCREEN_X, 0f)
        assertEquals(0.52f, MeshyVoyage.LANDING_SCREEN_Y, 0f)
        assertTrue(MeshyVoyage.LANDING_SCREEN_Y < 1f - 0.18f)
    }

    @Test
    fun `centred landing walks only twelve cm screen right perpendicular to the floor view`() {
        for (heading in -180..180 step 15) for (horizontalShare in listOf(1f, 0.7f, 0.01f)) {
            val angle = Math.toRadians(heading.toDouble())
            val bx = kotlin.math.sin(angle).toFloat()
            val bz = kotlin.math.cos(angle).toFloat()
            val floor = MeshyVoyage.floorLayout(bx * horizontalShare, bz * horizontalShare,
                bz, -bx, bx, bz)
            assertEquals(bz, floor.walkX, 0.00001f)
            assertEquals(-bx, floor.walkZ, 0.00001f)
            assertEquals(1f, kotlin.math.hypot(floor.walkX, floor.walkZ), 0.00001f)
            assertEquals(0f, floor.walkX * bx + floor.walkZ * bz, 0.00001f)
            for (elapsed in listOf(-1f, 0f, 1.5f, 3f, 100f)) {
                val distance = MeshyVoyage.walkDistance(elapsed, 0f)
                val x = floor.walkX * distance
                val z = floor.walkZ * distance
                // No approach to the camera, including halfway through the walk.
                assertEquals(0f, x * bx + z * bz, 0.00001f)
                assertEquals(distance, kotlin.math.hypot(x, z), 0.00001f)
            }
            assertEquals(0.12f, MeshyVoyage.WALK_METERS, 0f)
            val yaw = Math.toRadians(floor.walkYaw.toDouble())
            assertEquals(floor.walkX, kotlin.math.sin(yaw).toFloat(), 0.00001f)
            assertEquals(floor.walkZ, kotlin.math.cos(yaw).toFloat(), 0.00001f)
        }
    }

    @Test
    fun `anchor yaw cannot rotate the walk toward the camera`() {
        fun rotate(x: Float, z: Float, degrees: Int): Pair<Float, Float> {
            val a = Math.toRadians(degrees.toDouble())
            val c = kotlin.math.cos(a).toFloat()
            val s = kotlin.math.sin(a).toFloat()
            return (c * x + s * z) to (-s * x + c * z)
        }
        for (cameraYaw in -180..180 step 30) for (anchorYaw in -180..180 step 30) {
            val back = rotate(0f, 1f, cameraYaw - anchorYaw)
            val right = rotate(1f, 0f, cameraYaw - anchorYaw)
            val floor = MeshyVoyage.floorLayout(back.first, back.second, right.first, right.second,
                back.first, back.second)
            val worldWalk = rotate(floor.walkX, floor.walkZ, anchorYaw)
            val screenRight = rotate(1f, 0f, cameraYaw)
            assertEquals(screenRight.first, worldWalk.first, 0.00001f)
            assertEquals(screenRight.second, worldWalk.second, 0.00001f)
        }
    }

    @Test
    fun `looking straight down uses camera right with a finite deterministic fallback`() {
        for ((rx, rz) in listOf(1f to 0f, 0f to 1f, -0.3f to 0.4f)) {
            val length = kotlin.math.hypot(rx, rz)
            val floor = MeshyVoyage.floorLayout(0f, 0f, rx, rz, 0f, 0f)
            assertEquals(rx / length, floor.walkX, 0.00001f)
            assertEquals(rz / length, floor.walkZ, 0.00001f)
            assertTrue(floor.walkYaw.isFinite())
            assertTrue(floor.facingYaw(MeshyVoyage.WALK_METERS).isFinite())
        }
        val fallback = MeshyVoyage.floorLayout(0f, 0f, 0f, 0f, 0f, 0f)
        assertEquals(1f, fallback.walkX, 0f)
        assertEquals(0f, fallback.walkZ, 0f)
    }

    @Test
    fun `beacon sits on the unwalked side thirty cm from explorer who faces the camera`() {
        for (heading in -180..180 step 15) {
            val angle = Math.toRadians(heading.toDouble())
            val bx = kotlin.math.sin(angle).toFloat()
            val bz = kotlin.math.cos(angle).toFloat()
            val floor = MeshyVoyage.floorLayout(bx, bz, bz, -bx, bx * 1.1f, bz * 1.1f)
            val finalX = floor.walkX * MeshyVoyage.WALK_METERS
            val finalZ = floor.walkZ * MeshyVoyage.WALK_METERS
            val dx = floor.beaconX - finalX
            val dz = floor.beaconZ - finalZ
            assertEquals(-MeshyVoyage.BEACON_SIDE_METERS, dx * floor.walkX + dz * floor.walkZ, 0.00001f)
            assertEquals(-MeshyVoyage.BEACON_BEHIND_METERS, dx * bx + dz * bz, 0.00001f)
            // It is across the landing mark, on the side the explorer did not walk to.
            assertEquals(-0.18f, floor.beaconX * floor.walkX + floor.beaconZ * floor.walkZ, 0.00001f)
            val yaw = Math.toRadians(floor.facingYaw(MeshyVoyage.WALK_METERS).toDouble())
            val toCameraX = floor.cameraX - finalX
            val toCameraZ = floor.cameraZ - finalZ
            val distance = kotlin.math.hypot(toCameraX, toCameraZ)
            assertEquals(toCameraX / distance, kotlin.math.sin(yaw).toFloat(), 0.00001f)
            assertEquals(toCameraZ / distance, kotlin.math.cos(yaw).toFloat(), 0.00001f)
        }
    }

    @Test
    fun `off centre landings choose the lateral direction toward the view centre`() {
        for (heading in -180..180 step 15) for (side in listOf(-0.2f, 0.2f)) {
            val a = Math.toRadians(heading.toDouble())
            val bx = kotlin.math.sin(a).toFloat()
            val bz = kotlin.math.cos(a).toFloat()
            val floor = MeshyVoyage.floorLayout(bx, bz, bz, -bx,
                bx * 1.1f + bz * side, bz * 1.1f - bx * side)
            val initialScreenOffset = -side
            val finalScreenOffset = initialScreenOffset +
                (floor.walkX * bz - floor.walkZ * bx) * MeshyVoyage.WALK_METERS
            assertTrue(kotlin.math.abs(finalScreenOffset) < kotlin.math.abs(initialScreenOffset))
        }
    }

    /** Anchor-space camera pose captured at placement; +Z backward, +X display-right. */
    private data class FloorCamera(
        val eye: FloatArray, val back: FloatArray, val right: FloatArray, val up: FloatArray,
        val verticalFovDegrees: Float,
    ) {
        fun projectedPoint(x: Float, y: Float, z: Float): FloatArray {
            val delta = floatArrayOf(x - eye[0], y - eye[1], z - eye[2])
            fun dot(axis: FloatArray) = delta.indices.sumOf { (delta[it] * axis[it]).toDouble() }.toFloat()
            val depth = -dot(back)
            assertTrue("point behind placement camera", depth > 0f)
            val halfHeight = depth * kotlin.math.tan(Math.toRadians(verticalFovDegrees / 2.0)).toFloat()
            return floatArrayOf(0.5f + dot(right) / (2f * halfHeight * (9f / 16f)),
                0.5f - dot(up) / (2f * halfHeight))
        }
    }

    @Test
    fun `entire walk and beacon keep eight percent portrait margin at the placement camera`() {
        // Centred capture landing, including the 1.1 m instant fallback and a narrow 60°
        // vertical lens. Heading is relative to the anchor, so arbitrary anchor yaw is covered.
        // Envelopes exceed the release GLBs' rest bounds (hero 15.5 x 25 x 6.9 cm,
        // beacon 17.7 x 30 x 17.7 cm before its 2/3 scale), with gesture headroom.
        for (heading in -180..180 step 30) for (pitch in listOf(15, 30, 45, 55)) {
            for (distance in listOf(1.1f, 1.5f, 2f)) for (fov in listOf(60f, 70f, 80f)) {
                val a = Math.toRadians(heading.toDouble())
                val p = Math.toRadians(pitch.toDouble())
                val bx = kotlin.math.sin(a).toFloat()
                val bz = kotlin.math.cos(a).toFloat()
                val sp = kotlin.math.sin(p).toFloat()
                val cp = kotlin.math.cos(p).toFloat()
                val back = floatArrayOf(bx * cp, sp, bz * cp)
                val right = floatArrayOf(bz, 0f, -bx)
                val up = floatArrayOf(-bx * sp, cp, -bz * sp)
                val captionOffset = (MeshyVoyage.LANDING_SCREEN_Y - 0.5f) * 2f * distance *
                    kotlin.math.tan(Math.toRadians(fov / 2.0)).toFloat()
                val camera = FloorCamera(FloatArray(3) { back[it] * distance + up[it] * captionOffset },
                    back, right, up, fov)
                val landing = camera.projectedPoint(0f, 0f, 0f)
                assertEquals(MeshyVoyage.LANDING_SCREEN_X, landing[0], 0.00001f)
                assertEquals(MeshyVoyage.LANDING_SCREEN_Y, landing[1], 0.00001f)
                val floor = MeshyVoyage.floorLayout(back[0], back[2], right[0], right[2],
                    camera.eye[0], camera.eye[2])
                for (step in 0..30) {
                    val walk = MeshyVoyage.walkDistance(step / 10f, 0f)
                    for (subject in 0..1) {
                        val x = if (subject == 0) floor.walkX * walk else floor.beaconX
                        val z = if (subject == 0) floor.walkZ * walk else floor.beaconZ
                        val radius = if (subject == 0) 0.11f else 0.065f
                        val height = if (subject == 0) 0.28f else MeshyVoyage.BEACON_HEIGHT
                        for (y in listOf(0f, height)) for (angle in 0 until 360 step 15) {
                            val r = Math.toRadians(angle.toDouble())
                            val point = camera.projectedPoint(x + radius * kotlin.math.cos(r).toFloat(), y,
                                z + radius * kotlin.math.sin(r).toFloat())
                            val at = "subject=$subject step=$step heading=$heading pitch=$pitch distance=$distance fov=$fov"
                            assertTrue("horizontal margin: $at", point[0] in 0.08f..0.92f)
                            assertTrue("vertical clipping: $at", point[1] in 0f..1f)
                        }
                    }
                }
            }
        }
    }

    @Test
    fun `camera EOF or missing frames pause the clock and a fresh image resumes it`() {
        val images = MeshyVoyage.CameraImages()
        assertFalse(images.isFresh(0L))
        images.observe(0L, 0L)
        assertFalse(images.isFresh(0L))
        images.observe(100L, 1_000L)
        assertTrue(images.isFresh(1_000L))
        assertTrue(images.isFresh(1_500L))
        // EOF may repeatedly return the same timestamp; it must not refresh the allowance.
        images.observe(100L, 1_500L)
        assertFalse(images.isFresh(1_501L))
        assertFalse(images.isFresh(30_000L))
        images.observe(200L, 30_001L)
        assertTrue(images.isFresh(30_001L))
    }

    @Test
    fun `height scale preserves 25 cm hero and reduces 30 cm beacon to 20 cm`() {
        assertEquals(1f, MeshyVoyage.heightScale(0.25f, 0.25f), 0f)
        val scale = MeshyVoyage.heightScale(0.20f, 0.30f)
        assertEquals(0.20f, 0.30f * scale, 0.00001f)
        assertTrue(kotlin.math.abs(MeshyVoyage.drift(3f)) <= 0.012f)
    }

    @Test
    fun `invalid model bounds cannot create infinite or inverted parent scales`() {
        for (height in listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY)) {
            assertTrue(runCatching { MeshyVoyage.heightScale(0.25f, height) }.exceptionOrNull() is IllegalArgumentException)
            assertTrue(runCatching { MeshyVoyage.heightScale(height, 0.25f) }.exceptionOrNull() is IllegalArgumentException)
        }
    }

    @Test
    fun `release clip durations leave the beacon on screen before the closing card`() {
        // Read from the guide-media-2026-12 GLB's animation sampler input bounds.
        val landing = 3.2666667f
        val wave = 5.3333333f
        val beaconAt = landing + MeshyVoyage.WALK_SECONDS + wave + MeshyVoyage.BEACON_DELAY
        val card = MeshyVoyage.cardStart(landing, wave)
        assertEquals(12f, beaconAt, 0.0001f)
        assertEquals(13f, card, 0.0001f)
        assertTrue(card - beaconAt >= MeshyVoyage.BEACON_HOLD_SECONDS - 0.0001f)
        assertEquals(listOf("Swim_Idle", "Jumping_Down", "Casual_Walk", "Big_Wave_Hello", "Idle"), MeshyVoyage.animationNames)
    }

    @Test
    fun `late placement starts at landing zero and shifts every AR beat including the card`() {
        val landing = 3.2666667f
        val wave = 5.3333333f
        for (placedAt in listOf(16f, 42f, 180f)) {
            assertEquals(-1f, MeshyVoyage.sinceLanding(placedAt, null), 0f)
            val start = MeshyVoyage.sinceLanding(placedAt, placedAt)
            assertEquals(0f, start, 0f)
            assertEquals("Jumping_Down", MeshyVoyage.animation(start, landing, wave))
            assertEquals(0f, MeshyVoyage.animationTime(start, landing, wave), 0f)
            assertEquals(0f, MeshyVoyage.walkDistance(start, landing), 0f)
            assertFalse(MeshyVoyage.beaconDue(start, landing, wave))
            val card = MeshyVoyage.cardStart(landing, wave)
            assertFalse(MeshyVoyage.showCard(start, card))
            assertTrue(MeshyVoyage.showCard(MeshyVoyage.sinceLanding(placedAt + card + 0.001f, placedAt), card))
            val end = placedAt + card + MeshyVoyage.CARD_SECONDS
            assertEquals(card + 3f, MeshyVoyage.sinceLanding(end, placedAt), 0.0001f)
        }
    }

    @Test
    fun `longer replacement clips extend the AR act without cutting the wave or beacon`() {
        val landing = 7f
        val wave = 9f
        val card = MeshyVoyage.cardStart(landing, wave)
        assertEquals("Idle", MeshyVoyage.animation(card, landing, wave))
        assertTrue(MeshyVoyage.beaconDue(card - MeshyVoyage.BEACON_HOLD_SECONDS, landing, wave))
        assertTrue(card > MeshyVoyage.MIN_PERFORMANCE_SECONDS)
    }
}
