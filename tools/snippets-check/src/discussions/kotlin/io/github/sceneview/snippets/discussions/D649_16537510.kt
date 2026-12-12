package io.github.sceneview.snippets.discussions.d649c16537510

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.ar.PlacementScene
import io.github.sceneview.math.Position
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

// region snippet
@Composable
fun Discussion649_16537510() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    PlacementScene(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        onPlaced = { anchor -> // the anchor sits on the detected plane
            AnchorNode(anchor = anchor) {
                rememberModelInstance(modelLoader, "models/model.glb")?.let {
                    ModelNode(
                        modelInstance = it,
                        scaleToUnits = 0.5f,
                        centerOrigin = Position(y = -1f) // bottom of the bounding box on the anchor
                    )
                }
            }
        }
    )
}
// endregion
