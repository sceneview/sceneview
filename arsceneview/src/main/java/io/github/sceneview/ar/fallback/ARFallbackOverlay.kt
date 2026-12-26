package io.github.sceneview.ar.fallback

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.ar.AROverlayCard
import io.github.sceneview.ar.R

/** The sentence that tells a person what a [ARFallbackSceneView] in this [tracking] mode does. */
internal fun fallbackNoticeRes(tracking: ARFallbackTracking): Int = when (tracking) {
    ARFallbackTracking.Rotation -> R.string.sceneview_fallback_notice_rotation
    ARFallbackTracking.Tilt -> R.string.sceneview_fallback_notice_tilt
    ARFallbackTracking.None -> R.string.sceneview_fallback_notice_none
}

/**
 * What [ARFallbackSceneView] shows over the scene by default, so that nobody takes it for AR: one line
 * at the top that says it is a preview and what it follows ([ARFallbackState.tracking]), or a card
 * that asks for the camera when it was refused or cannot be opened.
 *
 * @param modifier applied to whichever of the two is shown: pad it to clear a toolbar of yours.
 *
 * In English and French. Write your own from [ARFallbackState] for another wording or language,
 * and keep the two facts it states: the model does not follow the person's steps, and its size
 * is approximate.
 */
@ExperimentalSceneViewApi
@Composable
fun BoxScope.ARFallbackOverlay(state: ARFallbackState, modifier: Modifier = Modifier) {
    when (state.camera) {
        ARFallbackCameraState.PermissionDenied -> AROverlayCard(
            title = stringResource(R.string.sceneview_camera_permission_title),
            body = stringResource(R.string.sceneview_fallback_camera_permission_body),
            action = stringResource(R.string.sceneview_camera_permission_grant),
            onAction = state::requestCameraPermission,
            cardTag = "sceneview-fallback-camera-permission",
            actionTag = "sceneview-fallback-camera-permission-grant",
            secondaryAction = stringResource(R.string.sceneview_camera_permission_settings),
            onSecondaryAction = state::openAppSettings,
            modifier = modifier,
            secondaryActionTag = "sceneview-fallback-camera-permission-settings",
        )
        ARFallbackCameraState.Unavailable -> AROverlayCard(
            title = stringResource(R.string.sceneview_fallback_camera_unavailable_title),
            body = stringResource(R.string.sceneview_fallback_camera_unavailable_body),
            action = stringResource(R.string.sceneview_fallback_camera_retry),
            onAction = state::retryCamera,
            cardTag = "sceneview-fallback-camera-unavailable",
            actionTag = "sceneview-fallback-camera-retry",
            modifier = modifier,
        )
        ARFallbackCameraState.NoCamera -> AROverlayCard(
            title = stringResource(R.string.sceneview_fallback_camera_unavailable_title),
            body = stringResource(R.string.sceneview_fallback_no_camera_body),
            action = null,
            onAction = {},
            cardTag = "sceneview-fallback-no-camera",
            actionTag = "",
            modifier = modifier,
        )
        // Nothing while the camera opens: what the sensors follow is not known for sure yet,
        // and a sentence that changes under the eyes is read as a fault.
        ARFallbackCameraState.Starting -> Unit
        ARFallbackCameraState.Running -> BasicText(
            text = stringResource(fallbackNoticeRes(state.tracking)),
            modifier = modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .widthIn(max = 420.dp)
                .background(Color(0xCC101114), RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 8.dp)
                .testTag("sceneview-fallback-notice"),
            style = TextStyle(color = Color.White, fontSize = 13.sp, lineHeight = 18.sp, textAlign = TextAlign.Center),
        )
    }
}
