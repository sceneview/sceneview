package io.github.sceneview.demo.demos.internal

import androidx.annotation.StringRes
import io.github.sceneview.demo.R

/** Orbit time and placement-relative performance time; a surface wait consumes no AR content. */
internal object MeshyVoyage {
    const val ORBIT_END = 12f
    const val AR_START = 16f
    const val MIN_PERFORMANCE_SECONDS = 12f
    const val CARD_SECONDS = 3f
    const val BEACON_HOLD_SECONDS = 1f
    const val INSTANT_PLACEMENT_AFTER_MS = 2_500L
    const val PLACEMENT_TIMEOUT_MS = 8_000L
    const val INSTANT_DISTANCE_METERS = 1.1f
    const val EXPLORER_HEIGHT = 0.25f
    const val BEACON_HEIGHT = 0.20f
    const val WALK_SECONDS = 3f
    const val WALK_METERS = 0.12f
    const val LANDING_SCREEN_X = 0.5f
    const val LANDING_SCREEN_Y = 0.52f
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

    /** Same caption lead as Cosmos; reality is only advertised after placement. */
    @StringRes
    fun captionRes(seconds: Float, sinceLanding: Float): Int = when {
        seconds < 6f - CosmosVoyageCamera.CAPTION_LEAD_SECONDS -> R.string.demo_meshy_voyage_caption_generated
        seconds < ORBIT_END - CosmosVoyageCamera.CAPTION_LEAD_SECONDS -> R.string.demo_meshy_voyage_caption_lit
        seconds < AR_START || sinceLanding < 0f -> R.string.demo_meshy_voyage_caption_arriving
        else -> R.string.demo_meshy_voyage_caption_real_scale
    }

    fun sinceLanding(seconds: Float, placedAt: Float?): Float =
        placedAt?.let { (seconds - it).coerceAtLeast(0f) } ?: -1f

    /** Keep the full wave and a readable beacon beat, even if a future asset has longer clips. */
    fun cardStart(landingDuration: Float, waveDuration: Float): Float = maxOf(
        MIN_PERFORMANCE_SECONDS,
        landingDuration + WALK_SECONDS + waveDuration + BEACON_DELAY + BEACON_HOLD_SECONDS,
    )

    fun showCard(sinceLanding: Float, cardStart: Float): Boolean = sinceLanding >= cardStart

    /** Foreground wait is independent of the content clock, which stops before landing. */
    data class PlacementWait(val elapsedMillis: Long = 0L, val trackingMillis: Long = 0L)

    fun advancePlacementWait(wait: PlacementWait, deltaMillis: Long, cameraTracking: Boolean): PlacementWait {
        val delta = deltaMillis.coerceAtLeast(0L)
        return PlacementWait(wait.elapsedMillis + delta,
            wait.trackingMillis + if (cameraTracking) delta else 0L)
    }

    /** Consult only after trying the shared usable-plane policy; never replace an anchor. */
    fun instantPlacementDue(
        wait: PlacementWait, capture: Boolean, tapped: Boolean,
        cameraTracking: Boolean, hasAnchor: Boolean,
    ): Boolean = !hasAnchor && cameraTracking &&
        (if (capture) wait.trackingMillis >= INSTANT_PLACEMENT_AFTER_MS else tapped)

    /** A camera that never tracks must still let a capture reach its closing card. */
    fun placementExpired(wait: PlacementWait, capture: Boolean, hasAnchor: Boolean): Boolean =
        capture && !hasAnchor && wait.elapsedMillis >= PLACEMENT_TIMEOUT_MS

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
    ) {
        // The GLB faces local +Z. Turning the parent leaves its authored foot origin intact.
        val walkYaw: Float get() = yaw(walkX, walkZ)
        fun facingYaw(distance: Float): Float = yaw(cameraX - walkX * distance, cameraZ - walkZ * distance)
        // Opposite side of the landing mark, 30 cm from the final explorer, plus depth.
        val beaconX: Float get() = walkX * (WALK_METERS - BEACON_SIDE_METERS) - backX * BEACON_BEHIND_METERS
        val beaconZ: Float get() = walkZ * (WALK_METERS - BEACON_SIDE_METERS) - backZ * BEACON_BEHIND_METERS

        private fun yaw(x: Float, z: Float): Float =
            kotlin.math.atan2(x, z) * 180f / kotlin.math.PI.toFloat()
    }

    /** Walk toward the view centre; a centred landing takes only a 12 cm step to screen-right. */
    fun floorLayout(
        backX: Float, backZ: Float, rightX: Float, rightZ: Float,
        cameraX: Float, cameraZ: Float,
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
        val towardCentre = if (cameraX * rx + cameraZ * rz < -0.0001f) -1f else 1f
        return FloorLayout(rx * towardCentre, rz * towardCentre, bx, bz, cameraX, cameraZ)
    }

    fun animation(sinceLanding: Float, landingDuration: Float, waveDuration: Float): String = when {
        sinceLanding < 0f -> "Swim_Idle"
        sinceLanding < landingDuration -> "Jumping_Down"
        sinceLanding < landingDuration + WALK_SECONDS -> "Casual_Walk"
        sinceLanding < landingDuration + WALK_SECONDS + waveDuration -> "Big_Wave_Hello"
        else -> "Idle"
    }

    fun beaconDue(sinceLanding: Float, landingDuration: Float, waveDuration: Float): Boolean =
        sinceLanding >= landingDuration + WALK_SECONDS + waveDuration + BEACON_DELAY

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
            key(4f, -0.22f, 0.18f, 1.80f, EXPLORER_X, 0.13f, 0f, 46f, 4f),
        ),
        shot(
            key(0f, 0.44f, 0.25f, 1.05f, BEACON_X, 0.15f, BEACON_Z, 28f, 4f, R.string.demo_meshy_voyage_caption_lit),
            key(4f, 0.20f, 0.23f, 1.50f, BEACON_X, 0.15f, BEACON_Z, 46f, -4f),
        ),
        shot(
            key(0f, 0.15f, 0.65f, 3.3f, 0f, 0.13f, -0.25f, 28f, -2f, R.string.demo_meshy_voyage_caption_lit),
            key(4f, -0.15f, 0.60f, 3.8f, 0f, 0.13f, -0.25f, 32f, 2f),
        ),
    )

    fun shotIndex(seconds: Float): Int = (seconds / 4f).toInt().coerceIn(0, shots.lastIndex)

    private fun shot(a: VoyageKey, b: VoyageKey) = VoyageShot(CosmosScene.Galaxy, listOf(a, b))

    // The Cosmos evaluator requires a caption on each shot's first key (#5707).
    // Meshy draws its own caption (captionRes), so these only mirror it.
    private fun key(t: Float, x: Float, y: Float, z: Float, tx: Float, ty: Float, tz: Float,
                    focal: Float, roll: Float, @StringRes caption: Int? = null) = VoyageKey(
        at = t, anchor = VoyageAnchor.World, eye = floatArrayOf(x, y, z),
        target = floatArrayOf(tx, ty, tz), focal = focal, roll = roll, caption = caption,
    )
}
