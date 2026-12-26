package trial.batch1.s09

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.sceneview.ar.AutoPlacementModel
import io.github.sceneview.ar.AutoPlacementScene
import io.github.sceneview.ar.rememberAutoPlacementState
import io.github.sceneview.capture.PhotoFormat
import io.github.sceneview.capture.VideoSettings
import io.github.sceneview.capture.rememberSceneRecorder
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import kotlinx.coroutines.launch

@Composable
fun CapturePhotoVideoScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val model = rememberModelInstance(
        modelLoader,
        "https://sceneview.dev/models/platforms/SheenChair.glb",
    )
    val placementState = rememberAutoPlacementState()
    val recorder = rememberSceneRecorder()
    val scope = rememberCoroutineScope()
    var savedStatus by remember { mutableStateOf<String?>(null) }

    Box(modifier = Modifier.fillMaxSize()) {
        AutoPlacementScene(
            assetReady = model != null,
            modifier = Modifier.fillMaxSize(),
            state = placementState,
            engine = engine,
            modelLoader = modelLoader,
            surfaceMirrorer = recorder.surfaceMirrorer,
        ) { placement ->
            model?.let { AutoPlacementModel(placement, placementState, it) }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            savedStatus?.let { status ->
                Surface(modifier = Modifier.padding(bottom = 8.dp)) {
                    Text(text = status, modifier = Modifier.padding(8.dp))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = {
                        scope.launch {
                            val file = recorder.savePhoto(format = PhotoFormat.JPEG)
                            savedStatus = file?.let { "Saved photo: ${it.name}" }
                                ?: "Photo capture failed"
                        }
                    },
                ) {
                    Text("Take Photo")
                }

                Button(
                    onClick = {
                        if (recorder.isRecording) {
                            val recording = recorder.stopRecording()
                            savedStatus = recording?.let {
                                "Saved video: ${it.file.name}"
                            } ?: "Video capture failed"
                        } else {
                            recorder.startRecording(
                                settings = VideoSettings(maxDurationMillis = 30_000L),
                            )
                            savedStatus = "Recording…"
                        }
                    },
                ) {
                    Text(
                        if (recorder.isRecording) {
                            "Stop (${recorder.elapsedMillis / 1000}s)"
                        } else {
                            "Record Video"
                        },
                    )
                }
            }
        }
    }
}
