// SceneView code that an AI coding agent wrote from memory (issue #5216).
//
// Source: Q03 of the 2026-12-09 agent measurement. Claude Sonnet 5.5, with no tools or
// project context, was asked: "How do I add ARCore augmented reality to a Jetpack Compose app?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: Manifest, rememberLauncherForActivityResult, ActivityResultContracts, fillMaxSize,
//   Text, Composable, LaunchedEffect, getValue, mutableStateOf, remember, setValue, Modifier,
//   Config, Frame, ARScene, createAnchorOrNull, isValid, AnchorNode, ModelNode, rememberEngine,
//   rememberMaterialLoader, rememberModelLoader, rememberNodes, rememberOnGestureListener.
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261209.sonnet.q03

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberNodes
import io.github.sceneview.rememberOnGestureListener

@Composable
fun ARScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val childNodes = rememberNodes()
    var frame by remember { mutableStateOf<Frame?>(null) }

    ARScene(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        materialLoader = materialLoader,
        childNodes = childNodes,
        planeRenderer = true,
        sessionConfiguration = { session, config ->
            config.depthMode =
                if (session.isDepthModeSupported(Config.DepthMode.AUTOMATIC))
                    Config.DepthMode.AUTOMATIC else Config.DepthMode.DISABLED
            config.lightEstimationMode = Config.LightEstimationMode.ENVIRONMENTAL_HDR
            config.planeFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL
        },
        onSessionUpdated = { _, updatedFrame -> frame = updatedFrame },
        onGestureListener = rememberOnGestureListener(
            onSingleTapConfirmed = { motionEvent, node ->
                if (node == null) {
                    frame?.hitTest(motionEvent.x, motionEvent.y)
                        ?.firstOrNull { it.isValid(depthPoint = false, point = false) }
                        ?.createAnchorOrNull()
                        ?.let { anchor ->
                            childNodes += AnchorNode(engine, anchor).apply {
                                addChildNode(
                                    ModelNode(
                                        modelInstance = modelLoader.createModelInstance(
                                            "models/chair.glb" // in src/main/assets/models/
                                        ),
                                        scaleToUnits = 0.5f
                                    ).apply { isEditable = true } // pinch/rotate gestures
                                )
                            }
                        }
                }
            }
        )
    )
}

@Composable
fun ARPermissionGate() {
    var granted by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted = it }

    LaunchedEffect(Unit) { launcher.launch(Manifest.permission.CAMERA) }

    if (granted) ARScreen() else Text("Camera permission is required for AR")
}
