package trial.batch1.s11

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.ar.core.ArCoreApk
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.ar.ARCoreAvailability
import io.github.sceneview.ar.AutoPlacementModel
import io.github.sceneview.ar.AutoPlacementScene
import io.github.sceneview.ar.PlacementSize
import io.github.sceneview.ar.arcore.awaitAvailability
import io.github.sceneview.ar.rememberAutoPlacementState
import io.github.sceneview.ar.toARCoreAvailability
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun ArFallbackNoArCoreScreen(
    modelUrl: String = "https://sceneview.dev/models/platforms/SheenChair.glb",
) {
    val context = LocalContext.current
    var arSupported by remember { mutableStateOf<Boolean?>(null) }

    LaunchedEffect(Unit) {
        val availability = ArCoreApk.getInstance().awaitAvailability(context)
        arSupported = availability.toARCoreAvailability() != ARCoreAvailability.Unsupported
    }

    when (arSupported) {
        null -> Box(Modifier.fillMaxSize())
        true -> RoomPlacementView(
            modelUrl = modelUrl,
            onUnsupported = { arSupported = false },
        )
        false -> StudioFallbackView(modelUrl = modelUrl)
    }
}

@Composable
private fun RoomPlacementView(
    modelUrl: String,
    onUnsupported: () -> Unit,
) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val model = rememberModelInstance(modelLoader, modelUrl)
    val state = rememberAutoPlacementState()

    Box(modifier = Modifier.fillMaxSize()) {
        AutoPlacementScene(
            assetReady = model != null,
            modifier = Modifier.fillMaxSize(),
            state = state,
            engine = engine,
            modelLoader = modelLoader,
            onARCoreAvailability = { availability ->
                if (availability == ARCoreAvailability.Unsupported) {
                    onUnsupported()
                }
            },
        ) { placement ->
            model?.let { instance ->
                AutoPlacementModel(
                    placement = placement,
                    state = state,
                    modelInstance = instance,
                    size = PlacementSize.RealWorld,
                )
            }
        }

        Button(
            onClick = onUnsupported,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(16.dp),
        ) {
            Text("3D View")
        }
    }
}

@Composable
private fun StudioFallbackView(modelUrl: String) {
    SceneView(
        modifier = Modifier.fillMaxSize(),
        stage = SceneStage.Studio,
    ) {
        rememberModelInstance(modelLoader, modelUrl)?.let { instance ->
            ModelNode(
                modelInstance = instance,
                scaleToUnits = 1.0f,
            )
        }
    }
}
