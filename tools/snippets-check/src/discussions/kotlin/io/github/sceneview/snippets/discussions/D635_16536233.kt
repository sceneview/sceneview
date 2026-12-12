package io.github.sceneview.snippets.discussions.d635c16536233

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import dev.romainguy.kotlin.math.normalize
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberCollisionSystem
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberOnGestureListener
import io.github.sceneview.rememberView

// region snippet
@Composable
fun Discussion635_16536233() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val view = rememberView(engine)
    val collisionSystem = rememberCollisionSystem(view)
    val cameraNode = rememberCameraNode(engine)
    val model = rememberModelInstance(modelLoader, "models/model.glb")
    var eye by remember { mutableStateOf(Position(0f, 0.4f, 2.75f)) } // SceneView's default camera
    var target by remember { mutableStateOf<Position?>(null) }

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        view = view,
        collisionSystem = collisionSystem,
        cameraNode = cameraNode,
        // A new eye or target rebuilds the orbit manipulator; SceneView glides the camera there
        cameraManipulator = rememberCameraManipulator(orbitHomePosition = eye, targetPosition = target),
        onGestureListener = rememberOnGestureListener(
            onSingleTapConfirmed = { event, _ ->
                collisionSystem.hitTest(event).firstOrNull()?.let { hit ->
                    val point = hit.getWorldPosition()
                    val towardsCamera = normalize(cameraNode.worldPosition - point)
                    target = point                       // orbit around the tapped point
                    eye = point + towardsCamera * 0.6f   // 0.6 m away, same viewing direction
                }
            }
        )
    ) {
        model?.let { ModelNode(modelInstance = it, scaleToUnits = 1f) }
    }
}
// endregion
