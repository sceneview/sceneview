@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.github.sceneview.demo.demos

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.CenterFocusWeak
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButtonColors
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.sceneview.capture.SceneRecorder
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.DemoScaffoldTestTags
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.DockItem
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demos.internal.CosmosChrome
import io.github.sceneview.demo.demos.internal.CosmosStop
import io.github.sceneview.demo.theme.LocalMotionEnabled
import io.github.sceneview.demo.theme.LocalStageChrome
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.ui.ConnectedChoiceRow
import io.github.sceneview.demo.ui.GlassPill
import io.github.sceneview.demo.ui.GlassSurface
import io.github.sceneview.sample.ui.LabeledSlider

internal enum class CosmosTimeScale(val label: String, val multiplier: Float) {
    Slow("0.25×", 0.25f),
    Normal("1×", 1f),
    Fast("2.5×", 2.5f),
    ;

    val next: CosmosTimeScale get() = entries[(ordinal + 1) % entries.size]
}

@Composable
internal fun CosmosScaffold(
    selected: CosmosStop,
    @StringRes caption: Int?,
    autoplayEnabled: Boolean,
    voyagePlaying: Boolean,
    animating: Boolean,
    timeScale: CosmosTimeScale,
    bloom: Float,
    onBack: () -> Unit,
    onAutoplayPause: () -> Unit,
    onAutoplayPlay: () -> Unit,
    onCycleSpeed: () -> Unit,
    onRecenter: () -> Unit,
    onPick: (CosmosStop) -> Unit,
    onBloomChange: (Float) -> Unit,
    onAnimatingChange: (Boolean) -> Unit,
    onResetSettings: () -> Unit,
    motionEnabled: Boolean = LocalMotionEnabled.current,
    qaMode: Boolean = DemoSettings.qaMode,
    firstFrameRendered: State<Boolean>? = null,
    recorder: SceneRecorder? = null,
    scene: @Composable BoxScope.() -> Unit,
) {
    val motionAvailable = CosmosChrome.motionAvailable(motionEnabled, qaMode)
    val showPause = CosmosChrome.showAutoplayPause(autoplayEnabled, animating, motionAvailable)
    DemoScaffold(
        title = stringResource(R.string.demo_cosmos_title),
        onBack = onBack,
        firstFrameRendered = firstFrameRendered,
        loadingLabel = stringResource(R.string.demo_cosmos_loading),
        recorder = recorder,
        onResetSettings = onResetSettings,
        // The dock holds Autoplay, Time Warp, Recenter, and Settings.
        dock = listOf(
            DockItem(
                icon = if (showPause) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                label = stringResource(
                    CosmosChrome.autoplayLabel(autoplayEnabled, animating, motionAvailable),
                ),
                onClick = {
                    if (motionAvailable) {
                        if (showPause) onAutoplayPause() else onAutoplayPlay()
                    }
                },
                enabled = motionAvailable,
                selected = showPause,
                caption = stringResource(R.string.demo_cosmos_autoplay),
            ),
            DockItem(
                icon = Icons.Outlined.Speed,
                label = if (motionAvailable) {
                    stringResource(R.string.demo_cosmos_speed_label, timeScale.label)
                } else {
                    stringResource(R.string.demo_cosmos_speed_unavailable)
                },
                caption = timeScale.label,
                enabled = motionAvailable,
                selected = motionAvailable && timeScale != CosmosTimeScale.Normal,
                onClick = { if (motionAvailable) onCycleSpeed() },
            ),
            DockItem(
                icon = Icons.Outlined.CenterFocusWeak,
                label = stringResource(R.string.demo_cosmos_recenter_label),
                caption = stringResource(R.string.demo_cosmos_recenter),
                onClick = onRecenter,
            ),
        ),
        // Over the dock: the scene switch, Spacetime one segment of it. The scaffold measures
        // the band; nothing here places it.
        bottomOverlay = {
            CosmosBottomControls(
                selected = selected,
                caption = caption,
                voyagePlaying = voyagePlaying && motionAvailable,
                animate = motionAvailable,
                onPick = onPick,
            )
            if (!motionAvailable) {
                GlassSurface(
                    modifier = Modifier.padding(horizontal = SceneViewTokens.Space.md),
                    shape = RoundedCornerShape(SceneViewTokens.Radius.md),
                ) {
                    Text(
                        text = stringResource(R.string.demo_cosmos_dock_motion_off),
                        modifier = Modifier.padding(
                            horizontal = SceneViewTokens.Space.md,
                            vertical = SceneViewTokens.Space.sm,
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = LocalStageChrome.current.onGlass,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        },
        controls = {
            LabeledSlider(
                label = stringResource(R.string.ui_bloom),
                value = bloom,
                onValueChange = onBloomChange,
                valueRange = 0f..1f,
                decimals = 2,
            )
            // The voyage is the dock's Autoplay, not a second switch here.
            Spacer(modifier = Modifier.height(SceneViewTokens.Space.md))
            CosmosToggleRow(
                label = stringResource(R.string.demo_geometry_animate),
                value = CosmosChrome.animateChecked(animating, motionAvailable),
                enabled = motionAvailable,
                supportingText = if (motionAvailable) {
                    null
                } else {
                    stringResource(R.string.demo_cosmos_motion_off_note)
                },
                onChange = { if (motionAvailable) onAnimatingChange(it) },
            )
        },
        scene = scene,
    )
}

@Composable
private fun CosmosToggleRow(
    label: String,
    value: Boolean,
    enabled: Boolean = true,
    supportingText: String? = null,
    onChange: (Boolean) -> Unit,
) {
    // Toggleable on the whole row, so tapping the label flips it and UiAutomator finds it.
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = value,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onChange,
            ),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = SceneViewTokens.Space.md),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = DISABLED_CONTENT_ALPHA)
                },
            )
            if (supportingText != null) {
                Text(
                    text = supportingText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(checked = value, enabled = enabled, onCheckedChange = null)
    }
}

private const val DISABLED_CONTENT_ALPHA = 0.38f

/**
 * Cosmos's control over the dock (#4601): one smoked-glass scene switch, Galaxy | Star | Gravity |
 * Burst | Flow. The switch follows the selection immediately. The pill above it waits for the scene.
 */
@Composable
internal fun CosmosBottomControls(
    selected: CosmosStop,
    @StringRes caption: Int?,
    voyagePlaying: Boolean,
    animate: Boolean,
    onPick: (CosmosStop) -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = caption != null,
        enter = if (animate) fadeIn(SceneViewTokens.Motion.fade()) else EnterTransition.None,
        exit = if (animate && voyagePlaying) fadeOut(SceneViewTokens.Motion.fade()) else ExitTransition.None,
        label = "cosmos-caption",
    ) {
        var lastCaption by remember { mutableStateOf(caption) }
        if (caption != null) SideEffect { lastCaption = caption }
        val id = CosmosChrome.pillText(caption, lastCaption, voyagePlaying) ?: return@AnimatedVisibility
        GlassPill(modifier = Modifier.testTag(DemoScaffoldTestTags.STATUS_PILL)) {
            Text(
                text = stringResource(id),
                style = MaterialTheme.typography.labelMedium,
                color = LocalStageChrome.current.onGlass,
                textAlign = TextAlign.Center,
            )
        }
    }
    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        ModePillSurface {
            ConnectedChoiceRow(
                options = CosmosChrome.switchOrder,
                selected = selected,
                onSelect = onPick,
                label = { stringResource(CosmosChrome.label(it)) },
                modifier = Modifier.padding(horizontal = SceneViewTokens.Space.xs),
                optionTestTag = CosmosChrome::switchTestTag,
                colors = modePillColors(),
                fillWidth = false,
            )
        }
    }
}

@Composable
private fun ModePillSurface(content: @Composable () -> Unit) {
    Surface(
        shape = CircleShape,
        color = Color(0xCC121419),
        contentColor = Color.White,
        border = BorderStroke(1.dp, Color(0x5CFFFFFF)),
        content = content,
    )
}

@Composable
private fun modePillColors(): ToggleButtonColors = ToggleButtonDefaults.colors(
    containerColor = Color.Transparent,
    contentColor = Color(0xC7FFFFFF),
    checkedContainerColor = Color(0xFF6EA8FF),
    checkedContentColor = Color(0xFF061A3A),
)
