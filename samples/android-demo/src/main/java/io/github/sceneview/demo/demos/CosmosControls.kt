@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.github.sceneview.demo.demos

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButtonColors
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.DemoScaffoldTestTags
import io.github.sceneview.demo.demos.internal.CosmosChrome
import io.github.sceneview.demo.demos.internal.CosmosStop
import io.github.sceneview.demo.theme.LocalStageChrome
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.ui.ConnectedChoiceRow
import io.github.sceneview.demo.ui.GlassPill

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
