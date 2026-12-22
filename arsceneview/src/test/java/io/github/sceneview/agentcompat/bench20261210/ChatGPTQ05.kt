// SceneView code captured from an AI web answer (issue #5216).
//
// Source: chatgpt/q05.md of the 2026-12-10 web measurement.
// Engine: ChatGPT (GPT-6.2), temporary unpersonalized chat.
// Question: "How do I implement tap-to-place AR (place a 3D model on a detected plane) on Android with Kotlin?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: androidx.compose.foundation.layout.*, androidx.compose.runtime.*, androidx.compose.ui.Modifier, com.google.ar.core.*.
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261210.chatgpt.q05

import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberOnGestureListener
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.google.ar.core.*

@Composable
fun ARScreen() {
val engine = rememberEngine()
val modelLoader = rememberModelLoader(engine)
val anchors = remember { mutableStateListOf<Anchor>() }
val latestFrame = remember { arrayOfNulls<Frame>(1) }
ARSceneView(
modifier = Modifier.fillMaxSize(),
engine = engine,
modelLoader = modelLoader,
planeRenderer = true,
sessionConfiguration = { _, config ->
config.planeFindingMode = Config.PlaneFindingMode.HORIZONTAL
config.lightEstimationMode = Config.LightEstimationMode.ENVIRONMENTAL_HDR
config.instantPlacementMode = Config.InstantPlacementMode.DISABLED
},
onSessionUpdated = { _, frame -> latestFrame[0] = frame },
onGestureListener = rememberOnGestureListener(
onSingleTapConfirmed = { event, node ->
val frame = latestFrame[0]
if (node == null && frame != null && frame.camera.trackingState == TrackingState.TRACKING) {
val hitResult = frame.hitTest(event.x, event.y).firstOrNull { hit ->
val plane = hit.trackable as? Plane
plane != null && plane.trackingState == TrackingState.TRACKING && plane.isPoseInPolygon(hit.hitPose)
}
hitResult?.let { hit -> anchors.add(hit.createAnchor()) }
}
}
)
) {
anchors.forEach { anchor ->
key(anchor) {
AnchorNode(anchor = anchor) {
val modelInstance = rememberModelInstance(modelLoader, "models/chair.glb")
modelInstance?.let { instance -> ModelNode(modelInstance = instance, scaleToUnits = 0.5f, isEditable = true) }
}
}
}
}
}
