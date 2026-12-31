package io.github.sceneview.demo.demos.internal

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import io.github.sceneview.camera.CameraAnimator
import io.github.sceneview.camera.CameraPath
import io.github.sceneview.camera.CameraShot
import io.github.sceneview.camera.CinematicCameraManipulator

/** The demo's orbit pose as a library [CameraShot]: the same four numbers, the same convention. */
internal fun OrbitPose.toShot(): CameraShot = CameraShot(
    target = target,
    azimuthDegrees = azimuthDegrees,
    elevationDegrees = elevationDegrees,
    distance = distance,
)

/** A library [CameraShot] as the demo's orbit pose. */
internal fun CameraShot.toOrbitPose(): OrbitPose = OrbitPose(
    target = target,
    azimuthDegrees = azimuthDegrees,
    elevationDegrees = elevationDegrees,
    distance = distance,
)

/**
 * How a result's view opens, over [orbit] through [manipulator]: once the model is drawn on its
 * framing, the library's crane down onto it. The first touch hands the orbit camera the shot and
 * the speed the move had. Without [reveals] the camera opens on the framing and stays there.
 *
 * Driven from `onFrame`, after each drawn frame, by [frameDrawn].
 */
internal class ScanResultCinematics(
    val orbit: ArDebugOrbitCamera,
    val animator: CameraAnimator = CameraAnimator(CameraShot()),
    private val reveals: Boolean = true,
) {
    /** The `cameraManipulator` for the `SceneView`: the animator while it plays, [orbit] otherwise. */
    val manipulator = CinematicCameraManipulator(animator, orbit)

    /** `true` once the model is drawn on its framing: the reveal has started, if there is one. */
    var revealed = false
        private set

    private var shown = false

    /**
     * A frame was drawn with the camera on [manipulator]; [home] is the framing of the moment
     * and [ready] whether there is a model to show. Returns `true` on the one frame after which
     * the view may be seen: the first frame of the reveal, not the still frame before it.
     */
    fun frameDrawn(opening: DollhouseOpening, home: OrbitPose, ready: Boolean): Boolean {
        if (!revealed) {
            val framed = ready && opening.drawn(orbit, home)
            opening.aim(orbit, home)
            if (framed) {
                revealed = true
                if (reveals) animator.play(CameraPath.reveal(ArDebugFraming.clamp(home).toShot()))
            }
            return false
        }
        opening.aim(orbit, home)
        if (!shown && (animator.elapsed > 0f || !animator.isPlaying)) {
            shown = true
            return true
        }
        return false
    }
}

/**
 * The cinematics of one [stage] of the result: what the screen's own state is kept for, the
 * surfels it opened on or the model it did. A stage that starts over gets its own — a kept scan's
 * points are read beside its model, and when the model is on screen first the result is staged
 * again on the points. [ScanResultCinematics.frameDrawn] lets a view be seen once: kept across the
 * two stages it never said so again, and the second stayed behind its veil for good (#5098;
 * 2026-11-15, five reopenings in six on a Pixel 4a).
 */
@Composable
internal fun rememberResultCinematics(stage: Any?, orbit: ArDebugOrbitCamera, reveals: Boolean): ScanResultCinematics =
    remember(stage, orbit, reveals) { ScanResultCinematics(orbit, reveals = reveals) }
