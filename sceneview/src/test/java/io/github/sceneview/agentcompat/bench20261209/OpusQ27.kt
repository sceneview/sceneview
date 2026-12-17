// SceneView code that an AI coding agent wrote from memory (issue #5216).
//
// Source: Q27 of the 2026-12-09 agent measurement. Claude Opus 5.5, with no tools or
// project context, was asked: "Comment afficher un modèle 3D dans une app Android en Jetpack Compose ?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: fillMaxSize, Composable, Modifier.
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261209.opus.q27

import io.github.sceneview.Scene
import io.github.sceneview.math.Position
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberNode
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
fun ModelViewer(modifier: Modifier = Modifier) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    val cameraNode = rememberCameraNode(engine) {
        position = Position(z = 3.0f)
    }

    val modelNode = rememberNode {
        ModelNode(
            modelInstance = modelLoader.createModelInstance(
                assetFileLocation = "models/robot.glb"
            ),
            scaleToUnits = 1.0f,   // normalise la taille du modèle
            autoAnimate = true      // joue les animations du glTF
        )
    }

    Scene(
        modifier = modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        cameraNode = cameraNode,
        cameraManipulator = rememberCameraManipulator(), // rotation/zoom au doigt
        childNodes = listOf(modelNode)
    )
}
