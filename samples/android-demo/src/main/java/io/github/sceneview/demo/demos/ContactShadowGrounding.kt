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
internal const val CONTACT_WALL_OUTER_QUAD_METERS: Float = 0.48f

// Soft side-upper key sculpts the porcelain form without washing out the ShowroomStage floor.
internal val CONTACT_KEY_LIGHT_DIRECTION: Direction = Direction(-0.62f, -0.44f, -0.65f)
internal val CONTACT_WALL_LIGHT_DIRECTION: Direction = Direction(0.14f, -0.94f, -0.31f)

// Nearly vertical studio softbox direction for shadow drift so elevating an object shifts its
// shadow subtly without sliding it off-screen or past the back edge of the tabletop.
internal val CONTACT_SHADOW_LIGHT_DIRECTION: Direction = Direction(-0.22f, -0.95f, -0.22f)

// Tap-to-hop ballistic physics: ~15 cm apex followed by a crisp damped micro-rebound on landing.
internal const val CONTACT_HOP_INITIAL_VELOCITY: Float = 1.15f
internal const val CONTACT_HOP_GRAVITY: Float = 4.4f
internal const val CONTACT_HOP_RESTITUTION: Float = 0.28f
internal const val CONTACT_HOP_FIRST_LANDING_SECONDS: Float =
    (2f * CONTACT_HOP_INITIAL_VELOCITY) / CONTACT_HOP_GRAVITY
internal const val CONTACT_HOP_TOTAL_SECONDS: Float =
    CONTACT_HOP_FIRST_LANDING_SECONDS * (1f + CONTACT_HOP_RESTITUTION)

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
    Floor(
        shadowContext = ContactShadowContext.Floor,
        labelRes = R.string.ar_placement_floor,
    ),
    Table(
        shadowContext = ContactShadowContext.TableTop,
        labelRes = R.string.ui_table,
    ),
    Wall(
        shadowContext = ContactShadowContext.Wall,
        labelRes = R.string.ar_placement_wall,
    ),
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

/** A fitted subject whose bottom-centre is at the parent's origin, independent of its asset pivot. */
internal data class ContactShadowGrounding(
    val scale: Float,
    val offset: Position,
    val height: Float,
)

/** Apply this pose below the yaw/motion parent, so turning an off-centre asset keeps its base fixed. */
internal fun contactShadowGrounding(
    center: Position,
    halfExtent: Size,
    sizeMeters: Float,
): ContactShadowGrounding {
    val longest = 2f * maxOf(halfExtent.x, halfExtent.y, halfExtent.z)
    val scale = if (longest.isFinite() && longest > 0f) sizeMeters / longest else 1f
    return ContactShadowGrounding(
        scale = scale,
        offset = Position(-center.x * scale, -(center.y - halfExtent.y) * scale, -center.z * scale),
        height = 2f * halfExtent.y * scale,
    )
}

/** Back-facing bounds alignment for a vertical wall prop so its back face sits at `z = 0`. */
internal fun contactWallGrounding(
    center: Position,
    halfExtent: Size,
    sizeMeters: Float,
): ContactShadowGrounding {
    val longest = 2f * maxOf(halfExtent.x, halfExtent.y, halfExtent.z)
    val scale = if (longest.isFinite() && longest > 0f) sizeMeters / longest else 1f
    return ContactShadowGrounding(
        scale = scale,
        offset = Position(-center.x * scale, -center.y * scale, -(center.z - halfExtent.z) * scale),
        height = 2f * halfExtent.y * scale,
    )
}

/**
 * Computed world position and uniform planar scale for the outer contact shadow layer.
 *
 * Keeps the shadow quad's `size` and `footprint` constant across animation frames (driving growth
 * via node `scale` instead of rebuilding the Filament node), while keeping the Table penumbra
 * strictly inside the tabletop bounds at every lift height.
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
            val spread = 1f + 0.22f * liftFraction
            // Drift slightly left and downward with the upper-right gallery spot so the penumbra
            // never encroaches on the unshadowed twin clock at any lift height.
            val dx = -wallGap * 0.12f
            val dy = -(0.012f * spread + wallGap * 0.24f)
            ContactShadowPlacement(
                centerX = -CONTACT_CLOCK_PAIR_HALF_X_METERS + dx,
                centerY = CONTACT_CLOCK_Y_METERS + dy,
                centerZ = CONTACT_SHADOW_OUTER_LIFT_OFFSET_METERS,
                spread = spread,
                worldFadeRadius = (CONTACT_WALL_OUTER_QUAD_METERS * 0.5f) * spread,
            )
        }
    }
}

/**
 * Dwell-then-lift continuous bounce curve (`0..maxLiftMeters`).
 *
 * The subject rests solidly on the surface for the first third of every cycle so the eye locks onto
 * the crisp contact crease before watching the shadow bloom, drift, and snap shut again on landing.
 */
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

/** First landing time for a ballistic hop launched from [startHeightMeters]. */
internal fun contactHopFirstLandingSeconds(startHeightMeters: Float = 0f): Float {
    val h0 = startHeightMeters.coerceAtLeast(0f)
    val v0 = CONTACT_HOP_INITIAL_VELOCITY
    return (v0 + sqrt(v0 * v0 + 2f * CONTACT_HOP_GRAVITY * h0)) / CONTACT_HOP_GRAVITY
}

/** Total duration (first arc + damped micro-rebound) for a hop launched from [startHeightMeters]. */
internal fun contactHopTotalSeconds(startHeightMeters: Float = 0f): Float {
    val t1 = contactHopFirstLandingSeconds(startHeightMeters)
    val impactV = CONTACT_HOP_GRAVITY * t1 - CONTACT_HOP_INITIAL_VELOCITY
    val reboundV = impactV * CONTACT_HOP_RESTITUTION
    return t1 + (2f * reboundV) / CONTACT_HOP_GRAVITY
}

/**
 * One-shot weighted gravity hop triggered on tap. Launching from [startHeightMeters] lets a second
 * tap mid-air continue smoothly from the current height instead of snapping back to 0 first.
 */
internal fun contactGravityHopHeight(
    elapsedSeconds: Float,
    startHeightMeters: Float = 0f,
): Float {
    val h0 = startHeightMeters.coerceAtLeast(0f)
    if (elapsedSeconds <= 0f) return h0
    val t1 = contactHopFirstLandingSeconds(h0)
    val total = contactHopTotalSeconds(h0)
    if (elapsedSeconds >= total) return 0f
    return if (elapsedSeconds < t1) {
        val h = h0 + CONTACT_HOP_INITIAL_VELOCITY * elapsedSeconds -
            0.5f * CONTACT_HOP_GRAVITY * elapsedSeconds * elapsedSeconds
        h.coerceAtLeast(0f)
    } else {
        val dt = elapsedSeconds - t1
        val impactV = CONTACT_HOP_GRAVITY * t1 - CONTACT_HOP_INITIAL_VELOCITY
        val reboundV = impactV * CONTACT_HOP_RESTITUTION
        val h = reboundV * dt - 0.5f * CONTACT_HOP_GRAVITY * dt * dt
        h.coerceAtLeast(0f)
    }
}

/**
 * One-shot opening drop (`12 cm` down to `0` with a crisp `1.5 cm` micro-rebound) played once
 * when a live user opens the screen so they immediately feel the left object lock onto its shadow.
 */
internal fun contactOpeningDropHeight(elapsedSeconds: Float): Float {
    if (elapsedSeconds <= 0f) return CONTACT_OPENING_DROP_METERS
    if (elapsedSeconds >= CONTACT_DROP_TOTAL_SECONDS) return 0f
    return if (elapsedSeconds < CONTACT_DROP_FIRST_LANDING_SECONDS) {
        val h = CONTACT_OPENING_DROP_METERS -
            CONTACT_DROP_INITIAL_VELOCITY * elapsedSeconds -
            0.5f * CONTACT_HOP_GRAVITY * elapsedSeconds * elapsedSeconds
        h.coerceAtLeast(0f)
    } else {
        val dt = elapsedSeconds - CONTACT_DROP_FIRST_LANDING_SECONDS
        val h = CONTACT_DROP_REBOUND_VELOCITY * dt - 0.5f * CONTACT_HOP_GRAVITY * dt * dt
        h.coerceAtLeast(0f)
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
 * Upright portrait uses an elevated 25-degree pitch so the velvety contact shadow pool reads as
 * the hero beneath the tall ceramic vessels. Sideways landscape (`strip = true`) pulls back and
 * aims slightly lower so both vessels, their feet, and the full contact shadow remain strictly
 * inside the open band above the single-row landscape controls.
 */
internal fun contactShadowHomePose(
    mode: ContactShadowSurfaceMode,
    strip: Boolean = false,
    viewportAspect: Float = if (strip) 2.22f else 0.45f,
): OrbitPose {
    val tanHalfH = viewportAspect.coerceIn(0.38f, 2.4f) * (12f / 28f)
    return when (mode) {
        ContactShadowSurfaceMode.Floor -> if (strip) {
            OrbitPose(
                target = Position(0f, -0.04f, 0f),
                azimuthDegrees = 0f,
                elevationDegrees = 20f,
                distance = 1.88f,
            )
        } else {
            OrbitPose(
                target = Position(0f, 0.130f, 0f),
                azimuthDegrees = 0f,
                elevationDegrees = 25f,
                distance = (0.352f / tanHalfH).coerceAtLeast(1.05f),
            )
        }

        ContactShadowSurfaceMode.Table -> if (strip) {
            OrbitPose(
                target = Position(0f, -0.04f, 0f),
                azimuthDegrees = 0f,
                elevationDegrees = 22f,
                distance = 1.82f,
            )
        } else {
            OrbitPose(
                target = Position(0f, 0.125f, 0f),
                azimuthDegrees = 0f,
                elevationDegrees = 26f,
                distance = (0.340f / tanHalfH).coerceAtLeast(1.00f),
            )
        }

        ContactShadowSurfaceMode.Wall -> if (strip) {
            OrbitPose(
                target = Position(0f, 0.02f, 0f),
                azimuthDegrees = -6f,
                elevationDegrees = 4f,
                distance = 1.92f,
            )
        } else {
            OrbitPose(
                target = Position(0f, 0.125f, 0f),
                azimuthDegrees = -6f,
                elevationDegrees = 5f,
                distance = (0.475f / tanHalfH).coerceAtLeast(1.18f),
            )
        }
    }
}
