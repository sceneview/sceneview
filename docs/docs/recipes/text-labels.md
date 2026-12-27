---
# Generated from samples/recipes/text-labels.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/text-labels.md
title: "3D Text Labels"
description: "Add floating text labels in a 3D scene. Jetpack Compose code for SceneView {{ sceneview_version }}, imports included."
---

# 3D Text Labels

<div class="sv-recipe-lead" markdown="1">
<div class="sv-recipe-lead__meta" markdown="1">
Add floating text labels in a 3D scene.

Add `implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below. To see it running, open [Panels & media](https://sceneview.dev/open/?demo=two-d-in-three-d) in the Android demo app.

!!! example "Prompt for a coding agent"
    Place floating 3D text labels in a Jetpack Compose 3D scene that always turn to face the camera as the user orbits.
</div>
<figure class="sv-recipe-lead__media">
    <img src="/docs/assets/images/recipes/twod-in-3d-light.webp" width="540" height="1152" decoding="async" alt="2D in 3D demo screen combining 2D Compose surfaces, cards, and interactive rocket model">
<figcaption class="sv-shot-cap">Billboarded Compose cards and 2D surfaces projected in 3D space above an interactive model.</figcaption>
</figure>
</div>

## Android (Kotlin + Jetpack Compose)

```kotlin
import android.graphics.Typeface
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine

@Composable
fun TextLabels() {
    val engine = rememberEngine()
    val cameraNode = rememberCameraNode(engine)

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        cameraNode = cameraNode,
    ) {
        // Text label — faces the camera because it is given a cameraPositionProvider
        TextNode(
            text = "Hello 3D!",
            fontSize = 48f,
            textColor = android.graphics.Color.WHITE,
            backgroundColor = 0xCC000000.toInt(),
            widthMeters = 0.6f,
            heightMeters = 0.2f,
            position = Position(y = 1f),
            cameraPositionProvider = { cameraNode.worldPosition },
        )
        // Second label at a different position, in another typeface
        TextNode(
            text = "SceneView",
            fontSize = 36f,
            textColor = android.graphics.Color.CYAN,
            typeface = Typeface.create("serif", Typeface.ITALIC),
            position = Position(y = 2f),
            cameraPositionProvider = { cameraNode.worldPosition },
        )
    }
}
```

## Key concepts

| Concept | Android |
| --- | --- |
| Text node | `TextNode(text = "...", fontSize = 48f)` |
| Text color | `textColor = android.graphics.Color.WHITE` |
| Typeface | `typeface = Typeface.create("serif", Typeface.ITALIC)` |
| Facing the camera | `cameraPositionProvider = { cameraNode.worldPosition }` |
| Background | `backgroundColor = 0xCC000000.toInt()` |
| Size (meters) | `widthMeters`, `heightMeters` |
| Text rendering | Canvas → texture quad |

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/text-labels.md)
