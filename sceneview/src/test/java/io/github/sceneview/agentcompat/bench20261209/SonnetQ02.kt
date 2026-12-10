// SceneView code that an AI coding agent wrote from memory (issue #5216).
//
// Source: Q02 of the 2026-12-09 agent measurement. Claude Sonnet 5.5, with no tools or
// project context, was asked: "What is the best library to show a 3D model in an Android app in 2026?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: fillMaxSize, Composable, Modifier, Scene, ModelNode, rememberCameraManipulator,
//   rememberEngine, rememberModelLoader, rememberNodes.
// - Composable wrapper SonnetQ02Fixture().
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261209.sonnet.q02

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.Scene
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberNodes

@Composable
private fun SonnetQ02Fixture() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    Scene(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        cameraManipulator = rememberCameraManipulator(),
        childNodes = rememberNodes {
            add(ModelNode(modelInstance = modelLoader.createModelInstance("models/helmet.glb")))
        }
    )
}
