package trial.batch1.s07

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberOnGestureListener

@Composable
fun TapSelectObjectScreen() {
    val engine = rememberEngine()
    val materialLoader = rememberMaterialLoader(engine)
    var selectedName by remember { mutableStateOf<String?>(null) }

    val defaultMaterial = remember(materialLoader) {
        materialLoader.createColorInstance(Color(0xFF90A4AE))
    }
    val highlightMaterial = remember(materialLoader) {
        materialLoader.createColorInstance(Color(0xFFFF7043), metallic = 0.2f, roughness = 0.3f)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        SceneView(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            materialLoader = materialLoader,
            onGestureListener = rememberOnGestureListener(
                onSingleTapConfirmed = { _, node ->
                    selectedName = node?.name
                },
            ),
        ) {
            CubeNode(
                size = Size(0.5f),
                position = Position(x = -1.0f),
                materialInstance = if (selectedName == "Cube") highlightMaterial else defaultMaterial,
                apply = { name = "Cube" },
            )
            SphereNode(
                radius = 0.3f,
                position = Position(x = 0.0f),
                materialInstance = if (selectedName == "Sphere") highlightMaterial else defaultMaterial,
                apply = { name = "Sphere" },
            )
            CylinderNode(
                radius = 0.25f,
                height = 0.7f,
                position = Position(x = 1.0f),
                materialInstance = if (selectedName == "Cylinder") highlightMaterial else defaultMaterial,
                apply = { name = "Cylinder" },
            )
        }

        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp),
        ) {
            Text(
                text = selectedName?.let { "Selected: $it" } ?: "Tap an object to select it",
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
    }
}
