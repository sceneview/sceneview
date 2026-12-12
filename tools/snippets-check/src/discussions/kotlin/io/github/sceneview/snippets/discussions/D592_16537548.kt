package io.github.sceneview.snippets.discussions.d592c16537548

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.ar.PlacementScene
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

// region snippet
@Composable
fun Discussion592_16537548() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    PlacementScene(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        onPlaced = { anchor -> // one call per tap on a detected surface
            AnchorNode(anchor = anchor) {
                rememberModelInstance(modelLoader, "models/model.glb")?.let {
                    ModelNode(modelInstance = it, scaleToUnits = 0.5f)
                }
            }
        }
    )
}
// endregion
