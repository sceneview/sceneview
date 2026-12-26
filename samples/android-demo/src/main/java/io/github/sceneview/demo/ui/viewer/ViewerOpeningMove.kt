package io.github.sceneview.demo.ui.viewer

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import dev.romainguy.kotlin.math.length
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.awaitSteadyFrames
import io.github.sceneview.demo.lookingAt
import io.github.sceneview.demo.theme.LocalMotionEnabled
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.gesture.CameraGestureDetector
import io.github.sceneview.math.Position
import io.github.sceneview.math.Transform
import kotlin.math.cos
import kotlin.math.sin

/**
 * The opening move every 3D viewer of the demo shares (#4651, #3406): when the subject arrives,
 * the camera does not cut to the resting framing, it is flown there — from wider, a little to
 * the side and higher, onto the framing, over `motion-entrance` (`tween(700ms, ease-expressive)`
 * in DESIGN.md). The subject never moves, so the lights and reflections land where the resting
 * frame shows them.
 *
 * Pure maths here; [EntranceCameraManipulator][io.github.sceneview.demo.EntranceCameraManipulator]
 * (the Model Viewer) and [OpeningMoveCameraManipulator] (the Explore viewer) draw it.
 */
object ViewerOpeningMove {
    /** `motion-entrance`: long enough to be seen, short enough that no drag waits on it. */
    const val DURATION_MILLIS: Int = SceneViewTokens.Duration.longMillis

    /** `ease-expressive`: leaves gently, lands softly. */
    val easing: Easing = SceneViewTokens.Ease.expressive

    /**
     * Largest step, in seconds, one frame may advance the move by. The frames that first show a
     * model are the ones its upload drops; a move timed on the wall clock spends itself in those
     * gaps and reaches the screen as a cut. Capped, a dropped frame only makes it run longer.
     */
    const val MAX_STEP_SECONDS: Float = 1f / 20f

    /** How many times further out than the resting framing the move starts. */
    const val START_DISTANCE_SCALE: Float = 1.55f

    /** How far round the subject, in degrees, the move starts. */
    const val START_YAW_DEGREES: Float = 24f

    /** How much higher the move starts, in resting eye-to-target distances. */
    const val START_LIFT_FRACTION: Float = 0.22f

    /**
     * The eye at [progress] (`0` the start, `1` the end) of the move onto [rest], looking at
     * [target]: the offset from the target swung round world +Y, pushed out along itself and
     * lifted, each by what is left of the move. `progress >= 1` is [rest] itself.
     */
    fun eye(rest: Position, target: Position, progress: Float): Position {
        val p = progress.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 1f
        if (p >= 1f) return rest
        val remaining = 1f - p
        val arm = rest - target
        val radius = length(arm)
        // Degenerate framing: nothing to fly along, sit at the resting pose.
        if (!radius.isFinite() || radius <= MIN_RADIUS) return rest
        val yaw = Math.toRadians((START_YAW_DEGREES * remaining).toDouble()).toFloat()
        val c = cos(yaw)
        val s = sin(yaw)
        val scale = 1f + (START_DISTANCE_SCALE - 1f) * remaining
        val lift = radius * START_LIFT_FRACTION * remaining
        return Position(
            x = target.x + (arm.x * c + arm.z * s) * scale,
            y = target.y + (arm.y + lift) * scale,
            z = target.z + (arm.z * c - arm.x * s) * scale,
        )
    }

    /** The move's eased progress [elapsedSeconds] into a move of [durationSeconds]. */
    fun progressAt(elapsedSeconds: Float, durationSeconds: Float = DURATION_MILLIS / MILLIS_PER_SECOND): Float {
        if (durationSeconds <= 0f) return 1f
        return easing.transform((elapsedSeconds / durationSeconds).coerceIn(0f, 1f))
    }

    /** One frame's advance: [frameSeconds] capped at [MAX_STEP_SECONDS], never negative. */
    fun step(frameSeconds: Float): Float =
        frameSeconds.takeIf { it.isFinite() }?.coerceIn(0f, MAX_STEP_SECONDS) ?: 0f

    private const val MIN_RADIUS = 1e-6f
    private const val MILLIS_PER_SECOND = 1000f
}

/**
 * Animates this value from where it is to `1f` over [durationMillis] of *frames*, eased by
 * [easing]. Unlike `animateTo(tween(...))`, which reads the wall clock, each frame advances by at
 * most [ViewerOpeningMove.MAX_STEP_SECONDS], so a stall pauses the move instead of skipping it.
 */
suspend fun Animatable<Float, *>.flyToOne(
    durationMillis: Int = ViewerOpeningMove.DURATION_MILLIS,
    easing: Easing = ViewerOpeningMove.easing,
) {
    val duration = durationMillis / 1000f
    val start = value
    var elapsed = 0f
    var last = withFrameNanos { it }
    while (elapsed < duration) {
        val now = withFrameNanos { it }
        elapsed += ViewerOpeningMove.step((now - last) / 1_000_000_000f)
        last = now
        val t = easing.transform((elapsed / duration).coerceAtMost(1f))
        snapTo(start + (1f - start) * t)
    }
}

/**
 * The [ViewerOpeningMove] over the camera of a viewer that does not own its pose the way the Model
 * Viewer does: an *offset* over [inner]'s live pose that shrinks to nothing as [progress] reaches
 * `1`. [inner] keeps orbiting underneath, and the last frame of the move is exactly [inner]'s
 * pose, so the end is no cut either.
 */
class OpeningMoveCameraManipulator(
    val inner: CameraGestureDetector.CameraManipulator,
    private val target: () -> Position,
    private val progress: () -> Float,
) : CameraGestureDetector.CameraManipulator by inner {

    /** Share of the move still to show, `0` once it is over. */
    val remaining: Float
        get() = (1f - (progress().takeIf { it.isFinite() } ?: 1f)).coerceIn(0f, 1f)

    override val isFrameActive: Boolean
        get() = inner.isFrameActive || (remaining > 0f && progress() > 0f)

    override fun getTransform(): Transform {
        val live = inner.getTransform()
        val left = remaining
        if (left <= 0f) return live
        val center = target()
        return lookingAt(ViewerOpeningMove.eye(live.position, center, 1f - left), center)
    }
}

/** The custom frame clock bypasses Compose's animator duration scale. */
@Composable
internal fun viewerOpeningMoveEnabled(): Boolean = LocalMotionEnabled.current && !DemoSettings.qaMode

/**
 * [inner] with the shared [ViewerOpeningMove] in front of it: the move plays once [ready] — the
 * frame that shows [subject] is up — and again for each new [subject]. Until then the camera holds
 * the move's first shot, so the subject appears *as* the move starts. With motion off or in
 * [DemoSettings.qaMode] the camera rests at once.
 *
 * @param target The point the camera orbits, the one [inner] looks at.
 * @param requestRender Wakes an on-demand render loop for the move's frames.
 */
@Composable
fun rememberViewerOpeningMove(
    inner: CameraGestureDetector.CameraManipulator,
    target: Position,
    subject: Any?,
    ready: Boolean,
    requestRender: () -> Unit = {},
): OpeningMoveCameraManipulator {
    val enabled = viewerOpeningMoveEnabled()
    val progress = remember { Animatable(if (enabled) 0f else 1f) }
    val liveTarget = rememberUpdatedState(target)
    val move = remember(inner) {
        OpeningMoveCameraManipulator(inner, target = { liveTarget.value }, progress = { progress.value })
    }
    LaunchedEffect(move, subject, enabled) {
        progress.snapTo(if (enabled) 0f else 1f)
    }
    LaunchedEffect(move, subject, ready, enabled) {
        // Readiness must not rewind the pose already shown by the loading stage.
        if (!enabled || !ready) return@LaunchedEffect
        // The frame that shows the subject is followed by the ones its upload drops; starting
        // inside them would spend the move behind a frozen picture.
        awaitSteadyFrames()
        requestRender()
        progress.flyToOne()
    }
    return move
}
