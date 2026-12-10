package io.github.sceneview.sample.starter

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.rememberModelInstance

/**
 * One screen, one model: a 3D viewer with an orbit camera (drag to rotate, pinch to zoom)
 * and SceneView's default lighting.
 *
 * The model is Khronos' Toy Car (CC0), loaded over HTTPS. To show your own model, put a
 * `.glb` file in `src/main/assets/models/` and pass `"models/your_model.glb"` instead.
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            SceneView(modifier = Modifier.fillMaxSize()) {
                // Null while the model loads, then the loaded instance.
                rememberModelInstance(modelLoader, MODEL_URL)?.let { instance ->
                    ModelNode(modelInstance = instance, scaleToUnits = 1.0f, autoAnimate = true)
                }
            }
        }
    }

    private companion object {
        const val MODEL_URL = "https://sceneview.dev/models/platforms/ToyCar.glb"
    }
}
