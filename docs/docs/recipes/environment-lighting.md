---
# Generated from samples/recipes/environment-lighting.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/environment-lighting.md
title: "Environment Lighting (360° photo or HDR)"
description: "Light a scene with a 360° photo or an HDR file: sky, reflections and sun. Jetpack Compose code for SceneView {{ sceneview_version }}, imports included."
---

# Environment Lighting (360° photo or HDR)

Light a scene with a 360° photo or an HDR file: sky, reflections and sun.

Add `implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below. To see it running, open [Lighting](https://sceneview.dev/open/?demo=lighting) in the Android demo app.

!!! example "Prompt for a coding agent"
    Render a 3D GLB model in Jetpack Compose lit by a 360° panorama photo or an HDR file, with its reflections on the model, the panorama in the background and the shadow of the model on the ground.

<figure class="sv-recipe-lead__media sv-recipe-lead__media--wide">
    <img src="/docs/assets/images/recipes/lighting-panorama.webp" width="960" height="540" decoding="async" alt="3D Lantern standing inside an outdoor 360-degree HDR environment with cast sun shadow">
<figcaption class="sv-shot-cap">360° environment lighting and aligned directional sunlight grounding the model in outdoor reflections.</figcaption>
</figure>

## Android (Kotlin + Jetpack Compose)

Needs SceneView 4.84 or later: `rememberEnvironment(environmentLoader, url)` does not exist before it.

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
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
    val model = rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/ToyCar.glb")
    // Your own panorama in src/main/assets/environments/: a .jpg, .png or .webp twice as wide as high,
    // or a .hdr. The built-in light stays until it is loaded, and if it cannot be read.
    val environment = rememberEnvironment(environmentLoader, "environments/street.jpg")

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        environmentLoader = environmentLoader,
        environment = environment,
    ) {
        // Shows nothing but the shadow of the model
        ShadowGround()
        model?.let { instance ->
            ModelNode(
                modelInstance = instance,
                scaleToUnits = 1.0f,
                centerOrigin = Position(0f, -1f, 0f), // stands on the ground
            )
        }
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

- One call for a photo and for an HDR file: `rememberEnvironment(environmentLoader, "environments/studio_2k.hdr")`.
  It also takes an `https://`, `file://` or `content://` address, and reads the file off the main thread
- The panorama is the background and the reflections. A photo also gives the main light its direction and its
  strength, up to 110,000 lux, so shadows fall away from its sun or its lamp. Do not pass a `mainLightNode` then
- An `.hdr` leaves the default main light as it is. For a sun of your own, declare it in the scene; it takes the
  place of the default one: `LightNode(type = LightManager.Type.DIRECTIONAL, intensity = 30_000f, direction = Direction(0f, -1f, -1f), apply = { castShadows(true) })`
- A photo must cover the whole sphere, twice as wide as high. The panorama mode of a phone gives a strip: it is
  refused, and the log says its size
- To light with the file and keep a plain background, use `rememberHDREnvironment(environmentLoader, "environments/studio_2k.hdr", createSkybox = false)`,
  which returns `null` until the file is loaded
- Before 4.84: `rememberHDREnvironment(environmentLoader, path) ?: rememberEnvironment(environmentLoader)` for an `.hdr`

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/environment-lighting.md)
