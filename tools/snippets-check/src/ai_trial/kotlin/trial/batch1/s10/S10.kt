package trial.batch1.s10

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.sceneview.ModelLoadState
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.core.model.UnsupportedModelFormat
import io.github.sceneview.loaders.UnsupportedGltfExtensionException
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoadState
import io.github.sceneview.rememberModelLoader

@Composable
fun RemoteModelLoadingErrorScreen(
    modelUrl: String = "https://sceneview.dev/models/platforms/ToyCar.glb",
) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    var retryKey by remember { mutableIntStateOf(0) }
    val state = key(retryKey) {
        rememberModelLoadState(modelLoader, modelUrl)
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        SceneView(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            modelLoader = modelLoader,
            stage = SceneStage.Studio,
        ) {
            if (state is ModelLoadState.Ready) {
                ModelNode(
                    modelInstance = state.instance,
                    scaleToUnits = 1.0f,
                    autoAnimate = true,
                )
            }
        }

        when (state) {
            is ModelLoadState.Loading -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("Loading (${state.progress.stage.name})…")
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { state.progress.fraction },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            is ModelLoadState.Failed -> {
                val message = when (val error = state.error) {
                    is UnsupportedGltfExtensionException ->
                        "Unsupported glTF extensions: ${error.extensions.joinToString()}"
                    is UnsupportedModelFormat ->
                        "Unsupported model format: ${error.extension}"
                    else ->
                        "Failed to load model: ${error.message ?: "Check your connection"}"
                }
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(message)
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { retryKey++ }) {
                        Text("Retry")
                    }
                }
            }

            is ModelLoadState.Ready -> Unit
        }
    }
}
