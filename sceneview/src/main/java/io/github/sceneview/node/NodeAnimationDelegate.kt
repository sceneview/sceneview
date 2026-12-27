package io.github.sceneview.node

import dev.romainguy.kotlin.math.Float4
import dev.romainguy.kotlin.math.length
import io.github.sceneview.FrameDispatchEpoch
import io.github.sceneview.animation.SmoothTransformTRSState
import io.github.sceneview.animation.SmoothTransformTRSTarget
import io.github.sceneview.animation.updateSmoothTransform
import io.github.sceneview.frameDeltaSeconds
import io.github.sceneview.math.Transform
import io.github.sceneview.math.quaternion

/** Rounding of a matrix rebuilt from the position, rotation and scale of the node. */
private const val REACHED_DELTA = 1e-5f

/**
 * Whether this is [other] but for that rounding, which follows the scale: 1% of a model shown at
 * `0.001` is a change of `1e-5`.
 */
private fun Transform.isRoundingOf(other: Transform): Boolean {
    fun same(column: Float4, otherColumn: Float4, size: Float) =
        length(column.xyz - otherColumn.xyz) <= REACHED_DELTA * size
    return same(w, other.w, 1f) && same(x, other.x, length(other.x.xyz)) &&
        same(y, other.y, length(other.y.xyz)) && same(z, other.z, length(other.z.xyz))
}

/**
 * Handles smooth (interpolated) transform animation for a [Node].
 *
 * When [smoothTransform] is set, the delegate interpolates the node's current transform
 * towards the target each frame using spherical-linear interpolation at the given
 * [smoothTransformSpeed]. Once the target is reached (within 0.001 in position units,
 * radians and relative scale), the animation clears itself and invokes [onSmoothEnd].
 *
 * Typical usage: call [Node.transform] with `smooth = true` which sets [smoothTransform].
 * The per-frame interpolation is driven by [onFrame], which the owning [Node] calls from
 * its own `onFrame`.
 *
 * @param node The owning [Node] whose transform is being animated.
 */
class NodeAnimationDelegate(
    private val node: Node
) {
    /** Whether [Node.transform] calls should default to smooth interpolation. */
    var isSmoothTransformEnabled = false

    /**
     * The smooth position, rotation and scale speed.
     *
     * Higher values make the interpolation converge faster.
     */
    var smoothTransformSpeed = 5.0f

    /** Target transform for smooth interpolation, or `null` when no animation is active. */
    var smoothTransform: Transform? = null
        set(value) {
            // A SideEffect can repeat the target after arrival. Leave an idle node idle,
            // but let an active glide make its exact final write and fire onSmoothEnd.
            val wake = value != null && node.attachedScene != null
            if (wake && field == null && value.isRoundingOf(node.transform)) return

            val changed = (field == null) != (value == null)
            field = value
            // Starting or finishing a glide changes whether the scene has to ask this node (#3724).
            if (changed) {
                node.frameActivityChanged()
                // ...and whether it has a step in the per-frame plan (#4451).
                FrameDispatchEpoch.bump()
                // A node is only ticked while it glides, so the time of its last tick says
                // nothing about the next glide: without this the first step of that glide would
                // span the whole pause between the two (capped, but a visibly larger step).
                if (value == null) lastFrameTimeNanos = null
            }
            if (wake) node.requestRender()
        }

    /** Invoked when a smooth transform animation reaches its target. */
    var onSmoothEnd: ((node: Node) -> Unit)? = null

    private var lastFrameTimeNanos: Long? = null

    /** Time of the last tick, or `null` when the next one starts a glide afresh. For tests. */
    internal val lastTickNanos: Long? get() = lastFrameTimeNanos

    // #2324: cache the smooth-transform target's decomposed TRS so the per-frame slerp does
    // not re-run the three `Mat4` decompositions on a target held stable for the whole
    // animation. See [SmoothTargetTRSCache].
    private val targetTRSCache = SmoothTargetTRSCache()

    /**
     * Advances the smooth interpolation by one frame tick.
     *
     * Should be called from [Node.onFrame] **before** propagating to children.
     *
     * @param frameTimeNanos wall-clock time of the current frame in nanoseconds.
     */
    fun onFrame(frameTimeNanos: Long) {
        // Capped and park-safe (see [frameDeltaSeconds]). `intervalSeconds` handed the first
        // tick of a node its whole age since time zero and the first tick after an on-demand
        // park the whole park, so a `smooth = true` move issued after an idle spell converged
        // in one frame: a snap, on exactly the call that asked not to.
        val deltaSeconds = frameDeltaSeconds(frameTimeNanos, lastFrameTimeNanos)
        lastFrameTimeNanos = frameTimeNanos
        if (deltaSeconds <= 0.0) return
        val target = smoothTransform ?: return
        if (target == node.transform) {
            smoothTransform = null
            return
        }
        // Use the cached components on both sides, as on web. Only the final write
        // needs the original target matrix (a mirror can lose its sign in TRS).
        val (next, arrived) = updateSmoothTransform(
            SmoothTransformTRSState(
                node.position, node.quaternion, node.scale,
                targetTRSCache.get(target), smoothTransformSpeed
            ),
            deltaSeconds
        )
        if (arrived) {
            node.transform = target
            smoothTransform = null
            onSmoothEnd?.invoke(node)
        } else {
            node.transform = Transform(next.position, next.quaternion, next.scale)
        }
    }
}

/**
 * Caches a smooth-transform target's decomposed `(position, quaternion, scale)` so the
 * per-frame slerp does not re-run the three `Mat4` decompositions
 * (`target.position` / `target.quaternion` / `target.scale` — each a polar decomposition
 * plus column-length `sqrt`s) on a target that is held stable for the whole animation
 * (#2324). Before #2324 the slerp re-decomposed the target every frame, re-deriving the
 * same TRS for the animation's entire duration.
 *
 * The cache is keyed on the target's **value**, not its identity: [get] keeps a deep value
 * snapshot of the `Transform` it last decomposed and recomputes only when the supplied
 * target differs from that snapshot under structural `Mat4` equality (the same equality the
 * delegate already uses for its `target != current` convergence check — no decomposition,
 * no allocation on the hot path). Keying on value invalidates correctly on **both** mutation
 * paths: re-assigning `smoothTransform` to a different target, *and* mutating the same target
 * `Mat4` (or one of its `Float4` columns) in place. Returned TRS values are byte-identical to
 * decomposing the target each frame, so the interpolated trajectory is unchanged.
 *
 * Frame-thread confinement: the animation delegate's `onFrame` is the sole caller and runs
 * on the render/main thread, so the mutable cache fields need no synchronization.
 */
internal class SmoothTargetTRSCache {
    private var source: Transform? = null
    private lateinit var trs: SmoothTransformTRSTarget

    /**
     * Returns [target]'s decomposed TRS, recomputing (and re-caching) it only when [target]
     * differs structurally from the value last decomposed.
     */
    fun get(target: Transform): SmoothTransformTRSTarget {
        if (target != source) {
            // Snapshot a deep *value* copy of the target (fresh columns, not shared
            // references): if the same `Mat4` instance — or one of its `Float4` columns — is
            // mutated in place after assignment, comparing the live target against a stored
            // reference (or a shallow copy that shares the column objects) would still be `==`
            // and miss the change. The copy constructor yields an
            // independent snapshot, so the structural compare above detects any in-place
            // mutation and recomputes exactly once.
            source = Transform(target)
            trs = SmoothTransformTRSTarget(target.position, target.quaternion, target.scale)
        }
        return trs
    }
}
