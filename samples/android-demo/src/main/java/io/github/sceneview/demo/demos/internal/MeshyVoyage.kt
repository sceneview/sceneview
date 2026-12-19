package io.github.sceneview.demo.demos.internal

import androidx.annotation.StringRes
import io.github.sceneview.demo.R
import kotlin.math.abs
import kotlin.math.ceil

/** Orbit time and placement-relative performance time; a surface wait consumes no AR content. */
internal object MeshyVoyage {
    const val ORBIT_END = 8.5f
    const val WARP_SECONDS = 4f
    const val AR_START = ORBIT_END + WARP_SECONDS
    private const val WARP_HOLD_SECONDS = 6f
    private const val REPLAY_WARP_HOLD_SECONDS = 3f // 4a: the anchored frame lands ~0.4 s after the anchor; the edit trims the hold
    private const val REPLAY_TARGET_SECONDS = 11.5f
    const val REPLAY_LATE_SECONDS = 16f
    const val CARD_SECONDS = 2f
    const val CARD_FADE_SECONDS = 0.35f
    const val BEACON_HOLD_SECONDS = 1.5f
    const val INSTANT_PLACEMENT_AFTER_MS = 1_000L
    const val INSTANT_DISTANCE_METERS = 1.1f
    const val REPLAY_INSTANT_DISTANCE_METERS = 1.5f
    private const val REPLAY_MAX_PLANE_DISTANCE_METERS = 1.6f
    private const val REPLAY_MIN_INSTANT_DISTANCE_METERS = 1.4f
    private const val REPLAY_MAX_REVEAL_DISTANCE_METERS = 1.65f
    const val EXPLORER_HEIGHT = 0.25f
    const val BEACON_HEIGHT = 0.20f
    const val WALK_SECONDS = 1.2f
    const val WALK_METERS = 0.12f
    const val LANDING_SCREEN_X = 0.42f
    const val LANDING_SCREEN_Y = 0.68f
    const val CAPTION_Y = 0.78f
    const val SUBJECT_MARGIN = 0.08f
    private const val REPLAY_TARGET_TOLERANCE = 0.08f
    private const val INSTANT_TARGET_TOLERANCE = 0.02f
    private const val CAPTION_CLEARANCE = 0.035f
    private const val EXPLORER_FEET_RADIUS = 0.055f
    private const val EXPLORER_RADIUS = 0.11f
    private const val EXPLORER_JUMP_TOP = 0.39f
    private const val EXPLORER_WAVE_TOP = 0.30f
    const val BEACON_RADIUS = 0.065f
    const val BEACON_SIDE_METERS = 0.30f
    const val BEACON_BEHIND_METERS = 0.10f
    const val BEACON_DELAY = 0.4f
    const val ROVER_SIZE = 0.40f
    const val EXPLORER_X = -0.38f
    const val BEACON_X = 0.38f
    const val BEACON_Z = -0.05f
    const val ROVER_Z = -0.95f
    val animationNames = listOf("Swim_Idle", "Jumping_Down", "Casual_Walk", "Big_Wave_Hello", "Idle")

    enum class Act(@StringRes val titleRes: Int) {
        Orbit(R.string.demo_meshy_voyage_act_orbit),
        Warp(R.string.demo_meshy_voyage_act_warp),
        Floor(R.string.demo_meshy_voyage_act_floor),
    }

    fun act(seconds: Float): Act = when {
        seconds < ORBIT_END -> Act.Orbit
        seconds < AR_START -> Act.Warp
        else -> Act.Floor
    }

    fun canEnterAr(act: Act, orbitReady: Boolean): Boolean = act == Act.Orbit && orbitReady

    @StringRes
    fun statusRes(
        act: Act, placed: Boolean, permissionGranted: Boolean, floorUnavailable: Boolean,
        floorSceneReady: Boolean, placementReady: Boolean, spaceVisible: Boolean,
    ): Int? = when {
        act != Act.Floor -> act.titleRes
        !permissionGranted || floorUnavailable || !floorSceneReady -> null
        placed -> act.titleRes
        spaceVisible -> null
        placementReady -> R.string.demo_meshy_voyage_find_floor
        else -> R.string.demo_meshy_voyage_move_slowly
    }

    @StringRes
    fun captionRes(seconds: Float, sinceLanding: Float): Int? = when {
        seconds < shots.first().seconds -> R.string.demo_meshy_voyage_caption_generated
        seconds < ORBIT_END -> R.string.demo_meshy_voyage_caption_lit
        seconds < AR_START -> R.string.demo_meshy_voyage_caption_arriving
        sinceLanding >= 0f -> R.string.demo_meshy_voyage_caption_real_scale
        else -> null // A still star field can hold while AR finishes preparing.
    }

    enum class Handoff { Hold, Reveal, Fallback }

    fun handoff(seconds: Float, anchoredCameraReady: Boolean, replayCapture: Boolean = false): Handoff {
        val deadline = AR_START + if (replayCapture) REPLAY_WARP_HOLD_SECONDS else WARP_HOLD_SECONDS
        return when {
            seconds < AR_START -> Handoff.Hold
            replayCapture && seconds >= deadline -> Handoff.Fallback
            anchoredCameraReady && seconds <= deadline -> Handoff.Reveal
            seconds >= deadline -> Handoff.Fallback
            else -> Handoff.Hold
        }
    }

    fun replayOrbitReady(replaySeconds: Float?, orbitToReveal: Float = AR_START): Boolean =
        replaySeconds != null && replaySeconds >= (REPLAY_TARGET_SECONDS - orbitToReveal).coerceAtLeast(0f)

    inline fun placeAtTap(
        x: Float, y: Float,
        placeOnFloor: (Float, Float) -> Boolean,
        placeInstant: (Float, Float) -> Unit,
    ) {
        if (!placeOnFloor(x, y)) placeInstant(x, y)
    }

    enum class CapturePlacement { Wait, Plane, PlaneOrInstant }

    fun capturePlacement(replayCapture: Boolean, warpEnded: Boolean, trackingMillis: Long): CapturePlacement = when {
        replayCapture && !warpEnded -> CapturePlacement.Wait
        replayCapture || instantPlacementDue(trackingMillis) -> CapturePlacement.PlaneOrInstant
        else -> CapturePlacement.Plane
    }

    fun replayPlaneInRange(distanceMeters: Float): Boolean =
        distanceMeters.isFinite() && distanceMeters > 0f && distanceMeters <= REPLAY_MAX_PLANE_DISTANCE_METERS

    data class LandingProjection(val x: Float, val y: Float, val distanceMeters: Float) {
        fun fitsReplayCut(): Boolean =
            nearTarget(REPLAY_TARGET_TOLERANCE) &&
                distanceMeters > 0f && distanceMeters <= REPLAY_MAX_REVEAL_DISTANCE_METERS

        fun fitsReplayInstant(): Boolean = nearTarget(INSTANT_TARGET_TOLERANCE) &&
            distanceMeters in REPLAY_MIN_INSTANT_DISTANCE_METERS..REPLAY_MAX_PLANE_DISTANCE_METERS

        private fun nearTarget(tolerance: Float): Boolean =
            abs(x - LANDING_SCREEN_X) <= tolerance && abs(y - LANDING_SCREEN_Y) <= tolerance
    }

    fun floorPerformanceCanAdvance(anchoredCameraReady: Boolean, replayCapture: Boolean, revealed: Boolean): Boolean =
        anchoredCameraReady || replayCapture && revealed

    /** Use dataset image time, including the frames before tracking, and ignore repeated images. */
    class ReplayClock {
        private var firstFrameNanos = 0L
        private var lastFrameNanos = 0L

        val elapsedSeconds: Float?
            get() = if (firstFrameNanos == 0L) null else (lastFrameNanos - firstFrameNanos) / 1e9f

        fun observe(timestampNanos: Long) {
            if (timestampNanos <= lastFrameNanos) return
            if (firstFrameNanos == 0L) firstFrameNanos = timestampNanos
            lastFrameNanos = timestampNanos
        }
    }

    /** Intervals between orbit frames submitted to Filament, excluding background time. */
    class OrbitFrameTimes {
        private val intervals = mutableListOf<Long>()
        private var previous: Long? = null

        fun observe(frameNanos: Long) {
            previous?.let { if (frameNanos > it) intervals += frameNanos - it }
            previous = frameNanos
        }

        fun resetBaseline() { previous = null }

        fun summary(): OrbitFrameSummary? {
            if (intervals.isEmpty()) return null
            val sorted = intervals.sorted()
            val median = (sorted[(sorted.size - 1) / 2] + sorted[sorted.size / 2]) / 2e6
            val p95 = sorted[ceil(sorted.size * 0.95).toInt() - 1] / 1e6
            return OrbitFrameSummary(sorted.size, median, p95)
        }
    }

    data class OrbitFrameSummary(val intervals: Int, val medianMillis: Double, val p95Millis: Double)

    fun closingFade(cardElapsed: Float): Float =
        ((cardElapsed - CARD_SECONDS) / CARD_FADE_SECONDS).coerceIn(0f, 1f)

    fun sinceLanding(seconds: Float, placedAt: Float?): Float =
        placedAt?.let { (seconds - it).coerceAtLeast(0f) } ?: -1f

    /** Keep the full wave and a readable beacon beat, even if a future asset has longer clips. */
    fun cardStart(landingDuration: Float, waveDuration: Float): Float =
        beaconStart(landingDuration, waveDuration) + BEACON_HOLD_SECONDS

    fun showCard(sinceLanding: Float, cardStart: Float): Boolean = sinceLanding >= cardStart

    /** Foreground allowance accumulates only while the camera delivers tracking frames. */
    fun trackingMillis(previous: Long, deltaMillis: Long, cameraTracking: Boolean): Long =
        previous + if (cameraTracking) deltaMillis.coerceAtLeast(0L) else 0L

    fun instantPlacementDue(trackingMillis: Long): Boolean =
        trackingMillis >= INSTANT_PLACEMENT_AFTER_MS

    /** Scale the parent, never the bottom-aligned model's one-time origin offset. */
    fun heightScale(targetMeters: Float, boundsHeight: Float): Float {
        require(targetMeters.isFinite() && targetMeters > 0f)
        require(boundsHeight.isFinite() && boundsHeight > 0f)
        return targetMeters / boundsHeight
    }

    fun walkDistance(sinceLanding: Float, landingDuration: Float): Float =
        WALK_METERS * ((sinceLanding - landingDuration) / WALK_SECONDS).coerceIn(0f, 1f)

    /** A repeated camera timestamp is not a new image (notably at the end of playback). */
    class CameraImages {
        private var timestampNs = 0L
        private var freshAtMillis: Long? = null

        fun observe(timestampNs: Long, nowMillis: Long) {
            if (timestampNs <= 0L || timestampNs == this.timestampNs) return
            this.timestampNs = timestampNs
            freshAtMillis = nowMillis
        }

        fun isFresh(nowMillis: Long): Boolean = freshAtMillis?.let {
            nowMillis - it in 0L..500L
        } ?: false
    }

    /** Metre-space choreography, frozen in the anchor's coordinates at placement time. */
    data class FloorLayout(
        val walkX: Float, val walkZ: Float,
        val backX: Float, val backZ: Float,
        val cameraX: Float, val cameraZ: Float,
        val beaconX: Float, val beaconZ: Float,
    ) {
        // The GLB faces local +Z. Turning the parent leaves its authored foot origin intact.
        val walkYaw: Float get() = yaw(walkX, walkZ)
        fun facingYaw(distance: Float): Float = yaw(cameraX - walkX * distance, cameraZ - walkZ * distance)
        private fun yaw(x: Float, z: Float): Float =
            kotlin.math.atan2(x, z) * 180f / kotlin.math.PI.toFloat()
    }

    data class FloorPlacement<A : Any>(val anchor: A, val layout: FloorLayout)

    /** Return a new placement only if the stage has no anchor and creation succeeds. */
    fun <A : Any> placeFloorOnce(
        current: FloorPlacement<A>?, layout: FloorLayout, createAnchor: () -> A?,
    ): FloorPlacement<A>? = if (current == null) createAnchor()?.let { FloorPlacement(it, layout) } else null

    /** Walk toward the view centre; a centred landing takes only a 12 cm step to screen-right. */
    fun floorLayout(
        backX: Float, backZ: Float, rightX: Float, rightZ: Float,
        cameraX: Float, cameraZ: Float, capture: Boolean = false,
    ): FloorLayout {
        val backLength = kotlin.math.hypot(backX, backZ)
        val rightLength = kotlin.math.hypot(rightX, rightZ)
        val bx: Float
        val bz: Float
        if (backLength > 0.0001f) {
            bx = backX / backLength; bz = backZ / backLength
        } else if (rightLength > 0.0001f) {
            // Looking straight down: the projected camera X axis still defines the frame.
            bx = -rightZ / rightLength; bz = rightX / rightLength
        } else {
            bx = 0f; bz = 1f
        }
        // Camera +Z points backward. Resolve its floor perpendicular against display-right,
        // then choose the sign that reduces the landing's horizontal camera-space offset.
        val handedness = if (bz * rightX - bx * rightZ < 0f) -1f else 1f
        val rx = bz * handedness
        val rz = -bx * handedness
        // The capture mark is left of centre. Step right, away from the crop's left edge.
        val towardCentre = if (!capture && cameraX * rx + cameraZ * rz < -0.0001f) -1f else 1f
        val wx = rx * towardCentre
        val wz = rz * towardCentre
        return FloorLayout(wx, wz, bx, bz, cameraX, cameraZ,
            wx * (WALK_METERS - BEACON_SIDE_METERS) - bx * BEACON_BEHIND_METERS,
            wz * (WALK_METERS - BEACON_SIDE_METERS) - bz * BEACON_BEHIND_METERS)
    }

    /** Bound the jump at the landing mark and the sweep of the full walk through the wave. */
    fun captureExplorerFits(
        floor: FloorLayout, frame: MeshyCaptureFrame,
        project: (x: Float, y: Float, z: Float) -> Pair<Float, Float>?,
    ): Boolean {
        val captionTop = frame.y(CAPTION_Y - CAPTION_CLEARANCE)
        fun fits(walk: Float, y: Float, radius: Float): Boolean =
            listOf(-radius, radius).all { side ->
                listOf(-radius, radius).all { back ->
                    val x = floor.walkX * (walk + side) + floor.backX * back
                    val z = floor.walkZ * (walk + side) + floor.backZ * back
                    val point = project(x, y, z)
                    point != null && point.second <= captionTop &&
                        frame.contains(point.first, point.second, SUBJECT_MARGIN)
                }
            }
        // The straight walk is bounded by the envelopes at its endpoints.
        return fits(0f, 0f, EXPLORER_FEET_RADIUS) && fits(0f, EXPLORER_JUMP_TOP, EXPLORER_RADIUS) &&
            fits(WALK_METERS, 0f, EXPLORER_FEET_RADIUS) && fits(WALK_METERS, EXPLORER_WAVE_TOP, EXPLORER_RADIUS)
    }

    /** Keep the beacon 30 cm from the explorer, swinging farther into the room if needed. */
    fun captureBeacon(
        floor: FloorLayout, frame: MeshyCaptureFrame,
        project: (x: Float, y: Float, z: Float) -> Pair<Float, Float>?,
    ): FloorLayout? {
        val x = floor.walkX * WALK_METERS
        val z = floor.walkZ * WALK_METERS
        val explorer = project(x, 0f, z) ?: return null
        for (degrees in 15..80 step 5) {
            val angle = Math.toRadians(degrees.toDouble())
            val right = BEACON_SIDE_METERS * kotlin.math.cos(angle).toFloat()
            val depth = BEACON_SIDE_METERS * kotlin.math.sin(angle).toFloat()
            val beaconX = x + floor.walkX * right - floor.backX * depth
            val beaconZ = z + floor.walkZ * right - floor.backZ * depth
            val centre = project(beaconX, 0f, beaconZ) ?: continue
            if (centre.first <= explorer.first) continue
            val fits = beaconCorners.all { (dx, y, dz) ->
                val corner = project(beaconX + dx, y, beaconZ + dz)
                corner != null && frame.contains(corner.first, corner.second, SUBJECT_MARGIN)
            }
            if (fits) return floor.copy(beaconX = beaconX, beaconZ = beaconZ)
        }
        return null
    }

    private val beaconCorners = listOf(-BEACON_RADIUS, BEACON_RADIUS).flatMap { x ->
        listOf(0f, BEACON_HEIGHT).flatMap { y ->
            listOf(-BEACON_RADIUS, BEACON_RADIUS).map { z -> Triple(x, y, z) }
        }
    }

    fun animation(sinceLanding: Float, landingDuration: Float, waveDuration: Float): String = when {
        sinceLanding < 0f -> "Swim_Idle"
        sinceLanding < landingDuration -> "Jumping_Down"
        sinceLanding < landingDuration + WALK_SECONDS -> "Casual_Walk"
        sinceLanding < landingDuration + WALK_SECONDS + waveDuration -> "Big_Wave_Hello"
        else -> "Idle"
    }

    private fun beaconStart(landingDuration: Float, waveDuration: Float): Float =
        landingDuration + WALK_SECONDS + waveDuration + BEACON_DELAY

    fun beaconDue(sinceLanding: Float, landingDuration: Float, waveDuration: Float): Boolean =
        sinceLanding >= beaconStart(landingDuration, waveDuration)

    /** Clip-local time follows the content clock, so tracking loss cannot consume a gesture. */
    fun animationTime(sinceLanding: Float, landingDuration: Float, waveDuration: Float): Float = when {
        sinceLanding < landingDuration -> sinceLanding.coerceAtLeast(0f)
        sinceLanding < landingDuration + WALK_SECONDS -> sinceLanding - landingDuration
        sinceLanding < landingDuration + WALK_SECONDS + waveDuration -> sinceLanding - landingDuration - WALK_SECONDS
        else -> sinceLanding - landingDuration - WALK_SECONDS - waveDuration
    }

    /** Slow drift in metres, shared by the hero and the camera's aim. */
    fun drift(seconds: Float): Float = kotlin.math.sin(seconds * 0.45f) * 0.012f

    // World-space keys let the existing Cosmos evaluator handle the lens, roll and splines.
    val shots = listOf(
        shot(
            key(0f, -0.40f, 0.20f, 1.25f, EXPLORER_X, 0.13f, 0f, 28f, -4f, R.string.demo_meshy_voyage_caption_generated),
            key(3f, -0.22f, 0.18f, 1.80f, EXPLORER_X, 0.13f, 0f, 46f, 4f),
        ),
        shot(
            key(0f, 0.44f, 0.25f, 1.05f, BEACON_X, 0.15f, BEACON_Z, 28f, 4f, R.string.demo_meshy_voyage_caption_lit),
            key(3f, 0.20f, 0.23f, 1.50f, BEACON_X, 0.15f, BEACON_Z, 46f, -4f),
        ),
        shot(
            key(0f, 0.09f, 0.47f, 2.06f, 0f, 0.13f, -0.25f, 22f, -2f, R.string.demo_meshy_voyage_caption_lit),
            key(2.5f, -0.09f, 0.44f, 2.38f, 0f, 0.13f, -0.25f, 25f, 2f),
        ),
    )

    fun shotStart(index: Int): Float = when (index) {
        0 -> 0f
        1 -> shots[0].seconds
        else -> ORBIT_END - shots.last().seconds
    }

    fun shotIndex(seconds: Float): Int = when {
        seconds < shotStart(1) -> 0
        seconds < shotStart(2) -> 1
        else -> 2
    }

    /** The closer trio uses the capture aspect as its reference even on narrower windows. */
    fun cameraAspect(index: Int, aspect: Float): Float =
        if (index == shots.lastIndex) aspect * (CosmosVoyageCamera.REFERENCE_ASPECT / MESHY_CAPTURE_ASPECT)
        else aspect

    private fun shot(a: VoyageKey, b: VoyageKey) = VoyageShot(CosmosScene.Galaxy, listOf(a, b))

    // The Cosmos evaluator requires a caption on each shot's first key (#5707).
    // Meshy draws its own caption (captionRes), so these only mirror it.
    private fun key(t: Float, x: Float, y: Float, z: Float, tx: Float, ty: Float, tz: Float,
                    focal: Float, roll: Float, @StringRes caption: Int? = null) = VoyageKey(
        at = t, anchor = VoyageAnchor.World, eye = floatArrayOf(x, y, z),
        target = floatArrayOf(tx, ty, tz), focal = focal, roll = roll, caption = caption,
    )
}
