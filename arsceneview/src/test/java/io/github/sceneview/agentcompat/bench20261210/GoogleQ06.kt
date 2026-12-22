// SceneView code captured from an AI web answer (issue #5216).
//
// Source: google/q06.md of the 2026-12-10 web measurement.
// Engine: Google AI Overview, signed-in personalized search.
// Question: "How can I use Google Filament in Jetpack Compose?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: androidx.compose.foundation.layout.*, androidx.compose.runtime.*, androidx.compose.ui.Modifier.
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261210.google.q06

import io.github.sceneview.Scene
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberNodes
import io.github.sceneview.math.Position
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier

@Composable
fun FilamentModelScreen() {
Box(modifier = Modifier.fillMaxSize()) {
val engine = rememberEngine()
val modelLoader = rememberModelLoader(engine)
val cameraNode = rememberCameraNode(engine) { position = Position(z = 4.0f) }
val modelInstance = rememberModelInstance(
modelLoader = modelLoader,
assetFileLocation = "models/helmet.glb" // Located in src/main/assets/models/
)
Scene(
modifier = Modifier.fillMaxSize(),
engine = engine,
modelLoader = modelLoader,
cameraNode = cameraNode,
childNodes = rememberNodes {
modelInstance?.let { instance ->
add(ModelNode(modelInstance = instance, scaleToUnits = 1.0f))
}
}
)
}
}
