---
# Generated from samples/recipes/ar-tap-to-place.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/ar-tap-to-place.md
title: "AR Placement (automatic)"
description: "Place a 3D model on a real surface at its real size, without a tap. Jetpack Compose code for SceneView {{ sceneview_version }}, imports included."
---

# AR Placement (automatic)

Place a 3D model on a real surface at its real size, without a tap.

Add `implementation("io.github.sceneview:arsceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below. To see it running, open [Place a model](https://sceneview.dev/open/?demo=ar-placement) in the Android demo app.

!!! example "Prompt for a coding agent"
    Build an Android AR screen in Jetpack Compose that detects a real surface and places a 3D GLB model at real size so the user can move and rotate it.

<figure class="sv-recipe-lead__media sv-recipe-lead__media--wide">
    <img src="/docs/assets/images/recipes/ar-tap-to-place-ready-placed.webp" width="1000" height="1111" decoding="async" alt="AR Placement flow from Getting ready floor scan on the left to anchored sneaker on the right">
<figcaption class="sv-shot-cap">AR plane coaching ("Getting ready") transitioning to an anchored true-scale model with Recenter active.</figcaption>
</figure>

## Android (Kotlin + Jetpack Compose)

Sheen Chair by Wayfair, LLC (Eric Chadwick), CC0 1.0, is loaded from the SceneView model library.

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.ar.AutoPlacementModel
import io.github.sceneview.ar.AutoPlacementScene
import io.github.sceneview.ar.PlacementSize
import io.github.sceneview.ar.rememberAutoPlacementState
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun ARPlacement(modelUrl: String = AR_MODEL_URL) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val model = rememberModelInstance(modelLoader, modelUrl)
    val state = rememberAutoPlacementState()

    // Detects a real surface, shows onboarding coaching, and places the model
    // at its authored size in meters with drag, twist-rotate, and pinch gestures.
    AutoPlacementScene(
        assetReady = model != null,
        modifier = Modifier.fillMaxSize(),
        state = state,
        engine = engine,
        modelLoader = modelLoader,
    ) { placement ->
        model?.let { instance ->
            AutoPlacementModel(
                placement = placement,
                state = state,
                modelInstance = instance,
                size = PlacementSize.RealWorld,
            )
        }
    }
}

private const val AR_MODEL_URL = "https://sceneview.dev/models/platforms/SheenChair.glb"
```

## Key concepts

| Concept | Android |
| --- | --- |
| Placement container | `AutoPlacementScene`. For one object per tap, `ARSceneView`: see [tap to place](https://sceneview.dev/docs/recipes/tap-to-place-ar-compose/) |
| Real-world sizing | `AutoPlacementModel(..., size = PlacementSize.RealWorld)` |
| Coaching & gestures | Built into `AutoPlacementScene` / `AutoPlacementModel` |
| Custom manual AR | `ARSceneView { }` + `AnchorNode(anchor = a) { }` |
| AR framework | ARCore |

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/ar-tap-to-place.md)
