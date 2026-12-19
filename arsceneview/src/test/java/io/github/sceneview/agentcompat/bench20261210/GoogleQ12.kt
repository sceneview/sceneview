// SceneView code captured from an AI web answer (issue #5216).
//
// Source: google/q12.md of the 2026-12-10 web measurement.
// Engine: Google AI Overview, signed-in personalized search.
// Question: "How do I render a 3D scene in Jetpack Compose without Unity?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: androidx.compose.foundation.layout.*, androidx.compose.runtime.*, androidx.compose.ui.Modifier, io.github.sceneview.Scene, io.github.sceneview.node.ModelNode, io.github.sceneview.rememberEngine, io.github.sceneview.rememberModelLoader.
// - Composable wrapper GoogleQ12Fixture().
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261210.google.q12

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import io.github.sceneview.Scene
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader

@Composable
private fun GoogleQ12Fixture() {
val engine = rememberEngine()
val loader = rememberModelLoader(engine)
Scene(
modifier = Modifier.fillMaxSize(),
engine = engine,
modelLoader = loader,
childNodes = listOf(ModelNode(loader.createModelInstance("robot.glb")))
)
}
