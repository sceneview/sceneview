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

internal const val CONTACT_DEFAULT_INTENSITY: Float = 0.86f
internal const val CONTACT_MIN_INTENSITY: Float = 0.25f
internal const val CONTACT_MAX_INTENSITY: Float = 1.0f

internal const val CONTACT_STUDIO_BOUNCE_PERIOD_NANOS: Long = 3_200_000_000L
internal const val CONTACT_STUDIO_MAX_LIFT_METERS: Float = 0.13f
internal const val CONTACT_MAX_MANUAL_GAP_METERS: Float = 0.16f
internal const val CONTACT_CORE_FADE_DISTANCE_METERS: Float = 0.08f
internal const val CONTACT_SURFACE_REST_CLEARANCE_METERS: Float = 0.0036f
internal const val CONTACT_SHADOW_OUTER_LIFT_OFFSET_METERS: Float = -0.0036f
internal const val CONTACT_SHADOW_CORE_LIFT_OFFSET_METERS: Float = -0.0020f

internal const val CONTACT_PAIR_HALF_X_METERS: Float = 0.185f
internal const val CONTACT_PAIR_YAW_DEGREES: Float = 20f
internal const val CONTACT_SUBJECT_Z_METERS: Float = 0.01f

internal const val CONTACT_CLOCK_ASSET: String = "models/polyhaven_wall_clock.glb"
internal const val CONTACT_CLOCK_SIZE_METERS: Float = 0.29f
internal const val CONTACT_CLOCK_PAIR_HALF_X_METERS: Float = 0.195f
internal const val CONTACT_CLOCK_Y_METERS: Float = 0.025f

internal val CONTACT_KEY_LIGHT_DIRECTION: Direction = Direction(-0.34f, -0.82f, -0.46f)
internal val CONTACT_WALL_LIGHT_DIRECTION: Direction = Direction(0.18f, -0.92f, -0.35f)

/** Surface context showcased on screen; each maps directly to a SDK [ContactShadowContext]. */
internal enum class ContactShadowSurfaceMode(
    val shadowContext: ContactShadowContext,
    @param:StringRes val labelRes: Int,
    @param:StringRes val peekRes: Int,
) {
    Floor(
        shadowContext = ContactShadowContext.Floor,
        labelRes = R.string.ar_placement_floor,
        peekRes = R.string.contact_shadow_peek_floor,
    ),
    Table(
        shadowContext = ContactShadowContext.TableTop,
        labelRes = R.string.ui_table,
        peekRes = R.string.contact_shadow_peek_table,
    ),
    Wall(
        shadowContext = ContactShadowContext.Wall,
        labelRes = R.string.ar_placement_wall,
        peekRes = R.string.contact_shadow_peek_wall,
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
 * Dwell-then-lift bounce curve (`0..maxLiftMeters`).
 *
 * The subject rests solidly on the surface for the first third of every cycle so the eye locks onto
 * the crisp contact crease before watching the shadow expand, drift, and snap shut again on landing.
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

/** Tight contact-crease multiplier (`1` when flush against the surface, `0` once lifted past fade). */
internal fun contactCoreFactor(
    gapMeters: Float,
    fadeDistanceMeters: Float = CONTACT_CORE_FADE_DISTANCE_METERS,
): Float {
    if (fadeDistanceMeters <= 0f) return if (gapMeters <= 0f) 1f else 0f
    val normalized = (gapMeters / fadeDistanceMeters).coerceIn(0f, 1f)
    val inv = 1f - normalized
    return inv * inv
}

/** Framing pose for each surface showcase derived from the live viewport aspect ratio. */
internal fun contactShadowHomePose(
    mode: ContactShadowSurfaceMode,
    strip: Boolean = false,
    viewportAspect: Float = if (strip) 1.35f else 0.45f,
): OrbitPose {
    // Filament uses a 28 mm vertical lens (tan(halfV) = 12 / 28). Scaling horizontal half-span
    // by `aspect * tanHalfV` keeps the plinth and both twins comfortably inside narrow phones.
    val tanHalfH = (viewportAspect.coerceIn(0.38f, 2.2f) * (12f / 28f))
    val targetYOffset = if (strip) 0.055f else -0.055f
    return when (mode) {
        ContactShadowSurfaceMode.Floor -> OrbitPose(
            target = Position(0f, targetYOffset, 0f),
            azimuthDegrees = 0f,
            elevationDegrees = if (strip) 22f else 25f,
            distance = (0.45f / tanHalfH).coerceAtLeast(1.06f),
        )
        ContactShadowSurfaceMode.Table -> OrbitPose(
            target = Position(0f, targetYOffset - 0.010f, 0f),
            azimuthDegrees = 0f,
            elevationDegrees = if (strip) 24f else 28f,
            distance = (0.43f / tanHalfH).coerceAtLeast(0.98f),
        )
        ContactShadowSurfaceMode.Wall -> OrbitPose(
            target = Position(0f, if (strip) 0.025f else -0.085f, 0f),
            azimuthDegrees = -14f,
            elevationDegrees = 6f,
            distance = (0.42f / tanHalfH).coerceAtLeast(1.00f),
        )
    }
}
