@file:Suppress("UNUSED_VARIABLE", "UNUSED_PARAMETER", "UNUSED_ANONYMOUS_PARAMETER")
package io.github.sceneview.snippets.discussions.rc1.d617c16536236

import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.compose.animation.core.animateValueAsState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.graphics.Color
import com.google.android.filament.LightManager
import com.google.ar.core.exceptions.NotYetAvailableException
import io.github.sceneview.animation.VectorConverters
import io.github.sceneview.ar.frontCameraConfig
import io.github.sceneview.math.Direction
import io.github.sceneview.math.colorOf
import androidx.fragment.app.Fragment
import com.google.android.filament.MaterialInstance
import com.google.ar.core.Anchor
import com.google.ar.core.AugmentedFace
import com.google.ar.core.Config
import com.google.ar.core.Plane
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import io.github.sceneview.SceneScope
import io.github.sceneview.SceneView
import io.github.sceneview.ar.ARSceneScope
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.model.ModelInstance
import io.github.sceneview.node.Node
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

// region snippet
@Composable
fun D617_16536236(modelLoader: ModelLoader, model: ModelInstance, anchor: Anchor, geoAnchor: Anchor?, material: MaterialInstance, lat: Double, lng: Double, alt: Double, altitude: Double, qx: Float, qy: Float, qz: Float, qw: Float) {
    var geoAnchor by remember { mutableStateOf<Anchor?>(null) }

    ARSceneView(
        sessionConfiguration = { session, config ->
            config.geospatialMode = Config.GeospatialMode.ENABLED
        },
        onSessionUpdated = { session, frame ->
            val earth = session.earth
            if (geoAnchor == null && earth?.trackingState == TrackingState.TRACKING) {
                // Create the geospatial anchor once, not on every frame
                geoAnchor = earth.createAnchor(lat, lng, alt, qx, qy, qz, qw)
            }
        }
    ) {
        // Place nodes at geospatial anchors
        geoAnchor?.let { anchor ->
            AnchorNode(anchor = anchor) { ModelNode(modelInstance = model) }
        }
    }
}
// endregion
