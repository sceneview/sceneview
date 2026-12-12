package io.github.sceneview.snippets.discussions.d71c16536197

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.math.Rotation
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberOnGestureListener

// region snippet
@Composable
fun Discussion71_16536197() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val model = rememberModelInstance(modelLoader, "models/model.glb")
    var yaw by remember { mutableFloatStateOf(0f) }

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        cameraManipulator = null, // the camera stays put; the drag turns the model instead
        onGestureListener = rememberOnGestureListener(
            onScroll = { _, _, _, distance ->
                yaw -= distance.x * 0.5f // degrees per pixel of horizontal drag
            },
            onSingleTapConfirmed = { _, node -> /* node is what was tapped, or null */ }
        )
    ) {
        model?.let {
            ModelNode(modelInstance = it, scaleToUnits = 1f, rotation = Rotation(y = yaw))
        }
    }
}
// endregion
