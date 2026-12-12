package io.github.sceneview.snippets.discussions.d639c16536231

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

// region snippet
@Composable
fun Discussion639_16536231() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val card = rememberModelInstance(modelLoader, "models/card.glb")
    val label = "Jane Doe" // your dynamic text: recomposing with a new value redraws it

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader
    ) {
        card?.let {
            // Centre the card on the origin so the text position below is relative to its centre
            ModelNode(modelInstance = it, scaleToUnits = 1f, centerOrigin = Position(0f, 0f, 0f))
        }
        TextNode(
            text = label,
            textColor = android.graphics.Color.BLACK,
            backgroundColor = android.graphics.Color.TRANSPARENT, // no grey box behind the text
            widthMeters = 0.6f,
            heightMeters = 0.15f,
            position = Position(z = 0.02f) // just in front of the card's face: use its half-thickness
        )
    }
}
// endregion
