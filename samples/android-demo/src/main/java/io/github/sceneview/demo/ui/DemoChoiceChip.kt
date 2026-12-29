package io.github.sceneview.demo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.theme.SceneViewTokens

private val CHIP_VISUAL_MIN_HEIGHT = 36.dp
private val CHIP_HORIZONTAL_PADDING = 14.dp
private val CHIP_VERTICAL_PADDING = 6.dp
private val CHIP_LEADING_SIZE = 14.dp
private val CHIP_SWATCH_SIZE = 16.dp
private val CHIP_BORDER_WIDTH = 1.dp

/**
 * Unified Level 1 choice chip for sheets, filters, and option rows across 3D and AR screens.
 *
 * Uses the same monochrome high-contrast language as [ConnectedChoiceRow]: `primary` /
 * `onPrimary` when [selected], and `surfaceContainerHighest` / `onSurface` when unselected, so
 * selection across every screen shares one unmistakable visual contract while reserving SceneView
 * blue strictly for Level 2 live dock controls and primary CTAs.
 */
@Composable
fun DemoChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    toggle: Boolean = false,
    loading: Boolean = false,
    role: Role? = null,
    swatch: Color? = null,
    swatchBrush: Brush? = null,
) {
    val colors = MaterialTheme.colorScheme
    val containerColor = when {
        !enabled && selected -> colors.onSurface.copy(alpha = 0.12f)
        !enabled -> colors.surfaceContainerHighest.copy(alpha = 0.5f)
        selected -> colors.primary
        else -> colors.surfaceContainerHighest
    }
    val contentColor = when {
        !enabled -> colors.onSurface.copy(alpha = 0.38f)
        selected -> colors.onPrimary
        else -> colors.onSurface
    }
    val borderColor = when {
        !enabled && selected -> Color.Transparent
        !enabled -> colors.outlineVariant.copy(alpha = 0.38f)
        selected -> Color.Transparent
        else -> colors.outlineVariant
    }
    val resolvedBrush = swatchBrush ?: swatch?.let(::SolidColor)
    val interactionModifier = if (toggle) {
        Modifier.toggleable(
            value = selected,
            enabled = enabled,
            role = role ?: Role.Checkbox,
            onValueChange = { onClick() },
        )
    } else {
        Modifier.selectable(
            selected = selected,
            enabled = enabled,
            role = role ?: Role.RadioButton,
            onClick = onClick,
        )
    }
    Box(
        modifier = modifier
            .sizeIn(minWidth = SceneViewTokens.Layout.touchTarget, minHeight = SceneViewTokens.Layout.touchTarget)
            .clip(CircleShape)
            .then(interactionModifier),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = CHIP_VISUAL_MIN_HEIGHT)
                .clip(CircleShape)
                .background(containerColor)
                .then(
                    if (borderColor != Color.Transparent) {
                        Modifier.border(CHIP_BORDER_WIDTH, borderColor, CircleShape)
                    } else {
                        Modifier
                    },
                )
                .padding(horizontal = CHIP_HORIZONTAL_PADDING, vertical = CHIP_VERTICAL_PADDING),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs),
        ) {
            when {
                selected && loading -> CircularProgressIndicator(
                    modifier = Modifier.size(CHIP_LEADING_SIZE),
                    color = contentColor,
                    strokeWidth = 2.dp,
                )
                resolvedBrush != null -> Box(
                    modifier = Modifier
                        .size(CHIP_SWATCH_SIZE)
                        .clip(CircleShape)
                        .background(resolvedBrush)
                        .border(
                            CHIP_BORDER_WIDTH,
                            if (selected) contentColor.copy(alpha = 0.35f) else colors.outline.copy(alpha = 0.5f),
                            CircleShape,
                        ),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = contentColor,
            )
        }
    }
}
