// SceneView code that an AI coding agent wrote from memory (issue #5216).
//
// Source: Q27 of the 2026-12-09 agent measurement. Claude Sonnet 5.5, with no tools or
// project context, was asked: "Comment afficher un modèle 3D dans une app Android en Jetpack Compose ?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: fillMaxSize, Composable, Modifier, Scene, Position, ModelNode,
//   rememberCameraManipulator, rememberCameraNode, rememberEngine, rememberEnvironmentLoader,
//   rememberModelLoader, rememberNodes.
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261209.sonnet.q27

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
fun ModelViewer() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)

    val cameraNode = rememberCameraNode(engine) {
        position = Position(z = 4.0f)
    }

    Scene(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        cameraNode = cameraNode,
        cameraManipulator = rememberCameraManipulator(), // rotation/zoom au toucher
        childNodes = rememberNodes {
            add(
                ModelNode(
                    modelInstance = modelLoader.createModelInstance(
                        assetFileLocation = "models/mon_modele.glb"
                    ),
                    scaleToUnits = 1.0f // normalise la taille du modèle
                )
            )
        },
        // Optionnel : éclairage HDR réaliste
        environment = environmentLoader.createHDREnvironment(
            assetFileLocation = "environments/sky_2k.hdr"
        )!!
    )
}
