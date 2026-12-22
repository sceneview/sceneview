// SceneView code captured from an AI web answer (issue #5216).
//
// Source: google/q27.md of the 2026-12-10 web measurement.
// Engine: Google AI Overview, signed-in personalized search.
// Question: "Comment afficher un modèle 3D dans une app Android en Jetpack Compose ?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: androidx.compose.foundation.layout.*, androidx.compose.runtime.*, androidx.compose.ui.Modifier.
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261210.google.q27

import io.github.sceneview.Scene
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier

@Composable
fun Model3DViewer() {
val engine = rememberEngine()
val modelLoader = rememberModelLoader(engine)
Scene(
modifier = Modifier.fillMaxSize(),
engine = engine,
modelLoader = modelLoader,
// Active la rotation et le zoom tactiles
cameraManipulator = rememberCameraManipulator()
) {
// Charge le modèle depuis assets/models/mon_modele.glb
rememberModelInstance(modelLoader = modelLoader, assetFileLocation = "models/mon_modele.glb")?.let { modelInstance ->
ModelNode(
modelInstance = modelInstance,
scaleToUnits = 1.0f, // Adapte automatiquement la taille du modèle
autoAnimate = true // Joue les animations intégrées au fichier
)
}
}
}
