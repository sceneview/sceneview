package trial.batch2.s05

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.sceneview.SceneView
import io.github.sceneview.components.PRIORITY_DEFAULT
import io.github.sceneview.components.PRIORITY_LAST
import io.github.sceneview.material.setBaseColorFactor
import io.github.sceneview.math.Position
import io.github.sceneview.math.Scale
import io.github.sceneview.math.colorOf
import io.github.sceneview.math.toLinearSpace
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.ViewNode
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberViewNodeManager

@Composable
fun FloatingLabelOnTopScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val cameraNode = rememberCameraNode(engine) {
        position = Position(0f, 0.4f, 2.5f)
    }
    val windowManager = rememberViewNodeManager()
    val instance = rememberModelInstance(
        modelLoader,
        "https://sceneview.dev/models/platforms/ToyCar.glb",
    )
    var carNode by remember { mutableStateOf<ModelNode?>(null) }
    var cardNode by remember { mutableStateOf<ViewNode?>(null) }
    var alwaysOnTop by remember { mutableStateOf(true) }

    LaunchedEffect(cardNode, alwaysOnTop) {
        cardNode?.let { card ->
            card.materialInstance.setDepthCulling(!alwaysOnTop)
            card.setPriority(if (alwaysOnTop) PRIORITY_LAST else PRIORITY_DEFAULT)
            card.requestRender()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        SceneView(
            modifier = Modifier.weight(1f),
            engine = engine,
            modelLoader = modelLoader,
            cameraNode = cameraNode,
            viewNodeWindowManager = windowManager,
        ) {
            instance?.let { modelInstance ->
                ModelNode(
                    modelInstance = modelInstance,
                    scaleToUnits = 1.0f,
                    apply = { carNode = this },
                )
            }
            ViewNode(
                windowManager = windowManager,
                unlit = true,
                position = Position(x = 0.55f, y = 0.45f, z = 0f),
                scale = Scale(0.14f),
                cameraPositionProvider = { cameraNode.worldPosition },
                apply = { cardNode = this },
            ) {
                MaterialTheme {
                    Card(modifier = Modifier.width(220.dp)) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("Toy Car", style = MaterialTheme.typography.titleMedium)
                            Text("PBR glTF • Orbit to inspect")
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Always on top", modifier = Modifier.padding(end = 8.dp))
            Switch(checked = alwaysOnTop, onCheckedChange = { alwaysOnTop = it })
            Button(
                enabled = carNode != null,
                onClick = {
                    val linearRed = colorOf(Color(0xFFC62828)).toLinearSpace()
                    carNode?.materialInstances?.flatten()?.forEach { mat ->
                        mat.setBaseColorFactor(linearRed)
                    }
                    carNode?.requestRender()
                },
                modifier = Modifier.padding(start = 16.dp),
            ) {
                Text("Tint Red")
            }
        }
    }
}
