// SceneView code captured from an AI web answer (issue #5216).
//
// Source: chatgpt/q04.md of the 2026-12-10 web measurement.
// Engine: ChatGPT (GPT-6.2), temporary unpersonalized chat.
// Question: "Sceneform is deprecated. What should I use instead for AR on Android?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: androidx.compose.foundation.layout.*, androidx.compose.runtime.*, androidx.compose.ui.Modifier.
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261210.chatgpt.q04

import io.github.sceneview.ar.ARSceneView
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier

@Composable
fun ARScreen() {
ARSceneView(modifier = Modifier.fillMaxSize(), planeRenderer = true) {}
}
