// SceneView code that an AI coding agent wrote from memory (issue #5216).
//
// Source: Q19 of the 2026-12-09 agent measurement. Claude Sonnet 5.5, with no tools or
// project context, was asked: "Write a minimal ARCore + Jetpack Compose screen that places a GLB model where the user taps."
//
// IDE additions (not in the answer):
// - Fixture package.
// - Replaced package com.example.artap with the fixture package.
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261209.sonnet.q19

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.ARScene
import io.github.sceneview.ar.node.AnchorNode
import io.github.sceneview.ar.rememberARCameraNode
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberNodes
import io.github.sceneview.rememberOnGestureListener

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { CameraPermissionGate { ArTapToPlaceScreen() } }
    }
}

@Composable
fun ArTapToPlaceScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val cameraNode = rememberARCameraNode(engine)
    val childNodes = rememberNodes()
    var frame by remember { mutableStateOf<Frame?>(null) }

    ARScene(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        cameraNode = cameraNode,
        childNodes = childNodes,
        planeRenderer = true,
        sessionConfiguration = { session, config ->
            config.planeFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL
            config.lightEstimationMode = Config.LightEstimationMode.ENVIRONMENTAL_HDR
            config.depthMode =
                if (session.isDepthModeSupported(Config.DepthMode.AUTOMATIC))
                    Config.DepthMode.AUTOMATIC
                else Config.DepthMode.DISABLED
        },
        onSessionUpdated = { _, updatedFrame -> frame = updatedFrame },
        onGestureListener = rememberOnGestureListener(
            onSingleTapConfirmed = { event, tappedNode ->
                // Ignore taps on models that are already placed
                if (tappedNode != null) return@rememberOnGestureListener
                val currentFrame = frame ?: return@rememberOnGestureListener
                if (currentFrame.camera.trackingState != TrackingState.TRACKING) {
                    return@rememberOnGestureListener
                }

                val hit = currentFrame.hitTest(event.x, event.y).firstOrNull { hit ->
                    val plane = hit.trackable as? Plane
                    plane != null &&
                        plane.trackingState == TrackingState.TRACKING &&
                        plane.isPoseInPolygon(hit.hitPose)
                } ?: return@rememberOnGestureListener

                val anchorNode = AnchorNode(engine = engine, anchor = hit.createAnchor())
                val modelNode = ModelNode(
                    modelInstance = modelLoader.createModelInstance("models/model.glb"),
                    scaleToUnits = 0.5f // fit the model into a 0.5 m box
                ).apply { isEditable = true } // pinch/rotate/drag gestures
                anchorNode.addChildNode(modelNode)
                childNodes += anchorNode
            }
        )
    )
}

@Composable
fun CameraPermissionGate(content: @Composable () -> Unit) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted = it }

    LaunchedEffect(Unit) { if (!granted) launcher.launch(Manifest.permission.CAMERA) }

    if (granted) content()
    else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text("Camera permission is required for AR")
    }
}
