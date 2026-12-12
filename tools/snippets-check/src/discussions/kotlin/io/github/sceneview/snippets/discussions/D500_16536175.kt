package io.github.sceneview.snippets.discussions.d500c16536175

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.ar.PlacementScene
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size

// region snippet
@OptIn(ExperimentalSceneViewApi::class)
@Composable
fun Discussion500_16536175() {
    PlacementScene(
        modifier = Modifier.fillMaxSize(),
        onPlaced = { anchor ->
            AnchorNode(anchor = anchor) {
                VideoNode(
                    videoPath = "videos/promo.mp4",      // under src/main/assets, or an https:// URL
                    size = Size(0.4f, 0.225f),           // 16:9 screen, 40 cm wide, standing upright
                    position = Position(y = 0.1125f)     // half its height: the bottom edge on the floor
                )
            }
        }
    )
}
// endregion
