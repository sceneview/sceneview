package io.github.sceneview.snippets.discussions.d273c16536208

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.rememberViewNodeManager

// region snippet
@Composable
fun Discussion273_16536208() {
    val windowManager = rememberViewNodeManager()
    var taps by remember { mutableIntStateOf(0) }

    SceneView(
        modifier = Modifier.fillMaxSize(),
        viewNodeWindowManager = windowManager // required by ViewNode
    ) {
        ViewNode(windowManager = windowManager) {
            // Compose UI, rendered into the scene and still interactive
            Button(onClick = { taps++ }) { Text("Tapped $taps times") }
        }
    }
}
// endregion
