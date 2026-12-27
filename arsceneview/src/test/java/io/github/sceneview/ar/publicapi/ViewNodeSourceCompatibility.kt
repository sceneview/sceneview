package io.github.sceneview.ar.publicapi

import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.google.ar.core.Anchor
import io.github.sceneview.SceneView
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.rememberViewNodeManager

/** Compile the public calls as an app does, including the positional manager from before 4.87. */
@Composable
private fun viewNodeCalls(anchor: Anchor, onClick: () -> Unit) {
    SceneView {
        ViewNode { Button(onClick = onClick) { Text("Use gold") } }
    }
    ARSceneView {
        ViewNode { Text("Here") }
        AnchorNode(anchor) {
            ViewNode { Button(onClick = onClick) { Text("Use gold") } }
        }
    }

    val manager = rememberViewNodeManager()
    SceneView(viewNodeWindowManager = manager) {
        ViewNode(manager) { Text("Legacy") }
        ViewNode(windowManager = manager, unlit = true, cameraPositionProvider = null) {}
    }
}
