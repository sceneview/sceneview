package trial.batch2.s01

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.sceneview.ar.ARHapticFeedback
import io.github.sceneview.ar.AutoPlacementModel
import io.github.sceneview.ar.AutoPlacementScene
import io.github.sceneview.ar.PlacementSize
import io.github.sceneview.ar.PlacementSurface
import io.github.sceneview.ar.rememberAutoPlacementState
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun WallArtArScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val art = rememberModelInstance(
        modelLoader,
        "https://sceneview.dev/models/platforms/AntiqueCamera.glb",
    )
    val state = rememberAutoPlacementState()

    ARHapticFeedback(state)

    Box(modifier = Modifier.fillMaxSize()) {
        AutoPlacementScene(
            assetReady = art != null,
            modifier = Modifier.fillMaxSize(),
            state = state,
            surface = PlacementSurface.WALL,
            engine = engine,
            modelLoader = modelLoader,
            groundShadows = false,
        ) { placement ->
            art?.let { instance ->
                AutoPlacementModel(
                    placement = placement,
                    state = state,
                    modelInstance = instance,
                    size = PlacementSize.FitInto(0.4f),
                )
            }
        }

        if (state.hasPlacement) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(onClick = { state.moveBy(0.1f, 0f) }) { Text("Right") }
                Button(onClick = { state.rotateBy(15f) }) { Text("Tilt") }
                OutlinedButton(
                    onClick = { state.resetPlacement(System.currentTimeMillis()) },
                ) {
                    Text("Reset")
                }
            }
        }
    }
}
