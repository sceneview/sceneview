// SceneView code that an AI coding agent wrote from memory (issue #5216).
//
// Source: Q01 of the 2026-12-09 agent measurement. Claude Opus 5.5, with no tools or
// project context, was asked: "How do I display a 3D model (GLB file) in Jetpack Compose?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: LaunchedEffect, getValue, mutableStateOf, remember, setValue, ModelLoader,
//   ModelInstance.
// - Composable wrapper OpusQ01Fixture(modelLoader: ModelLoader).
// Omitted from the answer: its `Scene(environment = environmentLoader.createHDREnvironment(
//   assetFileLocation = ...)!!)` snippet (the same form is compiled in other fixtures).
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261209.opus.q01

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.Scene
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberNodes
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.model.ModelInstance

@Composable
fun ModelViewer() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    Scene(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        cameraManipulator = rememberCameraManipulator(), // orbit, pan, and zoom with touch
        childNodes = rememberNodes {
            add(
                ModelNode(
                    modelInstance = modelLoader.createModelInstance(
                        assetFileLocation = "models/my_model.glb"
                    ),
                    scaleToUnits = 1.0f,   // normalize the model size
                    centerOrigin = null     // or Position(0f, 0f, 0f) to center it
                )
            )
        }
    )
}

@Composable
private fun OpusQ01Fixture(modelLoader: ModelLoader) {
    ModelNode(
        modelInstance = modelLoader.createModelInstance("models/my_model.glb"),
        autoAnimate = true // plays all animations in the GLB
    )
    // or play one explicitly: modelNode.playAnimation(animationIndex = 0, loop = true)

    var modelInstance by remember { mutableStateOf<ModelInstance?>(null) }
    LaunchedEffect(Unit) {
        modelInstance = modelLoader.loadModelInstance("https://example.com/model.glb")
    }
}
