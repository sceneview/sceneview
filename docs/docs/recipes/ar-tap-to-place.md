---
# Generated from samples/recipes/ar-tap-to-place.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/ar-tap-to-place.md
title: "AR Placement (automatic or by tap)"
description: "Place a 3D model on a real surface at its real size, automatically or with a tap. Jetpack Compose code for SceneView {{ sceneview_version }}, imports included."
---

# AR Placement (automatic or by tap)

<div class="sv-recipe-lead" markdown="1">
<div class="sv-recipe-lead__meta" markdown="1">

Place a 3D model on a real surface at its real size, automatically or with a tap.

Add `implementation("io.github.sceneview:arsceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below. To see it running, open [Place a model](https://sceneview.dev/open/?demo=ar-placement) in the Android demo app.

!!! example "Prompt for a coding agent"
    Build an Android AR screen in Jetpack Compose that detects a real surface and places a 3D GLB model at real size so the user can move and rotate it.

</div>
<div class="sv-recipe-lead__media" markdown="1">

![An orange chair on the wood floor of a real room, seen through an AR camera](../assets/images/recipes/ar-tap-to-place.webp){ width=640 height=640 }

The chair on the floor of a real room, placed without a tap.
{ .sv-shot-cap }

</div>
</div>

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

### One chair per tap (Android 4.88)

For a chair exactly where the user taps, keep an anchor per chair. A tap on an existing chair
blocks placement behind it. Use the same model once per anchor. SceneView shares the file and
creates separate instances. The automatic example above is the one in the demo.

```kotlin
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import com.google.ar.core.Anchor
import com.google.ar.core.Config
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.rememberModelInstance

@Composable
fun PlaceChairsByTap() {
    val anchors = remember { mutableStateListOf<Anchor>() }
    ARSceneView(
        // A chair on a wall would stick out of it.
        planeFindingMode = Config.PlaneFindingMode.HORIZONTAL,
        onSessionFailure = { anchors.clear() },
        onTap = { hit -> hit.createAnchorOrNull()?.let { anchors.add(it) } },
    ) {
        anchors.forEach { anchor ->
            key(anchor) {
                AnchorNode(anchor) {
                    rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/SheenChair.glb")?.let {
                        ModelNode(modelInstance = it)
                    }
                }
            }
        }
    }
}
```

`hit.createAnchorOrNull()` is a member of `ARTap`. It only anchors a tracked plane within five
metres, inside its polygon. No anchor is created on a miss, a drag, a long press, a depth point
or when tracking is lost. Move the phone until dots cover the floor, then tap. The first chair
appears once its file is there (4 MB). For a wall, leave `planeFindingMode` out and read
[`hit.plane?.type`](https://sceneview.dev/docs/recipes/tap-to-place-ar-compose/).

## Key concepts

| Concept | Android |
| --- | --- |
| Placement container | `AutoPlacementScene`. For one object per tap, `ARSceneView(onTap = …)`. See [tap to place](https://sceneview.dev/docs/recipes/tap-to-place-ar-compose/) |
| Real-world sizing | `AutoPlacementModel(..., size = PlacementSize.RealWorld)` |
| Coaching & gestures | Built into `AutoPlacementScene` / `AutoPlacementModel` |
| Custom manual AR | `ARSceneView { }` + `AnchorNode(anchor = a) { }` |
| AR framework | ARCore |

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/ar-tap-to-place.md)
