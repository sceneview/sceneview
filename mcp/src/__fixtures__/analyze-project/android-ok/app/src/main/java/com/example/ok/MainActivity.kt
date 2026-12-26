package com.example.ok

import androidx.compose.runtime.Composable
import com.google.android.filament.LightManager
import io.github.sceneview.SceneView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.math.Position
import io.github.sceneview.node.LightNode
import io.github.sceneview.node.ModelNode
import io.github.sceneview.loaders.rememberModelInstance

interface Pose {
    fun position(): Position
}

@Composable
fun ModelScreen(pose: Pose) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val modelInstance = rememberModelInstance(modelLoader, "models/chair.glb")
    SceneView(engine = engine) {
        LightNode(type = LightManager.Type.POINT) {
            SphereNode(radius = 0.1f, position = pose.position())
            LightNode(type = LightManager.Type.POINT, apply = { intensity(500f) })
        }
        modelInstance?.let {
            ModelNode(modelInstance = it)
        }
    }
}

fun makeLight(renderEngine: com.google.android.filament.Engine) =
    LightNode(renderEngine, LightManager.Type.SUN) { intensity(100_000f) }
