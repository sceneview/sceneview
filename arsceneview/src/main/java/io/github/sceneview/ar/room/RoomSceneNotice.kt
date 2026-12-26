package io.github.sceneview.ar.room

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

/** The sentence that tells a person what a [RoomSceneView] in this [tracking] mode does. */
internal fun roomNoticeRes(tracking: RoomTracking): Int = when (tracking) {
    RoomTracking.Rotation -> R.string.sceneview_room_notice_rotation
    RoomTracking.Compass -> R.string.sceneview_room_notice_compass
    RoomTracking.Tilt -> R.string.sceneview_room_notice_tilt
    RoomTracking.None -> R.string.sceneview_room_notice_none
}

/**
 * What [RoomSceneView] shows over the scene by default, so that nobody takes it for AR: one line
 * at the top that says it is a preview and what it follows ([RoomSceneState.tracking]), or a card
 * that asks for the camera when it was refused or cannot be opened.
 *
 * In English and French. Write your own from [RoomSceneState] for another wording or language,
 * and keep the two facts it states: the model does not follow the person's steps, and its size
 * is approximate.
 */
@ExperimentalSceneViewApi
@Composable
fun BoxScope.RoomSceneNotice(state: RoomSceneState) {
    when (state.camera) {
        RoomCameraState.PermissionDenied -> AROverlayCard(
            title = stringResource(R.string.sceneview_camera_permission_title),
            body = stringResource(R.string.sceneview_room_camera_permission_body),
            action = stringResource(R.string.sceneview_camera_permission_grant),
            onAction = state::requestCameraPermission,
            cardTag = "sceneview-room-camera-permission",
            actionTag = "sceneview-room-camera-permission-grant",
            secondaryAction = stringResource(R.string.sceneview_camera_permission_settings),
            onSecondaryAction = state::openAppSettings,
            secondaryActionTag = "sceneview-room-camera-permission-settings",
        )
        RoomCameraState.Unavailable -> AROverlayCard(
            title = stringResource(R.string.sceneview_room_camera_unavailable_title),
            body = stringResource(R.string.sceneview_room_camera_unavailable_body),
            action = stringResource(R.string.sceneview_room_camera_retry),
            onAction = state::retryCamera,
            cardTag = "sceneview-room-camera-unavailable",
            actionTag = "sceneview-room-camera-retry",
        )
        RoomCameraState.Starting, RoomCameraState.Running -> BasicText(
            text = stringResource(roomNoticeRes(state.tracking)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .widthIn(max = 420.dp)
                .background(Color(0xCC101114), RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 8.dp)
                .testTag("sceneview-room-notice"),
            style = TextStyle(color = Color.White, fontSize = 13.sp, lineHeight = 18.sp, textAlign = TextAlign.Center),
        )
    }
}
