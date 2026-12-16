// SceneView code that an AI coding agent wrote from memory (issue #5216).
//
// Source: Q21 of the 2026-12-09 agent measurement. Claude Sonnet 5.5, with no tools or
// project context, was asked: "How do I use the ARCore Geospatial API (anchors by latitude/longitude) in a Compose app?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: Box, fillMaxSize, padding, Text, Composable, getValue, mutableStateOf, remember,
//   setValue, Alignment, Modifier, dp, Anchor, Config, TrackingState, ARScene, AnchorNode,
//   ModelNode, rememberEngine, rememberModelLoader, rememberNodes.
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261209.sonnet.q21

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.ar.core.Anchor
import com.google.ar.core.Config
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.ARScene
import io.github.sceneview.ar.node.AnchorNode
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberNodes

@Composable
fun GeospatialScreen(targetLat: Double, targetLng: Double) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val childNodes = rememberNodes()
    var placed by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Localizing…") }

    Box(Modifier.fillMaxSize()) {
        ARScene(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            modelLoader = modelLoader,
            childNodes = childNodes,
            sessionConfiguration = { session, config ->
                if (session.isGeospatialModeSupported(Config.GeospatialMode.ENABLED)) {
                    config.geospatialMode = Config.GeospatialMode.ENABLED
                }
                config.depthMode =
                    if (session.isDepthModeSupported(Config.DepthMode.AUTOMATIC))
                        Config.DepthMode.AUTOMATIC else Config.DepthMode.DISABLED
            },
            onSessionUpdated = { session, _ ->
                val earth = session.earth ?: return@ARScene
                if (earth.trackingState != TrackingState.TRACKING) return@ARScene

                val pose = earth.cameraGeospatialPose
                status = "±%.1f m, yaw ±%.0f°".format(
                    pose.horizontalAccuracy, pose.orientationYawAccuracy
                )

                if (!placed && pose.horizontalAccuracy < 5 && pose.orientationYawAccuracy < 10) {
                    placed = true
                    earth.resolveAnchorOnTerrainAsync(
                        targetLat, targetLng, 1.0,   // 1 m above ground
                        0f, 0f, 0f, 1f
                    ) { anchor, state ->
                        if (state == Anchor.TerrainAnchorState.SUCCESS) {
                            val anchorNode = AnchorNode(engine, anchor).apply {
                                addChildNode(
                                    ModelNode(
                                        modelInstance = modelLoader.createModelInstance("models/pin.glb"),
                                        scaleToUnits = 1f
                                    )
                                )
                            }
                            childNodes += anchorNode
                        } else {
                            placed = false  // retry
                        }
                    }
                }
            }
        )
        Text(status, Modifier.align(Alignment.TopCenter).padding(16.dp))
    }
}
