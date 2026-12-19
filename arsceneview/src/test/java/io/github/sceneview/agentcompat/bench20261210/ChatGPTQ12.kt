// SceneView code captured from an AI web answer (issue #5216).
//
// Source: chatgpt/q12.md of the 2026-12-10 web measurement.
// Engine: ChatGPT (GPT-6.2), temporary unpersonalized chat.
// Question: "How do I render a 3D scene in Jetpack Compose without Unity?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: androidx.compose.foundation.layout.*, androidx.compose.runtime.*, androidx.compose.ui.Modifier, io.github.sceneview.math.Size, io.github.sceneview.math.Position.
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261210.chatgpt.q12

import io.github.sceneview.SceneView
import io.github.sceneview.rememberModelInstance
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import io.github.sceneview.math.Size
import io.github.sceneview.math.Position

@Composable
fun My3DScene() {
SceneView(modifier = Modifier.fillMaxSize()) {
val model = rememberModelInstance(modelLoader, "models/robot.glb")
model?.let { ModelNode(modelInstance = it, scaleToUnits = 1.0f, autoAnimate = true) }
}
}

@Composable
fun ProceduralScene() {
SceneView(modifier = Modifier.fillMaxSize()) {
CubeNode(size = Size(0.5f), position = Position(-0.5f, 0f, 0f))
SphereNode(radius = 0.3f, position = Position(0.5f, 0f, 0f))
}
}
