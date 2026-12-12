package io.github.sceneview.snippets.discussions.d132c16536215

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.math.Position2
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader

// region snippet
@Composable
fun Discussion132_16536215() {
    val engine = rememberEngine()
    val materialLoader = rememberMaterialLoader(engine)

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        materialLoader = materialLoader
    ) {
        val material = remember(materialLoader) { materialLoader.createColorInstance(Color.Blue) }
        // Any closed 2D outline (here a star), triangulated into a flat mesh in the node's XY plane
        ShapeNode(
            polygonPath = listOf(
                Position2(0f, 0.5f), Position2(0.12f, 0.15f), Position2(0.48f, 0.15f),
                Position2(0.19f, -0.06f), Position2(0.29f, -0.4f), Position2(0f, -0.2f),
                Position2(-0.29f, -0.4f), Position2(-0.19f, -0.06f), Position2(-0.48f, 0.15f),
                Position2(-0.12f, 0.15f)
            ),
            materialInstance = material,
            position = Position(z = -1f)
        )
    }
}
// endregion
