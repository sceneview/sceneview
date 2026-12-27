---
# Generated from samples/recipes/ar-without-arcore.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/ar-without-arcore.md
title: "AR When ARCore Is Missing (3D fallback)"
description: "Show AR on a phone with ARCore and the same model in 3D on a phone without it, with no crash. Jetpack Compose code for SceneView {{ sceneview_version }}, imports included."
---

# AR When ARCore Is Missing (3D fallback)

<div class="sv-recipe-lead" markdown="1">
<div class="sv-recipe-lead__meta" markdown="1">
Show AR on a phone with ARCore and the same model in 3D on a phone without it, with no crash.

Add `implementation("io.github.sceneview:arsceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below.

!!! example "Prompt for a coding agent"
    Build an Android screen in Jetpack Compose that shows a product in AR with ARCore, offers to install Google Play Services for AR when it is missing, and shows the same 3D model without the camera on a phone that does not support AR.
</div>
<figure class="sv-recipe-lead__media">
    <img class="sv-theme-light" src="/docs/assets/images/recipes/ar-fallback-3d-light.webp" width="500" height="1111" decoding="async" alt="Android screen falling back to interactive 3D Lantern preview with AR unsupported notice">
    <img class="sv-theme-dark" src="/docs/assets/images/recipes/ar-fallback-3d-dark.webp" width="500" height="1111" loading="lazy" decoding="async" alt="Android screen falling back to interactive 3D Lantern preview with AR unsupported notice">
<figcaption class="sv-shot-cap">Graceful non-AR fallback: interactive 3D preview stays live while "Place in AR" disables with an availability note.</figcaption>
</figure>
</div>

## Android (Kotlin + Jetpack Compose)

Sheen Chair by Wayfair, LLC (Eric Chadwick), CC0 1.0, is loaded from the SceneView model library.

```kotlin
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.google.ar.core.ArCoreApk
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.ar.ARCoreAvailability
import io.github.sceneview.ar.AutoPlacementModel
import io.github.sceneview.ar.AutoPlacementScene
import io.github.sceneview.ar.arcore.awaitAvailability
import io.github.sceneview.ar.rememberAutoPlacementState
import io.github.sceneview.ar.toARCoreAvailability
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun ProductPreview(modelUrl: String = MODEL_URL) {
    val context = LocalContext.current
    var arSupported by remember { mutableStateOf<Boolean?>(null) } // null while ARCore answers

    // Asked first: an AR scene starts with the camera permission, for nothing on a phone without AR.
    LaunchedEffect(Unit) {
        val availability = ArCoreApk.getInstance().awaitAvailability(context)
        arSupported = availability.toARCoreAvailability() != ARCoreAvailability.Unsupported
    }

    when (arSupported) {
        null -> Box(Modifier.fillMaxSize())
        true -> PreviewInAR(modelUrl, onUnsupported = { arSupported = false })
        false -> PreviewIn3D(modelUrl)
    }
}

@Composable
private fun PreviewInAR(modelUrl: String, onUnsupported: () -> Unit) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val model = rememberModelInstance(modelLoader, modelUrl)
    val state = rememberAutoPlacementState()

    AutoPlacementScene(
        assetReady = model != null,
        modifier = Modifier.fillMaxSize(),
        state = state,
        engine = engine,
        modelLoader = modelLoader,
        // ARCore missing or too old: the scene shows a card with an Install or Update button.
        // Only an unsupported phone has nothing to offer.
        onARCoreAvailability = { if (it == ARCoreAvailability.Unsupported) onUnsupported() },
    ) { placement ->
        model?.let { AutoPlacementModel(placement, state, modelInstance = it) }
    }
}

@Composable
private fun PreviewIn3D(modelUrl: String) {
    SceneView(modifier = Modifier.fillMaxSize(), stage = SceneStage.Studio) {
        rememberModelInstance(modelLoader, modelUrl)?.let {
            ModelNode(modelInstance = it, scaleToUnits = 1f)
        }
    }
}

private const val MODEL_URL = "https://sceneview.dev/models/platforms/SheenChair.glb"
```

Let phones without AR install the app: `arsceneview` declares ARCore as optional, and the app declares
the two camera features the same way in `AndroidManifest.xml`.

```xml
<uses-feature android:name="android.hardware.camera.ar" android:required="false" />
<uses-feature android:name="android.hardware.camera" android:required="false" />
```

## Key Points

- `AutoPlacementScene` and `ARSceneView` never open an ARCore session on a phone that cannot run one, so
  there is no `UnavailableArcoreNotInstalledException` to catch and no `ArCoreApk.requestInstall` to call
- Both draw a card that says why AR cannot start, with the button that repairs it. `onARCoreAvailability`
  gives the same reason to the app, and `null` once AR can start:

| `ARCoreAvailability` | The phone | What the card offers |
|---|---|---|
| `NotInstalled` | supports AR, without Google Play Services for AR | Install |
| `NeedsUpdate` | has a version that is too old | Update |
| `CheckFailed` | could not be checked, offline for example | Try again |
| `SessionFailed` | has ARCore, but the camera is busy or AR stopped | Try again |
| `Unsupported` | cannot run ARCore, as most emulators | nothing: show the model in 3D |

- To hide a "View in AR" button instead of opening another screen, use the same `awaitAvailability` line
- To draw your own card, use `ARSceneView(arCoreAvailabilityOverlay = { state -> … })`: `state.availability`
  is the reason, `state.retry()` installs, updates or tries again
- On a first launch ARCore can still be asking Google Play which phone this is. From 4.84 the scene asks
  again by itself; before, it stayed on an empty view until the user left the app and came back

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/ar-without-arcore.md)
