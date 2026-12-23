package io.github.sceneview.sample.starter

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.rememberModelInstance

// One screen, one model, with the default orbit camera and lighting.
// The Khronos Toy Car (CC0) loads over HTTPS. For your own GLB, put it in
// src/main/assets/models/ and change MODEL_URL to its relative asset path.
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { StarterViewer() }
    }
}

@Composable
fun StarterViewer() {
    SceneView(modifier = Modifier.fillMaxSize()) {
        // Null while the model loads, then the loaded instance.
        rememberModelInstance(modelLoader, MODEL_URL)?.let { instance ->
            ModelNode(modelInstance = instance, scaleToUnits = 1.0f, autoAnimate = false)
        }
    }
}

internal const val MODEL_URL = "https://sceneview.dev/models/platforms/ToyCar.glb"
