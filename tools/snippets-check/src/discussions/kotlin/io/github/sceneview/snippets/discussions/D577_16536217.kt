package io.github.sceneview.snippets.discussions.d577c16536217

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

// region snippet
@Composable
fun Discussion577_16536217() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    // A cube with bevelled edges made in Blender (Bevel modifier) and exported as GLB
    val roundedCube = rememberModelInstance(modelLoader, "models/rounded_cube.glb")

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader
    ) {
        roundedCube?.let { ModelNode(modelInstance = it, scaleToUnits = 0.5f) }
    }
}
// endregion
