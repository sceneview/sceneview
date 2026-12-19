package io.github.sceneview.demo.demos.internal

import io.github.sceneview.demo.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/** No Android or Filament calls: schedule, camera table, captions and metre-scale maths. */
class MeshyVoyageTest {
    @Test
    fun `instant fallback uses the same off-centre tap as the floor hit`() {
        for (tap in listOf(125.5f to 1530f, 880f to 962.25f)) {
            val attempts = mutableListOf<Pair<Float, Float>>()
            MeshyVoyage.placeAtTap(
                tap.first, tap.second,
                placeOnFloor = { x, y -> attempts += x to y; false },
                placeInstant = { x, y -> attempts += x to y },
            )
            assertEquals(listOf(tap, tap), attempts)
        }
    }

    @Test
    fun `successful floor placement skips the instant fallback`() {
        MeshyVoyage.placeAtTap(
            137f, 1200f,
            placeOnFloor = { _, _ -> true },
            placeInstant = { _, _ -> error("Already placed") },
        )
    }

    @Test
    fun `place in AR is enabled only in a ready orbit and cannot restart the warp`() {
        val orbit = MeshyVoyage.act(0f)
        assertFalse(MeshyVoyage.canEnterAr(orbit, orbitReady = false))
        assertTrue(MeshyVoyage.canEnterAr(orbit, orbitReady = true))
        assertFalse(MeshyVoyage.canEnterAr(MeshyVoyage.act(MeshyVoyage.ORBIT_END), orbitReady = true))
        assertFalse(MeshyVoyage.canEnterAr(MeshyVoyage.act(MeshyVoyage.AR_START), orbitReady = true))
    }

    private fun status(
        act: MeshyVoyage.Act = MeshyVoyage.Act.Floor, placed: Boolean = false,
        granted: Boolean = true, unavailable: Boolean = false,
        floorSceneReady: Boolean = true, placementReady: Boolean = false,
        spaceVisible: Boolean = act != MeshyVoyage.Act.Floor,
    ) = MeshyVoyage.statusRes(act, placed, granted, unavailable, floorSceneReady, placementReady, spaceVisible)

    @Test
    fun `floor guidance waits for the camera before asking for movement or a tap`() {
        assertNull(status(floorSceneReady = false))
        assertNull(status(floorSceneReady = false, placementReady = true))
    }

    @Test
    fun `a ready camera shows floor guidance only after the last warp streak fades`() {
        assertNull(status(spaceVisible = true, placementReady = false))
        assertNull(status(spaceVisible = true, placementReady = true))
        assertEquals(R.string.demo_meshy_voyage_move_slowly, status(spaceVisible = false, placementReady = false))
        assertEquals(R.string.demo_meshy_voyage_find_floor, status(spaceVisible = false, placementReady = true))
    }

    @Test
    fun `recovery takes priority over floor status without hiding the orbit or warp`() {
        for (act in listOf(MeshyVoyage.Act.Orbit, MeshyVoyage.Act.Warp)) {
            assertEquals(act.titleRes, status(act, granted = false, unavailable = true, floorSceneReady = false))
        }
        for (ready in listOf(false, true)) {
            assertNull(status(granted = false, placementReady = ready))
            assertNull(status(unavailable = true, placementReady = ready))
        }
        assertEquals(MeshyVoyage.Act.Floor.titleRes, status(placed = true))
        assertNull(status(placed = true, unavailable = true))
    }

    @Test
    fun `instant placement waits for 1000 ms of fresh tracking in capture`() {
        var tracking = MeshyVoyage.trackingMillis(0L, 3_000L, false)
        assertEquals(0L, tracking)
        tracking = MeshyVoyage.trackingMillis(tracking, 999L, true)
        assertFalse(MeshyVoyage.instantPlacementDue(tracking))
        tracking = MeshyVoyage.trackingMillis(tracking, 500L, false)
        tracking = MeshyVoyage.trackingMillis(tracking, -100L, true)
        assertEquals(999L, tracking)
        assertFalse(MeshyVoyage.instantPlacementDue(tracking))
        tracking = MeshyVoyage.trackingMillis(tracking, 1L, true)
        assertEquals(1_000L, tracking)
        assertTrue(MeshyVoyage.instantPlacementDue(tracking))
        assertEquals(1.1f, MeshyVoyage.INSTANT_DISTANCE_METERS, 0f)
    }

    @Test
    fun `camera reveal waits for both warp end and a ready anchor`() {
        val hold = MeshyVoyage.Handoff.Hold
        val reveal = MeshyVoyage.Handoff.Reveal
        assertEquals(hold, MeshyVoyage.handoff(8.5f, anchoredCameraReady = false))
        assertEquals(hold, MeshyVoyage.handoff(12.499f, anchoredCameraReady = true))
        assertEquals(reveal, MeshyVoyage.handoff(12.5f, anchoredCameraReady = true))
        assertEquals(hold, MeshyVoyage.handoff(12.5f, anchoredCameraReady = false))
        assertEquals(reveal, MeshyVoyage.handoff(12.7f, anchoredCameraReady = true))
        assertEquals(reveal, MeshyVoyage.handoff(18.499f, anchoredCameraReady = true))
    }

    @Test
    fun `fallback deadline is six seconds after the warp ends`() {
        assertEquals(MeshyVoyage.Handoff.Hold, MeshyVoyage.handoff(14.5f, anchoredCameraReady = false))
        assertEquals(MeshyVoyage.Handoff.Hold, MeshyVoyage.handoff(18.499f, anchoredCameraReady = false))
        assertEquals(MeshyVoyage.Handoff.Fallback, MeshyVoyage.handoff(18.5f, anchoredCameraReady = false))
        assertEquals(MeshyVoyage.Handoff.Reveal, MeshyVoyage.handoff(18.5f, anchoredCameraReady = true))
        assertEquals(MeshyVoyage.Handoff.Fallback, MeshyVoyage.handoff(18.501f, anchoredCameraReady = true))
    }

    @Test
    fun `replay orbit waits for a real image and the remaining time before the calm view`() {
        val clock = MeshyVoyage.ReplayClock()
        clock.observe(0L)
        assertNull(clock.elapsedSeconds)
        assertFalse(MeshyVoyage.replayOrbitReady(clock.elapsedSeconds))
        val firstImage = 94_000_000_000L
        clock.observe(firstImage)
        assertEquals(0f, clock.elapsedSeconds!!, 0f)
        // The current 12.5 s orbit and warp already reach the calm portion from replay zero.
        assertTrue(MeshyVoyage.replayOrbitReady(clock.elapsedSeconds))
        assertFalse(MeshyVoyage.replayOrbitReady(clock.elapsedSeconds, orbitToReveal = 10f))
        clock.observe(firstImage + 1_499_000_000L)
        assertFalse(MeshyVoyage.replayOrbitReady(clock.elapsedSeconds, orbitToReveal = 10f))
        clock.observe(firstImage + 1_500_000_000L)
        clock.observe(firstImage + 1_500_000_000L)
        clock.observe(firstImage)
        assertEquals(1.5f, clock.elapsedSeconds!!, 0f)
        assertTrue(MeshyVoyage.replayOrbitReady(clock.elapsedSeconds, orbitToReveal = 10f))
        clock.observe(firstImage + 4_000_000_000L)
        assertTrue(MeshyVoyage.replayOrbitReady(clock.elapsedSeconds))
    }

    @Test
    fun `replay starts placement at warp end and limits the cut wait to three seconds`() {
        val wait = MeshyVoyage.CapturePlacement.Wait
        val plane = MeshyVoyage.CapturePlacement.Plane
        val instant = MeshyVoyage.CapturePlacement.PlaneOrInstant
        assertEquals(wait, MeshyVoyage.capturePlacement(replayCapture = true, warpEnded = false, trackingMillis = 8_000L))
        assertEquals(instant, MeshyVoyage.capturePlacement(replayCapture = true, warpEnded = true, trackingMillis = 0L))
        assertEquals(plane, MeshyVoyage.capturePlacement(replayCapture = false, warpEnded = false, trackingMillis = 999L))
        assertEquals(instant, MeshyVoyage.capturePlacement(replayCapture = false, warpEnded = false, trackingMillis = 1_000L))

        val start = MeshyVoyage.AR_START
        assertEquals(MeshyVoyage.Handoff.Hold, MeshyVoyage.handoff(start - 0.001f, true, replayCapture = true))
        assertEquals(MeshyVoyage.Handoff.Hold, MeshyVoyage.handoff(start, false, replayCapture = true))
        assertEquals(MeshyVoyage.Handoff.Reveal, MeshyVoyage.handoff(start + 2.999f, true, replayCapture = true))
        assertEquals(MeshyVoyage.Handoff.Fallback, MeshyVoyage.handoff(start + 3f, false, replayCapture = true))
        assertEquals(MeshyVoyage.Handoff.Fallback, MeshyVoyage.handoff(start + 3f, true, replayCapture = true))
    }

    @Test
    fun `replay prefers a near plane and uses a metre scale estimate for a distant hit`() {
        assertTrue(MeshyVoyage.replayPlaneInRange(1.6f))
        for (distance in listOf(1.601f, 2.5f, Float.NaN, Float.POSITIVE_INFINITY, 0f)) {
            assertFalse(MeshyVoyage.replayPlaneInRange(distance))
        }
        val target = MeshyVoyage.LandingProjection(0.42f, 0.68f, MeshyVoyage.REPLAY_INSTANT_DISTANCE_METERS)
        assertEquals(1.5f, target.distanceMeters, 0f)
        assertTrue(target.fitsReplayInstant())
        assertFalse(target.copy(y = 0.64f).fitsReplayInstant())
        assertFalse(target.copy(distanceMeters = 1.1f).fitsReplayInstant())
        assertFalse(target.copy(distanceMeters = 2.5f).fitsReplayInstant())
    }

    @Test
    fun `replay cut waits when the rendered camera carries the landing out of frame`() {
        val target = MeshyVoyage.LandingProjection(0.42f, 0.68f, 1.50f)
        assertTrue(target.fitsReplayCut())
        assertTrue(target.copy(x = 0.39f, y = 0.63f, distanceMeters = 1.57f).fitsReplayCut())
        assertFalse(target.copy(x = 0.44f, y = 0.35f).fitsReplayCut())
        assertFalse(target.copy(x = 0.54f).fitsReplayCut())
        assertFalse(target.copy(distanceMeters = 2.5f).fitsReplayCut())
        assertFalse(target.copy(y = Float.NaN).fitsReplayCut())
    }

    @Test
    fun `a later plane cannot create a second anchor after the estimated ray lands`() {
        val estimatedLayout = MeshyVoyage.floorLayout(0f, 1f, 1f, 0f, 0f, 1.5f, capture = true)
        val planeLayout = MeshyVoyage.floorLayout(1f, 0f, 0f, -1f, 1.56f, 0f, capture = true)
        var placement: MeshyVoyage.FloorPlacement<String>? = null
        val attempts = mutableListOf<String>()

        placement = MeshyVoyage.placeFloorOnce(placement, planeLayout) {
            attempts += "unavailable plane"
            null
        } ?: placement
        assertNull(placement)

        placement = MeshyVoyage.placeFloorOnce(placement, estimatedLayout) {
            attempts += "estimated ray"
            "estimated anchor"
        } ?: placement
        placement = MeshyVoyage.placeFloorOnce(placement, planeLayout) {
            attempts += "late plane"
            "plane anchor"
        } ?: placement

        assertEquals(listOf("unavailable plane", "estimated ray"), attempts)
        assertEquals(MeshyVoyage.FloorPlacement("estimated anchor", estimatedLayout), placement)
    }

    @Test
    fun `only a revealed replay continues its performance after tracking goes away`() {
        assertFalse(MeshyVoyage.floorPerformanceCanAdvance(false, replayCapture = true, revealed = false))
        assertTrue(MeshyVoyage.floorPerformanceCanAdvance(true, replayCapture = true, revealed = false))
        assertTrue(MeshyVoyage.floorPerformanceCanAdvance(false, replayCapture = true, revealed = true))
        assertFalse(MeshyVoyage.floorPerformanceCanAdvance(false, replayCapture = false, revealed = true))
        assertTrue(MeshyVoyage.floorPerformanceCanAdvance(true, replayCapture = false, revealed = true))
    }

    @Test
    fun `orbit stats include skipped presents and exclude a background gap`() {
        val frames = MeshyVoyage.OrbitFrameTimes()
        frames.observe(0L)
        frames.observe(0L)
        assertNull(frames.summary())
        frames.observe(16_000_000L)
        frames.observe(36_000_000L)
        frames.resetBaseline()
        frames.observe(9_000_000_000L)
        frames.observe(9_012_000_000L)
        frames.observe(9_052_000_000L)
        assertEquals(MeshyVoyage.OrbitFrameSummary(4, medianMillis = 18.0, p95Millis = 40.0), frames.summary())
    }

    @Test
    fun `orbit and warp meet at 8 and a half and 12 and a half seconds`() {
        assertEquals(MeshyVoyage.Act.Orbit, MeshyVoyage.act(0f))
        assertEquals(MeshyVoyage.Act.Orbit, MeshyVoyage.act(8.499f))
        assertEquals(MeshyVoyage.Act.Warp, MeshyVoyage.act(8.5f))
        assertEquals(MeshyVoyage.Act.Warp, MeshyVoyage.act(12.499f))
        assertEquals(MeshyVoyage.Act.Floor, MeshyVoyage.act(12.5f))
        assertEquals(R.string.demo_meshy_voyage_act_orbit, MeshyVoyage.Act.Orbit.titleRes)
        assertEquals(R.string.demo_meshy_voyage_act_warp, MeshyVoyage.Act.Warp.titleRes)
        assertEquals(R.string.demo_meshy_voyage_act_floor, MeshyVoyage.Act.Floor.titleRes)
    }

    @Test
    fun `the warp caption only plays over moving stars and AR caption waits for reveal`() {
        assertEquals(R.string.demo_meshy_voyage_caption_generated, MeshyVoyage.captionRes(0f, -1f))
        assertEquals(R.string.demo_meshy_voyage_caption_generated, MeshyVoyage.captionRes(2.999f, -1f))
        assertEquals(R.string.demo_meshy_voyage_caption_lit, MeshyVoyage.captionRes(3f, -1f))
        assertEquals(R.string.demo_meshy_voyage_caption_lit, MeshyVoyage.captionRes(8.499f, -1f))
        assertEquals(R.string.demo_meshy_voyage_caption_arriving, MeshyVoyage.captionRes(8.5f, -1f))
        assertEquals(R.string.demo_meshy_voyage_caption_arriving, MeshyVoyage.captionRes(12.499f, -1f))
        assertNull(MeshyVoyage.captionRes(12.5f, -1f))
        assertNull(MeshyVoyage.captionRes(18.499f, -1f))
        assertEquals(R.string.demo_meshy_voyage_caption_real_scale, MeshyVoyage.captionRes(12.5f, 0f))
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
        assertEquals(1, MeshyVoyage.shotIndex(3f))
        assertEquals(2, MeshyVoyage.shotIndex(6f))
        assertEquals(2, MeshyVoyage.shotIndex(12.5f))
    }

    @Test
    fun `existing Cosmos evaluator produces finite camera poses across portrait aspects`() {
        val camera = CosmosVoyageCamera()
        for (aspect in listOf(0.40f, 9f / 16f, 1f, 16f / 9f)) {
            MeshyVoyage.shots.forEachIndexed { index, shot ->
                for (frame in 0..(60f * shot.seconds).toInt()) {
                    val t = frame / 60f
                    camera.evaluate(shot, t, MeshyVoyage.shotStart(index) + t,
                        MeshyVoyage.cameraAspect(index, aspect), false)
                    assertTrue(camera.pose.all { it.isFinite() })
                    assertTrue(camera.focal.isFinite() && camera.focal > 0f)
                }
            }
        }
    }

    @Test
    fun `macro subjects stay whole with margin and the wide shot separates all three`() {
        val camera = CosmosVoyageCamera()
        for (aspect in listOf(0.40f, 0.45f, MESHY_CAPTURE_ASPECT, 895f / 1591f, 1f, 16f / 9f)) {
            MeshyVoyage.shots.forEachIndexed { index, shot ->
                for (frame in 0..(60f * shot.seconds).toInt()) {
                    val t = frame / 60f
                    val sceneTime = MeshyVoyage.shotStart(index) + t
                    camera.evaluate(shot, t, sceneTime, MeshyVoyage.cameraAspect(index, aspect), false)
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
    fun `landing finishes before a short walk then a full wave and idle`() {
        val landing = 1.8f
        val wave = 2.4f
        val walk = MeshyVoyage.WALK_SECONDS
        assertEquals("Swim_Idle", MeshyVoyage.animation(-1f, landing, wave))
        assertEquals("Jumping_Down", MeshyVoyage.animation(0f, landing, wave))
        assertEquals("Casual_Walk", MeshyVoyage.animation(landing, landing, wave))
        assertEquals("Big_Wave_Hello", MeshyVoyage.animation(landing + walk, landing, wave))
        assertEquals("Idle", MeshyVoyage.animation(landing + walk + wave, landing, wave))
        assertEquals(0f, MeshyVoyage.animationTime(0f, landing, wave), 0f)
        assertEquals(0f, MeshyVoyage.animationTime(landing, landing, wave), 0.00001f)
        assertEquals(1f, MeshyVoyage.animationTime(landing + 1f, landing, wave), 0.00001f)
        assertEquals(0f, MeshyVoyage.animationTime(landing + walk, landing, wave), 0.00001f)
        assertEquals(0f, MeshyVoyage.animationTime(landing + walk + wave, landing, wave), 0.00001f)
        assertEquals(0f, MeshyVoyage.walkDistance(-10f, landing), 0f)
        assertEquals(0f, MeshyVoyage.walkDistance(landing, landing), 0f)
        assertEquals(0.06f, MeshyVoyage.walkDistance(landing + walk / 2f, landing), 0.00001f)
        assertEquals(0.12f, MeshyVoyage.walkDistance(landing + walk, landing), 0.00001f)
        assertEquals(0.12f, MeshyVoyage.walkDistance(100f, landing), 0f)
        assertFalse(MeshyVoyage.beaconDue(landing + walk + wave + MeshyVoyage.BEACON_DELAY - 0.01f, landing, wave))
        assertTrue(MeshyVoyage.beaconDue(landing + walk + wave + MeshyVoyage.BEACON_DELAY, landing, wave))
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

    @Test
    fun `explorer and beacon fit the default and recording crops at replay landing distances`() {
        // Test a native 9:16 screen and both crops on a tall screen. The actual camera
        // projection is in window pixels, so off-centre crops have asymmetric viewing bounds.
        val windows = listOf(
            1920 to meshyCaptureFrame(1080, 1920),
            2340 to meshyCaptureFrame(1080, 2340),
            2340 to meshyCaptureFrame(1080, 2340, MeshyCaptureBand(0.045, 0.725)),
        )
        for ((height, crop) in windows) for (heading in -180..180 step 30) {
            for (pitch in listOf(15, 30, 45, 55)) for (distance in listOf(1.4f, 1.5f, 1.6f)) {
                for (fov in listOf(60.0, 70.0, 80.0)) {
                    val width = 1080f
                    val aspect = width / height
                    val a = Math.toRadians(heading.toDouble())
                    val p = Math.toRadians(pitch.toDouble())
                    val bx = kotlin.math.sin(a).toFloat()
                    val bz = kotlin.math.cos(a).toFloat()
                    val sp = kotlin.math.sin(p).toFloat()
                    val cp = kotlin.math.cos(p).toFloat()
                    val back = floatArrayOf(bx * cp, sp, bz * cp)
                    val right = floatArrayOf(bz, 0f, -bx)
                    val up = floatArrayOf(-bx * sp, cp, -bz * sp)
                    val slope = kotlin.math.tan(Math.toRadians(fov / 2)).toFloat()
                    val landingX = crop.x(MeshyVoyage.LANDING_SCREEN_X)
                    val landingY = crop.y(MeshyVoyage.LANDING_SCREEN_Y)
                    val offsetX = (0.5f - landingX / width) * 2f * distance * slope * aspect
                    val offsetY = (landingY / height - 0.5f) * 2f * distance * slope
                    val eye = FloatArray(3) { back[it] * distance + up[it] * offsetY + right[it] * offsetX }
                    fun project(x: Float, y: Float, z: Float): Pair<Float, Float> {
                        val delta = floatArrayOf(x - eye[0], y - eye[1], z - eye[2])
                        fun dot(axis: FloatArray) = delta.indices.sumOf { (delta[it] * axis[it]).toDouble() }.toFloat()
                        val halfHeight = -dot(back) * slope
                        assertTrue(halfHeight > 0f)
                        return width * (0.5f + dot(right) / (2f * halfHeight * aspect)) to
                            height * (0.5f - dot(up) / (2f * halfHeight))
                    }
                    val landing = project(0f, 0f, 0f)
                    assertEquals(landingX, landing.first, 0.001f)
                    assertEquals(landingY, landing.second, 0.001f)
                    val floor = MeshyVoyage.floorLayout(back[0], back[2], right[0], right[2], eye[0], eye[2], capture = true)
                    assertTrue(MeshyVoyage.captureExplorerFits(floor, crop, ::project))
                    val staged = requireNotNull(MeshyVoyage.captureBeacon(floor, crop, ::project)) {
                        "No beacon position for $crop heading=$heading pitch=$pitch distance=$distance fov=$fov"
                    }
                    val endX = floor.walkX * MeshyVoyage.WALK_METERS
                    val endZ = floor.walkZ * MeshyVoyage.WALK_METERS
                    assertEquals(0.30f, kotlin.math.hypot(staged.beaconX - endX, staged.beaconZ - endZ), 0.00001f)
                    assertTrue(project(endX, 0f, endZ).first > landingX)
                    assertTrue(project(staged.beaconX, 0f, staged.beaconZ).first > project(endX, 0f, endZ).first)
                    for (x in listOf(-0.065f, 0.065f)) for (z in listOf(-0.065f, 0.065f)) {
                        for (y in listOf(0f, MeshyVoyage.BEACON_HEIGHT)) {
                            val corner = project(staged.beaconX + x, y, staged.beaconZ + z)
                            assertTrue(crop.contains(corner.first, corner.second, 0.08f))
                        }
                    }
                }
            }
        }
    }

    @Test
    fun `explorer framing rejects the walk beyond the safe edge or across the caption`() {
        val crop = meshyCaptureFrame(1080, 2340, MeshyCaptureBand(0.045, 0.725))
        val floor = MeshyVoyage.floorLayout(0f, 1f, 1f, 0f, 0f, 1f, capture = true)
        fun fits(xOffset: Float, yOffset: Float) = MeshyVoyage.captureExplorerFits(floor, crop) { x, y, _ ->
            crop.x(xOffset + x / 0.9f) to crop.y(yOffset - y / 1.5f)
        }
        assertTrue(fits(0.42f, 0.68f))
        assertTrue(fits(0.33f, 0.52f)) // The remaining pan and tilt seen after the v3 cut.
        assertFalse(fits(0.74f, 0.68f)) // Mark is inside but the walk exits.
        assertFalse(fits(0.42f, 0.76f)) // The foot reaches into the pill.
    }

    @Test
    fun `the beacon rejects poses where it cannot stay on the right with margin`() {
        val crop = meshyCaptureFrame(1080, 2340)
        val floor = MeshyVoyage.floorLayout(0f, 1f, 1f, 0f, 0f, 1f, capture = true)
        assertNull(MeshyVoyage.captureBeacon(floor, crop) { x, _, _ ->
            crop.x(0.94f) + x * 700f to crop.y(0.5f)
        })
    }

    @Test
    fun `camera freshness expires when the camera repeats its last image`() {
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
        assertEquals(10.2f, beaconAt, 0.0001f)
        assertEquals(11.7f, card, 0.0001f)
        assertEquals(1.5f, card - beaconAt, 0.0001f)
        assertFalse(MeshyVoyage.showCard(card - 0.001f, card))
        assertTrue(MeshyVoyage.showCard(card, card))
        assertEquals(2f, MeshyVoyage.CARD_SECONDS, 0f)
        assertEquals(0f, MeshyVoyage.closingFade(2f), 0f)
        assertEquals(0.5f, MeshyVoyage.closingFade(2.175f), 0.0001f)
        assertEquals(1f, MeshyVoyage.closingFade(2.36f), 0f)
        val reel = MeshyVoyage.AR_START + card + MeshyVoyage.CARD_SECONDS + MeshyVoyage.CARD_FADE_SECONDS
        assertEquals(26.55f, reel, 0.0001f)
        assertEquals(listOf("Swim_Idle", "Jumping_Down", "Casual_Walk", "Big_Wave_Hello", "Idle"), MeshyVoyage.animationNames)
    }

    @Test
    fun `late placement starts at landing zero and shifts every AR beat including the card`() {
        val landing = 3.2666667f
        val wave = 5.3333333f
        for (placedAt in listOf(12.5f, 13f, 15.499f)) {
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
            assertEquals(card + 2f, MeshyVoyage.sinceLanding(end, placedAt), 0.0001f)
        }
    }

    @Test
    fun `longer replacement clips extend the AR act without cutting the wave or beacon`() {
        val landing = 7f
        val wave = 9f
        val card = MeshyVoyage.cardStart(landing, wave)
        assertEquals("Idle", MeshyVoyage.animation(card, landing, wave))
        assertTrue(MeshyVoyage.beaconDue(card - MeshyVoyage.BEACON_HOLD_SECONDS + 0.0001f, landing, wave))
        assertTrue(card > MeshyVoyage.cardStart(3.2666667f, 5.3333333f))
    }
}
