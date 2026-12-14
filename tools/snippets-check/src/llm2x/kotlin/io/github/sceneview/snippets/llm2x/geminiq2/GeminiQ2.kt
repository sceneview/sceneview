// Gemini 4 Carbon High, 2026-12-02 — cold answer, no web access.
package io.github.sceneview.snippets.llm2x.geminiq2

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import com.google.ar.core.TrackingFailureReason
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
import kotlinx.coroutines.launch

@Composable
fun ArFloorPlacementScreen(
    modifier: Modifier = Modifier,
    modelPath: String = "models/chair.glb"
) {
    val context = LocalContext.current
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    if (!hasCameraPermission) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Camera permission is required to place 3D models in AR.",
                textAlign = TextAlign.Center
            )
            Button(
                modifier = Modifier.padding(top = 16.dp),
                onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }
            ) {
                Text("Grant Camera Permission")
            }
        }
        return
    }

    val scope = rememberCoroutineScope()
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val view = rememberView(engine)
    val collisionSystem = rememberCollisionSystem(view)
    val cameraNode = rememberARCameraNode(engine)
    val childNodes = rememberNodes()

    var planeRenderer by remember { mutableStateOf(true) }
    var frame by remember { mutableStateOf<Frame?>(null) }
    var trackingFailureReason by remember { mutableStateOf<TrackingFailureReason?>(null) }

    Box(modifier = modifier.fillMaxSize()) {
        ARScene(
            modifier = Modifier.fillMaxSize(),
            childNodes = childNodes,
            engine = engine,
            view = view,
            modelLoader = modelLoader,
            collisionSystem = collisionSystem,
            cameraNode = cameraNode,
            planeRenderer = planeRenderer,
            sessionConfiguration = { session, config ->
                // Detect horizontal surfaces (floors, rugs, tables)
                config.planeFindingMode = Config.PlaneFindingMode.HORIZONTAL
                config.depthMode = if (session.isDepthModeSupported(Config.DepthMode.AUTOMATIC)) {
                    Config.DepthMode.AUTOMATIC
                } else {
                    Config.DepthMode.DISABLED
                }
                config.lightEstimationMode = Config.LightEstimationMode.ENVIRONMENTAL_HDR
            },
            onTrackingFailureChanged = { reason ->
                trackingFailureReason = reason
            },
            onSessionUpdated = { _, updatedFrame ->
                frame = updatedFrame
            },
            onGestureListener = rememberOnGestureListener(
                onSingleTapConfirmed = { motionEvent, tappedNode ->
                    // Only place a new model when tapping the floor (not an already-placed node)
                    if (tappedNode == null) {
                        val hitResult = frame
                            ?.hitTest(motionEvent.x, motionEvent.y)
                            ?.firstOrNull { hit ->
                                val trackable = hit.trackable
                                trackable is Plane &&
                                    trackable.type == Plane.Type.HORIZONTAL_UPWARD_FACING &&
                                    trackable.isPoseInPolygon(hit.hitPose)
                            }

                        val anchor = hitResult?.let {
                            runCatching { it.createAnchor() }.getOrNull()
                        }

                        if (anchor != null) {
                            planeRenderer = false
                            scope.launch {
                                val modelInstance = modelLoader.loadModelInstance(modelPath)
                                if (modelInstance != null) {
                                    val anchorNode = AnchorNode(
                                        engine = engine,
                                        anchor = anchor
                                    )
                                    val modelNode = ModelNode(
                                        modelInstance = modelInstance,
                                        // Fit within 0.5 meters; omit scaleToUnits to keep real-world glTF meters
                                        scaleToUnits = 0.5f
                                    ).apply {
                                        // Allow pinch-to-scale and two-finger rotation in AR
                                        isEditable = true
                                    }
                                    anchorNode.addChildNode(modelNode)
                                    childNodes += anchorNode
                                } else {
                                    anchor.detach()
                                }
                            }
                        }
                    }
                }
            )
        )

        val statusMessage = trackingFailureMessage(trackingFailureReason)
            ?: if (childNodes.isEmpty()) {
                "Point your camera at the floor, move slowly, then tap to place the model."
            } else {
                null
            }

        if (statusMessage != null) {
            Text(
                text = statusMessage,
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(16.dp)
                    .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            )
        }

        if (childNodes.isNotEmpty()) {
            Button(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(24.dp),
                onClick = {
                    childNodes.filterIsInstance<AnchorNode>().forEach { it.anchor.detach() }
                    childNodes.clear()
                    planeRenderer = true
                }
            ) {
                Text("Clear Placed Models")
            }
        }
    }
}

private fun trackingFailureMessage(reason: TrackingFailureReason?): String? = when (reason) {
    null, TrackingFailureReason.NONE -> null
    TrackingFailureReason.INSUFFICIENT_LIGHT -> "Too dark — turn on more lights for AR tracking."
    TrackingFailureReason.EXCESSIVE_MOTION -> "Moving too fast — move your phone more slowly."
    TrackingFailureReason.INSUFFICIENT_FEATURES -> "Point at a textured floor surface rather than a blank area."
    TrackingFailureReason.CAMERA_UNAVAILABLE -> "Camera is currently in use by another app."
    TrackingFailureReason.BAD_STATE -> "AR tracking encountered an internal error."
}
