package io.github.sceneview.ar

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import io.github.sceneview.math.Color
import io.github.sceneview.node.LightNode
import java.util.concurrent.atomic.AtomicReference

/**
 * Gives [light] back the color and intensity it had before the light estimate scaled them, when
 * it is replaced and when the view leaves the composition.
 *
 * [color] and [intensity] are the baselines `onARFrame` captured for this light; they are empty
 * when no estimate reached it.
 */
@Composable
internal fun ARMainLightBaseline(
    light: LightNode?,
    color: AtomicReference<Color?>,
    intensity: AtomicReference<Float?>,
) {
    DisposableEffect(light) {
        onDispose {
            if (light != null && !light.isDestroyed) {
                color.getAndSet(null)?.let { light.color = it }
                intensity.getAndSet(null)?.let { light.intensity = it }
            }
        }
    }
}
