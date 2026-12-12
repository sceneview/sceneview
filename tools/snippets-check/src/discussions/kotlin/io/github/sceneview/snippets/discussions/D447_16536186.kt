package io.github.sceneview.snippets.discussions.d447c16536186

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
fun Discussion447_16536186() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val model = rememberModelInstance(modelLoader, "models/model.glb")

    SceneView(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF00695C)), // your background colour, drawn behind the 3D view
        surfaceType = SurfaceType.TextureSurface, // a TextureView can be transparent
        isOpaque = false, // clears to transparent and drops the skybox
        engine = engine,
        modelLoader = modelLoader
    ) {
        model?.let { ModelNode(modelInstance = it, scaleToUnits = 1f) }
    }
}
// endregion
