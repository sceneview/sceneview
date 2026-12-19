# Recipe: AR Face Filter

**Intent:** "Apply a 3D AR face filter overlay using the front camera"

**Prompt:** "Build an Android AR face filter screen in Jetpack Compose using the front camera and ARCore face mesh tracking to render a translucent lit mask on the user's face."

**Demo:** `ar-face`

## Android (Kotlin + Jetpack Compose)

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.google.ar.core.AugmentedFace
import com.google.ar.core.Config
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.frontCameraConfig
import io.github.sceneview.math.Direction
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberFillLightNode
import io.github.sceneview.rememberMainLightNode
import io.github.sceneview.rememberMaterialLoader

@Composable
fun ARFaceFilter() {
    val engine = rememberEngine()
    val materialLoader = rememberMaterialLoader(engine)
    var faces by remember { mutableStateOf<List<AugmentedFace>>(emptyList()) }
    val faceMaterial = remember(materialLoader) {
        materialLoader.createColorInstance(Color(0x804FC3F7), metallic = 0f, roughness = 0.35f)
    }

    ARSceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        materialLoader = materialLoader,
        planeRenderer = false,
        // Both settings are required: FRONT_CAMERA alone leaves ARSceneView on the back camera.
        sessionFeatures = setOf(Session.Feature.FRONT_CAMERA),
        sessionCameraConfig = ::frontCameraConfig,
        augmentedFaceMode = Config.AugmentedFaceMode.MESH3D,
        planeFindingMode = Config.PlaneFindingMode.DISABLED,
        // Front-camera sessions disable light estimation; aim a key + fill rig toward the face (-Z).
        mainLightNode = rememberMainLightNode(engine) {
            lightDirection = Direction(0f, -0.35f, -1f)
            intensity = 9_000f
        },
        fillLightNode = rememberFillLightNode(engine) {
            lightDirection = Direction(-0.6f, 0.25f, -1f)
            intensity = 3_500f
        },
        onSessionUpdated = { session, _ ->
            faces = session.getAllTrackables(AugmentedFace::class.java)
                .filter { it.trackingState == TrackingState.TRACKING }
        },
    ) {
        faces.forEach { face ->
            AugmentedFaceNode(
                augmentedFace = face,
                meshMaterialInstance = faceMaterial,
                computeTangents = true, // required for lit PBR materials; false for unlit
            )
        }
    }
}
```

## Key Points

- Augmented Faces requires **both** `sessionFeatures = setOf(Session.Feature.FRONT_CAMERA)` **and** `sessionCameraConfig = ::frontCameraConfig`; without `frontCameraConfig`, `ARSceneView` defaults to the back camera and tracks zero faces
- Enable face tracking with `augmentedFaceMode = Config.AugmentedFaceMode.MESH3D` and disable planes (`planeFindingMode = Config.PlaneFindingMode.DISABLED`, `planeRenderer = false`)
- ARCore disables light estimation on front-camera sessions, so configure a fixed portrait key + fill rig aimed along `-Z` instead of relying on the default overhead light
- Keep `computeTangents = true` for lit PBR materials (`createColorInstance`); set `computeTangents = false` when using an unlit material (`createUnlitColorInstance`) to skip per-frame tangent computation
- Do not pass a negative `cameraExposure` — leave `cameraExposure = null` (the default) for a balanced front-camera preview
- Reference demo: [`ARFaceDemo.kt`](../android-demo/src/main/java/io/github/sceneview/demo/demos/ARFaceDemo.kt) (demo id `ar-face`)
