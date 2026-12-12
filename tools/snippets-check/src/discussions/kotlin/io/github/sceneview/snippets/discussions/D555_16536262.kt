package io.github.sceneview.snippets.discussions.d555c16536262

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

// region snippet
@Composable
fun Discussion555_16536262() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val model = rememberModelInstance(modelLoader, "models/tarisland_dragon_high_poly.glb")
    // The default orbit manipulator starts from this camera pose, so a touch does not move it
    val cameraNode = rememberCameraNode(engine) {
        position = Position(y = 0.6f, z = 4f)
        lookAt(Position(0f, 0f, 0f))
    }

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        cameraNode = cameraNode
    ) {
        // scaleToUnits sizes the model from its bounding box: no hand-computed Scale needed
        model?.let { ModelNode(modelInstance = it, scaleToUnits = 1f) }
    }
}
// endregion
