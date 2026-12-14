// SceneView code that an AI coding agent wrote from memory (issue #5216).
//
// Source: Q05 of the 2026-12-09 agent measurement. Claude Opus 5.5, with no tools or
// project context, was asked: "How do I implement tap-to-place AR (place a 3D model on a detected plane) on Android with Kotlin?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: Box, fillMaxSize, padding, Text, Composable, getValue, mutableStateOf, remember,
//   setValue, Alignment, Modifier, Color, dp, Engine, Anchor, Config, Frame, Plane,
//   TrackingFailureReason, TrackingState, ARScene, createAnchorOrNull, AnchorNode,
//   rememberARCameraNode, ModelLoader, ModelNode, rememberCollisionSystem, rememberEngine,
//   rememberMaterialLoader, rememberModelLoader, rememberNodes, rememberOnGestureListener,
//   rememberView.
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261209.opus.q05

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.google.android.filament.Engine
import com.google.ar.core.Anchor
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import com.google.ar.core.TrackingFailureReason
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.ARScene
import io.github.sceneview.ar.arcore.createAnchorOrNull
import io.github.sceneview.ar.node.AnchorNode
import io.github.sceneview.ar.rememberARCameraNode
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberCollisionSystem
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberNodes
import io.github.sceneview.rememberOnGestureListener
import io.github.sceneview.rememberView

@Composable
fun TapToPlaceScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val cameraNode = rememberARCameraNode(engine)
    val childNodes = rememberNodes()
    val view = rememberView(engine)
    val collisionSystem = rememberCollisionSystem(view)

    var frame by remember { mutableStateOf<Frame?>(null) }
    var trackingFailureReason by remember { mutableStateOf<TrackingFailureReason?>(null) }

    Box(Modifier.fillMaxSize()) {
        ARScene(
            modifier = Modifier.fillMaxSize(),
            childNodes = childNodes,
            engine = engine,
            view = view,
            modelLoader = modelLoader,
            collisionSystem = collisionSystem,
            cameraNode = cameraNode,
            planeRenderer = true, // shows detected planes
            sessionConfiguration = { session, config ->
                config.planeFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL
                config.depthMode =
                    if (session.isDepthModeSupported(Config.DepthMode.AUTOMATIC))
                        Config.DepthMode.AUTOMATIC
                    else Config.DepthMode.DISABLED
                config.lightEstimationMode = Config.LightEstimationMode.ENVIRONMENTAL_HDR
            },
            onTrackingFailureChanged = { trackingFailureReason = it },
            onSessionUpdated = { _, updatedFrame -> frame = updatedFrame },
            onGestureListener = rememberOnGestureListener(
                onSingleTapConfirmed = { motionEvent, node ->
                    if (node != null) return@rememberOnGestureListener // tapped an existing model

                    frame?.hitTest(motionEvent.x, motionEvent.y)
                        ?.firstOrNull { hit ->
                            val trackable = hit.trackable
                            trackable is Plane &&
                                trackable.isPoseInPolygon(hit.hitPose) &&
                                trackable.trackingState == TrackingState.TRACKING
                        }
                        ?.createAnchorOrNull()
                        ?.let { anchor ->
                            childNodes += createAnchorNode(engine, modelLoader, anchor)
                        }
                }
            )
        )

        Text(
            text = trackingFailureReason?.let { "Tracking issue: $it" }
                ?: if (childNodes.isEmpty()) "Point at a surface and tap to place" else "",
            modifier = Modifier.align(Alignment.TopCenter).padding(32.dp),
            color = Color.White
        )
    }
}

private fun createAnchorNode(
    engine: Engine,
    modelLoader: ModelLoader,
    anchor: Anchor
): AnchorNode {
    val anchorNode = AnchorNode(engine = engine, anchor = anchor)
    val modelNode = ModelNode(
        modelInstance = modelLoader.createModelInstance("models/model.glb"),
        scaleToUnits = 0.5f // fit the model in a 0.5 m box
    ).apply {
        isEditable = true // pinch-to-scale / drag / rotate gestures
    }
    anchorNode.addChildNode(modelNode)
    return anchorNode
}
