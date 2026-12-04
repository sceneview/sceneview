package io.github.sceneview.demo.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.model.ModelInstance
import io.github.sceneview.model.lightEntities
import io.github.sceneview.model.lightManager

/** Keep the plant's two authored firefly lights out of the demo's studio lighting. */
internal fun muteShowcasePlantLights(path: String, model: ModelInstance) {
    if (path != "models/khronos_diffuse_transmission_plant.glb") return
    model.lightEntities.forEach { model.lightManager.setIntensity(model.lightManager.getInstance(it), 0f) }
}

@Composable
internal fun rememberShowcaseModelInstance(modelLoader: ModelLoader, fileLocation: String): ModelInstance? {
    val instance = io.github.sceneview.rememberModelInstance(modelLoader, fileLocation)
    // Muted during composition, before the instance reaches a scene: no frame with the fireflies lit.
    return remember(instance, fileLocation) { instance?.also { muteShowcasePlantLights(fileLocation, it) } }
}
