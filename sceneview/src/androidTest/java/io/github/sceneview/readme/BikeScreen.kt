// Copied from README.md by tools/generate-recipes-index.mjs.
package io.github.sceneview.readme

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import io.github.sceneview.AssetLoadState
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size

@Composable
fun BikeScreen() {
    var title by remember { mutableStateOf("City bike") }
    var state by remember { mutableStateOf<AssetLoadState>(AssetLoadState.Loading) }
    var attempt by remember { mutableIntStateOf(0) }
    Box(contentAlignment = Alignment.Center) {
        SceneView(
            stage = SceneStage.Studio, // frames it all and lets your screen show through
            onTap = { hit -> title = if (hit.node == null) "Background" else "City bike" },
        ) {
            key(attempt) { // a new key loads again
                ModelNode("https://sceneview.dev/models/platforms/city_bike.glb", onState = { state = it }) {
                    // In the units of the file: here meters, from the ground between the wheels
                    Hotspot(Position(-0.22f, 0.87f, 0f), "Leather saddle") // a dot: a tap opens this note
                    Hotspot(Position(-0.1f, 0.19f, 0.2f), "Pedals", onClick = { title = "Pedals" }) // a dot: a tap runs your code
                    TextNode(title, height = 0.15f, position = Position(y = 1.45f)) // words you see without a tap
                }
            }
            // A plinth under the wheels, and a warm light from the upper left in place of the default one
            CubeNode(size = Size(1.9f, 0.1f, 0.7f), position = Position(y = -0.05f), color = Color.White)
            LightNode(color = Color(0xFFFFD0A0), direction = Direction(1f, -1f, -1f), apply = { castShadows(true) })
        }
        if (state is AssetLoadState.Loading) CircularProgressIndicator()
        if (state is AssetLoadState.Failed) Button(onClick = { attempt++ }) { Text("Retry") }
    }
}
