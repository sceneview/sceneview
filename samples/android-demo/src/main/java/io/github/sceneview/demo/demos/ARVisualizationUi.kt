package io.github.sceneview.demo.demos

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.google.ar.core.TrackingFailureReason
import io.github.sceneview.demo.DemoBottomOverlayScope
import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.DemoStatusBanner
import io.github.sceneview.demo.common.DemoStatusTone
import io.github.sceneview.demo.common.ForcedTrackingFailure

/**
 * Why ARCore lost tracking, for as long as it is lost. [reason] is what
 * `onTrackingFailureChanged` reported last; QA can force one from the settings sheet (#1881).
 */
@Composable
internal fun DemoBottomOverlayScope.TrackingFailureBanner(isTracking: Boolean, reason: TrackingFailureReason?) {
    val forced = ForcedTrackingFailure.override
    AnimatedVisibility(
        visible = forced != null || (!isTracking && reason != null),
        enter = fadeIn(),
        exit = fadeOut(),
    ) {
        // Guidance: moving the phone fixes it. Blocked: only an action outside the demo does.
        val (text, tone) = when (forced ?: reason) {
            TrackingFailureReason.INSUFFICIENT_LIGHT -> R.string.ui_not_enough_light to DemoStatusTone.Guidance
            TrackingFailureReason.EXCESSIVE_MOTION -> R.string.ui_moving_too_fast to DemoStatusTone.Guidance
            TrackingFailureReason.INSUFFICIENT_FEATURES ->
                R.string.ui_not_enough_detail_point_at_a_textured_surface to DemoStatusTone.Guidance
            TrackingFailureReason.CAMERA_UNAVAILABLE -> R.string.ui_camera_unavailable to DemoStatusTone.Blocked
            TrackingFailureReason.BAD_STATE -> R.string.ui_ar_session_error to DemoStatusTone.Blocked
            else -> R.string.ar_status_scanning to DemoStatusTone.Progress
        }
        DemoStatusBanner(stringResource(text), tone = tone)
    }
}
