package io.github.sceneview.ar

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import io.github.sceneview.math.Color
import io.github.sceneview.node.CameraNode
import io.github.sceneview.node.LightNode
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.pow

/** Adjust the light reaching the virtual camera before tone mapping. The camera feed is unlit. */
@Composable
internal fun ARObjectExposure(camera: CameraNode, stops: Float) {
    if (stops == 0f || !stops.isFinite()) return

    // Compose disposes the old effect before applying the next one. Every slider position
    // therefore starts at the caller's ISO, including when a previous value hit Filament's limit.
    DisposableEffect(camera, stops) {
        val aperture = camera.aperture
        val shutter = camera.shutterSpeed
        val iso = camera.sensitivity
        camera.setExposure(aperture, shutter, (iso * 2f.pow(stops)).coerceIn(10f, 204_800f))
        onDispose {
            if (!camera.isDestroyed) camera.setExposure(aperture, shutter, iso)
        }
    }
}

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
