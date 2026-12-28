@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.github.sceneview.demo.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonColors
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import io.github.sceneview.demo.theme.LocalStageChrome
import io.github.sceneview.demo.theme.SceneViewTokens

/**
 * Single-choice picker drawn as an M3 Expressive *connected button group*: one
 * [ToggleButton] per option, joined by [ButtonGroupDefaults.ConnectedSpaceBetween], with the
 * leading / middle / trailing connected shapes so the pressed button morphs its inner corners
 * and the checked one rounds out into a pill.
 *
 * It replaces the `SingleChoiceSegmentedButtonRow` and `FilterChip` rows the demo used for
 * mutually exclusive modes. Accessibility is the same contract: the row is a
 * [selectableGroup], every option exposes [Role.RadioButton], its selected state, and its
 * checked state, and the visible label is the accessible name. Picking a *new* option plays
 * [HapticFeedbackType.SegmentTick]; re-tapping the current one does nothing, so the control
 * never reads as a toggle that could leave the group with no selection.
 *
 * @param options The choices, in display order. Each option gets an equal share of the width.
 * @param selected The option currently checked. Must be one of [options].
 * @param onSelect Called with the newly picked option — never with [selected].
 * @param label Visible (and accessible) text for an option.
 * @param optionTestTag Optional UI-test tag for an option's button.
 * @param optionModifier Optional extra modifier applied to each option's button.
 * @param colors The buttons' colours. Themed by default; a control over media passes a fixed
 *   palette ([StageModePill], `SceneViewTokens.ModePill`).
 * @param fillWidth Whether the row spans the width it is given (the default, a settings row) or
 *   only its widest option's width times the number of options, for its parent to centre — a
 *   pill floating over the scene.
 * @param enabled Whether options respond to interaction.
 */
@Composable
fun <T> ConnectedChoiceRow(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: @Composable (T) -> String,
    modifier: Modifier = Modifier,
    optionTestTag: ((T) -> String)? = null,
    optionModifier: (@Composable (T) -> Modifier)? = null,
    colors: ToggleButtonColors = demoToggleButtonColors(),
    fillWidth: Boolean = true,
    enabled: Boolean = true,
) {
    val haptics = LocalHapticFeedback.current
    Row(
        modifier = modifier
            // Not filling, the options still share the width equally: the row is its widest
            // option's intrinsic width times the count, and `weight` splits it.
            .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier.width(IntrinsicSize.Max))
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        options.forEachIndexed { index, option ->
            val isSelected = option == selected
            ToggleButton(
                checked = isSelected,
                onCheckedChange = {
                    if (!isSelected) {
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        onSelect(option)
                    }
                },
                enabled = enabled,
                modifier = Modifier
                    .weight(1f)
                    .semantics {
                        role = Role.RadioButton
                        this.selected = isSelected
                    }
                    .then(optionTestTag?.let { Modifier.testTag(it(option)) } ?: Modifier)
                    .then(optionModifier?.invoke(option) ?: Modifier),
                shapes = when (index) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                // Three labels share a phone's width: the default 24 dp side padding would
                // ellipsize "Icosa Gallery" at 1.0× font scale.
                contentPadding = PaddingValues(horizontal = SceneViewTokens.Space.sm),
                colors = colors,
            ) {
                // Segments take caption (13 sp / 500), like Measure's mode tabs: at the button's
                // default label style (14 sp / 600) "Feature request" no longer fits a third.
                Text(
                    text = label(option),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Over-media floating mode pill: monochrome high-contrast container shared by Consolidated Mode
 * hosts, Depth Source switcher, Result Layers, Cosmos, and Meshy.
 *
 * When [adaptive] is `true` (themed studio stages), it adopts the shared [GlassSurface] and
 * [LocalStageChrome] monochrome palette so it matches `Home | Samples | About` and the on-stage
 * mode capsules (`Image | Studio | Sun`, `Polyline | Rounded | Spline`). Over live camera or space
 * media ([adaptive] = `false`), it retains the opaque dark [SceneViewTokens.ModePill] chrome.
 */
@Composable
fun <T> StageModePill(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: @Composable (T) -> String,
    modifier: Modifier = Modifier,
    optionTestTag: ((T) -> String)? = null,
    optionModifier: (@Composable (T) -> Modifier)? = null,
    enabled: Boolean = true,
    adaptive: Boolean = false,
) {
    val content: @Composable () -> Unit = {
        val colors = if (adaptive) {
            val chrome = LocalStageChrome.current
            ToggleButtonDefaults.colors(
                containerColor = Color.Transparent,
                contentColor = chrome.onGlass,
                checkedContainerColor = chrome.onGlass,
                checkedContentColor = chrome.ground,
            )
        } else {
            val pill = SceneViewTokens.ModePill
            ToggleButtonDefaults.colors(
                containerColor = pill.container,
                contentColor = pill.onContainer,
                checkedContainerColor = pill.selectedContainer,
                checkedContentColor = pill.onSelected,
            )
        }
        ConnectedChoiceRow(
            options = options,
            selected = selected,
            onSelect = onSelect,
            label = label,
            modifier = Modifier.padding(horizontal = SceneViewTokens.Space.xs),
            optionTestTag = optionTestTag,
            optionModifier = optionModifier,
            colors = colors,
            fillWidth = false,
            enabled = enabled,
        )
    }
    if (adaptive) {
        GlassSurface(modifier = modifier, shape = CircleShape, content = content)
    } else {
        val pill = SceneViewTokens.ModePill
        Surface(
            modifier = modifier,
            shape = CircleShape,
            color = pill.container,
            contentColor = pill.onContainer,
            border = BorderStroke(pill.outlineWidth, pill.outline),
            content = content,
        )
    }
}

/**
 * [ToggleButtonDefaults.colors] with the unchecked container on
 * `surfaceContainerHighest`. The M3 default is `surfaceContainer`, which the demo's light
 * theme sets to white — on a white screen the unchecked buttons had no visible shape and the
 * group read as loose text next to one blue pill.
 */
@Composable
internal fun demoToggleButtonColors(): ToggleButtonColors =
    ToggleButtonDefaults.colors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
    )
