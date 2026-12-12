package io.github.sceneview.snippets.discussions.d380c16536325

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.google.ar.core.Config
import com.google.ar.core.Session
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.arcore.rememberDetectedPlanes
import io.github.sceneview.math.Size

// region snippet
@Composable
fun Discussion380_16536325() {
    var session by remember { mutableStateOf<Session?>(null) }
    val planes by rememberDetectedPlanes(session)

    ARSceneView(
        modifier = Modifier.fillMaxSize(),
        planeRenderer = false, // hide the built-in procedural plane visualisation
        planeFindingMode = Config.PlaneFindingMode.HORIZONTAL, // only look for floors and tables
        onSessionCreated = { session = it }
    ) {
        planes.forEach { plane ->
            // Follows the plane's centre pose as ARCore refines it
            PlaneNode(plane = plane) {
                // Your own texture, as a flat quad lying on the plane (XZ), 50 cm square
                ImageNode(imageFileLocation = "textures/my_plane.png", size = Size(0.5f, 0f, 0.5f))
            }
        }
    }
}
// endregion
