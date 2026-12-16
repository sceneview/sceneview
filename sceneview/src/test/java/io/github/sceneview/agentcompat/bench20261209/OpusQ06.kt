// SceneView code that an AI coding agent wrote from memory (issue #5216).
//
// Source: Q06 of the 2026-12-09 agent measurement. Claude Opus 5.5, with no tools or
// project context, was asked: "How can I use Google Filament in Jetpack Compose?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: fillMaxSize, Composable, Modifier, Scene, Position, ModelNode,
//   rememberCameraManipulator, rememberCameraNode, rememberEngine, rememberEnvironmentLoader,
//   rememberModelLoader, rememberNodes.
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261209.opus.q06

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.Scene
import io.github.sceneview.math.Position
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberCameraNode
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
        cameraNode = rememberCameraNode(engine) {
            position = Position(z = 4.0f)
        },
        cameraManipulator = rememberCameraManipulator(),
        childNodes = rememberNodes {
            add(
                ModelNode(
                    modelInstance = modelLoader.createModelInstance("models/helmet.glb"),
                    scaleToUnits = 1.0f
                )
            )
        },
        environment = environmentLoader.createHDREnvironment("environments/sky_2k.hdr")!!
    )
}
