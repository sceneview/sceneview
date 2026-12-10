// SceneView code captured from an AI web answer (issue #5216).
//
// Source: google/q05.md of the 2026-12-10 web measurement.
// Engine: Google AI Overview, signed-in personalized search.
// Question: "How do I implement tap-to-place AR (place a 3D model on a detected plane) on Android with Kotlin?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: androidx.compose.foundation.layout.*, androidx.compose.runtime.*, androidx.compose.ui.Modifier, android.view.MotionEvent, com.google.ar.core.*.
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261210.google.q05

import io.github.sceneview.ar.ARScene
import io.github.sceneview.ar.arcore.createAnchorOrNull
import io.github.sceneview.ar.arcore.getUpdatedPlanes
import io.github.sceneview.ar.arcore.isValid
import io.github.sceneview.ar.node.AnchorNode
import io.github.sceneview.ar.rememberARCameraNode
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberNodes
import io.github.sceneview.rememberOnGestureListener
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import android.view.MotionEvent
import com.google.ar.core.*

@Composable
fun TapToPlaceARScreen() {
// 1. Initialize Filament engine, loaders, and scene nodes
val engine = rememberEngine()
val modelLoader = rememberModelLoader(engine)
val cameraNode = rememberARCameraNode(engine)
val childNodes = rememberNodes()
var frame by remember { mutableStateOf<Frame?>(null) }
var planeDetected by remember { mutableStateOf(false) }
ARScene(
modifier = Modifier.fillMaxSize(),
engine = engine,
modelLoader = modelLoader,
cameraNode = cameraNode,
childNodes = childNodes,
// 2. Configure ARCore session (Horizontal plane detection & lighting)
sessionConfiguration = { session, config ->
config.planeFindingMode = Config.PlaneFindingMode.HORIZONTAL
config.lightEstimationMode = Config.LightEstimationMode.ENVIRONMENTAL_HDR
config.depthMode = if (session.isDepthModeSupported(Config.DepthMode.AUTOMATIC)) Config.DepthMode.AUTOMATIC else Config.DepthMode.DISABLED
},
// 3. Listen to frame updates to check if planes are found
onSessionUpdated = { _, updatedFrame ->
frame = updatedFrame
if (!planeDetected) {
planeDetected = updatedFrame.getUpdatedPlanes().any { it.type == Plane.Type.HORIZONTAL_UPWARD_FACING }
}
},
// 4. Handle screen taps via Hit-Testing
onGestureListener = rememberOnGestureListener(
onSingleTapConfirmed = { motionEvent: MotionEvent, node ->
if (node != null) return@rememberOnGestureListener
val currentFrame = frame ?: return@rememberOnGestureListener
val hitResult = currentFrame.hitTest(motionEvent.x, motionEvent.y).firstOrNull { hit -> hit.isValid(depthPoint = false, point = false) }
val anchor = hitResult?.createAnchorOrNull() ?: return@rememberOnGestureListener
val anchorNode = AnchorNode(engine = engine, anchor = anchor)
val modelNode = ModelNode(
modelInstance = modelLoader.createModelInstance(assetFileLocation = "models/your_model.glb"),
scaleToUnits = 0.5f
).apply { isEditable = true }
anchorNode.addChildNode(modelNode)
childNodes += anchorNode
}
)
)
}
