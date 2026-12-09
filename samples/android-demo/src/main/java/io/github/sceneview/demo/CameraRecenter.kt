package io.github.sceneview.demo

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource

/**
 * "Put the camera back where the screen started" — one control, the same on every 3D screen
 * whose camera the user can orbit, pan or zoom away from its subject.
 *
 * A Filament orbit manipulator has no "go home" call: it carries the whole camera pose. Every
 * screen therefore recenters the same way — by building its camera again at its home framing —
 * and [generation] is what it keys that build on. Neither half moves the camera at once:
 *
 * - a plain manipulator handed to `SceneView` (`rememberCameraManipulator(key = generation)`,
 *   `remember(generation) { … }`) is a new instance, which `SceneView` glides to from the pose on
 *   screen and wakes the render loop for;
 * - a [ContinuousCameraManipulator] (the hero orbit, Contact Shadow's orbit) stays the same
 *   instance and eases into the rebuilt source; the screen asks for the frame that starts it.
 *
 * QA mode keeps both a cut, as it keeps every camera move.
 */
@Stable
class CameraRecenter {
    /** Bumped by [recenter]; the screen's home camera is keyed on it. `0` until the first tap. */
    var generation: Int by mutableIntStateOf(0)
        private set

    fun recenter() {
        generation++
    }
}

/** A [CameraRecenter] that lives as long as the screen. */
@Composable
fun rememberCameraRecenter(): CameraRecenter = remember { CameraRecenter() }

/**
 * The dock's Recenter item: the glyph and the word every screen uses for it, so the action reads
 * the same wherever it is — and the place: the last of the screen's own items, next to Settings,
 * as the Model Viewer has it. `RestartAlt` is an action — "back to the start" — where the reticle of
 * `CenterFocusStrong` read as a zoom or a focus control (#3402).
 */
@Composable
fun recenterDockItem(onClick: () -> Unit): DockItem = DockItem(
    icon = Icons.Outlined.RestartAlt,
    label = stringResource(R.string.demo_recenter),
    onClick = onClick,
)

/** [recenterDockItem] wired to [recenter]. */
@Composable
fun recenterDockItem(recenter: CameraRecenter): DockItem = recenterDockItem(onClick = recenter::recenter)
