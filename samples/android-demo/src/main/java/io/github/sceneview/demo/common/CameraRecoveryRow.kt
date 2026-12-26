package io.github.sceneview.demo.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import io.github.sceneview.demo.theme.Atelier
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.theme.SceneViewTokens.ArOverlay
import io.github.sceneview.demo.theme.SceneViewTokens.Space
import io.github.sceneview.demo.ui.overMediaEdge

/** In a shallow band the message and action can each use the entire height. */
@Composable
internal fun CameraRecoveryRow(
    title: String,
    action: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
    buttonModifier: Modifier = Modifier,
    colors: ButtonColors = ButtonDefaults.buttonColors(containerColor = ArOverlay.onScrim, contentColor = Atelier.Ink),
    supportingContent: @Composable ColumnScope.() -> Unit = {},
) {
    val shape = RoundedCornerShape(SceneViewTokens.Radius.lg)
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(if (dark) ArOverlay.scrimDark else ArOverlay.scrimLight, shape)
            .overMediaEdge(shape)
            .padding(horizontal = Space.md, vertical = Space.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.sm),
    ) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(Space.xs),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = ArOverlay.onScrim)
            supportingContent()
        }
        Button(
            onClick = onAction,
            modifier = buttonModifier.heightIn(min = SceneViewTokens.Layout.touchTarget),
            shape = RoundedCornerShape(SceneViewTokens.Radius.md),
            colors = colors,
        ) {
            Text(action, style = MaterialTheme.typography.labelLarge)
        }
    }
}
