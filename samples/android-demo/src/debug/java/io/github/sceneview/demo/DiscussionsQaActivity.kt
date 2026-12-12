package io.github.sceneview.demo

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import io.github.sceneview.SceneView
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.material.materialOrNull
import io.github.sceneview.material.setBaseColorIndex
import io.github.sceneview.material.setBaseColorMap
import io.github.sceneview.math.Position
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberRenderInvalidator
import io.github.sceneview.safeDestroyTexture
import io.github.sceneview.texture.ImageTexture

class DiscussionsQaActivity : ComponentActivity() {
    private var screen by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        screen = intent.getStringExtra("screen")
        setContent {
            SceneViewDemoTheme {
                when (screen) {
                    "501-textured" -> Discussion501_16536178("models/khronos_toy_car.glb")
                    "501-untextured" -> Discussion501_16536178("discussions-qa/untextured-quad.gltf")
                    "639" -> Discussion639_16536231()
                    else -> Text("Choose 501-textured, 501-untextured, or 639 with the screen extra.")
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        screen = intent.getStringExtra("screen")
    }
}

@Composable
private fun Discussion501_16536178(modelAsset: String) {
    val context = LocalContext.current
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val invalidator = rememberRenderInvalidator()
    val model = rememberModelInstance(modelLoader, modelAsset)

    // Decode an image from assets into a Filament texture (main thread)
    val newTexture = remember(engine) {
        ImageTexture.Builder()
            .bitmap(context.assets, "textures/sceneview_logo.png")
            .build(engine)
    }
    DisposableEffect(engine, newTexture) {
        onDispose { engine.safeDestroyTexture(newTexture) }
    }

    // Re-run with another texture whenever you want to swap it
    LaunchedEffect(model, newTexture) {
        model?.materialInstances?.forEach { material ->
            if (material.materialOrNull?.hasParameter("baseColorMap") == true) {
                material.setBaseColorIndex(0)       // sample the map with UV set 0
                material.setBaseColorMap(newTexture)
            }
        }
        // A raw Filament write is invisible to the render-on-demand loop: ask for a frame
        invalidator.requestRender()
    }

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        renderInvalidator = invalidator
    ) {
        model?.let { ModelNode(modelInstance = it, scaleToUnits = 1f) }
    }
}

@Composable
private fun Discussion639_16536231() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val card = rememberModelInstance(modelLoader, "models/polyhaven_fancy_picture_frame.glb")
    val label = "Jane Doe" // your dynamic text: recomposing with a new value redraws it

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader
    ) {
        card?.let {
            // Centre the card on the origin so the text position below is relative to its centre
            ModelNode(modelInstance = it, scaleToUnits = 1f, centerOrigin = Position(0f, 0f, 0f))
        }
        TextNode(
            text = label,
            textColor = android.graphics.Color.BLACK,
            backgroundColor = android.graphics.Color.TRANSPARENT, // no grey box behind the text
            widthMeters = 0.6f,
            heightMeters = 0.15f,
            position = Position(z = 0.02f) // just in front of the card's face: use its half-thickness
        )
    }
}
