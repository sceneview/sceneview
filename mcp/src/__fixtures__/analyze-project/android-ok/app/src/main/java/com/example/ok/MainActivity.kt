package com.example.ok

import androidx.compose.runtime.Composable
import com.google.android.filament.LightManager
import io.github.sceneview.SceneView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.node.LightNode
import io.github.sceneview.node.ModelNode
import io.github.sceneview.loaders.rememberModelInstance

@Composable
fun ModelScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val modelInstance = rememberModelInstance(modelLoader, "models/chair.glb")
    SceneView(engine = engine) {
        LightNode(type = LightManager.Type.POINT) {
            SphereNode(radius = 0.1f)
            LightNode(type = LightManager.Type.POINT, apply = { intensity(500f) })
        }
        modelInstance?.let {
            ModelNode(modelInstance = it)
        }
    }
}

fun makeLight(engine: com.google.android.filament.Engine) =
    LightNode(engine, LightManager.Type.SUN) { intensity(100_000f) }
