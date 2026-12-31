package io.github.sceneview.camera

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.sceneview.ExperimentalSceneViewApi
import kotlin.math.floor

/**
 * Plays a [CameraTimeline]: a playhead with play, pause, seek and loop.
 *
 * The player owns the playhead, [seconds], and the number of whole laps a looping player has
 * played. The pose comes from the timeline at that time: on the first lap it is
 * [CameraTimeline.poseAt] at [seconds], so playback, scrubbing and an offline render at a fixed
 * step agree on the pose for a given time. On a later lap of a path whose turns are not whole (a
 * [CameraPath.tour] or [CameraPosePath.orbit] of 1.5 turns), [pose] adds the turn of the laps
 * played, so it no longer equals `timeline.poseAt(seconds)`: lap two of 1.5 turns is half a turn
 * on. [restart] goes back to the first lap. [advance] moves the playhead by the frame's time, not
 * by a fixed step per frame: a dropped frame does not slow the move down, and a 30 fps and a
 * 120 fps device reach the same pose at the same time.
 *
 * Pass one player per view. The camera follows [seekTo] even while paused. A slider reading
 * [progress] updates as the move plays. Only call [advance] or [advanceFrame] for a standalone
 * player, outside a scene.
 *
 * ```kotlin
 * val player = rememberCameraPathPlayer(path)
 * SceneView(cameraPath = player) { /* scene */ }
 * ```
 *
 * Playback controls work with a stable [CameraPath]. Reading or building a [CameraPose]
 * requires [ExperimentalSceneViewApi]. Scene playback skips time away from the screen.
 *
 * **Remember the timeline.** Build it inside `remember(...)` keyed on its inputs, not in the
 * composable body: a timeline built on every composition is a new object every time, which
 * rebuilds the spline on every recomposition. The player does not recompose because of it (only
 * a changed [durationSeconds] or [loop] is observable), but the work is wasted.
 *
 * **Offline rendering.** The player follows the wall clock. To render a video at a fixed rate,
 * sample the timeline directly, `timeline.poseAt(frameIndex / fps)`, rather than stepping a
 * player.
 *
 * @param timeline The move to play.
 * @param loop Whether the playhead wraps at the end. Defaults to the timeline's own
 * [CameraTimeline.loop]. Forcing it on a timeline built with `loop = false` carries the turn of a
 * fractional [CameraPosePath.orbit] or [CameraPath.tour] across the seam, but such a timeline
 * keeps its non-looping ends: the speed can change at the seam, and a tour of 1.5 turns ends at
 * the top of its rise, so its elevation jumps there. Build the timeline with `loop = true` for a
 * seamless loop.
 */
@OptIn(ExperimentalSceneViewApi::class)
@Stable
class CameraPathPlayer(
    timeline: CameraTimeline,
    loop: Boolean = timeline.loop,
) {

    /**
     * The move being played. Replacing it keeps the playhead time and brings it into the new
     * duration at once, wrapped when [loop] is set and clamped otherwise: a looping player at
     * 15 s that switches from a 20 s to a 10 s timeline goes on from 5 s, and [seconds],
     * [progress] and [pose] agree from the next read. The lap count is kept too, so a rebuilt
     * [CameraPath.tour] of 1.5 turns does not jump back half a turn. A new timeline with a
     * different turn per lap applies its own turn to the laps already played, so the camera can
     * jump when the turn count changes mid-run; call [restart] to start the new move from its
     * first lap.
     *
     * [loop] changes only when the new timeline's [CameraTimeline.loop] differs from the old
     * one's, so a `loop` chosen on the player survives a rebuilt timeline of the same kind.
     *
     * A timeline of zero length holds the playhead at `0`. Unless [loop] is set, the next
     * [advance] then stops playback ([isPlaying] turns `false`), and it does not resume by itself
     * when a longer timeline comes back: call [play].
     *
     * Not snapshot state itself: assigning an equivalent timeline (a new object with the same
     * duration and loop) invalidates nothing, so a composition that rebuilds its timeline cannot
     * recompose itself through the player. [durationSeconds] and [loop] are observable.
     */
    var timeline: CameraTimeline = timeline
        set(value) {
            if (value === field) return
            if (value.loop != field.loop) loopState = value.loop
            field = value
            if (durationSeconds <= 0f || value.durationSeconds <= 0f) resetFrameClock()
            durationSeconds = value.durationSeconds
            setPlayhead(local)
            sceneTimeline = value
        }

    private var loopState by mutableStateOf(loop)

    /**
     * Whether the playhead wraps to the start at the end, instead of stopping there. Turning it
     * off keeps the playhead and the lap where they are, so the camera does not move: on lap two
     * of a [CameraPath.tour] of 1.5 turns it finishes that lap, half a turn on.
     */
    var loop: Boolean
        get() = loopState
        set(value) {
            if (value == loopState) return
            loopState = value
        }

    private var speedState by mutableFloatStateOf(1f)

    /**
     * Playback rate: `1` is real time, `2` twice as fast, negative plays backward, `0` holds the
     * playhead while playing.
     *
     * @throws IllegalArgumentException when set to a non-finite value.
     */
    var speed: Float
        get() = speedState
        set(value) {
            require(value.isFinite()) { "speed must be finite, was $value" }
            if (value == 0f) resetFrameClock()
            speedState = value
        }

    /**
     * Whole laps played, counted when [loop] wraps the playhead: up at the end playing forward,
     * down at the start playing backward. Kept apart from [local] so the timeline is never
     * sampled at a large time, however long the player runs.
     */
    private var laps: Long = 0L

    /**
     * The playhead within the lap, in `[0, durationSeconds]`, in double precision so a long run of
     * small frame steps does not drift. [seconds] is its float copy.
     */
    private var local: Double = 0.0

    /** The playhead, in seconds from the start of [timeline], within `[0, durationSeconds]`. */
    var seconds: Float by mutableFloatStateOf(0f)
        private set

    /** `true` while [advance] moves the playhead. */
    var isPlaying: Boolean by mutableStateOf(false)
        private set

    /** Length of [timeline], in seconds, as read when the timeline was set. */
    var durationSeconds: Float by mutableFloatStateOf(timeline.durationSeconds)
        private set

    /** The playhead as a fraction of [durationSeconds], in `[0, 1]`; `0` for an empty timeline. */
    val progress: Float
        get() = durationSeconds.let { if (it > 0f) (seconds / it).coerceIn(0f, 1f) else 0f }

    /** `true` once a non-looping playhead has reached the end (or the start, playing backward). */
    val isFinished: Boolean
        get() = !loop && if (speed < 0f) seconds <= 0f else seconds >= durationSeconds

    /**
     * The pose at the playhead: `timeline.poseAt(seconds)`, plus the turn of the laps played for
     * a [CameraPath] or [CameraPosePath.orbit] whose turns are not whole, when the player loops
     * (its own [loop], not only the timeline's). A
     * [CameraPath.tour] of 1.5 turns starts its second lap half a turn on, with no jump at the
     * seam, and stays exact after days of play: the player keeps a whole lap count and the time
     * within the lap, and the path reduces the laps' turn to under one turn in double precision
     * before it reaches a float. Another [CameraTimeline] is sampled within the lap, so it should
     * end where it starts to loop seamlessly. [seconds] and [progress] stay within the lap.
     */
    @ExperimentalSceneViewApi
    val pose: CameraPose
        get() = sample(timeline)

    private fun sample(current: CameraTimeline): CameraPose {
        val time = seconds
        if (laps == 0L) return current.poseAt(time)
        return when (current) {
            is CameraPath -> current.poseAt(laps, time)
            is CameraPosePath -> current.poseAt(laps, time)
            else -> current.poseAt(time)
        }
    }

    // Only the scene observes timeline identity. Even an equal-duration replacement can change
    // the paused picture, but rebuilding a path must not invalidate the UI that built it.
    private var sceneTimeline by mutableStateOf(timeline, referentialEqualityPolicy())

    internal val needsFrames: Boolean
        get() = isPlaying && if (durationSeconds > 0f) speed != 0f else !loop

    /** Observe the pose only while parked. During playback the frame loop already owns it. */
    internal val idlePose: CameraPose?
        get() = if (needsFrames) null else sample(sceneTimeline)

    internal fun resetFrameClock() {
        lastFrameNanos = NO_FRAME
    }

    internal fun sceneFrame(frameTimeNanos: Long): CameraPose =
        if (needsFrames) advanceFrame(frameTimeNanos) else pose

    private var lastFrameNanos: Long = NO_FRAME

    /**
     * Starts or resumes playback. A finished, non-looping player restarts from the beginning (the
     * end, playing backward) of the first lap: the lap count goes back to `0`, so the pose is
     * `timeline.poseAt` at the playhead again.
     */
    fun play() {
        if (isFinished) {
            laps = 0L
            setPlayhead(if (speed < 0f) durationSeconds.toDouble() else 0.0)
        }
        isPlaying = true
        lastFrameNanos = NO_FRAME
    }

    /**
     * Plays from the start of the first lap: the lap count goes back to `0`, the playhead to `0`,
     * and playback starts. The pose is then `timeline.poseAt(0)`, the timeline's own start, even
     * after laps of a [CameraPath.tour] of 1.5 turns. Use it for a "replay" button; [seekTo]
     * stays within the current lap.
     */
    fun restart() {
        laps = 0L
        setPlayhead(0.0)
        isPlaying = true
        lastFrameNanos = NO_FRAME
    }

    /** Stops the playhead where it is. */
    fun pause() {
        isPlaying = false
        lastFrameNanos = NO_FRAME
    }

    /** [play] when paused, [pause] when playing. */
    fun toggle() {
        if (isPlaying) pause() else play()
    }

    /**
     * Moves the playhead to [seconds] within the current lap. `[0, durationSeconds]` is taken as
     * is, both ends included, so seeking to [durationSeconds] shows the end of the lap
     * ([progress] `1`) on every lap. Outside it, the time is wrapped when [loop] is set and
     * clamped otherwise, still within the lap. The lap count is kept, so on lap two of a
     * [CameraPath.tour] of 1.5 turns `seekTo(0f)` shows the start of lap two, half a turn on from
     * the timeline's start; [restart] goes back to the first lap. Playback state is unchanged. A
     * non-finite value is ignored.
     */
    fun seekTo(seconds: Float) {
        if (!seconds.isFinite()) return
        setPlayhead(seconds.toDouble())
    }

    /**
     * Moves the playhead by [deltaSeconds] of wall-clock time times [speed] while playing, and
     * returns the pose at the new playhead. A non-looping player stops when the playhead reaches
     * the end it is heading for: the end playing forward, the start playing backward. At speed
     * `0` it keeps playing in place.
     *
     * A zero, negative or non-finite [deltaSeconds] leaves the playhead where it is.
     */
    @ExperimentalSceneViewApi
    fun advance(deltaSeconds: Float): CameraPose {
        if (isPlaying && deltaSeconds.isFinite() && deltaSeconds > 0f) {
            val duration = durationSeconds.toDouble()
            val next = local + deltaSeconds.toDouble() * speed
            when {
                duration <= 0.0 -> {
                    setPlayhead(0.0)
                    if (!loop) isPlaying = false
                }
                loop -> {
                    val wrapped = floor(next / duration)
                    laps += wrapped.toLong()
                    setPlayhead(next - wrapped * duration)
                }
                else -> {
                    setPlayhead(next)
                    if ((speed > 0f && next >= duration) || (speed < 0f && next <= 0.0)) isPlaying = false
                }
            }
        }
        return pose
    }

    /**
     * [advance] by the time since the previous call, from a frame timestamp such as the one
     * `SceneView`'s `onFrame` receives. The first frame after [play], [pause] or construction
     * only records the timestamp.
     */
    @ExperimentalSceneViewApi
    fun advanceFrame(frameTimeNanos: Long): CameraPose {
        val previous = lastFrameNanos
        lastFrameNanos = frameTimeNanos
        val delta = if (previous == NO_FRAME || frameTimeNanos <= previous) {
            0f
        } else {
            ((frameTimeNanos - previous) / NANOS_PER_SECOND).toFloat()
        }
        return advance(delta)
    }

    /**
     * Sets the playhead within the current lap: [value] is kept in `[0, durationSeconds]`,
     * wrapped into it when [loop] is set and clamped otherwise. [laps] is left alone.
     */
    private fun setPlayhead(value: Double) {
        val duration = durationSeconds.toDouble()
        local = when {
            duration <= 0.0 || !duration.isFinite() -> 0.0
            value in 0.0..duration -> value
            loop -> (value - floor(value / duration) * duration).coerceIn(0.0, duration)
            else -> value.coerceIn(0.0, duration)
        }
        seconds = local.toFloat()
    }
}

/** [CameraPathPlayer]'s marker for "no frame timestamp recorded yet". */
private const val NO_FRAME = Long.MIN_VALUE

private const val NANOS_PER_SECOND = 1_000_000_000.0

/**
 * Remembers a [CameraPathPlayer] for [timeline].
 *
 * The player survives recomposition; a different [timeline] object replaces the one it plays and
 * keeps the playhead. [autoPlay] starts playback when the player is first created.
 *
 * Pass a remembered timeline, `remember(bounds, aspect) { CameraPosePath.orbit(...) }`: one built
 * in the composable body is a new object on every composition (see [CameraPathPlayer]).
 */
@Composable
fun rememberCameraPathPlayer(
    timeline: CameraTimeline,
    autoPlay: Boolean = true,
): CameraPathPlayer {
    val player = remember { CameraPathPlayer(timeline).also { if (autoPlay) it.play() } }
    SideEffect { if (player.timeline !== timeline) player.timeline = timeline }
    return player
}
