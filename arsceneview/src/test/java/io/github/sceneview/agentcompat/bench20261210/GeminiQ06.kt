// SceneView code captured from an AI web answer (issue #5216).
//
// Source: gemini/q06.md of the 2026-12-10 web measurement.
// Engine: Gemini (Hydrogen), temporary chat.
// Question: "How can I use Google Filament in Jetpack Compose?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: androidx.compose.foundation.layout.*, androidx.compose.runtime.*, androidx.compose.ui.Modifier.
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261210.gemini.q06

import io.github.sceneview.Scene
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberNode
import io.github.sceneview.math.Position
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier

@Composable
fun FilamentModelViewer(modifier: Modifier = Modifier) {
val engine = rememberEngine()
val modelLoader = rememberModelLoader(engine)
val environmentLoader = rememberEnvironmentLoader(engine)
val centerNode = rememberNode(engine)
val cameraNode = rememberCameraNode(engine) {
position = Position(x = 0f, y = 0f, z = 4f)
lookAt(centerNode)
centerNode.addChildNode(this)
}
Scene(
modifier = modifier.fillMaxSize(),
engine = engine,
modelLoader = modelLoader,
cameraNode = cameraNode,
cameraManipulator = rememberCameraManipulator(orbitHomePosition = cameraNode.worldPosition, targetPosition = centerNode.worldPosition),
childNodes = listOf(centerNode),
onFrame = { cameraNode.lookAt(centerNode) }
) {
// Loads asynchronously and recomposes once ready
rememberModelInstance(modelLoader = modelLoader, assetFileLocation = "models/helmet.glb")?.let { instance ->
ModelNode(modelInstance = instance, scaleToUnits = 1.0f, autoAnimate = true)
}
}
}
