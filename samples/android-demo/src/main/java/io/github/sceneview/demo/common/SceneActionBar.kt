package io.github.sceneview.demo.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.github.sceneview.demo.theme.SceneViewTokens

/**
 * Shared on-screen action cluster for demo screens (issue
 * [#1964](https://github.com/sceneview/sceneview/issues/1964)).
 *
 * Enforces the one action-placement rule across the sample app: **a demo's
 * primary action — the thing its on-screen banner tells the user to do (place,
 * host, drop, record, clear, reset) — must be an on-screen button**, never
 * buried in the Settings bottom sheet. Only secondary / configuration controls
 * (toggles, sliders, pickers) belong in `DemoScaffold(controls = …)`.
 *
 * Multiple actions sit in a single [Row]; the first is rendered as a filled
 * [Button] (the dominant action), the rest as [FilledTonalButton]s — both opaque
 * containers so the cluster stays legible over a live AR camera feed or a busy
 * 3D scene (#1476).
 *
 * ## Put it in the `bottomOverlay` slot
 *
 * ```
 * DemoScaffold(
 *     bottomOverlay = {
 *         DemoStatusBanner(statusText, tone = DemoStatusTone.Blocked)
 *         SceneActionBar(
 *             SceneAction("Drop", onClick = { drop() }),
 *             SceneAction("Reset", onClick = { reset() }, enabled = count > 0),
 *         )
 *     },
 * ) { ARSceneView(...) { ... } }
 * ```
 *
 * The slot is a bottom-aligned Column, so the banner and the bar **stack**.
 *
 * A banner placed by hand in the scene lambda would share this bar's ~40…96 dp band above
 * the system bars, and no clearance constant keeps them apart: a banner's height follows
 * its string, its wrap and the font scale.
 */
@Composable
fun ColumnScope.SceneActionBar(
    vararg actions: SceneAction,
    modifier: Modifier = Modifier,
) {
    // The Column is already inset for the system bars by the slot itself, and it
    // already spaces its children — so this overload adds only its own gutter.
    //
    // Centred, not start-aligned (#3835). Everything else in the slot — the status
    // pill, the AR overlay card, the dock under it — is centred, so a start-aligned
    // row read as a stray: "Host · Restart" hung off the left edge of a centred
    // card, "Drop here" under a centred, wrapped sentence. Actions attached to a
    // centred toast are centred on it.
    SceneActionBarRow(
        actions = actions,
        modifier = modifier
            .align(Alignment.CenterHorizontally)
            .padding(
                horizontal = SceneViewTokens.Space.md,
                vertical = SceneViewTokens.Space.xs,
            ),
    )
}

@Composable
private fun SceneActionBarRow(
    actions: Array<out SceneAction>,
    modifier: Modifier,
) {
    if (actions.isEmpty()) return
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        actions.forEachIndexed { index, action ->
            if (index == 0) {
                Button(onClick = action.onClick, enabled = action.enabled) {
                    Text(action.label)
                }
            } else {
                FilledTonalButton(onClick = action.onClick, enabled = action.enabled) {
                    Text(action.label)
                }
            }
        }
    }
}

/**
 * One primary action shown in a [SceneActionBar]. [enabled] gates the button the
 * same way an in-sheet button would — keeping the disabled-state semantics
 * identical when an action moves out of the Settings sheet onto the scene.
 */
data class SceneAction(
    val label: String,
    val onClick: () -> Unit,
    val enabled: Boolean = true,
)
