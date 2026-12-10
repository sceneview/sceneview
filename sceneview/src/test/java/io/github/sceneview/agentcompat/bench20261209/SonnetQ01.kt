// SceneView code that an AI coding agent wrote from memory (issue #5216).
//
// Source: Q01 of the 2026-12-09 agent measurement. Claude Sonnet 5.5, with no tools or
// project context, was asked: "How do I display a 3D model (GLB file) in Jetpack Compose?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: ModelLoader.
// - Wrapper SonnetQ01Fixture(modelLoader: ModelLoader).
// Omitted from the answer: its `Scene(environment = environmentLoader.createHDREnvironment(
//   assetFileLocation = ...)!!)` snippet (the same form is compiled in other fixtures).
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261209.sonnet.q01

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.Scene
import io.github.sceneview.math.Position
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberNodes
import io.github.sceneview.loaders.ModelLoader

@Composable
fun ModelViewer() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    val cameraNode = rememberCameraNode(engine) {
        position = Position(z = 4.0f)
    }

    Scene(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        cameraNode = cameraNode,
        cameraManipulator = rememberCameraManipulator(), // orbit, zoom and pan by touch
        childNodes = rememberNodes {
            add(
                ModelNode(
                    modelInstance = modelLoader.createModelInstance(
                        assetFileLocation = "models/my_model.glb"
                    ),
                    scaleToUnits = 1.0f // normalize the model size
                )
            )
        }
    )
}

private fun SonnetQ01Fixture(modelLoader: ModelLoader) {
    ModelNode(
        modelInstance = modelLoader.createModelInstance("models/my_model.glb"),
        autoAnimate = true
    )
}
