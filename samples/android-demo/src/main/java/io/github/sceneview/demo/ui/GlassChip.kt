package io.github.sceneview.demo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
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
import androidx.compose.ui.text.style.TextDecoration
import io.github.sceneview.demo.theme.LocalStageChrome
import io.github.sceneview.demo.theme.SceneViewTokens

/**
 * A selectable capsule over the scene, in the glass of the dock: it takes its colors from
 * [LocalStageChrome], so it reads on a dark stage, over media and on a themed studio alike.
 *
 * [swatch] is the colour of the thing the chip stands for; [icon] labels a mode. [toggle] picks
 * the semantics: a switch that is on or off, or one radio button of a group. [style] picks how
 * the selected state looks — see [GlassChipStyle].
 */
@Composable
fun GlassChip(
    label: String,
    selected: Boolean,
    toggle: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: GlassChipStyle = GlassChipStyle.Solid,
    swatch: Color? = null,
    icon: ImageVector? = null,
) {
    val chrome = LocalStageChrome.current
    val shape = RoundedCornerShape(SceneViewTokens.Radius.full)
    val solid = style == GlassChipStyle.Solid && selected
    val struck = style == GlassChipStyle.Legend && !selected
    val content = when {
        solid -> chrome.ground
        struck -> chrome.onGlassMuted
        else -> chrome.onGlass
    }
    Row(
        modifier = modifier
            .heightIn(min = SceneViewTokens.Layout.touchTarget)
            .overMediaEdge(shape, ring = chrome.edgeRing, halo = chrome.edgeHalo)
            .clip(shape)
            // The same ground every glass control paints under its fill (#3733): without it an
            // unselected chip is unreadable over whatever the scene shows.
            .background(LocalGlassGround.current)
            .background(if (solid) chrome.onGlass else chrome.glass)
            .then(
                if (toggle) {
                    Modifier.toggleable(value = selected, role = Role.Switch, onValueChange = { onClick() })
                } else {
                    Modifier.selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                },
            )
            .padding(horizontal = SceneViewTokens.Glass.pillPaddingHorizontal),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs),
    ) {
        when {
            solid && swatch != null -> Icon(
                Icons.Filled.Check,
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(SceneViewTokens.Layout.dockIconSize),
            )
            swatch != null -> GlassChipSwatch(color = swatch, hollow = struck)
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
            textDecoration = if (struck) TextDecoration.LineThrough else null,
            maxLines = 1,
        )
    }
}

/** The colour dot of a [GlassChip]: filled, or a ring of the muted foreground when [hollow]. */
@Composable
private fun GlassChipSwatch(color: Color, hollow: Boolean) {
    val chrome = LocalStageChrome.current
    Box(
        Modifier
            .size(SceneViewTokens.Space.md)
            .clip(CircleShape)
            .then(
                if (hollow) {
                    Modifier.border(
                        SceneViewTokens.Glass.borderWidth * 2,
                        chrome.onGlassMuted,
                        CircleShape,
                    )
                } else {
                    Modifier
                        .background(color)
                        .border(SceneViewTokens.Glass.borderWidth, chrome.edgeRing, CircleShape)
                },
            ),
    )
}
