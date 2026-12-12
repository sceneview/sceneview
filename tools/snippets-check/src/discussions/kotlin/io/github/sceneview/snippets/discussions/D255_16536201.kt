package io.github.sceneview.snippets.discussions.d255c16536201

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.rememberCollisionSystem
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberOnGestureListener
import io.github.sceneview.rememberView
import io.github.sceneview.rememberViewNodeManager

// region snippet
@Composable
fun Discussion255_16536201() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val view = rememberView(engine)
    val collisionSystem = rememberCollisionSystem(view)
    val windowManager = rememberViewNodeManager()
    val model = rememberModelInstance(modelLoader, "models/model.glb")
    var tapPosition by remember { mutableStateOf<Position?>(null) }

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        view = view,
        collisionSystem = collisionSystem,
        viewNodeWindowManager = windowManager,
        // Keep DSL positions in world space, so a hit point can be used as a node position
        autoCenterContent = false,
        onGestureListener = rememberOnGestureListener(
            onSingleTapConfirmed = { event, node ->
                if (node != null) {
                    // World-space point where the tap ray enters the model's bounding box
                    tapPosition = collisionSystem.hitTest(event)
                        .firstOrNull { it.node === node }
                        ?.getWorldPosition()
                }
            }
        )
    ) {
        model?.let {
            ModelNode(modelInstance = it, scaleToUnits = 1f, centerOrigin = Position(0f, 0f, 0f))
        }
        tapPosition?.let { position ->
            ViewNode(windowManager = windowManager, position = position) {
                Text("Here", Modifier.background(Color.White).padding(8.dp))
            }
        }
    }
}
// endregion
