package io.github.sceneview.snippets.discussions.d494c16536190

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import io.github.sceneview.SceneView
import io.github.sceneview.SurfaceType
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

// region snippet
@Composable
fun Discussion494_16536190() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val model = rememberModelInstance(modelLoader, "avatar/compressed_new/St2.glb")

    SceneView(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White), // shows from the very first frame
        surfaceType = SurfaceType.TextureSurface,
        isOpaque = false, // transparent clear: no black frame before the first render
        engine = engine,
        modelLoader = modelLoader
    ) {
        model?.let { ModelNode(modelInstance = it) }
    }
}
// endregion
