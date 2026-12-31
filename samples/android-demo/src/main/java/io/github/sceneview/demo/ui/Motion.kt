package io.github.sceneview.demo.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.theme.pressSpring

/**
 * Shrinks the element to `motion-spring`'s press scale while [interactionSource]
 * reports a press, and lets it back with the spring's overshoot.
 *
 * Drawn in a `graphicsLayer`, so the press never re-measures the row it sits in:
 * a chip that changed its own size under the thumb would push its neighbours
 * sideways, which is exactly the feedback a press must not give.
 */
@Composable
fun Modifier.pressScale(
    interactionSource: InteractionSource,
    pressedScale: Float = SceneViewTokens.Spring.pressScale,
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = pressSpring(),
        label = "press-scale",
    )
    return this.graphicsLayer { scaleX = scale; scaleY = scale }
}
