// SceneView code that an AI coding agent wrote from memory (issue #5216).
//
// Source: Q11 of the 2026-12-09 agent measurement. Claude Opus 5.5, with no tools or
// project context, was asked: "What is the Android equivalent of RealityKit or SceneKit for Jetpack Compose?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: fillMaxSize, Composable, Modifier, Scene, ModelNode, rememberEngine,
//   rememberModelLoader, rememberNodes.
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261209.opus.q11

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.Scene
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberNodes

@Composable
fun ModelViewer() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    Scene(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        childNodes = rememberNodes {
            add(
                ModelNode(
                    modelInstance = modelLoader.createModelInstance("models/helmet.glb"),
                    scaleToUnits = 1.0f
                )
            )
        }
    )
}
