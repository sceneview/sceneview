package trial.batch2.s04

import android.graphics.Paint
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.ar.core.Anchor
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.arcore.createAnchorOrNull
import io.github.sceneview.ar.arcore.rememberDetectedPlanes
import io.github.sceneview.ar.placementHit
import io.github.sceneview.capture.CaptureOverlay
import io.github.sceneview.capture.PhotoFormat
import io.github.sceneview.capture.VideoSettings
import io.github.sceneview.capture.rememberSceneRecorder
import io.github.sceneview.math.Position
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberOnGestureListener
import kotlinx.coroutines.launch

@Composable
fun ArPhotoVideoCaptureScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val recorder = rememberSceneRecorder()
    val scope = rememberCoroutineScope()
    val latestFrame = remember { arrayOfNulls<Frame>(1) }
    var arSession by remember { mutableStateOf<com.google.ar.core.Session?>(null) }
    var anchor by remember { mutableStateOf<Anchor?>(null) }
    var statusText by remember { mutableStateOf<String?>(null) }
    val planes by rememberDetectedPlanes(arSession)

    LaunchedEffect(recorder) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = 36f
        }
        recorder.overlay = CaptureOverlay { canvas, _, height ->
            canvas.drawText("SceneView AR", 32f, height - 32f, paint)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        ARSceneView(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            modelLoader = modelLoader,
            planeFindingMode = Config.PlaneFindingMode.HORIZONTAL,
            surfaceMirrorer = recorder.surfaceMirrorer,
            onSessionCreated = { arSession = it },
            onSessionUpdated = { _, frame -> latestFrame[0] = frame },
            onSessionPaused = { latestFrame[0] = null },
            onSessionFailure = {
                latestFrame[0] = null
                anchor = null
            },
            onGestureListener = rememberOnGestureListener(
                onSingleTapConfirmed = { event, node ->
                    if (node == null) {
                        latestFrame[0]?.let { frame ->
                            placementHit(frame, event.x, event.y, instantPlacement = false)
                                ?.createAnchorOrNull()
                                ?.let { anchor = it }
                        }
                    }
                },
            ),
        ) {
            planes.forEach { plane ->
                key(plane) { ShadowReceiverPlane(plane = plane) }
            }
            anchor?.let { placedAnchor ->
                key(placedAnchor) {
                    AnchorNode(
                        anchor = placedAnchor,
                        apply = { isEditable = true },
                    ) {
                        rememberModelInstance(
                            modelLoader,
                            "https://sceneview.dev/models/platforms/SheenChair.glb",
                        )?.let { instance ->
                            ModelNode(
                                modelInstance = instance,
                                centerOrigin = Position(0f, -1f, 0f),
                            )
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            statusText?.let { text ->
                Surface(modifier = Modifier.padding(bottom = 8.dp)) {
                    Text(text = text, modifier = Modifier.padding(8.dp))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = {
                        scope.launch {
                            val photo = recorder.savePhoto(format = PhotoFormat.JPEG)
                            statusText = photo?.name ?: "Photo failed"
                        }
                    },
                ) {
                    Text("Take Photo")
                }
                Button(
                    onClick = {
                        if (recorder.isRecording) {
                            val video = recorder.stopRecording()
                            statusText = video?.file?.name ?: "Recording failed"
                        } else {
                            recorder.startRecording(
                                settings = VideoSettings(maxDurationMillis = 30_000L),
                            )
                            statusText = "Recording…"
                        }
                    },
                ) {
                    Text(if (recorder.isRecording) "Stop (${recorder.elapsedMillis / 1000}s)" else "Record Video")
                }
            }
        }
    }
}
