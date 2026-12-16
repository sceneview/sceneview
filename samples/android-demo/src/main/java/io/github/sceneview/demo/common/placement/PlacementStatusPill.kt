package io.github.sceneview.demo.common.placement

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import io.github.sceneview.demo.R
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.theme.motionTween
import io.github.sceneview.demo.ui.overMediaEdge

/** Fixed below the changing guidance. Only the guidance announces updates to TalkBack. */
@Composable
internal fun PlacementStatusPill(model: PlacementModel, visible: Boolean) {
    val visibility = remember(model.id, model.materialVariant) { MutableTransitionState(false) }
    visibility.targetState = visible
    AnimatedVisibility(
        visibleState = visibility,
        enter = fadeIn(motionTween(SceneViewTokens.Duration.shortMillis)),
        exit = fadeOut(motionTween(SceneViewTokens.Duration.shortMillis)),
    ) {
        val shape = RoundedCornerShape(SceneViewTokens.Radius.lg)
        val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
        Surface(
            modifier = Modifier
                .padding(top = SceneViewTokens.Space.sm)
                .widthIn(max = SceneViewTokens.ArOverlay.maxWidth)
                .overMediaEdge(shape),
            shape = shape,
            color = if (dark) SceneViewTokens.ArOverlay.scrimDark else SceneViewTokens.ArOverlay.scrimLight,
            contentColor = SceneViewTokens.ArOverlay.onScrim,
        ) {
            Column(
                modifier = Modifier.padding(horizontal = SceneViewTokens.Space.md, vertical = SceneViewTokens.Space.xs),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = placementTitle(model),
                    maxLines = if (model.usesStandIn) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelLarge,
                )
                if (model.usesStandIn) {
                    Text(
                        text = stringResource(R.string.ar_placement_stand_in),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
    }
}
