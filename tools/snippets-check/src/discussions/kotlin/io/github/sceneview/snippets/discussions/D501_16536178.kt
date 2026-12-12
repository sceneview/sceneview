package io.github.sceneview.snippets.discussions.d501c16536178

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import io.github.sceneview.SceneView
import io.github.sceneview.material.setBaseColorIndex
import io.github.sceneview.material.materialOrNull
import io.github.sceneview.material.setBaseColorMap
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberRenderInvalidator
import io.github.sceneview.safeDestroyTexture
import io.github.sceneview.texture.ImageTexture

// region snippet
@Composable
fun Discussion501_16536178() {
    val context = LocalContext.current
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val invalidator = rememberRenderInvalidator()
    val model = rememberModelInstance(modelLoader, "models/model.glb")

    // Decode an image from assets into a Filament texture (main thread)
    val newTexture = remember(engine) {
        ImageTexture.Builder()
            .bitmap(context.assets, "textures/new_texture.png")
            .build(engine)
    }
    DisposableEffect(engine, newTexture) {
        onDispose { engine.safeDestroyTexture(newTexture) }
    }

    // Re-run with another texture whenever you want to swap it
    LaunchedEffect(model, newTexture) {
        model?.materialInstances?.forEach { material ->
            if (material.materialOrNull?.hasParameter("baseColorMap") == true) {
                material.setBaseColorIndex(0)       // sample the map with UV set 0
                material.setBaseColorMap(newTexture)
            }
        }
        // A raw Filament write is invisible to the render-on-demand loop: ask for a frame
        invalidator.requestRender()
    }

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        renderInvalidator = invalidator
    ) {
        model?.let { ModelNode(modelInstance = it, scaleToUnits = 1f) }
    }
}
// endregion
