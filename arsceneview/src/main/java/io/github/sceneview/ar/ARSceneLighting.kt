package io.github.sceneview.ar

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import io.github.sceneview.SceneNodeManager
import io.github.sceneview.math.Color
import io.github.sceneview.node.LightNode
import java.util.concurrent.atomic.AtomicReference

/** Restore the unscaled color and intensity before another view or a later AR frame reuses them. */
@Composable
internal fun ARSceneLight(
    manager: SceneNodeManager,
    light: LightNode?,
    baselineColor: AtomicReference<Color?>? = null,
    baselineIntensity: AtomicReference<Float?>? = null,
) {
    if (light == null) return
    DisposableEffect(manager, light) {
        val release = SceneLighting.bindLight(manager, light)
        onDispose {
            try {
                if (!light.isDestroyed) {
                    baselineColor?.getAndSet(null)?.let { light.color = it }
                    baselineIntensity?.getAndSet(null)?.let { light.intensity = it }
                }
            } finally {
                release.run()
            }
        }
    }
}
