package trial.batch2.s10

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.node.DynamicSkyNode
import io.github.sceneview.node.FogNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberView

@OptIn(ExperimentalSceneViewApi::class)
@Composable
fun DynamicSkyFogScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val view = rememberView(engine)
    val model = rememberModelInstance(
        modelLoader,
        "https://sceneview.dev/models/platforms/ToyCar.glb",
    )
    var timeOfDay by remember { mutableFloatStateOf(14.0f) }
    var fogEnabled by remember { mutableStateOf(true) }

    Column(modifier = Modifier.fillMaxSize()) {
        SceneView(
            modifier = Modifier.weight(1f),
            engine = engine,
            modelLoader = modelLoader,
            view = view,
            mainLightNode = null,
            fillLightNode = null,
        ) {
            DynamicSkyNode(
                timeOfDay = timeOfDay,
                turbidity = 2.5f,
                sunIntensity = 110_000f,
            )
            FogNode(
                view = view,
                density = 0.06f,
                height = 1.2f,
                color = Color(0xFFCCE0FF),
                enabled = fogEnabled,
            )
            ShadowGround()
            model?.let { instance ->
                ModelNode(
                    modelInstance = instance,
                    scaleToUnits = 1.0f,
                    centerOrigin = Position(0f, -1f, 0f),
                )
            }
        }

        Column(modifier = Modifier.padding(16.dp)) {
            Text("Time of day: %.1fh".format(timeOfDay))
            Slider(
                value = timeOfDay,
                onValueChange = { timeOfDay = it },
                valueRange = 6f..19f,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Atmospheric fog", modifier = Modifier.padding(end = 8.dp))
                Switch(checked = fogEnabled, onCheckedChange = { fogEnabled = it })
            }
        }
    }
}
