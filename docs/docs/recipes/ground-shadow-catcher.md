---
# Generated from samples/recipes/ground-shadow-catcher.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/ground-shadow-catcher.md
title: "Ground Shadow Catcher (3D scene)"
description: "Show a soft contact shadow under a model in a non-AR SceneView, without a visible floor. Jetpack Compose code for SceneView {{ sceneview_version }}, imports included."
---

# Ground Shadow Catcher (3D scene)

<div class="sv-recipe-lead" markdown="1">
<div class="sv-recipe-lead__meta" markdown="1">

Show a soft contact shadow under a model in a non-AR `SceneView`, without a visible floor.

Add `implementation("io.github.sceneview:arsceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below.

!!! example "Prompt for a coding agent"
    Display a 3D GLB model in Jetpack Compose on a transparent background with a soft real cast shadow underneath it and no visible floor.

</div>
<div class="sv-recipe-lead__media" markdown="1">

![A brown motorcycle helmet on a white page, with only its shadow under it](../assets/images/recipes/ground-shadow-catcher.webp){ width=640 height=480 }

Compose draws the white page. The floor shows nothing but the shadow.
{ .sv-shot-cap }

</div>
</div>

> **For one model in a screen, start with `SceneView(stage = SceneStage.Studio)`** (4.84): your background, a
> soft shadow and the framing, in one argument. From 4.88 it stays with your own light or camera. Use this
> recipe for a shadow with a direction.

A ground shadow makes a model read as *grounded* instead of floating in a void. In a 3D
scene you catch it with an **invisible flat quad** at the model's feet, rendered with a
shadow-only material — the quad writes just the shadow, never a visible surface.

> **An invisible catcher needs four settings**, the ones `arsceneview`'s
> `ShadowReceiverPlaneNode` uses for the AR case: it casts no shadow, it receives them, it is
> never culled, and its bounding box reaches the top of the model. A visible floor needs none of
> them: a plain `PlaneNode` receives shadows.

## Android (Kotlin + Jetpack Compose)

```kotlin
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.google.android.filament.Box as FilamentBox
import com.google.android.filament.LightManager
import io.github.sceneview.SceneView
import io.github.sceneview.SurfaceType
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.model.model
import io.github.sceneview.model.restPoseBoundingBox
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun GroundShadowViewer() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val model = rememberModelInstance(modelLoader, "models/helmet.glb")
    val shadowMaterial = remember(materialLoader) {
        // Shadow-only material from arsceneview: writes shadow without visible color.
        materialLoader.createInstance(materialLoader.createMaterial("materials/plane_renderer_shadow.filamat"))
    }

    SceneView(
        // Compose draws the background, and the shadow darkens it. The scene is see-through, on
        // a surface that also lets the app draw a label in front of the model.
        modifier = Modifier.fillMaxSize().background(Color.White),
        surfaceType = SurfaceType.TextureSurface,
        isOpaque = false,
        engine = engine, modelLoader = modelLoader, materialLoader = materialLoader,
    ) {
        model?.let { instance ->
            val he = instance.model.restPoseBoundingBox.halfExtent
            val planeSize = (maxOf(he[0], he[2]) * 6f).coerceAtLeast(1f)
            val halfHeight = he[1].coerceAtLeast(0.5f)

            LightNode(
                type = LightManager.Type.DIRECTIONAL,
                intensity = 80_000f,
                direction = Direction(-0.5f, -1f, -0.4f),
                apply = { castShadows(true) },
            )
            PlaneNode(
                size = Size(planeSize, 0f, planeSize), // XZ horizontal quad
                materialInstance = shadowMaterial,
                position = Position(0f, -he[1], 0f),
                apply = {
                    isShadowCaster = false
                    isShadowReceiver = true
                    setCulling(false)
                    axisAlignedBoundingBox = FilamentBox(0f, halfHeight, 0f, planeSize / 2f, halfHeight, planeSize / 2f)
                },
            )
            ModelNode(modelInstance = instance)
        }
    }
}
```

## Key concepts

| Concept | Android (Filament) |
| --- | --- |
| Shadow surface | Invisible `PlaneNode` + shadow-only material |
| Casting light | `LightNode(type = LightManager.Type.DIRECTIONAL, apply = { castShadows(true) })` |
| Catcher settings | `isShadowCaster=false` · `isShadowReceiver=true` · `setCulling(false)` · a box up to the model's top |
| Visible-through backdrop | `isOpaque = false`, with `surfaceType = SurfaceType.TextureSurface` if you draw in front of the scene |

> **Why the box matters.** Filament fits the shadow map to the bounds of what receives and casts
> shadows. The box of a flat quad has no height; a box from the floor to the model's top keeps the
> model inside that fit.

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/ground-shadow-catcher.md)
