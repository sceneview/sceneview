package io.github.sceneview.demo.demos

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.ui.horizontalScrollFade

/**
 * Shared controls-sheet building blocks so every 3D and AR settings sheet shares one typographic
 * rhythm, 48 dp minimum touch targets, non-colliding switches, and consistent section separation.
 */
@Composable
internal fun SwitchRow(
    label: String,
    checked: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    hint: String? = null,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = SceneViewTokens.Layout.touchTarget)
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .padding(vertical = SceneViewTokens.Space.xs),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (hint == null) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f).padding(end = SceneViewTokens.Space.md),
            )
        } else {
            Column(Modifier.weight(1f).padding(end = SceneViewTokens.Space.md)) {
                Text(label, style = MaterialTheme.typography.bodyLarge)
                HintText(hint)
            }
        }
        Switch(checked = checked, enabled = enabled, onCheckedChange = null)
    }
}

/**
 * Consistent section title with an optional top divider ([first] = `false`) and optional trailing
 * compact control, keeping visual hierarchy uniform across every settings sheet.
 */
@Composable
internal fun SettingsSection(
    title: String,
    modifier: Modifier = Modifier,
    first: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (!first) {
            Spacer(modifier = Modifier.height(SceneViewTokens.Space.md))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            Spacer(modifier = Modifier.height(SceneViewTokens.Space.md))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
            )
            if (trailing != null) trailing()
        }
        Spacer(modifier = Modifier.height(SceneViewTokens.Space.xs))
    }
}

/** Concise helper line explaining the controls in its section. */
@Composable
internal fun HintText(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}

/**
 * Horizontally scrolling row of choices or swatches with soft edge fades so overflowing options
 * remain reachable and clearly scrollable inside narrow portrait or landscape sheets.
 */
@Composable
internal fun ScrollingRow(modifier: Modifier = Modifier, choices: @Composable RowScope.() -> Unit) {
    val scrollState = rememberScrollState()
    Box(modifier = modifier.fillMaxWidth().horizontalScrollFade(scrollState)) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(scrollState),
            horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
            verticalAlignment = Alignment.CenterVertically,
            content = choices,
        )
    }
}

/**
 * Circular colour or sky swatch inside a 48 dp touch target with a unified contrast selection ring
 * so palette pickers across Lighting, Finger Drawing, and stage bars feel cut from the same cloth.
 */
@Composable
internal fun ColorSwatch(
    fill: Brush,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
) {
    val ringColor = LocalContentColor.current
    Box(
        modifier = modifier
            .size(SceneViewTokens.Layout.touchTarget)
            .clip(CircleShape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(SWATCH_RING_SIZE)
                .then(
                    if (selected) Modifier.border(SWATCH_RING_WIDTH, ringColor, CircleShape)
                    else Modifier,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(SWATCH_DOT_SIZE)
                    .clip(CircleShape)
                    .background(fill, CircleShape)
                    .border(
                        width = SWATCH_HAIRLINE_WIDTH,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (selected && loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        color = ringColor,
                        strokeWidth = 2.dp,
                    )
                }
            }
        }
    }
}

private val SWATCH_RING_SIZE = 38.dp
private val SWATCH_DOT_SIZE = 30.dp
private val SWATCH_RING_WIDTH = 2.dp
private val SWATCH_HAIRLINE_WIDTH = 1.dp
