// SceneView code that an AI coding agent wrote from memory (issue #5216).
//
// Source: Q03 of the 2026-12-09 agent measurement. Claude Opus 5.5, with no tools or
// project context, was asked: "How do I add ARCore augmented reality to a Jetpack Compose app?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: ComponentActivity, setContent, MaterialTheme.
// - Wrapper ComponentActivity.OpusQ03Fixture().
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261209.opus.q03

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
import io.github.sceneview.rememberCollisionSystem
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberNodes
import io.github.sceneview.rememberOnGestureListener
import io.github.sceneview.rememberView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme

@Composable
fun ARScreen() {
    val engine = rememberEngine()
    val view = rememberView(engine)
    val modelLoader = rememberModelLoader(engine)
    val cameraNode = rememberARCameraNode(engine)
    val collisionSystem = rememberCollisionSystem(view)
    val childNodes = rememberNodes()
    var frame by remember { mutableStateOf<Frame?>(null) }

    ARScene(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        view = view,
        modelLoader = modelLoader,
        cameraNode = cameraNode,
        collisionSystem = collisionSystem,
        childNodes = childNodes,
        planeRenderer = true, // draws detected planes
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
                if (node != null) return@rememberOnGestureListener // tapped an existing model

                val hit = frame?.hitTest(motionEvent)?.firstOrNull {
                    val t = it.trackable
                    t is Plane && t.isPoseInPolygon(it.hitPose)
                } ?: return@rememberOnGestureListener

                val anchorNode = AnchorNode(engine, hit.createAnchor()).apply {
                    addChildNode(
                        ModelNode(
                            modelInstance = modelLoader.createModelInstance("models/chair.glb"),
                            scaleToUnits = 0.5f // fit model into 0.5 m
                        ).apply {
                            isEditable = true // pinch to scale, drag to rotate
                        }
                    )
                }
                childNodes += anchorNode
            }
        )
    )
}

private fun ComponentActivity.OpusQ03Fixture() {
    setContent { MaterialTheme { ARScreen() } }
}
