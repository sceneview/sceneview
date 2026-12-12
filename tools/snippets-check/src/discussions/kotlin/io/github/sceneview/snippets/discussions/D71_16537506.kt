package io.github.sceneview.snippets.discussions.d71c16537506

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

// region snippet
@Composable
fun Discussion71_16537506() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val model = rememberModelInstance(modelLoader, "models/model.glb")

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader
    ) {
        model?.let {
            ModelNode(
                modelInstance = it,
                scaleToUnits = 1f,
                isEditable = true, // two-finger twist rotates around the vertical axis only
                apply = {
                    isScaleEditable = false // no pinch-to-scale: rotation is the only edit left
                    onSingleTapConfirmed = { _ -> /* tapped this node */ true }
                    onDoubleTap = { _ -> /* double-tapped this node */ true }
                }
            )
        }
    }
}
// endregion
