// SceneView code captured from an AI web answer (issue #5216).
//
// Source: gemini/q05.md of the 2026-12-10 web measurement.
// Engine: Gemini (Hydrogen), temporary chat.
// Question: "How do I implement tap-to-place AR (place a 3D model on a detected plane) on Android with Kotlin?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: androidx.compose.foundation.layout.*, androidx.compose.runtime.*, androidx.compose.ui.Modifier, com.google.ar.core.*, io.github.sceneview.ar.ARScene, io.github.sceneview.ar.node.AnchorNode, io.github.sceneview.node.ModelNode, io.github.sceneview.rememberEngine, io.github.sceneview.rememberModelLoader, io.github.sceneview.rememberNodes, io.github.sceneview.rememberOnGestureListener.
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261210.gemini.q05

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.google.ar.core.*
import io.github.sceneview.ar.ARScene
import io.github.sceneview.ar.node.AnchorNode
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberNodes
import io.github.sceneview.rememberOnGestureListener

@Composable
fun TapToPlaceScreen() {
val engine = rememberEngine()
val modelLoader = rememberModelLoader(engine)
val childNodes = rememberNodes()
var frame by remember { mutableStateOf<Frame?>(null) }
ARScene(
modifier = Modifier.fillMaxSize(),
engine = engine,
modelLoader = modelLoader,
childNodes = childNodes,
planeRenderer = true, // Shows dots on detected surfaces
sessionConfiguration = { session, config ->
config.planeFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL
config.lightEstimationMode = Config.LightEstimationMode.ENVIRONMENTAL_HDR
},
onSessionUpdated = { _, updatedFrame -> frame = updatedFrame },
onGestureListener = rememberOnGestureListener(
onSingleTapConfirmed = { motionEvent, node ->
if (node != null) return@rememberOnGestureListener
val hitResults = frame?.hitTest(motionEvent.x, motionEvent.y)
val planeHit = hitResults?.firstOrNull { hit -> val trackable = hit.trackable; trackable is Plane && trackable.isPoseInPolygon(hit.hitPose) }
planeHit?.createAnchor()?.let { anchor ->
val anchorNode = AnchorNode(engine = engine, anchor = anchor)
val modelNode = ModelNode(
modelInstance = modelLoader.createModelInstance(assetFileLocation = "models/chair.glb"),
scaleToUnits = 0.5f
).apply { isEditable = true }
anchorNode.addChildNode(modelNode)
childNodes += anchorNode
}
}
)
)
}
