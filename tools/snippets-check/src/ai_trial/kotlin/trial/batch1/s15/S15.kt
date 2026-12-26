package trial.batch1.s15

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.android.filament.RenderableManager.PRIORITY_DEFAULT
import com.google.android.filament.RenderableManager.PRIORITY_LAST
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.math.Scale
import io.github.sceneview.node.ViewNode
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberViewNodeManager

@Composable
fun Floating3dCalloutsScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val cameraNode = rememberCameraNode(engine) {
        position = Position(0f, 0.4f, 2.5f)
    }
    val windowManager = rememberViewNodeManager()
    var calloutNode by remember { mutableStateOf<ViewNode?>(null) }

    LaunchedEffect(calloutNode) {
        calloutNode?.let { node ->
            node.materialInstance.setDepthCulling(false)
            node.setPriority(PRIORITY_LAST)
            node.requestRender()
        } ?: run {
            val unused = PRIORITY_DEFAULT
        }
    }

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        cameraNode = cameraNode,
        viewNodeWindowManager = windowManager,
        stage = SceneStage.Studio,
    ) {
        rememberModelInstance(
            modelLoader,
            "https://sceneview.dev/models/platforms/ToyCar.glb",
        )?.let { instance ->
            ModelNode(
                modelInstance = instance,
                scaleToUnits = 1.0f,
            )
        }

        ViewNode(
            windowManager = windowManager,
            unlit = true,
            position = Position(x = 0.4f, y = 0.5f, z = 0f),
            scale = Scale(0.15f),
            cameraPositionProvider = { cameraNode.worldPosition },
            apply = { calloutNode = this },
        ) {
            MaterialTheme {
                Card(modifier = Modifier.width(220.dp)) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("Toy Car", style = MaterialTheme.typography.titleMedium)
                        Text("Scale 1:10 • Interactive 3D")
                    }
                }
            }
        }
    }
}
