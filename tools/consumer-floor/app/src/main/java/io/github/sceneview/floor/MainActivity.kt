package io.github.sceneview.floor

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.node.Node as SceneNode
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberNode

// Exercise the inline bytecode of both SceneView (rememberNode) and kotlin-math (Position.plus).
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { ModelScreen() }
    }
}

@Composable
fun ModelScreen() {
    SceneView(modifier = Modifier.fillMaxSize()) {
        rememberNode { SceneNode(engine) }
        rememberModelInstance(modelLoader, "models/model.glb")?.let { instance ->
            ModelNode(
                modelInstance = instance,
                scaleToUnits = 1.0f,
                autoAnimate = true,
                position = Position(0f, 0f, -1f) + Position(y = -0.5f),
            )
        }
    }
}
