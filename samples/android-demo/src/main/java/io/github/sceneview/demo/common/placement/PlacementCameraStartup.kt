package io.github.sceneview.demo.common.placement

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.github.sceneview.ar.ARCoreAvailability
import io.github.sceneview.ar.AutoPlacementState
import io.github.sceneview.ar.PlacementPhase
import io.github.sceneview.demo.ARCameraInitScrim
import io.github.sceneview.demo.AR_CAMERA_INIT_SCRIM_TIMEOUT_MS
import io.github.sceneview.demo.ar.onCameraStartupTimeout
import io.github.sceneview.demo.common.LocalMotionSensorSilent
import io.github.sceneview.demo.reportsDemoSceneBottomCard
import io.github.sceneview.demo.theme.SceneViewTokens
import kotlinx.coroutines.delay

internal fun AutoPlacementState.hasCameraError(availability: ARCoreAvailability?): Boolean =
    availability != null || phase == PlacementPhase.CAMERA_ERROR

/** Pool and feature comparisons share the same first-frame deadline and recovery action. */
@Composable
internal fun BoxScope.PlacementCameraStartup(
    state: AutoPlacementState,
    availability: ARCoreAvailability?,
    replaying: Boolean,
    onRestart: () -> Unit,
) {
    // The SDK explains a verdict and owns its retry. Never cover that card with a second one.
    if (availability != null || state.hasCameraFrame || LocalMotionSensorSilent.current) return
    if (state.phase != PlacementPhase.CAMERA_ERROR) {
        LaunchedEffect(state, replaying) {
            delay(AR_CAMERA_INIT_SCRIM_TIMEOUT_MS)
            state.onCameraStartupTimeout(replaying)
        }
        ARCameraInitScrim(initializing = true, arCoreAvailability = availability)
        return
    }

    // The scaffold stops placing its controls in full screen. Keep the action on the scene,
    // where the measured title and dock insets fall to zero when those controls disappear.
    PlacementActionCard(
        card = PlacementCard.CAMERA_ERROR,
        onViewIn3D = null,
        onKeepScanning = {},
        onScanAgain = {},
        onRestartSession = onRestart,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(placementCoachingPadding())
            .padding(bottom = SceneViewTokens.Space.md)
            .reportsDemoSceneBottomCard(),
    )
}
