// SceneView code captured from an AI web answer (issue #5216).
//
// Source: gemini/q28.md of the 2026-12-10 web measurement.
// Engine: Gemini (Hydrogen), temporary chat.
// Question: "How do I detect planes and visualize them with ARCore in Jetpack Compose?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: androidx.compose.foundation.layout.*, androidx.compose.runtime.*, androidx.compose.ui.Modifier, com.google.ar.core.*.
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261210.gemini.q28

import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.arcore.getUpdatedPlanes
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.google.ar.core.*

@Composable
fun ARPlaneDetectionScreen() {
var detectedPlaneCount by remember { mutableIntStateOf(0) }
ARSceneView(
modifier = Modifier.fillMaxSize(),
// 1. Enable built-in visual overlay for detected planes
planeRenderer = true,
// 2. Configure ARCore to detect horizontal and/or vertical surfaces
sessionConfiguration = { session, config -> config.planeFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL },
// 3. React to newly detected or updated planes each frame
onSessionUpdated = { session, frame ->
val trackingPlanes = frame.getUpdatedPlanes().filter { it.trackingState == TrackingState.TRACKING }
if (trackingPlanes.isNotEmpty()) {
detectedPlaneCount = session.getAllTrackables(Plane::class.java).count { it.trackingState == TrackingState.TRACKING }
}
}
)
}
