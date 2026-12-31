package io.github.sceneview.demo.demos.internal

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/**
 * Where the voyage is, for the render loop and the gestures (both on the main thread): whether it
 * drives the camera, how far a jump away from the free camera has gone, how long since the user
 * last touched the scene, their drag, and the fade and streaks on screen.
 *
 * The voyage starts on its own: nobody has to find a button for it. Four ways to take the camera,
 * four ways back:
 * - a touch or a drag in the scene ([takeOver]): the voyage waits for [IDLE_RESUME_SECONDS] of
 *   calm — time to look at the world just tapped — then jumps on to the next scene;
 * - the scene switch ([pick]): the scene picked is shown still, and after [AUTO_START_SECONDS] of calm
 *   the voyage takes off into that scene's own shot ([inPlace]);
 * - Animate or reduced motion off ([hold]): the voyage pauses, and once they are back it resumes
 *   after [AUTO_START_SECONDS] of calm — unless it had been stopped;
 * - Autoplay off ([stop]): the one explicit way out, the voyage stays stopped until
 *   it is started again ([resumeNow]).
 *
 * Allocation-free per frame.
 */
internal class VoyageState(autoplayEnabled: Boolean, motionAvailable: Boolean = true) {
    /** The dock offers Pause even when a gesture or scene pick temporarily hands back the camera. */
    var autoplayEnabled by mutableStateOf(autoplayEnabled)
        private set

    /** Whether the voyage is currently driving a shot. */
    var playing = autoplayEnabled && motionAvailable
        private set

    /** Whether the shot on screen was reached through a jump: its first seconds finish it. */
    var arrivedByWarp = false

    /** Progress of a jump away from the free camera, 0 → 1; negative when none is under way. */
    var leaving = -1f

    /** Seconds since the user last touched the scene; [STOPPED] while nothing is to be waited out. */
    var idleSeconds = STOPPED
        private set

    /** How much calm [idleSeconds] waits for: longer after a touch in the scene than after a pick. */
    var calmSeconds = IDLE_RESUME_SECONDS
        private set

    /**
     * Whether the next take-off plays the scene on screen rather than the next one: the user picked
     * it in the scene switch, so the voyage shows it before moving on.
     */
    var inPlace = false
        private set

    var yaw = 0f
        private set
    var pitch = 0f
        private set

    var fade = 1f
        private set
    var streaks = 0f
        private set

    /** Drives the streaks' pulses: runs through a jump whatever the scene clock does. */
    var warpClock = 0f
        private set

    /** The focal length last written to the camera, so an unchanged one is not written again. */
    var appliedFocal = CosmosVoyageCamera.DEFAULT_FOCAL

    /** All pre-draw clocks sample the same timestamp until another frame reaches the surface. */
    var presentedNanos = 0L
        private set
    private var pendingStep = 0f

    // Frame pacing over the shot on screen, logged when it ends: the voyage's smoothness figure.
    private var shotFrames = 0
    private var shotSlowFrames = 0
    private var shotSeconds = 0f

    /** Called after presentation. Frames under the loading cover set the baseline but do not count. */
    fun onFrame(nanos: Long, counted: Boolean) {
        val raw = if (presentedNanos == 0L) 0f else (nanos - presentedNanos) / 1e9f
        presentedNanos = nanos
        pendingStep = raw.coerceIn(0f, MAX_STEP_SECONDS)
        if (playing && counted && raw > 0f) {
            shotFrames++
            shotSeconds += raw
            if (raw > SLOW_FRAME_SECONDS) shotSlowFrames++
        }
    }

    /** Consume a presented interval once, clamping a hitch even if many draws were refused. */
    fun step(): Float {
        val dt = pendingStep
        pendingStep = 0f
        if (idleSeconds >= 0f) idleSeconds += dt
        warpClock += dt
        return dt
    }

    /** A touch or a drag in the scene: the camera is handed back, and the voyage waits for calm. */
    fun takeOver(flight: CosmosFlight) {
        handBack(flight)
        idleSeconds = if (autoplayEnabled) 0f else STOPPED
        calmSeconds = IDLE_RESUME_SECONDS
        inPlace = false
    }

    /** The scene switch: the scene picked is shown still, then the voyage takes off from it on its own. */
    fun pick(flight: CosmosFlight) {
        handBack(flight)
        // Keep the drag through the outgoing scene's last draw. The incoming scene resets it.
        idleSeconds = if (autoplayEnabled) 0f else STOPPED
        calmSeconds = AUTO_START_SECONDS
        inPlace = true
    }

    /** Turn off autoplay, cancelling any pending restart. */
    fun stop(flight: CosmosFlight) {
        autoplayEnabled = false
        handBack(flight)
        idleSeconds = STOPPED
    }

    /**
     * Animate or reduced motion is off, called every frame while it is: the voyage lets go of the
     * camera and the calm is counted from when they come back. A stopped voyage stays stopped.
     */
    fun hold(flight: CosmosFlight) {
        handBack(flight)
        if (autoplayEnabled) {
            idleSeconds = 0f
            calmSeconds = AUTO_START_SECONDS
        }
    }

    /** Start a jump on explicit Play or when the idle delay expires. */
    fun resumeNow() {
        if (playing || leaving >= 0f) return
        autoplayEnabled = true
        idleSeconds = STOPPED
        leaving = 0f
    }

    fun dueToResume(): Boolean = !playing && leaving < 0f && idleSeconds > calmSeconds

    /** The jump away has landed: the voyage has the camera, in the next scene or, [inPlace], this one. */
    fun arrive() {
        playing = true
        inPlace = false
        leaving = -1f
        arrivedByWarp = true
        resetDrag()
    }

    fun drag(scene: CosmosScene, dYaw: Float, dPitch: Float) {
        // The flow field has an edge a turned camera would show: it stays on its framing.
        if (scene == CosmosScene.Flow) return
        yaw += dYaw
        pitch = (pitch + dPitch).coerceIn(-MAX_PITCH_DEGREES, MAX_PITCH_DEGREES)
    }

    fun resetDrag() {
        yaw = 0f
        pitch = 0f
    }

    fun show(fade: Float, streaks: Float) {
        this.fade = fade
        this.streaks = streaks
    }

    /** The free camera: a fade or a jump the user cut short comes back up, the streaks go out. */
    fun settle(dt: Float) {
        val k = (dt / FADE_BACK_SECONDS).coerceIn(0f, 1f)
        fade += (1f - fade) * k
        streaks -= streaks * k
        if (streaks < STREAKS_OFF) streaks = 0f
    }

    /**
     * The frame pacing of the shot that just ended, then a fresh count for the next one. A log line,
     * not UI copy: formatted with [Locale.ROOT] so it reads `10.0 fps` whatever the device locale.
     */
    fun shotPacing(scene: CosmosScene): String {
        val fps = if (shotSeconds > 0f) shotFrames / shotSeconds else 0f
        val report = "voyage shot ${scene.name}: $shotFrames frames, ${"%.1f".format(Locale.ROOT, fps)} fps, " +
            "$shotSlowFrames over ${(SLOW_FRAME_SECONDS * MILLIS).toInt()} ms"
        shotFrames = 0
        shotSlowFrames = 0
        shotSeconds = 0f
        return report
    }

    private fun handBack(flight: CosmosFlight) {
        if (playing || leaving >= 0f) flight.start()
        playing = false
        leaving = -1f
    }

    companion object {
        /** Seconds without a touch in the scene before the voyage jumps on to the next scene. */
        const val IDLE_RESUME_SECONDS = 8f

        /** Seconds a scene just picked, or Animate back on, stays still before the voyage goes on. */
        const val AUTO_START_SECONDS = 4f

        /** How far the free camera may be dragged above or below its framing, in degrees. */
        const val MAX_PITCH_DEGREES = 60f

        /** How long the scene takes to come back up when the user cuts a fade or a jump short, in seconds. */
        const val FADE_BACK_SECONDS = 0.35f

        /** [idleSeconds] when the voyage is not waiting for calm: it is playing, or stopped. */
        const val STOPPED = -1f

        private const val MAX_STEP_SECONDS = 0.1f
        private const val STREAKS_OFF = 0.01f
        private const val SLOW_FRAME_SECONDS = 0.025f
        private const val MILLIS = 1000
    }
}
