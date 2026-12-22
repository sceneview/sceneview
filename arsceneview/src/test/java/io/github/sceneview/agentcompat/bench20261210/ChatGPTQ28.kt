// SceneView code captured from an AI web answer (issue #5216).
//
// Source: chatgpt/q28.md of the 2026-12-10 web measurement.
// Engine: ChatGPT (GPT-6.2), temporary unpersonalized chat.
// Question: "How do I detect planes and visualize them with ARCore in Jetpack Compose?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: androidx.compose.foundation.layout.*, androidx.compose.runtime.*, androidx.compose.ui.Modifier, com.google.ar.core.Config.
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261210.chatgpt.q28

import io.github.sceneview.ar.ARSceneView
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.google.ar.core.Config

@Composable
fun PlaneDetectionScreen() {
ARSceneView(
modifier = Modifier.fillMaxSize(),
planeRenderer = true,
sessionConfiguration = { _, config -> config.planeFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL }
)
}
