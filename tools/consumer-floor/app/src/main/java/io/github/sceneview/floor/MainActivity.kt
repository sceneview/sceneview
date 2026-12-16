package io.github.sceneview.floor

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.rememberModelInstance

// The README's first screen. Compiling it makes the Kotlin compiler read SceneView's metadata,
// which is where an older Kotlin fails ("source must not be null"). The Position arithmetic
// inlines kotlin-math operators, which is where a JVM target below 21 fails.
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { ModelScreen() }
    }
}

@Composable
fun ModelScreen() {
    SceneView(modifier = Modifier.fillMaxSize()) {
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
