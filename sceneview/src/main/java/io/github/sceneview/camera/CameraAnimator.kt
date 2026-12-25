package io.github.sceneview.camera

/**
 * Plays camera moves frame by frame: a [CameraTransition] ([flyTo]) or a [CameraPath] ([play]),
 * one at a time, each starting from wherever the camera is now.
 *
 * Pure Kotlin and time-based: call [advance] once per frame with the frame's delta and read
 * [shot]. The same move lands on the same shot at 30, 60 or 120 Hz, and a stalled frame
 * (a GLB upload, a shader link) advances by at most [MAX_STEP_SECONDS], so a move runs a little
 * long rather than jumping. [velocity] is how fast the camera is moving right now; a touch that
 * [interrupt]s a move gets it, to hand a gesture the speed the camera already had.
 *
 * ```kotlin
 * val animator = CameraAnimator(initial = home)
 * animator.play(CameraPath.reveal(home))                 // the entrance
 * animator.flyTo(home.copy(elevationDegrees = 84f))      // to the plan view, 0.7 s
 * // every frame:
 * cameraNode.transform = animator.advance(deltaSeconds).transform()
 * ```
 *
 * In a `SceneView`, [CinematicCameraManipulator] wires this to the gesture manipulator so a
 * touch takes over without a cut.
 */
class CameraAnimator(initial: CameraShot) {

    /** The shot the camera is on now. */
    var shot: CameraShot = initial
        private set

    /** How fast [shot] moved over the last [advance]; [CameraShotVelocity.Zero] at rest. */
    var velocity: CameraShotVelocity = CameraShotVelocity.Zero
        private set

    /** What plays, a path or a transition, and whom to tell when it ends. */
    private class Move(
        val shotAt: (Float) -> CameraShot,
        val isFinishedAt: (Float) -> Boolean,
        val onFinished: (() -> Unit)?,
    )

    private var move: Move? = null
    private var elapsedSeconds = 0f

    /** Bumped by every [snapTo]: how a [CinematicCameraManipulator] notices a cut it must hand on. */
    internal var snapCount: Int = 0
        private set

    /**
     * Called on every [play], [flyTo] and [snapTo]. A parked `FrameRatePolicy.OnDemand` loop does
     * not poll anything, so `SceneView` registers its render invalidator here (through
     * [CinematicCameraManipulator]) for a move started from a button or a `LaunchedEffect` to wake it.
     */
    private var changeListeners: List<() -> Unit> = emptyList()

    /** Adds [listener] to [changeListeners]; returns the call that removes it. */
    internal fun addChangeListener(listener: () -> Unit): () -> Unit {
        changeListeners = changeListeners + listener
        return { changeListeners = changeListeners - listener }
    }

    private fun changed() = changeListeners.forEach { it() }

    /** `true` while a move plays. */
    val isPlaying: Boolean get() = move != null

    /** Seconds into the current move, `0` at rest. */
    val elapsed: Float get() = elapsedSeconds

    /** Starts [path] from its own first keyframe, dropping any move in progress. */
    fun play(path: CameraPath, onFinished: (() -> Unit)? = null) {
        path.start?.let { shot = it }
        start(Move(path::shotAt, path::isFinishedAt, onFinished))
    }

    /**
     * Moves from the current [shot] to [to] over [durationSeconds], [CameraEasing.Expressive] by
     * default, flying over the gap between two subjects ([CameraTransition.flyOver]). A move in
     * progress is dropped: the new one starts from the shot on screen, so it never jumps.
     */
    fun flyTo(
        to: CameraShot,
        durationSeconds: Float = FLY_TO_SECONDS,
        easing: (Float) -> Float = CameraEasing.Expressive,
        flyOver: Float = CameraTransition.DEFAULT_FLY_OVER,
        onFinished: (() -> Unit)? = null,
    ) {
        val transition = CameraTransition(shot, to, durationSeconds, easing, flyOver)
        start(Move(transition::shotAt, transition::isFinishedAt, onFinished))
    }

    private fun start(move: Move) {
        this.move = move
        elapsedSeconds = 0f
        velocity = CameraShotVelocity.Zero
        changed()
    }

    /**
     * Puts the camera on [shot] at once, stopping any move; nothing is called back. Through a
     * [CinematicCameraManipulator], the gesture manipulator is handed [shot] too, so the cut holds.
     */
    fun snapTo(shot: CameraShot) {
        clear()
        this.shot = shot
        velocity = CameraShotVelocity.Zero
        snapCount++
        changed()
    }

    /**
     * Stops the move where it is, leaving the camera on the last [shot], and returns the
     * velocity it had: what the gesture taking over should start with. Rest returns
     * [CameraShotVelocity.Zero]. The move's `onFinished` is not called — it did not finish.
     */
    fun interrupt(): CameraShotVelocity {
        val had = velocity
        clear()
        velocity = CameraShotVelocity.Zero
        return had
    }

    /**
     * Advances the move by [deltaSeconds] (capped at [MAX_STEP_SECONDS], never negative) and
     * returns the new [shot]. A move that reaches its end lands exactly on it, calls its
     * `onFinished` once, and the animator is at rest. At rest this returns [shot] unchanged.
     */
    fun advance(deltaSeconds: Float): CameraShot {
        val step = deltaSeconds.takeIf { it.isFinite() }?.coerceIn(0f, MAX_STEP_SECONDS) ?: 0f
        val playing = move
        if (playing == null) {
            velocity = CameraShotVelocity.Zero
            return shot
        }
        val previous = shot
        elapsedSeconds += step
        val finished = playing.isFinishedAt(elapsedSeconds)
        shot = playing.shotAt(elapsedSeconds)
        velocity = CameraShotVelocity.between(previous, shot, step)
        if (finished) {
            val callback = move?.onFinished
            clear()
            callback?.invoke()
        }
        return shot
    }

    private fun clear() {
        move = null
        elapsedSeconds = 0f
    }

    companion object {
        /** The default [flyTo] duration: `motion-entrance` of DESIGN.md, 700 ms. */
        const val FLY_TO_SECONDS = 0.7f

        /** The most one frame advances a move by: a stall runs the move long, never jumps it. */
        const val MAX_STEP_SECONDS = 0.05f
    }
}
