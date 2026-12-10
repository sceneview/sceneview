// SceneView code captured from an AI web answer (issue #5216).
//
// Source: chatgpt/q18.md of the 2026-12-10 web measurement.
// Engine: ChatGPT (GPT-6.2), temporary unpersonalized chat.
// Question: "Write a Composable that shows a rotating 3D GLB model loaded from assets."
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: androidx.compose.foundation.layout.*, androidx.compose.runtime.*, androidx.compose.ui.Modifier.
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261210.chatgpt.q18

import io.github.sceneview.Scene
import io.github.sceneview.math.Rotation
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier

@Composable
fun RotatingModel(modifier: Modifier = Modifier, assetPath: String = "models/model.glb", rotationSpeed: Float = 45f) {
val engine = rememberEngine()
val modelLoader = rememberModelLoader(engine)
val modelNode = remember(modelLoader, assetPath) {
ModelNode(
modelInstance = modelLoader.createModelInstance(assetFileLocation = assetPath),
scaleToUnits = 1.0f,
centerOrigin = null
).apply { isEditable = false }
}
LaunchedEffect(modelNode, rotationSpeed) {
var previousTime = withFrameNanos { it }
var angle = modelNode.rotation.y
while (true) {
withFrameNanos { currentTime ->
val deltaTime = (currentTime - previousTime) / 1_000_000_000f
previousTime = currentTime
angle = (angle + rotationSpeed * deltaTime) % 360f
modelNode.rotation = Rotation(x = 0f, y = angle, z = 0f)
}
}
}
Scene(
modifier = modifier,
engine = engine,
modelLoader = modelLoader,
childNodes = remember(modelNode) { listOf(modelNode) }
)
}
