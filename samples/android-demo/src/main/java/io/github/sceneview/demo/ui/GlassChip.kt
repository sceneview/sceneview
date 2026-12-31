package io.github.sceneview.demo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.theme.LocalStageChrome
import io.github.sceneview.demo.theme.SceneViewTokens

/**
 * A selectable capsule over the scene, in the glass of the dock: it takes its colors from
 * [LocalStageChrome], so it reads on a dark stage, over media and on a themed studio alike.
 *
 * Selected chips use the unified monochrome contrast fill (`onGlass` / `ground`); unselected
 * chips sit on glass (`glass` / `onGlass`). [swatch] shows a colour dot, [icon] shows a mode
 * glyph, and [loading] shows a compact spinner while [selected] is activating.
 */
@Composable
fun GlassChip(
    label: String,
    selected: Boolean,
    toggle: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    role: Role? = null,
    swatch: Color? = null,
    icon: ImageVector? = null,
) {
    val chrome = LocalStageChrome.current
    val shape = RoundedCornerShape(SceneViewTokens.Radius.full)
    val content = if (selected) chrome.ground else chrome.onGlass
    val interaction = when {
        role == Role.Button -> Modifier.clickable(role = Role.Button, onClick = onClick)
        toggle -> Modifier.toggleable(value = selected, role = role ?: Role.Switch, onValueChange = { onClick() })
        else -> Modifier.selectable(selected = selected, role = role ?: Role.RadioButton, onClick = onClick)
    }
    Row(
        modifier = modifier
            .heightIn(min = SceneViewTokens.Layout.touchTarget)
            .overMediaEdge(shape, ring = chrome.edgeRing, halo = chrome.edgeHalo)
            .clip(shape)
            // The same ground every glass control paints under its fill (#3733): without it an
            // unselected chip is unreadable over whatever the scene shows.
            .background(LocalGlassGround.current)
            .background(if (selected) chrome.onGlass else chrome.glass)
            .then(interaction)
            .padding(horizontal = SceneViewTokens.Glass.pillPaddingHorizontal),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs),
    ) {
        when {
            selected && loading -> CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                color = content,
                strokeWidth = 2.dp,
            )
            swatch != null -> GlassChipSwatch(color = swatch, onSelected = selected)
            icon != null -> Icon(
                icon,
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(SceneViewTokens.Layout.dockIconSize),
            )
        }
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = content,
            maxLines = 1,
        )
    }
}

/** The colour dot of a [GlassChip] with a crisp contrast ring on both solid and glass fills. */
@Composable
private fun GlassChipSwatch(color: Color, onSelected: Boolean) {
    val chrome = LocalStageChrome.current
    val borderColor = if (onSelected) chrome.ground.copy(alpha = 0.35f) else chrome.onGlass.copy(alpha = 0.28f)
    Box(
        Modifier
            .size(SceneViewTokens.Space.md)
            .clip(CircleShape)
            .background(color)
            .border(SceneViewTokens.Glass.borderWidth, borderColor, CircleShape),
    )
}
