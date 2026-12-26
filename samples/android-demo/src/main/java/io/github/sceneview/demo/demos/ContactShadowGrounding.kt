package io.github.sceneview.demo.demos

import androidx.annotation.StringRes
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demos.internal.OrbitPose
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.node.ContactShadowContext
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

internal const val CONTACT_DEFAULT_INTENSITY: Float = 0.96f
internal const val CONTACT_MIN_INTENSITY: Float = 0.25f
internal const val CONTACT_MAX_INTENSITY: Float = 1.0f

internal const val CONTACT_STUDIO_BOUNCE_PERIOD_NANOS: Long = 3_200_000_000L
internal const val CONTACT_STUDIO_MAX_LIFT_METERS: Float = 0.16f
internal const val CONTACT_MAX_MANUAL_GAP_METERS: Float = 0.18f
internal const val CONTACT_CORE_FADE_DISTANCE_METERS: Float = 0.068f
internal const val CONTACT_OPENING_DROP_METERS: Float = 0.12f

// `contact_shadow.mat` adds +0.005 m along `normal` in model space. Two carefully ordered layers
// (+1.2 mm broad zero-plateau penumbra and +2.6 mm tight foot crease) prevent z-fighting and
// eliminate concentric Mach bands while keeping the ceramic foot flush at +3.6 mm.
internal const val CONTACT_SHADOW_OUTER_LIFT_OFFSET_METERS: Float = -0.0038f
internal const val CONTACT_SHADOW_CORE_LIFT_OFFSET_METERS: Float = -0.0024f
internal const val CONTACT_SURFACE_REST_CLEARANCE_METERS: Float = 0.0036f

internal const val CONTACT_PAIR_HALF_X_METERS: Float = 0.172f
internal const val CONTACT_PAIR_YAW_DEGREES: Float = -18f
internal const val CONTACT_SUBJECT_Z_METERS: Float = 0f

internal const val CONTACT_CLOCK_ASSET: String = "models/polyhaven_wall_clock.glb"
internal const val CONTACT_CLOCK_SIZE_METERS: Float = 0.34f
internal const val CONTACT_CLOCK_PAIR_HALF_X_METERS: Float = 0.205f
internal const val CONTACT_CLOCK_Y_METERS: Float = 0.18f

// Soft side-upper key sculpts the porcelain form without washing out the ShowroomStage floor.
internal val CONTACT_KEY_LIGHT_DIRECTION: Direction = Direction(-0.62f, -0.44f, -0.65f)
internal val CONTACT_WALL_LIGHT_DIRECTION: Direction = Direction(0.14f, -0.94f, -0.31f)

// Tap-to-hop ballistic physics: 15 cm apex followed by a crisp damped micro-rebound on landing.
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

/** Surface context showcased on screen; each maps directly to a SDK [ContactShadowContext]. */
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

/**
 * One-shot weighted gravity hop triggered on tap (`0` at start, `~15 cm` apex, crisp micro-bounce
 * on first landing, then settled at `0`).
 */
internal fun contactGravityHopHeight(elapsedSeconds: Float): Float {
    if (elapsedSeconds <= 0f || elapsedSeconds >= CONTACT_HOP_TOTAL_SECONDS) return 0f
    return if (elapsedSeconds < CONTACT_HOP_FIRST_LANDING_SECONDS) {
        val h = CONTACT_HOP_INITIAL_VELOCITY * elapsedSeconds -
            0.5f * CONTACT_HOP_GRAVITY * elapsedSeconds * elapsedSeconds
        h.coerceAtLeast(0f)
    } else {
        val dt = elapsedSeconds - CONTACT_HOP_FIRST_LANDING_SECONDS
        val v1 = CONTACT_HOP_INITIAL_VELOCITY * CONTACT_HOP_RESTITUTION
        val h = v1 * dt - 0.5f * CONTACT_HOP_GRAVITY * dt * dt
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
 * Monumental close-up framing derived from the live viewport aspect ratio. The elevated 25-degree
 * pitch opens the studio floor beneath both vessels so the velvety contact shadow pool reads
 * immediately as the hero of the composition.
 */
internal fun contactShadowHomePose(
    mode: ContactShadowSurfaceMode,
    strip: Boolean = false,
    viewportAspect: Float = if (strip) 1.35f else 0.45f,
): OrbitPose {
    val tanHalfH = viewportAspect.coerceIn(0.38f, 2.2f) * (12f / 28f)
    return when (mode) {
        ContactShadowSurfaceMode.Floor -> OrbitPose(
            target = Position(0f, if (strip) 0.185f else 0.130f, 0f),
            azimuthDegrees = 0f,
            elevationDegrees = if (strip) 22f else 25f,
            distance = (0.352f / tanHalfH).coerceAtLeast(1.05f),
        )
        ContactShadowSurfaceMode.Table -> OrbitPose(
            target = Position(0f, if (strip) 0.180f else 0.125f, 0f),
            azimuthDegrees = 0f,
            elevationDegrees = if (strip) 24f else 26f,
            distance = (0.340f / tanHalfH).coerceAtLeast(1.00f),
        )
        ContactShadowSurfaceMode.Wall -> OrbitPose(
            target = Position(0f, if (strip) CONTACT_CLOCK_Y_METERS else 0.125f, 0f),
            azimuthDegrees = -12f,
            elevationDegrees = 5f,
            distance = (0.415f / tanHalfH).coerceAtLeast(1.06f),
        )
    }
}
