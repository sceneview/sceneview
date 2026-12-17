// SceneView code that an AI coding agent wrote from memory (issue #5216).
//
// Source: Q05 of the 2026-12-09 agent measurement. Claude Sonnet 5.5, with no tools or
// project context, was asked: "How do I implement tap-to-place AR (place a 3D model on a detected plane) on Android with Kotlin?"
//
// IDE additions (not in the answer):
// - Fixture package.
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261209.sonnet.q05

import android.view.MotionEvent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.ar.core.*
import io.github.sceneview.ar.ARScene
import io.github.sceneview.ar.node.AnchorNode
import io.github.sceneview.ar.rememberARCameraNode
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberCollisionSystem
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberNodes
import io.github.sceneview.rememberOnGestureListener
import io.github.sceneview.rememberView

@Composable
fun TapToPlaceScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val view = rememberView(engine)
    val collisionSystem = rememberCollisionSystem(view)
    val cameraNode = rememberARCameraNode(engine)
    val childNodes = rememberNodes()

    var frame by remember { mutableStateOf<Frame?>(null) }
    var planeRenderer by remember { mutableStateOf(true) }
    var trackingFailure by remember { mutableStateOf<TrackingFailureReason?>(null) }

    Box(Modifier.fillMaxSize()) {
        ARScene(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            view = view,
            modelLoader = modelLoader,
            collisionSystem = collisionSystem,
            cameraNode = cameraNode,
            childNodes = childNodes,
            planeRenderer = planeRenderer,
            sessionConfiguration = { session, config ->
                config.planeFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL
                config.depthMode =
                    if (session.isDepthModeSupported(Config.DepthMode.AUTOMATIC))
                        Config.DepthMode.AUTOMATIC else Config.DepthMode.DISABLED
                config.lightEstimationMode = Config.LightEstimationMode.ENVIRONMENTAL_HDR
            },
            onSessionUpdated = { _, updatedFrame -> frame = updatedFrame },
            onTrackingFailureChanged = { trackingFailure = it },
            onGestureListener = rememberOnGestureListener(
                onSingleTapConfirmed = { event: MotionEvent, tappedNode ->
                    if (tappedNode != null) return@rememberOnGestureListener // tapped an existing model

                    val anchor = frame?.let { hitTestPlane(it, event.x, event.y) }
                        ?: return@rememberOnGestureListener

                    childNodes += createAnchoredModel(engine, modelLoader, anchor)
                    planeRenderer = false // hide plane dots after first placement (optional)
                }
            )
        )

        // Simple user guidance
        val hint = when {
            trackingFailure != null -> "Tracking lost: $trackingFailure"
            childNodes.isEmpty() -> "Move your phone slowly, then tap a surface"
            else -> null
        }
        hint?.let {
            Text(it, Modifier.align(Alignment.TopCenter).padding(32.dp))
        }
    }
}

/** Returns an anchor on the first tracked plane hit at (x, y), or null. */
private fun hitTestPlane(frame: Frame, x: Float, y: Float): Anchor? {
    if (frame.camera.trackingState != TrackingState.TRACKING) return null
    return frame.hitTest(x, y).firstOrNull { hit ->
        val plane = hit.trackable as? Plane ?: return@firstOrNull false
        plane.trackingState == TrackingState.TRACKING &&
            plane.isPoseInPolygon(hit.hitPose) &&
            // Only allow placing on the top side of the plane
            plane.type != Plane.Type.HORIZONTAL_DOWNWARD_FACING
    }?.createAnchor()
}

private fun createAnchoredModel(
    engine: com.google.android.filament.Engine,
    modelLoader: io.github.sceneview.loaders.ModelLoader,
    anchor: Anchor
): AnchorNode {
    val anchorNode = AnchorNode(engine = engine, anchor = anchor)
    val modelNode = ModelNode(
        modelInstance = modelLoader.createModelInstance("models/chair.glb"),
        scaleToUnits = 0.5f,          // fit the model in a 0.5 m bounding box
        centerOrigin = io.github.sceneview.math.Position(y = -0.5f) // bottom sits on plane
    ).apply {
        isEditable = true             // enables pinch-to-scale / rotate gestures
    }
    anchorNode.addChildNode(modelNode)
    return anchorNode
}
