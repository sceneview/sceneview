// SceneView code that an AI coding agent wrote from memory (issue #5216).
//
// Source: Q28 of the 2026-12-09 agent measurement. Claude Opus 5.5, with no tools or
// project context, was asked: "How do I detect planes and visualize them with ARCore in Jetpack Compose?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: Manifest, rememberLauncherForActivityResult, ActivityResultContracts, background,
//   Box, fillMaxSize, padding, RoundedCornerShape, Text, Composable, LaunchedEffect, getValue,
//   mutableIntStateOf, mutableStateOf, remember, setValue, Alignment, Modifier, Color, dp,
//   Config, Frame, Plane, TrackingFailureReason, TrackingState, Float3, ARScene, AnchorNode,
//   CubeNode, rememberEngine, rememberMaterialLoader, rememberModelLoader, rememberNodes,
//   rememberOnGestureListener.
// - Composable wrapper OpusQ28Fixture().
// - Private stub hasPermission: Boolean.
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261209.opus.q28

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import com.google.ar.core.TrackingFailureReason
import com.google.ar.core.TrackingState
import dev.romainguy.kotlin.math.Float3
import io.github.sceneview.ar.ARScene
import io.github.sceneview.ar.node.AnchorNode
import io.github.sceneview.node.CubeNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberNodes
import io.github.sceneview.rememberOnGestureListener

@Composable
fun PlaneDetectionScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val childNodes = rememberNodes()

    var trackingFailure by remember { mutableStateOf<TrackingFailureReason?>(null) }
    var planeCount by remember { mutableIntStateOf(0) }
    var frame by remember { mutableStateOf<Frame?>(null) }

    Box(Modifier.fillMaxSize()) {
        ARScene(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            modelLoader = modelLoader,
            materialLoader = materialLoader,
            childNodes = childNodes,
            // Built-in plane visualization (the dotted grid)
            planeRenderer = true,
            sessionConfiguration = { session, config ->
                config.planeFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL
                config.lightEstimationMode = Config.LightEstimationMode.ENVIRONMENTAL_HDR
                config.depthMode =
                    if (session.isDepthModeSupported(Config.DepthMode.AUTOMATIC))
                        Config.DepthMode.AUTOMATIC else Config.DepthMode.DISABLED
            },
            onSessionUpdated = { session, updatedFrame ->
                frame = updatedFrame
                planeCount = session.getAllTrackables(Plane::class.java)
                    .count { it.trackingState == TrackingState.TRACKING && it.subsumedBy == null }
            },
            onTrackingFailureChanged = { trackingFailure = it },
            onGestureListener = rememberOnGestureListener(
                onSingleTapConfirmed = { motionEvent, node ->
                    if (node != null) return@rememberOnGestureListener
                    val hit = frame?.hitTest(motionEvent.x, motionEvent.y)?.firstOrNull {
                        val t = it.trackable
                        t is Plane && t.isPoseInPolygon(it.hitPose)
                    } ?: return@rememberOnGestureListener

                    // Anchor something on the tapped plane
                    val anchorNode = AnchorNode(engine, hit.createAnchor()).apply {
                        addChildNode(
                            CubeNode(
                                engine,
                                size = Float3(0.1f),
                                materialInstance = materialLoader.createColorInstance(Color.Blue)
                            )
                        )
                    }
                    childNodes += anchorNode
                }
            )
        )

        // Simple status overlay
        Text(
            text = when {
                trackingFailure != null -> "Tracking issue: $trackingFailure"
                planeCount == 0 -> "Move your phone slowly to detect surfaces…"
                else -> "$planeCount plane(s) detected – tap to place"
            },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(24.dp)
                .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                .padding(12.dp),
            color = Color.White
        )
    }
}

@Composable
private fun OpusQ28Fixture() {
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasPermission = granted }

    LaunchedEffect(Unit) { launcher.launch(Manifest.permission.CAMERA) }

    if (hasPermission) PlaneDetectionScreen() else Text("Camera permission required")
}

private var hasPermission = false
