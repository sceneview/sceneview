@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.github.sceneview.demo.demos

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButtonColors
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demos.internal.CosmosChrome
import io.github.sceneview.demo.demos.internal.CosmosScene
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.ui.ConnectedChoiceRow

/**
 * Cosmos's controls over the dock (#4601): subtle astrophysics telemetry readout, the Star
 * scene's two views while the star is on screen, then the scene switch, always. Smoked
 * Over-Media glass (`#CC121419` + crisp inner edge) so it floats cleanly over black space and
 * bright flow fields alike.
 */
@Composable
internal fun CosmosBottomControls(
    scene: CosmosScene,
    spacetime: Boolean,
    timeScaleLabel: String,
    onSpacetime: (Boolean) -> Unit,
    onPick: (CosmosScene) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs),
    ) {
        CosmosTelemetryBadge(scene = scene, spacetime = spacetime, timeScaleLabel = timeScaleLabel)
        if (scene == CosmosScene.Star) SpacetimePill(spacetime, onSpacetime)
        CosmosSceneSwitch(scene, onPick)
    }
}

@Composable
private fun CosmosTelemetryBadge(
    scene: CosmosScene,
    spacetime: Boolean,
    timeScaleLabel: String,
) {
    val labelRes = when {
        scene == CosmosScene.Star && spacetime -> R.string.demo_cosmos_badge_spacetime
        scene == CosmosScene.Galaxy -> R.string.demo_cosmos_badge_galaxy
        scene == CosmosScene.Star -> R.string.demo_cosmos_badge_star
        scene == CosmosScene.Burst -> R.string.demo_cosmos_badge_burst
        else -> R.string.demo_cosmos_badge_flow
    }
    Row(
        modifier = Modifier
            .background(Color(0xB80E1118), CircleShape)
            .border(1.dp, Color(0x40FFFFFF), CircleShape)
            .padding(horizontal = 12.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(Color(0xFF6EA8FF)),
        )
        Text(
            text = "${stringResource(labelRes)} · $timeScaleLabel",
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = FontFamily.Monospace,
                fontFeatureSettings = "tnum",
                letterSpacing = 0.6.sp,
                fontWeight = FontWeight.Medium,
            ),
            color = Color(0xD9FFFFFF),
        )
    }
}

/**
 * The scene switch: Galaxy | Star | Burst | Flow as one segmented pill, its checked segment the
 * scene on screen — the voyage moves it as it travels, so the current scene always reads. It
 * lives apart from the dock: next to Settings, a near miss opened the settings sheet.
 */
@Composable
internal fun CosmosSceneSwitch(scene: CosmosScene, onPick: (CosmosScene) -> Unit) {
    ModePillSurface {
        ConnectedChoiceRow(
            options = CosmosChrome.switchOrder,
            selected = scene,
            onSelect = onPick,
            label = { it.label },
            modifier = Modifier.padding(horizontal = SceneViewTokens.Space.xs),
            optionTestTag = CosmosChrome::switchTestTag,
            colors = modePillColors(),
            fillWidth = false,
        )
    }
}

/** The Star scene's two views, Starlight and Spacetime, in the same pill as the scene switch. */
@Composable
internal fun SpacetimePill(spacetime: Boolean, onSelect: (Boolean) -> Unit) {
    val starlight = stringResource(R.string.demo_cosmos_starlight)
    val spacetimeLabel = stringResource(R.string.demo_cosmos_spacetime)
    ModePillSurface {
        ConnectedChoiceRow(
            options = listOf(false, true),
            selected = spacetime,
            onSelect = onSelect,
            label = { if (it) spacetimeLabel else starlight },
            modifier = Modifier.padding(horizontal = SceneViewTokens.Space.xs),
            optionTestTag = { if (it) "cosmos_spacetime" else "cosmos_starlight" },
            colors = modePillColors(),
            fillWidth = false,
        )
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
