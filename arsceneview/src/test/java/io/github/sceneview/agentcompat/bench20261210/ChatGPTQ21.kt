// SceneView code captured from an AI web answer (issue #5216).
//
// Source: chatgpt/q21.md of the 2026-12-10 web measurement.
// Engine: ChatGPT (GPT-6.2), temporary unpersonalized chat.
// Question: "How do I use the ARCore Geospatial API (anchors by latitude/longitude) in a Compose app?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: androidx.compose.foundation.layout.*, androidx.compose.runtime.*, androidx.compose.ui.Modifier, com.google.ar.core.*, androidx.compose.material3.*, androidx.compose.ui.Alignment, androidx.compose.ui.unit.dp.
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261210.chatgpt.q21

import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberModelInstance
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.google.ar.core.*
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp

@Composable
fun GeospatialScreen(latitude: Double, longitude: Double) {
val engine = rememberEngine()
val modelLoader = rememberModelLoader(engine)
val model = rememberModelInstance(modelLoader, "models/marker.glb")
var anchor by remember { mutableStateOf<Anchor?>(null) }
var future by remember { mutableStateOf<ResolveAnchorOnTerrainFuture?>(null) }
var requested by remember { mutableStateOf(false) }
var disposed by remember { mutableStateOf(false) }
var status by remember { mutableStateOf("Initializing AR...") }
DisposableEffect(Unit) { onDispose { disposed = true; future?.cancel(); anchor?.detach() } }
Box(modifier = Modifier.fillMaxSize()) {
ARSceneView(
modifier = Modifier.fillMaxSize(),
engine = engine,
modelLoader = modelLoader,
planeRenderer = false,
sessionConfiguration = { session, config ->
if (session.isGeospatialModeSupported(Config.GeospatialMode.ENABLED)) config.geospatialMode = Config.GeospatialMode.ENABLED else status = "Geospatial not supported"
},
onSessionUpdated = update@{ session, _ ->
val earth = session.earth ?: return@update
if (earth.earthState != Earth.EarthState.ENABLED) { status = "Earth error: ${earth.earthState}"; return@update }
if (earth.trackingState != TrackingState.TRACKING) { status = "Localizing..."; return@update }
val pose = earth.cameraGeospatialPose
if (anchor != null) { status = "Anchor placed"; return@update }
if (requested) return@update
// Wait for sufficiently accurate localization (horizontalAccuracy <= 5 m, yaw <= 15°)
requested = true
future = earth.resolveAnchorOnTerrainAsync(latitude, longitude, 1.0, 0f, 0f, 0f, 1f) { resolvedAnchor, state ->
if (disposed) resolvedAnchor?.detach() else if (state == Anchor.TerrainAnchorState.SUCCESS) { anchor = resolvedAnchor; status = "Anchor placed" } else status = "Anchor error: $state"
}
}
) {
anchor?.let { geoAnchor ->
AnchorNode(anchor = geoAnchor) {
model?.let { ModelNode(modelInstance = it, scaleToUnits = 0.5f) }
}
}
}
Surface(modifier = Modifier.align(Alignment.TopCenter).padding(16.dp), shape = MaterialTheme.shapes.medium) { Text(text = status, modifier = Modifier.padding(12.dp)) }
}
}
