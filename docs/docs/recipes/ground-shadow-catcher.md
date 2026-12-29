---
# Generated from samples/recipes/ground-shadow-catcher.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/ground-shadow-catcher.md
title: "Ground Shadow Catcher (3D scene)"
description: "Cast a shadow from a directional light in SceneView without showing a floor. Jetpack Compose code for SceneView {{ sceneview_version }}, imports included."
---

# Ground Shadow Catcher (3D scene)

<div class="sv-recipe-lead" markdown="1">
<div class="sv-recipe-lead__meta" markdown="1">

Cast a shadow from a directional light in `SceneView` without showing a floor.

Add `implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below.

!!! example "Prompt for a coding agent"
    Display a 3D GLB model in Jetpack Compose on a transparent background with a soft real cast shadow underneath it and no visible floor.

</div>
<div class="sv-recipe-lead__media" markdown="1">

![A brown motorcycle helmet on a white page, with only its shadow under it](../assets/images/recipes/ground-shadow-catcher.webp){ width=640 height=480 }

Compose draws the white page. The floor shows nothing but the shadow.
{ .sv-shot-cap }

</div>
</div>

For a soft shadow directly under a model, use `SceneView(stage = SceneStage.Studio)`.
This example casts the helmet's shadow to one side. Change `lightDirection` to move it.

## Android (Kotlin + Jetpack Compose)

Use SceneView 4.88 or later to keep the stage's background and framing with your own light.
The ground fits the helmet when it loads. It follows the lowest visible shadow caster
and fades out at the edges. Use `ShadowGround(position = Position(0f))` to anchor the floor
during a jump. Pass `size = Size(10f, 0f, 10f)` for a fixed span at the origin.
Place the model in `src/main/assets/models/helmet.glb`.

```kotlin
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMainLightNode
import io.github.sceneview.rememberModelInstance

@OptIn(ExperimentalSceneViewApi::class)
@Composable
fun GroundShadowViewer() {
    val engine = rememberEngine()
    SceneView(
        modifier = Modifier.fillMaxSize().background(Color.White),
        engine = engine,
        // ShadowGround catches the light's shadow, so turn off the stage's contact shadow.
        stage = SceneStage(groundShadow = false),
        mainLightNode = rememberMainLightNode(engine) {
            lightDirection = Direction(-0.5f, -1f, -0.4f)
            intensity = 80_000f
        },
    ) {
        ShadowGround()
        rememberModelInstance(modelLoader, "models/helmet.glb")?.let { instance ->
            ModelNode(
                modelInstance = instance,
                scaleToUnits = 1f,
                centerOrigin = Position(y = -1f), // Rest the base on the ground at y = 0.
            )
        }
    }
}
```

## Key concepts

| Concept | Android (Filament) |
| --- | --- |
| Shadow surface | `ShadowGround()` receives the shadow and stays out of the camera fit |
| Casting light | `rememberMainLightNode(engine)` creates a directional light that casts shadows |
| Backdrop | `SceneStage(groundShadow = false)` shows the Compose background and frames the model |

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/ground-shadow-catcher.md)
