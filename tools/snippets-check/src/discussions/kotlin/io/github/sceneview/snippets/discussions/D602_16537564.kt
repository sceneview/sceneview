package io.github.sceneview.snippets.discussions.d602c16537564

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.google.ar.core.AugmentedFace
import com.google.ar.core.Config
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.frontCameraConfig
import io.github.sceneview.math.colorOf
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader

// region snippet
@Composable
fun Discussion602_16537564() {
    val engine = rememberEngine()
    val materialLoader = rememberMaterialLoader(engine)
    var faces by remember { mutableStateOf(listOf<AugmentedFace>()) }
    val faceMaterial = remember(materialLoader) {
        materialLoader.createColorInstance(colorOf(r = 1f, g = 0f, b = 0f, a = 0.5f))
    }

    ARSceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        materialLoader = materialLoader,
        sessionFeatures = setOf(Session.Feature.FRONT_CAMERA), // makes the front camera eligible
        sessionCameraConfig = ::frontCameraConfig,             // actually selects it
        augmentedFaceMode = Config.AugmentedFaceMode.MESH3D,
        onSessionUpdated = { session, _ ->
            faces = session.getAllTrackables(AugmentedFace::class.java)
                .filter { it.trackingState == TrackingState.TRACKING }
        }
    ) {
        faces.forEach { face ->
            AugmentedFaceNode(augmentedFace = face, meshMaterialInstance = faceMaterial)
        }
    }
}
// endregion
