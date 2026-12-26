package io.github.sceneview.demo.demos

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demos.internal.ScanScope
import io.github.sceneview.demo.demos.internal.ScanInstruction
import io.github.sceneview.demo.theme.SceneViewTokens.Space

/**
 * One calm, opaque line: the camera remains untouched outside this small surface. [note], when
 * set, is a quieter second line on the same surface: a fact about this capture, not a thing to do.
 */
@Composable
internal fun ScanInstructionLine(
    instruction: ScanInstruction,
    scope: ScanScope = ScanScope.Room,
    @StringRes note: Int? = null,
) {
    val message = when (instruction) {
        ScanInstruction.Starting -> R.string.scan_capture_starting
        ScanInstruction.GoBack -> R.string.scan_capture_go_back
        ScanInstruction.Stuck -> R.string.scan_capture_stuck
        ScanInstruction.StayPut -> if (scope == ScanScope.Object) R.string.scan_capture_stay_object else R.string.scan_capture_stay_space
        ScanInstruction.FaceBack -> R.string.scan_capture_face_back
        ScanInstruction.FaceBottom -> R.string.scan_capture_face_bottom
        ScanInstruction.FaceLeft -> R.string.scan_capture_face_left
        ScanInstruction.FaceRight -> R.string.scan_capture_face_right
        ScanInstruction.FaceTop -> R.string.scan_capture_face_top
        ScanInstruction.Slower -> R.string.scan_capture_slower
        ScanInstruction.MoreLight -> R.string.scan_capture_more_light
        ScanInstruction.NoDepth -> R.string.scan_capture_no_depth
        ScanInstruction.Sweep -> when (scope) {
            ScanScope.Object -> R.string.scan_capture_sweep_object
            ScanScope.Space -> R.string.scan_capture_sweep_space
            ScanScope.Area -> R.string.scan_capture_sweep_outdoor
            else -> R.string.scan_capture_sweep
        }
        ScanInstruction.KeepGoing -> when (scope) {
            ScanScope.Object -> R.string.scan_capture_keep_going_object
            ScanScope.Space -> R.string.scan_capture_keep_going_space
            ScanScope.Area -> R.string.scan_capture_keep_going_outdoor
            else -> R.string.scan_capture_keep_going
        }
        ScanInstruction.Walls -> R.string.scan_capture_walls
        ScanInstruction.HoleAhead -> R.string.scan_capture_hole_ahead
        ScanInstruction.HoleLeft -> R.string.scan_capture_hole_left
        ScanInstruction.HoleRight -> R.string.scan_capture_hole_right
        ScanInstruction.HoleBehind -> R.string.scan_capture_hole_behind
        ScanInstruction.Complete -> R.string.scan_capture_complete
        ScanInstruction.WhenReady -> when (scope) {
            ScanScope.Object -> R.string.scan_capture_when_ready_object
            ScanScope.Space -> R.string.scan_capture_when_ready_space
            else -> R.string.scan_capture_when_ready_outdoor
        }
        ScanInstruction.Saving -> R.string.scan_capture_saving
    }
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        modifier = Modifier.testTag(SCAN_HINT_TAG)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.sm),
            modifier = Modifier.padding(horizontal = Space.md, vertical = Space.sm),
        ) {
            if (instruction == ScanInstruction.Saving) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.inverseOnSurface)
            }
            Column {
                Text(text = stringResource(message), style = MaterialTheme.typography.bodyMedium)
                if (note != null) {
                    Text(
                        text = stringResource(note),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.testTag(SCAN_NOTE_TAG),
                    )
                }
            }
        }
    }
}

/** The quieter second line of the capture's instruction, when it has one. */
internal const val SCAN_NOTE_TAG = "scan_capture_note"
