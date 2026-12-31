package io.github.sceneview.animation

import dev.romainguy.kotlin.math.Quaternion
import dev.romainguy.kotlin.math.dot
import dev.romainguy.kotlin.math.length2
import io.github.sceneview.math.Position
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Transform
import io.github.sceneview.math.quaternion
import io.github.sceneview.math.slerp
import kotlin.math.abs

/**
 * Platform-independent smooth transform interpolation state.
 *
 * Tracks a current transform being interpolated toward a target transform using
 * speed-scaled slerp/lerp. Pure data — no mutation, no side effects.
 *
 * [updateSmoothTransform] decomposes both matrices on each tick. Callers that
 * already hold the components can skip this work with [SmoothTransformTRSState].
 *
 * @param current Current transform value.
 * @param target Target transform to interpolate toward (null = no active interpolation).
 * @param speed Interpolation speed multiplier. Higher = faster convergence.
 * @param convergenceDelta Arrival tolerance in position units, radians and relative scale per axis.
 */
data class SmoothTransformState(
    val current: Transform,
    val target: Transform? = null,
    val speed: Float = 10f,
    val convergenceDelta: Float = 0.001f
)

/**
 * Target position/quaternion/scale for a [SmoothTransformTRSState] interpolation.
 */
data class SmoothTransformTRSTarget(
    val position: Position,
    val quaternion: Quaternion,
    val scale: Scale
)

/**
 * Pre-decomposed TRS-tuple variant of [SmoothTransformState] — tracks the interpolated
 * position/quaternion/scale directly instead of a [Transform] (`Mat4`).
 *
 * [updateSmoothTransform] can pass these components directly to [slerp] without
 * building or decomposing a matrix.
 *
 * @param position Current position.
 * @param quaternion Current rotation.
 * @param scale Current scale.
 * @param target Target position/quaternion/scale to interpolate toward (null = no active
 * interpolation).
 * @param speed Interpolation speed multiplier. Higher = faster convergence.
 * @param convergenceDelta Arrival tolerance in position units, radians and relative scale per axis.
 */
data class SmoothTransformTRSState(
    val position: Position,
    val quaternion: Quaternion = Quaternion(),
    val scale: Scale = Scale(1f),
    val target: SmoothTransformTRSTarget? = null,
    val speed: Float = 10f,
    val convergenceDelta: Float = 0.001f
)

/**
 * Result of a smooth transform update step.
 *
 * @param state The updated smooth transform state.
 * @param arrived True if the interpolation just completed (target was reached).
 */
data class SmoothTransformResult(
    val state: SmoothTransformState,
    val arrived: Boolean
)

/**
 * Advance the smooth transform interpolation by [deltaSeconds].
 *
 * Pure function — no mutation, no side effects.
 *
 * - If no target is set, returns the state unchanged with `arrived = false`.
 * - Once within [SmoothTransformState.convergenceDelta] of the target or out of float
 *   precision, snaps to the exact target and clears it (`arrived = true`).
 * - Otherwise, returns the slerp'd intermediate transform.
 *
 * @param state Current interpolation state.
 * @param deltaSeconds Time step in seconds since last frame.
 * @return Updated state and whether the target was just reached.
 */
fun updateSmoothTransform(
    state: SmoothTransformState,
    deltaSeconds: Double
): SmoothTransformResult {
    val target = state.target ?: return SmoothTransformResult(state, arrived = false)

    if (target == state.current) {
        return SmoothTransformResult(
            state = state.copy(target = null),
            arrived = true
        )
    }

    if (deltaSeconds <= 0.0) return SmoothTransformResult(state, arrived = false)

    // Compare the components we can interpolate. A mirrored or sheared matrix may
    // never round-trip through TRS, so keep the original matrix for the final write.
    val (next, arrived) = updateSmoothTransform(
        SmoothTransformTRSState(
            state.current.position, state.current.quaternion, state.current.scale,
            SmoothTransformTRSTarget(target.position, target.quaternion, target.scale),
            state.speed, state.convergenceDelta
        ),
        deltaSeconds
    )

    return if (arrived) {
        SmoothTransformResult(
            state = state.copy(current = target, target = null),
            arrived = true
        )
    } else {
        SmoothTransformResult(
            state = state.copy(current = Transform(next.position, next.quaternion, next.scale)),
            arrived = false
        )
    }
}

/**
 * Set a new target for smooth interpolation.
 *
 * @param state Current state.
 * @param target New target transform.
 * @param speed Optional new speed (keeps current speed if null).
 * @return Updated state with the new target.
 */
fun setSmoothTarget(
    state: SmoothTransformState,
    target: Transform,
    speed: Float? = null
): SmoothTransformState = state.copy(
    target = target,
    speed = speed ?: state.speed
)

/**
 * Cancel any active smooth interpolation without snapping to the target.
 */
fun cancelSmooth(state: SmoothTransformState): SmoothTransformState =
    state.copy(target = null)

/**
 * Result of a [SmoothTransformTRSState] update step.
 *
 * @param state The updated smooth transform TRS state.
 * @param arrived True if the interpolation just completed (target was reached).
 */
data class SmoothTransformTRSResult(
    val state: SmoothTransformTRSState,
    val arrived: Boolean
)

/**
 * Advance the smooth transform interpolation by [deltaSeconds] — TRS-tuple variant.
 *
 * Pure function — no mutation, no side effects. Behaviorally equivalent to
 * [updateSmoothTransform] (Transform overload) — same frame-rate-independent slerp/lerp
 * factor, same convergence semantics — but never builds or decomposes a [Transform], so it
 * pays zero `Mat4` decompositions per tick (see [SmoothTransformTRSState]).
 *
 * - If no target is set, returns the state unchanged with `arrived = false`.
 * - Once within [SmoothTransformTRSState.convergenceDelta] of the target or out of float
 *   precision, snaps to the exact target and clears it (`arrived = true`).
 * - Otherwise, returns the slerp'd/lerp'd intermediate components.
 *
 * @param state Current interpolation state.
 * @param deltaSeconds Time step in seconds since last frame.
 * @return Updated state and whether the target was just reached.
 */
fun updateSmoothTransform(
    state: SmoothTransformTRSState,
    deltaSeconds: Double
): SmoothTransformTRSResult {
    val target = state.target ?: return SmoothTransformTRSResult(state, arrived = false)

    if (target.position == state.position &&
        target.quaternion == state.quaternion &&
        target.scale == state.scale
    ) {
        return SmoothTransformTRSResult(
            state = state.copy(target = null),
            arrived = true
        )
    }

    if (deltaSeconds <= 0.0) return SmoothTransformTRSResult(state, arrived = false)

    val (position, quaternion, scale) = slerp(
        startPosition = state.position,
        startQuaternion = state.quaternion,
        startScale = state.scale,
        endPosition = target.position,
        endQuaternion = target.quaternion,
        endScale = target.scale,
        deltaSeconds = deltaSeconds,
        speed = state.speed
    )

    val delta = state.convergenceDelta
    val converged = state.position.x.reached(target.position.x, position.x, delta) &&
        state.position.y.reached(target.position.y, position.y, delta) &&
        state.position.z.reached(target.position.z, position.z, delta) &&
        state.scale.x.reachedScale(target.scale.x, scale.x, delta) &&
        state.scale.y.reachedScale(target.scale.y, scale.y, delta) &&
        state.scale.z.reachedScale(target.scale.z, scale.z, delta) &&
        (quaternion == state.quaternion || quaternion.convergesTo(target.quaternion, delta))

    return if (converged) {
        // Close enough — snap to target
        SmoothTransformTRSResult(
            state = state.copy(
                position = target.position,
                quaternion = target.quaternion,
                scale = target.scale,
                target = null
            ),
            arrived = true
        )
    } else {
        SmoothTransformTRSResult(
            state = state.copy(position = position, quaternion = quaternion, scale = scale),
            arrived = false
        )
    }
}

/**
 * Set a new target for smooth interpolation — TRS-tuple variant.
 *
 * @param state Current state.
 * @param target New target position/quaternion/scale.
 * @param speed Optional new speed (keeps current speed if null).
 * @return Updated state with the new target.
 */
fun setSmoothTarget(
    state: SmoothTransformTRSState,
    target: SmoothTransformTRSTarget,
    speed: Float? = null
): SmoothTransformTRSState = state.copy(
    target = target,
    speed = speed ?: state.speed
)

/**
 * Cancel any active smooth interpolation without snapping to the target — TRS-tuple variant.
 */
fun cancelSmooth(state: SmoothTransformTRSState): SmoothTransformTRSState =
    state.copy(target = null)

// Bound the final step by the remaining distance. Far from the origin a positive
// time step can round back to the same float even with several millimeters left.
private fun Float.reached(target: Float, next: Float, delta: Float) =
    abs(target - this) <= delta || next == this || next == target

// Measure scale relative to each axis. The floor lets an axis shrink to zero.
private fun Float.reachedScale(target: Float, next: Float, delta: Float) =
    reached(target, next, delta * maxOf(abs(target), 0.001f))

// q and -q represent the same rotation. Near the target the chord is half the angle
// in radians. A dot product alone rounds to 1 for small angles.
private fun Quaternion.convergesTo(other: Quaternion, delta: Float): Boolean {
    val difference = if (dot(this, other) < 0f) this + other else this - other
    return length2(difference) <= delta * delta * 0.25f
}
