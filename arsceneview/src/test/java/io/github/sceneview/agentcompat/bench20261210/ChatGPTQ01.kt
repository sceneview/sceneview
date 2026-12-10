// SceneView code captured from an AI web answer (issue #5216).
//
// Source: chatgpt/q01.md of the 2026-12-10 web measurement.
// Engine: ChatGPT (GPT-6.2), temporary unpersonalized chat.
// Question: "How do I display a 3D model (GLB file) in Jetpack Compose?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: androidx.compose.foundation.layout.*, androidx.compose.runtime.*, androidx.compose.ui.Modifier, androidx.compose.material3.*, androidx.compose.ui.Alignment, androidx.compose.ui.unit.dp, io.github.sceneview.rememberEngine, io.github.sceneview.rememberModelLoader, io.github.sceneview.rememberModelLoadState, io.github.sceneview.ModelLoadState.
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261210.chatgpt.q01

import io.github.sceneview.SceneView
import io.github.sceneview.rememberModelInstance
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberModelLoadState
import io.github.sceneview.ModelLoadState

@Composable
fun ModelViewer(modelPath: String = "models/model.glb", modifier: Modifier = Modifier) {
SceneView(modifier = modifier.fillMaxSize()) {
val model = rememberModelInstance(modelLoader, modelPath)
model?.let {
ModelNode(modelInstance = it, scaleToUnits = 1.0f, autoAnimate = true)
}
}
}

@Composable
fun ProductScreen() {
Column(modifier = Modifier.fillMaxSize()) {
Text(text = "3D Product Preview", style = MaterialTheme.typography.headlineSmall)
ModelViewer(modelPath = "models/model.glb", modifier = Modifier.fillMaxWidth().height(350.dp))
}
}

@Composable
fun ModelViewerWithLoading(modelPath: String, modifier: Modifier = Modifier) {
val engine = rememberEngine()
val modelLoader = rememberModelLoader(engine)
val state = rememberModelLoadState(modelLoader, modelPath)
Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
SceneView(modifier = Modifier.fillMaxSize(), engine = engine, modelLoader = modelLoader) {
if (state is ModelLoadState.Ready) {
ModelNode(modelInstance = state.instance, scaleToUnits = 1.0f, autoAnimate = true)
}
}
when (state) {
is ModelLoadState.Loading -> { CircularProgressIndicator() }
is ModelLoadState.Failed -> { Text("Unable to load 3D model") }
is ModelLoadState.Ready -> Unit
}
}
}
