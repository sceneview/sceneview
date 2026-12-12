package io.github.sceneview.snippets.discussions.d270c16536183

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import io.github.sceneview.SceneView
import io.github.sceneview.material.setBaseColorFactor
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.math.colorOf
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberRenderInvalidator

// region snippet
@Composable
fun Discussion270_16536183() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val invalidator = rememberRenderInvalidator()

    // Load a model
    val model = rememberModelInstance(modelLoader, "models/mymodel.glb")

    // Change a model material at runtime (red tint)
    LaunchedEffect(model) {
        model?.materialInstances?.firstOrNull()?.setBaseColorFactor(colorOf(r = 1f, g = 0f, b = 0f))
        invalidator.requestRender() // raw Filament write: ask for a new frame
    }

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        materialLoader = materialLoader,
        renderInvalidator = invalidator
    ) {
        model?.let { ModelNode(modelInstance = it, scaleToUnits = 0.5f, position = Position(x = -0.8f)) }

        // Basic shapes with your own material
        val red = remember(materialLoader) { materialLoader.createColorInstance(Color.Red) }
        CubeNode(size = Size(0.4f), materialInstance = red)
        SphereNode(radius = 0.25f, materialInstance = red, position = Position(x = 0.8f))

        // An image (PNG/JPG from assets) on a textured quad
        ImageNode(imageFileLocation = "textures/photo.png", position = Position(y = 0.8f))
    }
}
// endregion
