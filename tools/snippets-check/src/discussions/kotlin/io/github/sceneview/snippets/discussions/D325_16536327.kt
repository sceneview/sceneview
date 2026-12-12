package io.github.sceneview.snippets.discussions.d325c16536327

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.ar.PlacementScene
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

// region snippet
@Composable
fun Discussion325_16536327() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    PlacementScene(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        onPlaced = { anchor -> // called once per tap-created anchor
            AnchorNode(
                anchor = anchor,
                apply = {
                    // drag moves it along the surfaces (re-anchored on release),
                    // two-finger twist turns it, pinch scales it
                    isEditable = true
                    onMoveEnd = { _, _ -> /* drag finished */ }
                }
            ) {
                // A new instance per placed sphere: one instance can only be shown by one node
                rememberModelInstance(modelLoader, "models/sphere.glb")?.let {
                    ModelNode(modelInstance = it, scaleToUnits = 0.03f)
                }
            }
        }
    )
}
// endregion
