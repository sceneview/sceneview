package io.github.sceneview.snippets.discussions.d441c16536255

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberOnGestureListener

// region snippet
@Composable
fun Discussion441_16536255() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val model = rememberModelInstance(modelLoader, "models/model.glb")

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        onGestureListener = rememberOnGestureListener(
            onSingleTapConfirmed = { _, node ->
                if (node?.name == "drum") {
                    // play your sound effect here (SoundPool, MediaPlayer...)
                }
            }
        )
    ) {
        model?.let {
            ModelNode(
                modelInstance = it,
                isEditable = true,       // two-finger twist rotates, pinch scales
                apply = { name = "drum" } // to recognise this node in the tap callback
            )
        }
    }
}
// endregion
