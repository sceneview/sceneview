package io.github.sceneview.snippets.discussions.d542c16536203

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

// region snippet
@Composable
fun Discussion542_16536203() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val model = rememberModelInstance(modelLoader, "models/model.glb")

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        cameraManipulator = null // no orbit, pan or zoom: the camera stays where it is
    ) {
        model?.let { ModelNode(modelInstance = it, scaleToUnits = 1f) }
    }
}
// endregion
