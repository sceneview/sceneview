// SceneView code captured from an AI web answer (issue #5216).
//
// Source: chatgpt/q02.md of the 2026-12-10 web measurement.
// Engine: ChatGPT (GPT-6.2), temporary unpersonalized chat.
// Question: "What is the best library to show a 3D model in an Android app in 2026?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: androidx.compose.foundation.layout.*, androidx.compose.runtime.*, androidx.compose.ui.Modifier.
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261210.chatgpt.q02

import io.github.sceneview.SceneView
import io.github.sceneview.rememberModelInstance
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier

@Composable
fun ModelScreen() {
SceneView(modifier = Modifier.fillMaxSize()) {
rememberModelInstance(modelLoader, "models/model.glb")?.let { instance ->
ModelNode(modelInstance = instance, scaleToUnits = 1.0f, autoAnimate = true)
}
}
}
