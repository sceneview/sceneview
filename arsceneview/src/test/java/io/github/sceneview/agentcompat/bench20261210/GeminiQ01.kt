// SceneView code captured from an AI web answer (issue #5216).
//
// Source: gemini/q01.md of the 2026-12-10 web measurement.
// Engine: Gemini (Hydrogen), temporary chat.
// Question: "How do I display a 3D model (GLB file) in Jetpack Compose?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: androidx.compose.foundation.layout.*, androidx.compose.runtime.*, androidx.compose.ui.Modifier.
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261210.gemini.q01

import io.github.sceneview.SceneView
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier

@Composable
fun ModelViewerScreen(modifier: Modifier = Modifier) {
val engine = rememberEngine()
val modelLoader = rememberModelLoader(engine)
SceneView(
modifier = modifier.fillMaxSize(),
engine = engine,
modelLoader = modelLoader,
// Enables built-in orbit, pan, and pinch-to-zoom touch gestures
cameraManipulator = rememberCameraManipulator()
) {
rememberModelInstance(modelLoader = modelLoader, fileLocation = "models/your_model.glb")?.let { modelInstance ->
ModelNode(
modelInstance = modelInstance,
scaleToUnits = 1.0f, // Normalizes model size to fit the viewport
autoAnimate = true // Plays embedded glTF animations automatically
)
}
}
}
