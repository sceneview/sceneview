// SceneView code that an AI coding agent wrote from memory (issue #5216).
//
// Source: Q06 of the 2026-12-09 agent measurement. Claude Sonnet 5.5, with no tools or
// project context, was asked: "How can I use Google Filament in Jetpack Compose?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: fillMaxSize, Composable, Modifier, Scene, ModelNode, rememberCameraManipulator,
//   rememberEngine, rememberEnvironmentLoader, rememberModelLoader, rememberNodes.
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261209.sonnet.q06

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.Scene
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberNodes

@Composable
fun ModelScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)

    Scene(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        environment = environmentLoader.createHDREnvironment("environments/sky_2k.hdr")!!,
        cameraManipulator = rememberCameraManipulator(),
        childNodes = rememberNodes {
            add(
                ModelNode(
                    modelInstance = modelLoader.createModelInstance("models/damaged_helmet.glb"),
                    scaleToUnits = 1.0f
                )
            )
        }
    )
}
