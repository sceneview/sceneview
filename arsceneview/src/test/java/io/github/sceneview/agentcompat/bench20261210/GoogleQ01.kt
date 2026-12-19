// SceneView code captured from an AI web answer (issue #5216).
//
// Source: google/q01.md of the 2026-12-10 web measurement.
// Engine: Google AI Overview, signed-in personalized search.
// Question: "How do I display a 3D model (GLB file) in Jetpack Compose?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: androidx.compose.foundation.layout.*, androidx.compose.runtime.*, androidx.compose.ui.Modifier, io.github.sceneview.SceneView, io.github.sceneview.rememberEngine, io.github.sceneview.rememberModelLoader, io.github.sceneview.rememberModelInstance.
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261210.google.q01

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberModelInstance

@Composable
fun ModelViewer() {
val engine = rememberEngine()
val loader = rememberModelLoader(engine)
SceneView(Modifier.fillMaxSize(), engine = engine, modelLoader = loader) {
rememberModelInstance(loader, "models/item.glb")?.let { ModelNode(it, scaleToUnits = 1f) }
}
}
