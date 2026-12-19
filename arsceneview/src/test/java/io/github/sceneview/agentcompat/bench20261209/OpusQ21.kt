// SceneView code that an AI coding agent wrote from memory (issue #5216).
//
// Source: Q21 of the 2026-12-09 agent measurement. Claude Opus 5.5, with no tools or
// project context, was asked: "How do I use the ARCore Geospatial API (anchors by latitude/longitude) in a Compose app?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: background, Box, Column, fillMaxSize, padding, RoundedCornerShape, Text,
//   Composable, getValue, mutableStateOf, remember, setValue, Alignment, Modifier, Color, dp,
//   Anchor, Config, Earth, Session, TrackingState, ARScene, AnchorNode, ModelNode,
//   rememberEngine, rememberModelLoader, rememberNodes.
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261209.opus.q21

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.google.ar.core.Anchor
import com.google.ar.core.Config
import com.google.ar.core.Earth
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.ARScene
import io.github.sceneview.ar.node.AnchorNode
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberNodes

fun configureSession(session: Session, config: Config) {
    if (session.isGeospatialModeSupported(Config.GeospatialMode.ENABLED)) {
        config.geospatialMode = Config.GeospatialMode.ENABLED
    }
    config.planeFindingMode = Config.PlaneFindingMode.HORIZONTAL // optional
}

data class GeoState(
    val tracking: Boolean = false,
    val lat: Double = 0.0, val lng: Double = 0.0, val alt: Double = 0.0,
    val horizontalAccuracy: Double = Double.MAX_VALUE,
    val yawAccuracy: Double = Double.MAX_VALUE,
)

fun readGeoState(session: Session): GeoState {
    val earth = session.earth ?: return GeoState()
    if (earth.earthState != Earth.EarthState.ENABLED) return GeoState() // auth/config errors show up here
    if (earth.trackingState != TrackingState.TRACKING) return GeoState()

    val pose = earth.cameraGeospatialPose
    return GeoState(
        tracking = true,
        lat = pose.latitude, lng = pose.longitude, alt = pose.altitude,
        horizontalAccuracy = pose.horizontalAccuracy,
        yawAccuracy = pose.orientationYawAccuracy,
    )
}

@Composable
fun GeospatialScreen(targetLat: Double, targetLng: Double) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val childNodes = rememberNodes()
    var geo by remember { mutableStateOf(GeoState()) }
    var placed by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        ARScene(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            modelLoader = modelLoader,
            childNodes = childNodes,
            sessionConfiguration = { session, config -> configureSession(session, config) },
            onSessionUpdated = { session, _ ->
                geo = readGeoState(session)

                val earth = session.earth
                if (!placed && geo.tracking && geo.horizontalAccuracy < 10 && geo.yawAccuracy < 15 && earth != null) {
                    placed = true
                    earth.resolveAnchorOnTerrainAsync(targetLat, targetLng, 0.0, 0f, 0f, 0f, 1f) { anchor, state ->
                        if (state == Anchor.TerrainAnchorState.SUCCESS) {
                            val anchorNode = AnchorNode(engine, anchor).apply {
                                addChildNode(
                                    ModelNode(
                                        modelInstance = modelLoader.createModelInstance("models/pin.glb"),
                                        scaleToUnits = 1f,
                                    )
                                )
                            }
                            childNodes += anchorNode
                        } else {
                            placed = false // retry on a later frame
                        }
                    }
                }
            },
        )

        // Compose overlay
        Column(
            Modifier
                .align(Alignment.TopCenter)
                .padding(16.dp)
                .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                .padding(8.dp)
        ) {
            Text(if (geo.tracking) "Tracking" else "Localizing…", color = Color.White)
            Text("±%.1f m, yaw ±%.1f°".format(geo.horizontalAccuracy, geo.yawAccuracy), color = Color.White)
        }
    }
}
