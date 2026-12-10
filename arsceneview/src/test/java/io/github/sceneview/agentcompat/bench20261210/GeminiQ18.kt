// SceneView code captured from an AI web answer (issue #5216).
//
// Source: gemini/q18.md of the 2026-12-10 web measurement.
// Engine: Gemini (Hydrogen), temporary chat.
// Question: "Write a Composable that shows a rotating 3D GLB model loaded from assets."
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: androidx.compose.foundation.layout.*, androidx.compose.runtime.*, androidx.compose.ui.Modifier.
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261210.gemini.q18

import io.github.sceneview.Scene
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberNodes
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier

@Composable
fun RotatingGlbModel(assetPath: String, modifier: Modifier = Modifier, rotationSpeedDegreesPerSecond: Float = 30f) {
val engine = rememberEngine()
val modelLoader = rememberModelLoader(engine)
val childNodes = rememberNodes()
val cameraNode = rememberCameraNode(engine) {
position = Position(x = 0f, y = 0.2f, z = 2.5f)
lookAt(Position(0f, 0f, 0f))
}
var modelNode by remember { mutableStateOf<ModelNode?>(null) }
LaunchedEffect(assetPath) {
val modelInstance = modelLoader.createModelInstance(assetFileLocation = assetPath)
val node = ModelNode(modelInstance = modelInstance, scaleToUnits = 1.0f).apply { centerOrigin(Position(0f, 0f, 0f)) }
modelNode = node
childNodes.clear()
childNodes.add(node)
}
LaunchedEffect(modelNode, rotationSpeedDegreesPerSecond) {
val node = modelNode ?: return@LaunchedEffect
var lastFrameNanos = withFrameNanos { it }
while (true) {
withFrameNanos { frameNanos ->
val deltaSeconds = (frameNanos - lastFrameNanos) / 1_000_000_000f
lastFrameNanos = frameNanos
val currentY = node.rotation.y
node.rotation = Rotation(x = node.rotation.x, y = (currentY + rotationSpeedDegreesPerSecond * deltaSeconds) % 360f, z = node.rotation.z)
}
}
}
Box(modifier = modifier) {
Scene(modifier = Modifier.fillMaxSize(), engine = engine, modelLoader = modelLoader, cameraNode = cameraNode, childNodes = childNodes)
}
}
