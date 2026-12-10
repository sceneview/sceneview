// SceneView code that an AI coding agent wrote from memory (issue #5216).
//
// Source: Q28 of the 2026-12-09 agent measurement. Claude Sonnet 5.5, with no tools or
// project context, was asked: "How do I detect planes and visualize them with ARCore in Jetpack Compose?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: background, Box, fillMaxSize, padding, RoundedCornerShape, Text, Composable,
//   getValue, mutableIntStateOf, mutableStateOf, remember, setValue, Alignment, Modifier,
//   Color, dp, Config, Frame, Plane, TrackingFailureReason, TrackingState, Float3, ARScene,
//   createAnchorOrNull, AnchorNode, CubeNode, rememberEngine, rememberMaterialLoader,
//   rememberModelLoader, rememberNodes, rememberOnGestureListener.
// Omitted from the answer: its `planeRenderer = childNodes.isEmpty()` toggle snippet (the
//   close form `planeRenderer = planeRenderer` is compiled in SonnetQ05).
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261209.sonnet.q28

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import io.github.sceneview.ar.arcore.createAnchorOrNull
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

    var frame by remember { mutableStateOf<Frame?>(null) }
    var planeCount by remember { mutableIntStateOf(0) }
    var trackingFailureReason by remember { mutableStateOf<TrackingFailureReason?>(null) }

    Box(Modifier.fillMaxSize()) {
        ARScene(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            modelLoader = modelLoader,
            childNodes = childNodes,

            // 1. Configure plane detection
            sessionConfiguration = { session, config ->
                config.planeFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL
                config.depthMode =
                    if (session.isDepthModeSupported(Config.DepthMode.AUTOMATIC))
                        Config.DepthMode.AUTOMATIC else Config.DepthMode.DISABLED
                config.lightEstimationMode = Config.LightEstimationMode.ENVIRONMENTAL_HDR
            },

            // 2. Built-in plane visualization (dotted grid on detected planes)
            planeRenderer = true,

            // 3. Read detected planes each frame
            onSessionUpdated = { session, updatedFrame ->
                frame = updatedFrame
                planeCount = session.getAllTrackables(Plane::class.java)
                    .count { it.trackingState == TrackingState.TRACKING && it.subsumedBy == null }
            },

            onTrackingFailureChanged = { trackingFailureReason = it },

            // 4. Tap a plane to place a node
            onGestureListener = rememberOnGestureListener(
                onSingleTapConfirmed = { motionEvent, node ->
                    if (node == null) {
                        frame?.hitTest(motionEvent.x, motionEvent.y)
                            ?.firstOrNull { hit ->
                                val plane = hit.trackable as? Plane
                                plane != null && plane.isPoseInPolygon(hit.hitPose)
                            }
                            ?.createAnchorOrNull()
                            ?.let { anchor ->
                                childNodes += AnchorNode(engine, anchor).apply {
                                    addChildNode(
                                        CubeNode(
                                            engine,
                                            size = Float3(0.1f),
                                            materialInstance = materialLoader
                                                .createColorInstance(Color.Blue)
                                        )
                                    )
                                }
                            }
                    }
                }
            )
        )

        // Status overlay
        Text(
            text = trackingFailureReason?.name
                ?: if (planeCount == 0) "Move your phone slowly to find surfaces…"
                   else "$planeCount plane(s) detected. Tap to place",
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 48.dp)
                .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                .padding(12.dp),
            color = Color.White
        )
    }
}
