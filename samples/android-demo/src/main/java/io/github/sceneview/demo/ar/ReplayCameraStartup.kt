package io.github.sceneview.demo.ar

import io.github.sceneview.ar.AutoPlacementState
import io.github.sceneview.ar.PlacementPhase

/**
 * The live-camera scrim's 8–9 s timer is presentation policy, not a replay deadline.
 * Latching CAMERA_ERROR before a slow emulator's first frame makes onFrame ignore every
 * subsequent surface, even though ARCore and the replay probe continue delivering frames.
 * Replay startup is instead bounded and graded by the harness (including zero-frame failure).
 */
internal fun AutoPlacementState.onCameraStartupTimeout(replaying: Boolean): Boolean {
    if (replaying) return false
    cameraFailed()
    return phase == PlacementPhase.CAMERA_ERROR
}
