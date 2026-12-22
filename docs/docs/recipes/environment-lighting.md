---
# Generated from samples/recipes/environment-lighting.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/environment-lighting.md
title: "Environment Lighting (HDR/IBL)"
description: "Set up realistic lighting with an HDR environment. A complete Jetpack Compose sample for SceneView {{ sceneview_version }}, imports included."
---

# Environment Lighting (HDR/IBL)

Set up realistic lighting with an HDR environment.

Add `implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below. To see it running, open [Lighting](https://sceneview.dev/open/?demo=lighting) in the Android demo app.

!!! example "Prompt for a coding agent"
    Render a 3D GLB model in Jetpack Compose lit by an HDR environment map for reflections and a shadow-casting directional light.

## Android (Kotlin + Jetpack Compose)

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.google.android.filament.LightManager
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.SceneView
import io.github.sceneview.environment.rememberHDREnvironment
import io.github.sceneview.math.Direction
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@OptIn(ExperimentalSceneViewApi::class)
@Composable
fun ModelWithEnvironment() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    val model = rememberModelInstance(modelLoader, "models/helmet.glb")
    val studioLight = rememberEnvironment(environmentLoader) // built in, no file
    // null while it loads, or if the file is missing: the built-in light is used then
    val hdr = rememberHDREnvironment(environmentLoader, "environments/studio_2k.hdr")

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        // An HDR environment gives both indirect lighting (IBL) and a skybox
        environment = hdr ?: studioLight,
    ) {
        model?.let { instance ->
            ModelNode(modelInstance = instance, scaleToUnits = 1.0f)
        }

        // Optional: sunlight. It takes the place of the default key light, which is weaker
        LightNode(
            type = LightManager.Type.DIRECTIONAL,
            intensity = 30_000f, // lux; the default key light has 10,000
            direction = Direction(0f, -1f, -1f),
            apply = { castShadows(true) }, // Filament-builder extras go in apply
        )
    }
}
```

## Available Environments

These are the HDR files bundled with `android-demo` under
`src/main/assets/environments/`:

| Environment | Description | Best for |
|---|---|---|
| `studio_2k.hdr` | Neutral studio lighting | Product shots, model viewers |
| `studio_warm_2k.hdr` | Warm studio lighting | Product shots with a warmer tone |
| `outdoor_cloudy_2k.hdr` | Overcast outdoor daylight | Architectural scenes |
| `chinese_garden_2k.hdr` | Outdoor garden | Natural / scenic scenes |
| `sunset_2k.hdr` | Bright cloudy sky over a calm sea (not a sunset, despite the name) | Outdoor daylight |
| `sky_on_fire_2k.hdr` | Red and orange sunset sky | Warm, atmospheric scenes |
| `rooftop_night_2k.hdr` | City rooftop at night | Dramatic urban lighting |
| `night_sky_2k.hdr` | Dark night sky | Dramatic, low-key lighting |

## Key Points

- `rememberHDREnvironment(environmentLoader, "environments/studio_2k.hdr")` loads the HDR file off the main thread and returns `null` while it loads, or if the file is missing. `environmentLoader.createHDREnvironment(…)` throws `FileNotFoundException` when the file is missing, and the app closes
- HDR environments provide **Image-Based Lighting** (IBL) for realistic reflections
- They also set the skybox (background) — pass `createSkybox = false` to keep a solid background
- Combine IBL with `LightNode` for direct light sources (sun, lamps)
- `LightNode`'s `apply` is a **named parameter**, not a trailing lambda: `apply = { ... }`
- All HDR files should be in `src/main/assets/environments/` for Android

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/environment-lighting.md)
