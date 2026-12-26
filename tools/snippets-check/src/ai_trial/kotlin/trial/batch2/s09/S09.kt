package trial.batch2.s09

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.sceneview.SceneView
import io.github.sceneview.math.Scale
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun TurntableOrbitSliderScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val model = rememberModelInstance(
        modelLoader,
        "https://sceneview.dev/models/platforms/ToyCar.glb",
    )
    var scaleFactor by remember { mutableFloatStateOf(1.0f) }
    var orbitEnabled by remember { mutableStateOf(true) }
    var resetKey by remember { mutableIntStateOf(0) }
    val manipulator = rememberCameraManipulator(orbitRadius = 2.78f, key = resetKey)

    Column(modifier = Modifier.fillMaxSize()) {
        SceneView(
            modifier = Modifier.weight(1f),
            engine = engine,
            modelLoader = modelLoader,
            cameraManipulator = if (orbitEnabled) manipulator else null,
        ) {
            model?.let { instance ->
                Node(scale = Scale(scaleFactor)) {
                    ModelNode(
                        modelInstance = instance,
                        scaleToUnits = 1.0f,
                    )
                }
            }
        }

        Column(modifier = Modifier.padding(16.dp)) {
            Text("Scale: %.2fx".format(scaleFactor))
            Slider(
                value = scaleFactor,
                onValueChange = { scaleFactor = it },
                valueRange = 0.4f..2.2f,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Orbit gestures")
                Switch(checked = orbitEnabled, onCheckedChange = { orbitEnabled = it })
                Button(onClick = { resetKey++ }) {
                    Text("Reset Camera")
                }
            }
        }
    }
}
