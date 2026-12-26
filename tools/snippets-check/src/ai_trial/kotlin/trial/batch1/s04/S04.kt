package trial.batch1.s04

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.sceneview.ModelLoadState
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.core.model.ModelUnit
import io.github.sceneview.core.model.UnsupportedModelFormat
import io.github.sceneview.math.Position
import io.github.sceneview.model.model
import io.github.sceneview.model.restPoseBoundingBox
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoadState
import io.github.sceneview.rememberModelLoader

@Composable
fun Stl3mfViewerScreen(
    fileLocation: String = "https://sceneview.dev/models/printed-icosahedron.3mf",
) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    var selectedUnit by remember { mutableStateOf<ModelUnit?>(ModelUnit.Millimeters) }
    val loadState = rememberModelLoadState(modelLoader, fileLocation, selectedUnit)

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                "Auto / mm" to ModelUnit.Millimeters,
                "cm" to ModelUnit.Centimeters,
                "in" to ModelUnit.Inches,
            ).forEach { (label, unit) ->
                FilterChip(
                    selected = selectedUnit == unit,
                    onClick = { selectedUnit = unit },
                    label = { Text(label) },
                )
            }
        }

        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
            when (loadState) {
                is ModelLoadState.Loading -> {
                    LinearProgressIndicator(progress = { loadState.progress.fraction })
                }

                is ModelLoadState.Failed -> {
                    val error = loadState.error
                    val message = if (error is UnsupportedModelFormat) {
                        "Unsupported 3D format: ${error.extension}"
                    } else {
                        "Could not open 3D print: ${error.message ?: "Unknown error"}"
                    }
                    Text(text = message, modifier = Modifier.padding(24.dp))
                }

                is ModelLoadState.Ready -> {
                    val half = loadState.instance.model.restPoseBoundingBox.halfExtent
                    val dimensionsText =
                        "${(half[0] * 2000f).toInt()} × ${(half[1] * 2000f).toInt()} × ${(half[2] * 2000f).toInt()} mm"

                    SceneView(
                        modifier = Modifier.fillMaxSize(),
                        engine = engine,
                        modelLoader = modelLoader,
                        stage = SceneStage.Studio,
                    ) {
                        ModelNode(
                            modelInstance = loadState.instance,
                            scaleToUnits = 1f,
                            centerOrigin = Position(0f, -1f, 0f),
                        )
                    }

                    Text(
                        text = dimensionsText,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(16.dp),
                    )
                }
            }
        }
    }
}
