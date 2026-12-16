// SceneView code that an AI coding agent wrote from memory (issue #5216).
//
// Source: Q09 of the 2026-12-09 agent measurement. Claude Sonnet 5.5, with no tools or
// project context, was asked: "What is the easiest way to build an AR furniture placement app on Android?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: fillMaxSize, Composable, getValue, mutableStateOf, remember, setValue, Modifier,
//   Config, Frame, ARScene, createAnchorOrNull, isValid, AnchorNode, ModelNode, rememberEngine,
//   rememberModelLoader, rememberNodes, rememberOnGestureListener.
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261209.sonnet.q09

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.google.ar.core.Config
import com.google.ar.core.Frame
import io.github.sceneview.ar.ARScene
import io.github.sceneview.ar.arcore.createAnchorOrNull
import io.github.sceneview.ar.arcore.isValid
import io.github.sceneview.ar.node.AnchorNode
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberNodes
import io.github.sceneview.rememberOnGestureListener

@Composable
fun FurnitureARScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val childNodes = rememberNodes()
    var frame by remember { mutableStateOf<Frame?>(null) }

    ARScene(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        childNodes = childNodes,
        planeRenderer = true, // shows detected floor surfaces
        sessionConfiguration = { session, config ->
            config.planeFindingMode = Config.PlaneFindingMode.HORIZONTAL
            config.lightEstimationMode = Config.LightEstimationMode.ENVIRONMENTAL_HDR
            config.depthMode =
                if (session.isDepthModeSupported(Config.DepthMode.AUTOMATIC))
                    Config.DepthMode.AUTOMATIC   // enables occlusion on supported devices
                else Config.DepthMode.DISABLED
        },
        onSessionUpdated = { _, updatedFrame -> frame = updatedFrame },
        onGestureListener = rememberOnGestureListener(
            onSingleTapConfirmed = { event, node ->
                if (node == null) { // tapped empty space, not an existing model
                    frame?.hitTest(event.x, event.y)
                        ?.firstOrNull { it.isValid(depthPoint = false, point = false) }
                        ?.createAnchorOrNull()
                        ?.let { anchor ->
                            childNodes += AnchorNode(engine, anchor).apply {
                                isEditable = true // drag, rotate, pinch-scale gestures
                                addChildNode(
                                    ModelNode(
                                        modelInstance = modelLoader.createModelInstance("models/sofa.glb"),
                                        scaleToUnits = null // keep real-world size (model authored in meters)
                                    )
                                )
                            }
                        }
                }
            }
        )
    )
}
