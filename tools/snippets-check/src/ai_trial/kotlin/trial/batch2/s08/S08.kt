package trial.batch2.s08

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.rememberEngine

@OptIn(ExperimentalSceneViewApi::class)
@Composable
fun VideoPlane3dScreen(
    videoPath: String = "videos/promo.mp4",
) {
    val engine = rememberEngine()
    var autoPlay by remember { mutableStateOf(true) }
    var videoError by remember { mutableStateOf<String?>(null) }

    Box(modifier = Modifier.fillMaxSize()) {
        SceneView(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
        ) {
            VideoNode(
                videoPath = videoPath,
                autoPlay = autoPlay,
                isLooping = true,
                size = Size(x = 1.6f, y = 0.9f),
                position = Position(z = -2f),
                onError = { error ->
                    videoError = error.message ?: "Unable to play video"
                },
            )
        }

        videoError?.let { errorMsg ->
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(16.dp),
            ) {
                Text(text = errorMsg, modifier = Modifier.padding(12.dp))
            }
        }

        Button(
            onClick = { autoPlay = !autoPlay },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp),
        ) {
            Text(if (autoPlay) "Pause" else "Play")
        }
    }
}
