package io.github.sceneview.snippets.discussions.d471c16536219

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.math.Position
import io.github.sceneview.rememberViewNodeManager

// region snippet
@Composable
fun Discussion471_16536219() {
    val windowManager = rememberViewNodeManager()

    ARSceneView(
        modifier = Modifier.fillMaxSize(),
        viewNodeWindowManager = windowManager // required by ViewNode
    ) {
        ViewNode(
            windowManager = windowManager,
            position = Position(z = -1f) // 1 m in front of where the session started
        ) {
            Text("Hello 3D!", Modifier.background(Color.White).padding(8.dp))
        }
    }
}
// endregion
