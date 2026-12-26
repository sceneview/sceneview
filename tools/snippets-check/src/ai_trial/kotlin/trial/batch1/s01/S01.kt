package trial.batch1.s01

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.math.Rotation
import io.github.sceneview.rememberModelInstance

@Composable
fun SpinningGlbScreen() {
    var yaw by remember { mutableFloatStateOf(0f) }
    var lastNanos by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        SceneView(
            modifier = Modifier.fillMaxSize(),
            stage = SceneStage.Studio,
            onAnimationFrame = { frameTimeNanos ->
                val seconds = frameTimeNanos / 1_000_000_000f
                if (lastNanos > 0f) {
                    val dt = (seconds - lastNanos).coerceIn(0f, 0.1f)
                    yaw = (yaw + dt * 36f) % 360f
                }
                lastNanos = seconds
            },
        ) {
            rememberModelInstance(
                modelLoader,
                "https://sceneview.dev/models/platforms/ToyCar.glb",
            )?.let { instance ->
                ModelNode(
                    modelInstance = instance,
                    scaleToUnits = 1.0f,
                    rotation = Rotation(y = yaw),
                )
            }
        }
    }
}
