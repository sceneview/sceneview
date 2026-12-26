package trial.batch1.s05

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.sceneview.SceneView
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.math.Position
import io.github.sceneview.rememberSplatCloud

@Composable
fun GaussianSplatScreen(
    splatLocation: String = "splats/scan.splat",
) {
    val cloud = rememberSplatCloud(splatLocation)
    var useAr by remember { mutableStateOf(false) }
    var drawnCount by remember { mutableIntStateOf(0) }

    Box(modifier = Modifier.fillMaxSize()) {
        if (useAr) {
            ARSceneView(
                modifier = Modifier.fillMaxSize(),
                onSessionUpdated = { _, _ -> },
            ) {
                cloud?.let {
                    SplatNode(
                        splatCloud = it,
                        position = Position(z = -2f),
                        apply = { drawnCount = drawnSplatCount },
                    )
                }
            }
        } else {
            SceneView(
                modifier = Modifier.fillMaxSize(),
                onFrame = {
                    // Read current adaptive detail count
                },
            ) {
                cloud?.let {
                    SplatNode(
                        splatCloud = it,
                        apply = { drawnCount = drawnSplatCount },
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp),
        ) {
            Button(onClick = { useAr = !useAr }) {
                Text(if (useAr) "Switch to 3D" else "View in AR")
            }
            Text(
                text = "Splats: $drawnCount / ${cloud?.count ?: 0}",
                modifier = Modifier.padding(start = 12.dp, top = 12.dp),
            )
        }
    }
}
