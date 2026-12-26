package trial.batch1.s12

import android.view.MotionEvent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.ar.core.Anchor
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.HitResult
import com.google.ar.core.Plane
import com.google.ar.core.Session
import com.google.ar.core.TrackingFailureReason
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.PlaneDiscoveryGuide
import io.github.sceneview.ar.arcore.createAnchorOrNull
import io.github.sceneview.ar.arcore.firstByTypeOrNull
import io.github.sceneview.ar.arcore.rememberDetectedPlanes
import io.github.sceneview.math.Position
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberOnGestureListener

private enum class RoomFurniture(val label: String, val url: String) {
    Chair("Chair", "https://sceneview.dev/models/platforms/SheenChair.glb"),
    Car("Toy Car", "https://sceneview.dev/models/platforms/ToyCar.glb"),
}

private data class PlacedFurniture(val item: RoomFurniture, val anchor: Anchor)

private fun Frame.floorPlaneHit(event: MotionEvent): HitResult? {
    if (camera.trackingState != TrackingState.TRACKING) return null
    return hitTest(event).firstByTypeOrNull(planeTypes = setOf(Plane.Type.HORIZONTAL_UPWARD_FACING))
}

@Composable
fun MultiItemArPlannerScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    var selected by remember { mutableStateOf(RoomFurniture.Chair) }
    val placed = remember { mutableStateListOf<PlacedFurniture>() }
    val latestFrame = remember { arrayOfNulls<Frame>(1) }
    var session by remember { mutableStateOf<Session?>(null) }
    var cameraReady by remember { mutableStateOf(false) }
    var isTracking by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<TrackingFailureReason?>(null) }
    val planes by rememberDetectedPlanes(session)

    Box(modifier = Modifier.fillMaxSize()) {
        ARSceneView(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            modelLoader = modelLoader,
            planeFindingMode = Config.PlaneFindingMode.HORIZONTAL,
            onSessionCreated = {
                session = it
                latestFrame[0] = null
                placed.clear()
            },
            onSessionUpdated = { _, frame ->
                latestFrame[0] = frame
                cameraReady = true
                isTracking = frame.camera.trackingState == TrackingState.TRACKING
            },
            onSessionPaused = { latestFrame[0] = null },
            onSessionFailure = {
                latestFrame[0] = null
                placed.clear()
            },
            onTrackingFailureChanged = { failure = it },
            onGestureListener = rememberOnGestureListener(
                onSingleTapConfirmed = { event, node ->
                    if (node == null) {
                        latestFrame[0]?.floorPlaneHit(event)?.createAnchorOrNull()?.let { anchor ->
                            placed.add(PlacedFurniture(selected, anchor))
                        }
                    }
                },
            ),
        ) {
            planes.forEach { plane ->
                key(plane) { ShadowReceiverPlane(plane = plane) }
            }
            placed.forEach { entry ->
                key(entry.anchor) {
                    AnchorNode(
                        anchor = entry.anchor,
                        apply = {
                            isEditable = true
                            isScaleEditable = false
                            moveHitTest = { frame, event -> frame.floorPlaneHit(event) }
                        },
                    ) {
                        rememberModelInstance(modelLoader, entry.item.url)?.let { instance ->
                            ModelNode(
                                modelInstance = instance,
                                centerOrigin = Position(0f, -1f, 0f),
                                isEditable = true,
                                apply = {
                                    isRotationEditable = true
                                    isScaleEditable = false
                                },
                            )
                        }
                    }
                }
            }
        }

        PlaneDiscoveryGuide(
            cameraReady = cameraReady,
            isTracking = isTracking,
            anyPlaneTracked = planes.isNotEmpty(),
            trackingFailureReason = failure,
            bottomClearance = 104.dp,
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(12.dp),
        ) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(placed) { index, entry ->
                    TextButton(onClick = { placed.remove(entry) }) {
                        Text("Remove ${entry.item.label} ${index + 1}")
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RoomFurniture.entries.forEach { furniture ->
                    FilterChip(
                        selected = selected == furniture,
                        onClick = { selected = furniture },
                        label = { Text(furniture.label) },
                    )
                }
            }
        }
    }
}
