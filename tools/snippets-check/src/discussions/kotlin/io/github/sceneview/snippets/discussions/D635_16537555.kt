package io.github.sceneview.snippets.discussions.d635c16537555

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.romainguy.kotlin.math.normalize
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.node.ModelNode as ModelNodeImpl
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberOnGestureListener
import io.github.sceneview.rememberView
import io.github.sceneview.utils.pick

// region snippet
@Composable
fun Discussion635_16537555() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val view = rememberView(engine)
    val cameraNode = rememberCameraNode(engine)
    val model = rememberModelInstance(modelLoader, "models/model.glb")
    var eye by remember { mutableStateOf(Position(0f, 0.4f, 2.75f)) } // SceneView's default camera
    var target by remember { mutableStateOf<Position?>(null) }
    var partName by remember { mutableStateOf<String?>(null) }

    Box(Modifier.fillMaxSize()) {
        SceneView(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            modelLoader = modelLoader,
            view = view,
            cameraNode = cameraNode,
            cameraManipulator = rememberCameraManipulator(orbitHomePosition = eye, targetPosition = target),
            onGestureListener = rememberOnGestureListener(
                onSingleTapConfirmed = { event, node ->
                    val modelNode = node as? ModelNodeImpl ?: return@rememberOnGestureListener
                    // GPU picking: which glTF renderable is under the finger (result arrives a frame later)
                    view.pick(xPx = event.x, yPx = event.y) { renderable, _, _ ->
                        val part = modelNode.renderableNodes.firstOrNull { it.entity == renderable }
                            ?: return@pick
                        partName = part.name
                        val pivot = part.worldPosition // the part's glTF node origin
                        target = pivot
                        eye = pivot + normalize(cameraNode.worldPosition - pivot) * 0.6f
                    }
                }
            )
        ) {
            model?.let { ModelNode(modelInstance = it, scaleToUnits = 1f) }
        }
        partName?.let { Text(it, Modifier.align(Alignment.TopCenter).padding(16.dp)) }
    }
}
// endregion
