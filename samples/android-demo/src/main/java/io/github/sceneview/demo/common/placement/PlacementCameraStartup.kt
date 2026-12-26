package io.github.sceneview.demo.common.placement

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import io.github.sceneview.ar.ARCoreAvailability
import io.github.sceneview.ar.AutoPlacementState
import io.github.sceneview.ar.PlacementPhase
import io.github.sceneview.demo.ARCameraInitScrim
import io.github.sceneview.demo.AR_CAMERA_INIT_SCRIM_TIMEOUT_MS
import io.github.sceneview.demo.R
import io.github.sceneview.demo.ar.onCameraStartupTimeout
import io.github.sceneview.demo.common.CameraRecoveryRow
import io.github.sceneview.demo.common.LocalMotionSensorSilent
import io.github.sceneview.demo.reportsDemoSceneBottomCard
import io.github.sceneview.demo.theme.SceneViewTokens
import kotlinx.coroutines.delay

internal fun AutoPlacementState.hasCameraError(availability: ARCoreAvailability?): Boolean =
    availability != null || phase == PlacementPhase.CAMERA_ERROR

/** Every automatic-placement scene shares this first-frame deadline, scrim and recovery action. */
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
    BoxWithConstraints(
        modifier = Modifier
            .matchParentSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(placementCoachingPadding()),
        contentAlignment = Alignment.BottomCenter,
    ) {
        // A stacked card needs room for its gutters, one large line and the button.
        if (maxHeight < SceneViewTokens.Layout.touchTarget * 4) {
            CameraRecoveryRow(
                title = stringResource(R.string.ar_place_camera_error_title),
                action = stringResource(R.string.ar_place_try_again),
                onAction = onRestart,
                modifier = Modifier.padding(horizontal = SceneViewTokens.Space.md)
                    .reportsDemoSceneBottomCard().testTag(PlacementTestTags.PLACEMENT_CARD),
                buttonModifier = Modifier.widthIn(max = maxWidth / 2)
                    .testTag(PlacementTestTags.PLACEMENT_CARD_PRIMARY),
            )
        } else {
            PlacementActionCard(
                card = PlacementCard.CAMERA_ERROR,
                onViewIn3D = null,
                onKeepScanning = {},
                onScanAgain = {},
                onRestartSession = onRestart,
                modifier = Modifier.padding(bottom = SceneViewTokens.Space.md).reportsDemoSceneBottomCard(),
            )
        }
    }
}
