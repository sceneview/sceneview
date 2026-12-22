// SceneView code captured from an AI web answer (issue #5216).
//
// Source: chatgpt/q27.md of the 2026-12-10 web measurement.
// Engine: ChatGPT (GPT-6.2), temporary unpersonalized chat.
// Question: "Comment afficher un modèle 3D dans une app Android en Jetpack Compose ?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: androidx.compose.foundation.layout.*, androidx.compose.runtime.*, androidx.compose.ui.Modifier.
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261210.chatgpt.q27

import io.github.sceneview.SceneView
import io.github.sceneview.rememberModelInstance
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier

@Composable
fun Model3DViewer(modelPath: String, modifier: Modifier = Modifier) {
SceneView(modifier = modifier) {
rememberModelInstance(modelLoader, modelPath)?.let { instance ->
ModelNode(modelInstance = instance, scaleToUnits = 1.0f, autoAnimate = true)
}
}
}
