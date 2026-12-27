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

<div class="sv-diagram-box">
<svg class="sv-diagram" viewBox="0 0 720 250" role="img" aria-label="Front camera feed mapped to a 468-vertex AugmentedFace mesh and region anchors" xmlns="http://www.w3.org/2000/svg"><rect x="20" y="34" width="176" height="182" rx="10" fill="var(--surface)" stroke="var(--hairline)" stroke-width="1.2"/><text x="108" y="60" text-anchor="middle" fill="var(--brand-sceneview-text)" font-size="10.5" font-weight="700" letter-spacing="0.06em">FRONT CAMERA</text><ellipse cx="108" cy="122" rx="44" ry="56" fill="var(--page)" stroke="var(--hairline)" stroke-width="1.3"/><path d="M84 114c4-5 12-5 16 0M116 114c4-5 12-5 16 0M94 148c8 7 20 7 28 0" stroke="var(--text-dim)" stroke-width="1.4" fill="none"/><text x="108" y="198" text-anchor="middle" fill="var(--text-dim)" font-size="11.5">FacingDirection.FRONT</text><line x1="196" y1="125" x2="246" y2="125" stroke="var(--brand-sceneview-text)" stroke-width="1.6"/><polygon points="246,125 239.8,128.2 239.8,121.8" fill="var(--brand-sceneview-text)"/><rect x="252" y="34" width="212" height="182" rx="10" fill="var(--surface-raised)" stroke="var(--brand-sceneview-text)" stroke-width="1.4"/><text x="358" y="60" text-anchor="middle" fill="var(--brand-sceneview-text)" font-size="10.5" font-weight="700" letter-spacing="0.06em">ARCORE FACE MESH</text><ellipse cx="358" cy="122" rx="44" ry="56" fill="none" stroke="var(--brand-sceneview-text)" stroke-width="1.3" stroke-dasharray="4 3"/><path d="M358 66v112M314 122h88M326 86l64 72M390 86l-64 72" stroke="var(--hairline)" stroke-width="1"/><circle cx="332" cy="92" r="3.5" fill="var(--brand-sceneview-text)"/><circle cx="384" cy="92" r="3.5" fill="var(--brand-sceneview-text)"/><circle cx="358" cy="130" r="4" fill="#f59e0b"/><text x="358" y="198" text-anchor="middle" class="sv-svg-mono" fill="var(--text-dim)" font-size="10.5">468 vertices · RegionType</text><line x1="464" y1="125" x2="514" y2="125" stroke="var(--brand-sceneview-text)" stroke-width="1.6"/><polygon points="514,125 507.8,128.2 507.8,121.8" fill="var(--brand-sceneview-text)"/><rect x="520" y="34" width="180" height="182" rx="10" fill="var(--surface)" stroke="var(--hairline)" stroke-width="1.2"/><text x="610" y="60" text-anchor="middle" fill="var(--brand-sceneview-text)" font-size="10.5" font-weight="700" letter-spacing="0.06em">COMPOSED NODES</text><rect x="540" y="78" width="140" height="36" rx="7" fill="var(--page)" stroke="var(--hairline)"/><text x="610" y="100" text-anchor="middle" class="sv-svg-mono" fill="var(--text-dim)" font-size="10.5">NOSE_TIP -> glasses</text><rect x="540" y="124" width="140" height="36" rx="7" fill="var(--page)" stroke="var(--hairline)"/><text x="610" y="146" text-anchor="middle" class="sv-svg-mono" fill="var(--text-dim)" font-size="10.5">FOREHEAD -> hat/crown</text><text x="610" y="198" text-anchor="middle" fill="var(--text-dim)" font-size="11.5">Auto-tracked per frame</text></svg>
<p class="sv-shot-cap">ARCore front-camera face tracking attaches nodes directly to nose tip, forehead, and 468 mesh vertices.</p>
</div>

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
- Do not pass a negative `cameraExposure` — leave `cameraExposure = null` (the default) for a balanced front-camera preview
- Reference demo: [`ARFaceDemo.kt`](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/src/main/java/io/github/sceneview/demo/demos/ARFaceDemo.kt) (demo id `ar-face`)

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/ar-face.md)
