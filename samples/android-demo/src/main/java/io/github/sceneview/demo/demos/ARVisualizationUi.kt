package io.github.sceneview.demo.demos

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.google.ar.core.TrackingFailureReason
import io.github.sceneview.demo.DemoBottomOverlayScope
import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.DemoStatusBanner
import io.github.sceneview.demo.common.DemoStatusTone
import io.github.sceneview.demo.common.ForcedTrackingFailure
import io.github.sceneview.sample.ui.StudioSlider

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

/**
 * The settings of a demo that lays a picture over the camera: how to read the picture, a word when
 * this phone cannot make one ([unsupported]), and the demo's one slider, a label at each end.
 */
@Composable
internal fun CameraOverlayControls(
    helpTitle: String,
    helpBody: String,
    unsupported: String?,
    startLabel: String,
    endLabel: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    enabled: Boolean,
    caption: String,
) {
    val type = MaterialTheme.typography
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(helpTitle, style = type.titleSmall)
            Spacer(Modifier.height(4.dp))
            Text(helpBody, style = type.bodySmall)
        }
    }
    if (unsupported != null) {
        Spacer(Modifier.height(8.dp))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
            shape = MaterialTheme.shapes.small,
        ) {
            Text(unsupported, modifier = Modifier.padding(12.dp), style = type.bodyMedium)
        }
    }
    Spacer(Modifier.height(12.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(startLabel, style = type.bodyMedium)
        Text(endLabel, style = type.bodyMedium)
    }
    StudioSlider(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                contentDescription = "$startLabel – $endLabel"
                stateDescription = caption
            },
    )
    Text(caption, style = type.labelMedium)
}

/** One line said over the camera, fading in and out, in the top slot. [error]: what stops the demo. */
@Composable
internal fun ColumnScope.CameraNotice(
    visible: Boolean,
    text: String,
    error: Boolean = false,
    padding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
) {
    val colors = MaterialTheme.colorScheme
    AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut()) {
        Surface(
            color = if (error) colors.errorContainer else colors.primary.copy(alpha = 0.85f),
            contentColor = if (error) colors.onErrorContainer else colors.onPrimary,
            shape = MaterialTheme.shapes.large,
        ) {
            Text(text, modifier = Modifier.padding(padding), style = MaterialTheme.typography.bodyMedium)
        }
    }
}
