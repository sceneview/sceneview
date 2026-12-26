package trial.batch2.s12

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.ar.core.Config
import com.google.ar.core.Plane
import com.google.ar.core.Session
import com.google.ar.core.TrackingFailureReason
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.PlaneDiscoveryGuide
import io.github.sceneview.ar.arcore.polygon
import io.github.sceneview.ar.arcore.rememberDetectedPlanes
import io.github.sceneview.ar.arcore.subsumedBy
import kotlin.math.abs

private fun Plane.polygonAreaSquareMeters(): Float {
    val outline = polygon
    val count = outline.limit() / 2
    if (count < 3) return 0f
    var twiceArea = 0f
    for (i in 0 until count) {
        val j = (i + 1) % count
        twiceArea += outline[2 * i] * outline[2 * j + 1] - outline[2 * j] * outline[2 * i + 1]
    }
    return abs(twiceArea) / 2f
}

@Composable
fun ArRoomFloorAreaScreen() {
    var session by remember { mutableStateOf<Session?>(null) }
    var cameraReady by remember { mutableStateOf(false) }
    var isTracking by remember { mutableStateOf(false) }
    var trackingFailure by remember { mutableStateOf<TrackingFailureReason?>(null) }
    var floorSquareMeters by remember { mutableFloatStateOf(0f) }
    val planes by rememberDetectedPlanes(session)

    Box(modifier = Modifier.fillMaxSize()) {
        ARSceneView(
            modifier = Modifier.fillMaxSize(),
            planeFindingMode = Config.PlaneFindingMode.HORIZONTAL,
            onSessionCreated = { session = it },
            onSessionUpdated = { arSession, frame ->
                cameraReady = true
                isTracking = frame.camera.trackingState == TrackingState.TRACKING
                val horizontal = arSession.getAllTrackables(Plane::class.java).filter {
                    it.trackingState == TrackingState.TRACKING &&
                        it.subsumedBy == null &&
                        it.type == Plane.Type.HORIZONTAL_UPWARD_FACING
                }
                val floorY = horizontal.minOfOrNull { it.centerPose.ty() } ?: 0f
                floorSquareMeters = horizontal
                    .filter { it.centerPose.ty() < floorY + 0.2f }
                    .sumOf { it.polygonAreaSquareMeters().toDouble() }
                    .toFloat()
            },
            onTrackingFailureChanged = { trackingFailure = it },
        )

        PlaneDiscoveryGuide(
            cameraReady = cameraReady,
            isTracking = isTracking,
            anyPlaneTracked = planes.isNotEmpty(),
            trackingFailureReason = trackingFailure,
            bottomClearance = 80.dp,
        )

        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp),
        ) {
            Text(
                text = "%.1f m² floor scanned".format(floorSquareMeters),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
    }
}
