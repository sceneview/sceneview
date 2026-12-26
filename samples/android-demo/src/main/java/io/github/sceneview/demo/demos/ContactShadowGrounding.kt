package io.github.sceneview.demo.demos

import androidx.annotation.StringRes
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demos.internal.DemoMath
import io.github.sceneview.demo.demos.internal.OrbitPose
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.node.ContactShadowContext
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

internal val CONTACT_SHADOW_INTENSITY_RANGE: ClosedFloatingPointRange<Float> = 0.25f..1.0f
internal const val CONTACT_DEFAULT_INTENSITY: Float = 0.96f

internal const val CONTACT_STUDIO_BOUNCE_PERIOD_NANOS: Long = 3_200_000_000L
internal const val CONTACT_STUDIO_MAX_LIFT_METERS: Float = 0.16f
internal const val CONTACT_MAX_MANUAL_GAP_METERS: Float = 0.18f
internal const val CONTACT_CORE_FADE_DISTANCE_METERS: Float = 0.068f
internal const val CONTACT_OPENING_DROP_METERS: Float = 0.12f

// `contact_shadow.mat` adds +0.005 m along `normal` in model space. Two ordered layers
// (+1.2 mm broad penumbra and +2.6 mm tight foot crease) prevent z-fighting and Mach bands
// while keeping the ceramic foot flush at +3.6 mm.
internal const val CONTACT_SHADOW_OUTER_LIFT_OFFSET_METERS: Float = -0.0038f
internal const val CONTACT_SHADOW_CORE_LIFT_OFFSET_METERS: Float = -0.0024f
internal const val CONTACT_SURFACE_REST_CLEARANCE_METERS: Float = 0.0036f

internal const val CONTACT_PAIR_HALF_X_METERS: Float = 0.172f
internal const val CONTACT_PAIR_YAW_DEGREES: Float = -18f
internal const val CONTACT_SUBJECT_Z_METERS: Float = 0f

internal const val CONTACT_FLOOR_OUTER_QUAD_METERS: Float = 0.70f
internal const val CONTACT_FLOOR_OUTER_FADE_METERS: Float = 0.258f
internal const val CONTACT_TABLE_OUTER_QUAD_METERS: Float = 0.56f
internal const val CONTACT_TABLE_OUTER_FADE_METERS: Float = 0.205f
internal const val CONTACT_TABLE_HALF_DEPTH_METERS: Float = 0.31f

internal const val CONTACT_CLOCK_ASSET: String = "models/polyhaven_wall_clock.glb"
internal const val CONTACT_CLOCK_SIZE_METERS: Float = 0.34f
internal const val CONTACT_CLOCK_PAIR_HALF_X_METERS: Float = 0.225f
internal const val CONTACT_CLOCK_Y_METERS: Float = 0.18f
internal const val CONTACT_WALL_OUTER_QUAD_METERS: Float = 0.54f
internal const val CONTACT_WALL_OUTER_RADIUS_METERS: Float = 0.115f
internal const val CONTACT_WALL_OUTER_FADE_METERS: Float = 0.115f

// Soft side-upper key sculpts the porcelain form without washing out the ShowroomStage floor.
internal val CONTACT_KEY_LIGHT_DIRECTION: Direction = Direction(-0.62f, -0.44f, -0.65f)
internal val CONTACT_WALL_LIGHT_DIRECTION: Direction = Direction(0.14f, -0.94f, -0.31f)

// Nearly vertical studio softbox direction for shadow drift so elevating an object shifts its
// shadow subtly without sliding it off-screen or past the back edge of the tabletop.
internal val CONTACT_SHADOW_LIGHT_DIRECTION: Direction = Direction(-0.22f, -0.95f, -0.22f)

// Tap-to-hop ballistic physics: ~15 cm apex from rest, capped at CONTACT_MAX_MANUAL_GAP_METERS.
internal const val CONTACT_HOP_INITIAL_VELOCITY: Float = 1.15f
internal const val CONTACT_HOP_GRAVITY: Float = 4.4f
internal const val CONTACT_HOP_RESTITUTION: Float = 0.28f

// First-open tactile entrance: drops from 12 cm onto the floor with a soft micro-rebound.
internal const val CONTACT_DROP_INITIAL_VELOCITY: Float = 0.10f
internal const val CONTACT_DROP_FIRST_LANDING_SECONDS: Float = 0.212f
internal const val CONTACT_DROP_REBOUND_VELOCITY: Float = 0.36f
internal const val CONTACT_DROP_TOTAL_SECONDS: Float =
    CONTACT_DROP_FIRST_LANDING_SECONDS + (2f * CONTACT_DROP_REBOUND_VELOCITY) / CONTACT_HOP_GRAVITY

/** Surface context showcased on screen; each maps directly to an SDK [ContactShadowContext]. */
internal enum class ContactShadowSurfaceMode(
    val shadowContext: ContactShadowContext,
    @param:StringRes val labelRes: Int,
) {
    Floor(ContactShadowContext.Floor, R.string.ar_placement_floor),
    Table(ContactShadowContext.TableTop, R.string.ui_table),
    Wall(ContactShadowContext.Wall, R.string.ar_placement_wall),
}

/** Named QA capture state selected via `--es qa_state <name>` in debug QA launches. */
internal data class ContactShadowQaPreset(
    val surfaceMode: ContactShadowSurfaceMode,
    val liftMeters: Float = 0f,
)

/** Parses a debug `qa_state` string into a deterministic capture preset, or `null` if unknown. */
internal fun contactShadowQaPreset(qaState: String?): ContactShadowQaPreset? = when (qaState) {
    "floor" -> ContactShadowQaPreset(ContactShadowSurfaceMode.Floor, 0f)
    "table" -> ContactShadowQaPreset(ContactShadowSurfaceMode.Table, 0f)
    "wall" -> ContactShadowQaPreset(ContactShadowSurfaceMode.Wall, 0f)
    "floor_lift" -> ContactShadowQaPreset(ContactShadowSurfaceMode.Floor, CONTACT_MAX_MANUAL_GAP_METERS)
    "table_lift" -> ContactShadowQaPreset(ContactShadowSurfaceMode.Table, 0.10f)
    "wall_lift" -> ContactShadowQaPreset(ContactShadowSurfaceMode.Wall, CONTACT_MAX_MANUAL_GAP_METERS)
    else -> null
}

/** Locale-aware percentage label for the shadow intensity slider (e.g. `"96%"` in EN, `"96 %"` in FR). */
internal fun formatShadowIntensityPercent(intensity: Float, locale: Locale = Locale.getDefault()): String {
    val clamped = if (intensity.isFinite()) intensity.coerceIn(0f, 1f) else 0f
    return NumberFormat.getPercentInstance(locale).apply {
        maximumFractionDigits = 0
        minimumFractionDigits = 0
    }.format(clamped.toDouble())
}

/** A fitted subject aligned to its resting plane, independent of its asset pivot. */
internal data class ContactShadowGrounding(
    val scale: Float,
    val offset: Position,
    val height: Float,
)

/** Aligns the asset's bottom face (`y = 0`) to the parent origin. */
internal fun contactShadowGrounding(center: Position, halfExtent: Size, sizeMeters: Float): ContactShadowGrounding =
    fitSubjectToPlane(center, halfExtent, sizeMeters, alignWallBack = false)

/** Aligns the asset's back face (`z = 0`) to the parent origin for wall-mounted props. */
internal fun contactWallGrounding(center: Position, halfExtent: Size, sizeMeters: Float): ContactShadowGrounding =
    fitSubjectToPlane(center, halfExtent, sizeMeters, alignWallBack = true)

private fun fitSubjectToPlane(
    center: Position,
    halfExtent: Size,
    sizeMeters: Float,
    alignWallBack: Boolean,
): ContactShadowGrounding {
    val longest = 2f * maxOf(halfExtent.x, halfExtent.y, halfExtent.z)
    val scale = if (longest.isFinite() && longest > 0f) sizeMeters / longest else 1f
    val yOffset = if (alignWallBack) -center.y * scale else -(center.y - halfExtent.y) * scale
    val zOffset = if (alignWallBack) -(center.z - halfExtent.z) * scale else -center.z * scale
    return ContactShadowGrounding(
        scale = scale,
        offset = Position(-center.x * scale, yOffset, zOffset),
        height = 2f * halfExtent.y * scale,
    )
}

/**
 * World position and planar GPU scale for the outer contact shadow layer.
 *
 * Keeps the quad's `size` and `footprint` constant across animation frames while keeping the
 * Table penumbra inside the tabletop bounds and the Wall halo clear of the right clock.
 */
internal data class ContactShadowPlacement(
    val centerX: Float,
    val centerY: Float,
    val centerZ: Float,
    val spread: Float,
    val worldFadeRadius: Float,
)

internal fun contactShadowPlacement(
    mode: ContactShadowSurfaceMode,
    gapMeters: Float,
): ContactShadowPlacement {
    val safeGap = gapMeters.coerceAtLeast(0f)
    return when (mode) {
        ContactShadowSurfaceMode.Floor -> {
            val spread = DemoMath.groundingSpread(safeGap)
            val (dx, dz) = DemoMath.groundingShadowOffset(
                height = safeGap,
                lightDirX = CONTACT_SHADOW_LIGHT_DIRECTION.x,
                lightDirY = CONTACT_SHADOW_LIGHT_DIRECTION.y,
                lightDirZ = CONTACT_SHADOW_LIGHT_DIRECTION.z,
            )
            ContactShadowPlacement(
                centerX = -CONTACT_PAIR_HALF_X_METERS + dx,
                centerY = CONTACT_SHADOW_OUTER_LIFT_OFFSET_METERS,
                centerZ = CONTACT_SUBJECT_Z_METERS + dz,
                spread = spread,
                worldFadeRadius = (CONTACT_FLOOR_OUTER_FADE_METERS + 0.001f) * spread,
            )
        }

        ContactShadowSurfaceMode.Table -> {
            val liftFraction = (safeGap / DemoMath.CONTACT_BOUNCE_MAX_HEIGHT_METERS).coerceIn(0f, 1f)
            val spread = 1f + 0.30f * liftFraction
            val (dx, dz) = DemoMath.groundingShadowOffset(
                height = safeGap,
                lightDirX = CONTACT_SHADOW_LIGHT_DIRECTION.x,
                lightDirY = CONTACT_SHADOW_LIGHT_DIRECTION.y,
                lightDirZ = CONTACT_SHADOW_LIGHT_DIRECTION.z,
            )
            val fadeRadius = (CONTACT_TABLE_OUTER_FADE_METERS + 0.001f) * spread
            val minZ = -CONTACT_TABLE_HALF_DEPTH_METERS + fadeRadius + 0.01f
            ContactShadowPlacement(
                centerX = -CONTACT_PAIR_HALF_X_METERS + dx,
                centerY = CONTACT_SHADOW_OUTER_LIFT_OFFSET_METERS,
                centerZ = (CONTACT_SUBJECT_Z_METERS + dz).coerceAtLeast(minZ),
                spread = spread,
                worldFadeRadius = fadeRadius,
            )
        }

        ContactShadowSurfaceMode.Wall -> {
            val wallGap = safeGap * 0.65f
            val liftFraction = (wallGap / CONTACT_MAX_MANUAL_GAP_METERS).coerceIn(0f, 1f)
            val spread = 1f + 0.28f * liftFraction
            // Round halo pushed gently below the clock (ceiling lamp cue) and drifting slightly
            // left as the clock lifts so it fades cleanly to 0 before the right clock or quad edge.
            val dx = -wallGap * 0.16f
            val dy = -(0.024f + wallGap * 0.28f)
            ContactShadowPlacement(
                centerX = -CONTACT_CLOCK_PAIR_HALF_X_METERS + dx,
                centerY = CONTACT_CLOCK_Y_METERS + dy,
                centerZ = CONTACT_SHADOW_OUTER_LIFT_OFFSET_METERS,
                spread = spread,
                worldFadeRadius = (CONTACT_WALL_OUTER_RADIUS_METERS + CONTACT_WALL_OUTER_FADE_METERS) * spread,
            )
        }
    }
}

/** Dwell-then-lift continuous bounce curve (`0..maxLiftMeters`). */
internal fun contactStudioLift(
    elapsedNanos: Long,
    maxLiftMeters: Float = CONTACT_STUDIO_MAX_LIFT_METERS,
): Float {
    val dwellFraction = 0.34f
    val normalized = (((elapsedNanos % CONTACT_STUDIO_BOUNCE_PERIOD_NANOS) +
        CONTACT_STUDIO_BOUNCE_PERIOD_NANOS) % CONTACT_STUDIO_BOUNCE_PERIOD_NANOS) /
        CONTACT_STUDIO_BOUNCE_PERIOD_NANOS.toFloat()
    if (normalized <= dwellFraction) return 0f
    val arch = ((normalized - dwellFraction) / (1f - dwellFraction)).coerceIn(0f, 1f)
    return sin(PI * arch.toDouble()).toFloat().coerceAtLeast(0f).pow(1.6f) * maxLiftMeters
}

/**
 * Initial upward velocity for a tap-to-hop launched from [startHeightMeters], bounded so rapid
 * taps or tapping at Lift max never push the apex past [CONTACT_MAX_MANUAL_GAP_METERS].
 */
internal fun contactHopLaunchVelocity(startHeightMeters: Float = 0f): Float {
    val h0 = startHeightMeters.coerceIn(0f, CONTACT_MAX_MANUAL_GAP_METERS)
    val headroom = (CONTACT_MAX_MANUAL_GAP_METERS - h0).coerceAtLeast(0f)
    return sqrt(2f * CONTACT_HOP_GRAVITY * headroom).coerceAtMost(CONTACT_HOP_INITIAL_VELOCITY)
}

/** First landing time for a bounded ballistic hop launched from [startHeightMeters]. */
internal fun contactHopFirstLandingSeconds(startHeightMeters: Float = 0f): Float {
    val h0 = startHeightMeters.coerceIn(0f, CONTACT_MAX_MANUAL_GAP_METERS)
    val v0 = contactHopLaunchVelocity(h0)
    return (v0 + sqrt(v0 * v0 + 2f * CONTACT_HOP_GRAVITY * h0)) / CONTACT_HOP_GRAVITY
}

/** Total duration (first arc + damped micro-rebound) for a hop launched from [startHeightMeters]. */
internal fun contactHopTotalSeconds(startHeightMeters: Float = 0f): Float {
    val h0 = startHeightMeters.coerceIn(0f, CONTACT_MAX_MANUAL_GAP_METERS)
    val v0 = contactHopLaunchVelocity(h0)
    val t1 = contactHopFirstLandingSeconds(h0)
    val impactV = CONTACT_HOP_GRAVITY * t1 - v0
    val reboundV = impactV * CONTACT_HOP_RESTITUTION
    return t1 + (2f * reboundV) / CONTACT_HOP_GRAVITY
}

/**
 * One-shot weighted gravity hop triggered on tap. Launching from [startHeightMeters] continues
 * smoothly from the current height while clamping the apex strictly within [CONTACT_MAX_MANUAL_GAP_METERS].
 */
internal fun contactGravityHopHeight(
    elapsedSeconds: Float,
    startHeightMeters: Float = 0f,
): Float {
    val h0 = startHeightMeters.coerceIn(0f, CONTACT_MAX_MANUAL_GAP_METERS)
    if (elapsedSeconds <= 0f) return h0
    val v0 = contactHopLaunchVelocity(h0)
    val t1 = contactHopFirstLandingSeconds(h0)
    val total = contactHopTotalSeconds(h0)
    if (elapsedSeconds >= total) return 0f
    return if (elapsedSeconds < t1) {
        (h0 + v0 * elapsedSeconds - 0.5f * CONTACT_HOP_GRAVITY * elapsedSeconds * elapsedSeconds)
            .coerceIn(0f, CONTACT_MAX_MANUAL_GAP_METERS)
    } else {
        val dt = elapsedSeconds - t1
        val impactV = CONTACT_HOP_GRAVITY * t1 - v0
        val reboundV = impactV * CONTACT_HOP_RESTITUTION
        (reboundV * dt - 0.5f * CONTACT_HOP_GRAVITY * dt * dt).coerceAtLeast(0f)
    }
}

/** One-shot opening drop (`12 cm` down to `0` with a crisp micro-rebound) for live users. */
internal fun contactOpeningDropHeight(elapsedSeconds: Float): Float {
    if (elapsedSeconds <= 0f) return CONTACT_OPENING_DROP_METERS
    if (elapsedSeconds >= CONTACT_DROP_TOTAL_SECONDS) return 0f
    return if (elapsedSeconds < CONTACT_DROP_FIRST_LANDING_SECONDS) {
        (CONTACT_OPENING_DROP_METERS -
            CONTACT_DROP_INITIAL_VELOCITY * elapsedSeconds -
            0.5f * CONTACT_HOP_GRAVITY * elapsedSeconds * elapsedSeconds).coerceAtLeast(0f)
    } else {
        val dt = elapsedSeconds - CONTACT_DROP_FIRST_LANDING_SECONDS
        (CONTACT_DROP_REBOUND_VELOCITY * dt - 0.5f * CONTACT_HOP_GRAVITY * dt * dt).coerceAtLeast(0f)
    }
}

/** Tight foot-to-surface crease multiplier (`1` when flush, `0` once lifted past core fade). */
internal fun contactCoreFactor(
    gapMeters: Float,
    fadeDistanceMeters: Float = CONTACT_CORE_FADE_DISTANCE_METERS,
): Float {
    if (fadeDistanceMeters <= 0f) return if (gapMeters <= 0f) 1f else 0f
    val normalized = (gapMeters / fadeDistanceMeters).coerceIn(0f, 1f)
    return (1f - normalized).pow(2.2f)
}

/**
 * Framing derived from the live viewport aspect ratio and orientation.
 *
 * Non-compact viewports (phones, unfolded foldables, and tablets) take the maximum of width fit
 * and height fit for the 0.62 m lifted vessel height so neither narrow phones nor wide tablets
 * clip the rims or shadows at max Lift. Sideways compact phones (`strip = true`) use a dedicated
 * band-fitted pose above the single-row landscape controls.
 */
internal fun contactShadowHomePose(
    mode: ContactShadowSurfaceMode,
    strip: Boolean = false,
    viewportAspect: Float = if (strip) 2.22f else 0.45f,
): OrbitPose {
    val tanHalfV = 12f / 28f
    val tanHalfH = viewportAspect.coerceIn(0.38f, 2.4f) * tanHalfV
    return when (mode) {
        ContactShadowSurfaceMode.Floor -> if (strip) {
            OrbitPose(Position(0f, -0.04f, 0f), azimuthDegrees = 0f, elevationDegrees = 20f, distance = 1.88f)
        } else {
            OrbitPose(
                target = Position(0f, 0.130f, 0f),
                azimuthDegrees = 0f,
                elevationDegrees = 25f,
                distance = maxOf(0.352f / tanHalfH, 0.69f / tanHalfV),
            )
        }

        ContactShadowSurfaceMode.Table -> if (strip) {
            OrbitPose(Position(0f, -0.04f, 0f), azimuthDegrees = 0f, elevationDegrees = 22f, distance = 1.82f)
        } else {
            OrbitPose(
                target = Position(0f, 0.125f, 0f),
                azimuthDegrees = 0f,
                elevationDegrees = 26f,
                distance = maxOf(0.340f / tanHalfH, 0.67f / tanHalfV),
            )
        }

        ContactShadowSurfaceMode.Wall -> if (strip) {
            OrbitPose(Position(0f, 0.02f, 0f), azimuthDegrees = -6f, elevationDegrees = 4f, distance = 1.92f)
        } else {
            OrbitPose(
                target = Position(0f, 0.125f, 0f),
                azimuthDegrees = -6f,
                elevationDegrees = 5f,
                distance = maxOf(0.475f / tanHalfH, 0.60f / tanHalfV),
            )
        }
    }
}
