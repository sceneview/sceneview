// SceneView code that an AI coding agent wrote from memory (issue #5216).
//
// Source: Q09 of the 2026-12-09 agent measurement. Claude Opus 5.5, with no tools or
// project context, was asked: "What is the easiest way to build an AR furniture placement app on Android?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: fillMaxSize, Composable, getValue, mutableStateOf, remember, setValue, Modifier,
//   Config, Frame, Plane, ARScene, createAnchorOrNull, AnchorNode, ModelNode, rememberEngine,
//   rememberMaterialLoader, rememberModelLoader, rememberNodes, rememberOnGestureListener.
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261209.opus.q09

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import io.github.sceneview.ar.ARScene
import io.github.sceneview.ar.arcore.createAnchorOrNull
import io.github.sceneview.ar.node.AnchorNode
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberNodes
import io.github.sceneview.rememberOnGestureListener

@Composable
fun FurnitureARScreen(modelPath: String = "models/chair.glb") {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val childNodes = rememberNodes()
    var frame by remember { mutableStateOf<Frame?>(null) }

    ARScene(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        childNodes = childNodes,
        planeRenderer = true,
        sessionConfiguration = { session, config ->
            config.planeFindingMode = Config.PlaneFindingMode.HORIZONTAL
            config.lightEstimationMode = Config.LightEstimationMode.ENVIRONMENTAL_HDR
            config.depthMode =
                if (session.isDepthModeSupported(Config.DepthMode.AUTOMATIC))
                    Config.DepthMode.AUTOMATIC   // enables occlusion behind real objects
                else Config.DepthMode.DISABLED
        },
        onSessionUpdated = { _, updatedFrame -> frame = updatedFrame },
        onGestureListener = rememberOnGestureListener(
            onSingleTapConfirmed = { event, node ->
                if (node != null) return@rememberOnGestureListener
                frame?.hitTest(event.x, event.y)
                    ?.firstOrNull { it.trackable is Plane }
                    ?.createAnchorOrNull()
                    ?.let { anchor ->
                        childNodes += AnchorNode(engine, anchor).apply {
                            isEditable = true
                            addChildNode(
                                ModelNode(
                                    modelInstance = modelLoader.createModelInstance(modelPath),
                                    scaleToUnits = null // keep the model's real-world size
                                ).apply {
                                    isScaleEditable = false   // furniture must stay true-to-size
                                    isRotationEditable = true
                                    isPositionEditable = true
                                }
                            )
                        }
                    }
            }
        )
    )
}
