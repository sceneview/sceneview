package io.github.sceneview.demo.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import io.github.sceneview.demo.theme.SceneViewTokens

/**
 * Chips over a scene, on one row whatever the text size: centred while they fit, scrolling from
 * edge to edge when they do not. A second row would hide the scene, and a squeezed chip breaks its
 * label into letters.
 */
@Composable
internal fun ScrollingChipRow(
    modifier: Modifier = Modifier,
    spacing: Dp = SceneViewTokens.Space.sm,
    content: @Composable RowScope.() -> Unit,
) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = SceneViewTokens.Space.md),
            horizontalArrangement = Arrangement.spacedBy(spacing),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}
