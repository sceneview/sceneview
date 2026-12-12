package io.github.sceneview.snippets.discussions.d315c16536173

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.math.Size

// region snippet
@Composable
fun Discussion315_16536173() {
    SceneView(modifier = Modifier.fillMaxSize()) {
        ImageNode(
            imageFileLocation = "images/photo.png", // path under src/main/assets
            size = Size(2.0f, 1.5f)                 // width x height in meters; omit to keep the image ratio
        )
    }
}
// endregion
