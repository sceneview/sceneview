// SceneView code that an AI coding agent wrote from memory (issue #5216).
//
// Source: Q19 of the 2026-12-09 agent measurement. Claude Opus 5.5, with no tools or
// project context, was asked: "Write a minimal ARCore + Jetpack Compose screen that places a GLB model where the user taps."
//
// IDE additions (not in the answer):
// - Fixture package.
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261209.opus.q19

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.Plane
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
        setContent { TapToPlaceScreen() }
    }
}

@Composable
fun TapToPlaceScreen() {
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
        sessionConfiguration = { _, config ->
            config.planeFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL
            config.lightEstimationMode = Config.LightEstimationMode.ENVIRONMENTAL_HDR
        },
        onSessionUpdated = { _, updatedFrame -> frame = updatedFrame },
        onGestureListener = rememberOnGestureListener(
            onSingleTapConfirmed = { event, node ->
                if (node != null) return@rememberOnGestureListener // tapped an existing model

                val hit = frame?.hitTest(event.x, event.y)?.firstOrNull {
                    val t = it.trackable
                    t is Plane && t.isPoseInPolygon(it.hitPose)
                } ?: return@rememberOnGestureListener

                val anchorNode = AnchorNode(engine, hit.createAnchor()).apply {
                    addChildNode(
                        ModelNode(
                            modelInstance = modelLoader.createModelInstance("models/model.glb"),
                            scaleToUnits = 0.5f // longest side = 50 cm
                        )
                    )
                }
                childNodes += anchorNode
            }
        )
    )
}
