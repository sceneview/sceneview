// SceneView code captured from an AI web answer (issue #5216).
//
// Source: gemini/q27.md of the 2026-12-10 web measurement.
// Engine: Gemini (Hydrogen), temporary chat.
// Question: "Comment afficher un modèle 3D dans une app Android en Jetpack Compose ?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: androidx.compose.foundation.layout.*, androidx.compose.runtime.*, androidx.compose.ui.Modifier.
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261210.gemini.q27

import io.github.sceneview.Scene
import io.github.sceneview.math.Position
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberNodes
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier

@Composable
fun MonModele3DScreen() {
val engine = rememberEngine()
val modelLoader = rememberModelLoader(engine)
val environmentLoader = rememberEnvironmentLoader(engine)
val cameraNode = rememberCameraNode(engine).apply { position = Position(z = 4.0f) }
val modelNode = ModelNode(
modelInstance = modelLoader.createModelInstance(assetFileLocation = "models/mon_modele.glb"),
scaleToUnits = 1.0f // Normalise la taille du modèle à 1 mètre
)
Box(modifier = Modifier.fillMaxSize()) {
Scene(
modifier = Modifier.fillMaxSize(),
engine = engine,
modelLoader = modelLoader,
cameraNode = cameraNode,
cameraManipulator = rememberCameraManipulator(orbitHomePosition = cameraNode.position),
environment = environmentLoader.createHDREnvironment(assetFileLocation = "environments/sky_2k.hdr") ?: rememberEnvironmentLoader(engine).createEnvironment(),
childNodes = rememberNodes { add(modelNode) }
)
}
}
