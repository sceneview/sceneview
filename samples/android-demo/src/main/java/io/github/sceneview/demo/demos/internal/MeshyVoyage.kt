package io.github.sceneview.demo.demos.internal

/** The capture clock pauses at the AR cut until a real floor placement exists. */
internal object MeshyVoyage {
    const val ORBIT_END = 12f
    const val AR_START = 16f
    const val CARD_START = 32f
    const val END = 35f
    const val EXPLORER_HEIGHT = 0.25f
    const val BEACON_HEIGHT = 0.20f
    const val WALK_SECONDS = 3f
    const val WALK_METERS = 0.25f
    const val BEACON_DELAY = 4f
    val animationNames = listOf("Swim_Idle", "Jumping_Down", "Casual_Walk", "Big_Wave_Hello", "Idle")

    enum class Act(val title: String) {
        Orbit("Forged in Orbit"), Warp("Warp to Reality"), Floor("Live on Your Floor"),
    }

    fun act(seconds: Float): Act = when {
        seconds < ORBIT_END -> Act.Orbit
        seconds < AR_START -> Act.Warp
        else -> Act.Floor
    }

    /** Same one-second caption lead as Cosmos; the AR caption waits for the clean cut. */
    fun caption(seconds: Float): String = when {
        seconds < 6f - CosmosVoyageCamera.CAPTION_LEAD_SECONDS -> "Generated with Meshy API"
        seconds < ORBIT_END - CosmosVoyageCamera.CAPTION_LEAD_SECONDS -> "Lit & bloomed in SceneView"
        seconds < AR_START -> "Jumping into your room…"
        else -> "Real scale · 60 fps on Android"
    }

    fun showCard(seconds: Float): Boolean = seconds in CARD_START..END

    /** Scale the parent, never the bottom-aligned model's one-time origin offset. */
    fun heightScale(targetMeters: Float, boundsHeight: Float): Float {
        require(targetMeters.isFinite() && targetMeters > 0f)
        require(boundsHeight.isFinite() && boundsHeight > 0f)
        return targetMeters / boundsHeight
    }

    fun walkDistance(sinceLanding: Float, landingDuration: Float): Float =
        WALK_METERS * ((sinceLanding - landingDuration) / WALK_SECONDS).coerceIn(0f, 1f)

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
            key(0f, -0.22f, 0.24f, 0.55f, -0.18f, 0.20f, 0f, 28f, -4f),
            key(4f, -0.10f, 0.25f, 0.43f, -0.18f, 0.20f, 0f, 46f, 4f),
        ),
        shot(
            key(0f, 0.38f, 0.19f, 0.60f, 0.22f, 0.16f, -0.10f, 28f, 4f),
            key(4f, 0.14f, 0.24f, 0.47f, 0.22f, 0.16f, -0.10f, 46f, -4f),
        ),
        shot(
            key(0f, 1.4f, 0.65f, 2.4f, 0f, 0.05f, -0.25f, 28f, -2f),
            key(4f, -1.2f, 0.48f, 2.2f, 0f, 0.05f, -0.25f, 32f, 2f),
        ),
    )

    fun shotIndex(seconds: Float): Int = (seconds / 4f).toInt().coerceIn(0, shots.lastIndex)

    private fun shot(a: VoyageKey, b: VoyageKey) = VoyageShot(CosmosScene.Galaxy, listOf(a, b))

    private fun key(t: Float, x: Float, y: Float, z: Float, tx: Float, ty: Float, tz: Float,
                    focal: Float, roll: Float) = VoyageKey(
        at = t, anchor = VoyageAnchor.World, eye = floatArrayOf(x, y, z),
        target = floatArrayOf(tx, ty, tz), focal = focal, roll = roll,
    )
}
