@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.github.sceneview.demo.demos

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Surface
import androidx.compose.material3.ToggleButtonColors
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demos.internal.CosmosChrome
import io.github.sceneview.demo.demos.internal.CosmosScene
import io.github.sceneview.demo.demos.internal.CosmosStop
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.ui.ConnectedChoiceRow

/**
 * Cosmos's control over the dock (#4601): one smoked-glass scene switch, Galaxy | Star | Gravity |
 * Burst | Flow. Its checked segment is what is on screen — the voyage moves it as it travels. It
 * lives apart from the dock: next to Settings, a near miss opened the settings sheet.
 */
@Composable
internal fun CosmosBottomControls(
    scene: CosmosScene,
    spacetime: Boolean,
    onPick: (CosmosStop) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacetimeLabel = stringResource(R.string.demo_cosmos_spacetime)
    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        ModePillSurface {
            ConnectedChoiceRow(
                options = CosmosChrome.switchOrder,
                selected = CosmosChrome.stopOnScreen(scene, spacetime),
                onSelect = onPick,
                label = { if (it.spacetime) spacetimeLabel else it.scene.label },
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
