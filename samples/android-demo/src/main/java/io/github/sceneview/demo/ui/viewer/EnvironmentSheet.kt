@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package io.github.sceneview.demo.ui.viewer

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.DemoSideSheet
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demoSideWidth
import io.github.sceneview.demo.ui.home.LocalHomeChromeState
import io.github.sceneview.demo.settledSheetCover
import io.github.sceneview.demo.common.DemoSheetDefaults
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.sample.ui.LabeledSlider

data class ViewerEnvironment(val assetPath: String, @androidx.annotation.StringRes val displayName: Int) { val assetName get() = assetPath.substringAfterLast('/').substringBeforeLast('.') }

/**
 * The viewer's Lighting sheet.
 *
 * [onCoveredHeightChange] reports how much of the screen the sheet covers, from the bottom edge
 * (#4053): the sheet keeps `NoScrim` so the model can be watched while it re-lights over an
 * opaque `surfaceContainer` fill (keeping the bottom navigation bar from bleeding through), and
 * the viewer re-frames the model into the band above it. It is where the sheet settles
 * ([settledSheetCover]), not its animated offset, so the camera eases once there instead of
 * chasing its slide-in. In a short, wide window, Lighting uses the same side column as
 * the controls and reports zero bottom coverage.
 */
@Composable fun EnvironmentSheet(
    environments: List<ViewerEnvironment>, selectedPath: String, intensity: Float, showEnvironment: Boolean,
    onSelect: (ViewerEnvironment) -> Unit, onIntensity: (Float) -> Unit, onShowEnvironment: (Boolean) -> Unit,
    onReset: () -> Unit, onDismiss: () -> Unit,
    loading: Boolean = false, failed: Boolean = false,
    onCoveredHeightChange: (Dp) -> Unit = {},
) {
    val sideWidth = if (LocalHomeChromeState.current == null) demoSideWidth() else 0.dp
    val contents: @Composable ColumnScope.() -> Unit = {
        // The row is almost always wider than the viewport (7 bundled environments at
        // `viewerEnvironmentTile` + `Space.sm` apiece), so it always needs a scroll hint.
        // A plain `fillMaxWidth()` viewport leaves that to chance: on this sheet's own
        // width the last whole tile happened to land within a few dp of the trailing
        // edge, so nothing was ever visibly cut off and the row read as complete (#3797).
        // `BoxWithConstraints` measures the true available width and clips the viewport
        // to end exactly half a tile past the last whole one — the next environment is
        // always visibly cut, the way Sketchfab and Polycam hint a scrollable strip.
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val tile = SceneViewTokens.Layout.viewerEnvironmentTile
            val gap = SceneViewTokens.Space.sm
            val margin = SceneViewTokens.Space.md
            val step = tile + gap
            val wholeTiles = ((maxWidth - margin - tile / 2) / step).toInt().coerceAtLeast(0)
            val viewportWidth = (margin + step * wholeTiles + tile / 2).coerceAtMost(maxWidth)
            Row(
                Modifier.width(viewportWidth).horizontalScroll(rememberScrollState())
                    .padding(horizontal = margin, vertical = SceneViewTokens.Space.md),
                horizontalArrangement = Arrangement.spacedBy(gap),
            ) {
                environments.forEach { env ->
                    val selected = env.assetPath == selectedPath
                    val environmentName = stringResource(env.displayName)
                    val shape = RoundedCornerShape(SceneViewTokens.Radius.md)
                    Column(
                        Modifier.width(SceneViewTokens.Layout.viewerEnvironmentTile)
                            .semantics(mergeDescendants = true) { contentDescription = environmentName }
                            .clickable { onSelect(env) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier.size(SceneViewTokens.Layout.viewerEnvironmentTile).clip(shape)
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .border(
                                    // Unselected tiles used to have no edge at all: in dark the
                                    // tile and the sheet under it were the same tone, so an
                                    // unselected environment read as a gap. The hairline is the
                                    // complement to the tonal step, not a replacement for it.
                                    width = if (selected) {
                                        SceneViewTokens.Layout.selectedOutlineWidth
                                    } else {
                                        SceneViewTokens.Layout.hairlineWidth
                                    },
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant
                                    },
                                    shape = shape,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            EnvironmentThumbnails.resourceFor(env.assetName)?.let {
                                Image(
                                    painterResource(it), null,
                                    Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
                                )
                            }
                            if (selected && loading) CircularProgressIndicator(
                                Modifier.size(SceneViewTokens.Layout.dockIconSize), strokeWidth = 2.dp,
                            ) else if (selected && !failed) Icon(
                                Icons.Filled.Check, null,
                                Modifier.size(SceneViewTokens.Layout.dockIconSize).background(MaterialTheme.colorScheme.primary, MaterialTheme.shapes.extraLarge).padding(SceneViewTokens.Space.xs),
                                tint = MaterialTheme.colorScheme.onPrimary,
                            )
                        }
                        // Two lines rather than one (#3797): at one line "Chinese Garden"
                        // and "Outdoor Cloudy" both clipped to their first word, and
                        // "Studio" / "Studio Warm" then read as the same tile twice.
                        Text(
                            stringResource(env.displayName), style = MaterialTheme.typography.labelMedium,
                            maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = SceneViewTokens.Space.xs),
                        )
                    }
                }
            }
        }
        if (failed) Text(
            stringResource(R.string.demo_lighting_environment_failed),
            modifier = Modifier.padding(horizontal = SceneViewTokens.Space.md),
            color = MaterialTheme.colorScheme.error,
        )
        LabeledSlider(
            stringResource(R.string.viewer_lighting_brightness),
            intensity,
            onIntensity,
            0f..2f,
            modifier = Modifier.padding(horizontal = SceneViewTokens.Space.md),
            valueText = "%.1f×".format(intensity),
        )
        Row(
            Modifier.fillMaxWidth().padding(horizontal = SceneViewTokens.Space.md),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.viewer_lighting_show_environment),
                if (sideWidth > 0.dp) Modifier.weight(1f) else Modifier)
            Switch(showEnvironment, onShowEnvironment)
        }
        TextButton(onClick = onReset, modifier = Modifier.padding(horizontal = SceneViewTokens.Space.sm)) {
            Text(stringResource(R.string.viewer_lighting_reset))
        }
        Spacer(Modifier.navigationBarsPadding().height(SceneViewTokens.Space.sm))
    }
    if (sideWidth > 0.dp) {
        LaunchedEffect(Unit) { onCoveredHeightChange(0.dp) }
        DemoSideSheet(sideWidth, MaterialTheme.colorScheme.surfaceContainer) {
            Column {
                Row(
                    Modifier.padding(start = SceneViewTokens.Space.md, top = SceneViewTokens.Space.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.viewer_lighting_title), Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, stringResource(R.string.feedback_cd_close))
                    }
                }
                Column(Modifier.verticalScroll(rememberScrollState()), content = contents)
            }
        }
        return
    }
    val density = LocalDensity.current
    val sheetState = rememberModalBottomSheetState()
    var measured by remember { mutableStateOf(0.dp) }
    // A tall sheet can rest at half the window height. Report only the visible part.
    val windowHeight = with(density) { LocalWindowInfo.current.containerSize.height.toDp() }
    val covered = settledSheetCover(measured, windowHeight, sheetState.targetValue == SheetValue.Expanded)
    LaunchedEffect(covered) { onCoveredHeightChange(covered) }
    ViewerModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.onSizeChanged { measured = with(density) { it.height.toDp() } },
        // Opaque surface container with no dimming scrim (#3827 + demo-wave-1 D-02): keeps the
        // live 3D model bright above the sheet while occluding the bottom NavigationBar behind
        // Reset lighting.
        scrimColor = DemoSheetDefaults.NoScrim,
    ) {
        Text(stringResource(R.string.viewer_lighting_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = SceneViewTokens.Space.md))
        contents()
    }
}
