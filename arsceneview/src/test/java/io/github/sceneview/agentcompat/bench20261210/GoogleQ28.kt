// SceneView code captured from an AI web answer (issue #5216).
//
// Source: google/q28.md of the 2026-12-10 web measurement.
// Engine: Google AI Overview, signed-in personalized search.
// Question: "How do I detect planes and visualize them with ARCore in Jetpack Compose?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: androidx.compose.foundation.layout.*, androidx.compose.runtime.*, androidx.compose.ui.Modifier, com.google.ar.core.*.
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261210.google.q28

import io.github.sceneview.ar.ARScene
import io.github.sceneview.ar.rememberARCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberNodes
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.google.ar.core.*

@Composable
fun ARPlaneScreen() {
val engine = rememberEngine()
val childNodes = rememberNodes()
val cameraNode = rememberARCameraNode(engine)
var detectedPlanes by remember { mutableStateOf<List<Plane>>(emptyList()) }
ARScene(
modifier = Modifier.fillMaxSize(),
engine = engine,
childNodes = childNodes,
cameraNode = cameraNode,
// Automatically renders visual dots/meshes on detected planes
planeRenderer = true,
sessionConfiguration = { session, config ->
config.planeFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL
config.lightEstimationMode = Config.LightEstimationMode.ENVIRONMENTAL_HDR
},
onSessionUpdated = { session, frame ->
detectedPlanes = frame.getUpdatedTrackables(Plane::class.java).filter { it.trackingState == TrackingState.TRACKING }
}
)
}
