---
# Generated from samples/recipes/ar-face.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/ar-face.md
title: "AR Face Filter"
description: "Apply a 3D AR face filter overlay using the front camera. Jetpack Compose code for SceneView {{ sceneview_version }}, imports included."
---

# AR Face Filter

Apply a 3D AR face filter overlay using the front camera.

Add `implementation("io.github.sceneview:arsceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below. To see it running, open [Face effects](https://sceneview.dev/open/?demo=ar-face) in the Android demo app.

!!! example "Prompt for a coding agent"
    Build an Android AR face filter screen in Jetpack Compose using the front camera and ARCore face mesh tracking to render a translucent lit mask on the user's face.

![Open the front camera, track each face with MESH3D, then draw the mask with AugmentedFaceNode](../assets/images/recipes/diagram-ar-face-light.svg){ .sv-theme-light width=460 height=336 }![Open the front camera, track each face with MESH3D, then draw the mask with AugmentedFaceNode](../assets/images/recipes/diagram-ar-face-dark.svg){ .sv-theme-dark width=460 height=336 }
{ .sv-diagram }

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
        // Front-camera sessions disable light estimation; aim the key light at the face (-Z).
        mainLightNode = rememberMainLightNode(engine) {
            lightDirection = Direction(0f, -0.35f, -1f)
            intensity = 9_000f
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
- ARCore disables light estimation on front-camera sessions, so aim `mainLightNode` along `-Z` instead of relying on the default overhead light
- Keep `computeTangents = true` for lit PBR materials (`createColorInstance`); set `computeTangents = false` when using an unlit material (`createUnlitColorInstance`) to skip per-frame tangent computation
- If the face model is too dark or too bright, change the exposure of your own `cameraNode` in stops, never `cameraExposure`: see [Object Exposure in AR](https://sceneview.dev/docs/recipes/camera-exposure/). Neither changes the camera image
- Reference demo: [`ARFaceDemo.kt`](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/src/main/java/io/github/sceneview/demo/demos/ARFaceDemo.kt) (demo id `ar-face`)

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/ar-face.md)
