package io.github.sceneview.demo.common

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.model.ModelInstance
import io.github.sceneview.model.lightEntities
import io.github.sceneview.model.lightManager
import io.github.sceneview.model.model
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder

private val boundsByPath = mutableMapOf<String, FloatArray>()

/** App-only bridge while the SDK is frozen: reuse its bounds cache, never change the GLB. */
internal fun prepareShowcaseModel(context: Context, path: String, model: ModelInstance) {
    if (path !in listOf("models/khronos_car_concept.glb", "models/khronos_diffuse_transmission_plant.glb")) return
    val bounds = boundsByPath.getOrPut(path) { context.assets.open(path).use { stream ->
        val header = ByteArray(20)
        java.io.DataInputStream(stream).readFully(header)
        val length = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN).getInt(12)
        val json = ByteArray(length)
        java.io.DataInputStream(stream).readFully(json)
        showcaseBounds(JSONObject(String(json, Charsets.UTF_8)))
    } }
    ShowcaseSdkBounds.record(model.model, bounds)
    // KHR_lights_punctual entities otherwise become light children of ModelNode.
    model.lightEntities.forEach { model.lightManager.setIntensity(model.lightManager.getInstance(it), 0f) }
}

@Composable
internal fun rememberShowcaseModelInstance(modelLoader: ModelLoader, fileLocation: String): ModelInstance? {
    val context = LocalContext.current
    val instance = io.github.sceneview.rememberModelInstance(modelLoader, fileLocation)
    remember(instance, fileLocation) { instance?.let { prepareShowcaseModel(context, fileLocation, it) } }
    return instance
}
