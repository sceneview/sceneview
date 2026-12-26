package trial.batch1.s02

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.sceneview.ar.ARHapticFeedback
import io.github.sceneview.ar.AutoPlacementModel
import io.github.sceneview.ar.AutoPlacementScene
import io.github.sceneview.ar.PlacementSize
import io.github.sceneview.ar.rememberAutoPlacementState
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun ArFurniturePlacementScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val chair = rememberModelInstance(
        modelLoader,
        "https://sceneview.dev/models/platforms/SheenChair.glb",
    )
    val state = rememberAutoPlacementState().apply {
        allowsOffPolygonFloorDrag = true
    }

    ARHapticFeedback(state)

    Box(modifier = Modifier.fillMaxSize()) {
        AutoPlacementScene(
            assetReady = chair != null,
            modifier = Modifier.fillMaxSize(),
            state = state,
            engine = engine,
            modelLoader = modelLoader,
        ) { placement ->
            chair?.let { instance ->
                AutoPlacementModel(
                    placement = placement,
                    state = state,
                    modelInstance = instance,
                    size = PlacementSize.RealWorld,
                )
            }
        }

        if (state.isPlaced) {
            Button(
                onClick = { state.recenter() },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(24.dp),
            ) {
                Text("Recenter")
            }
        }
    }
}
