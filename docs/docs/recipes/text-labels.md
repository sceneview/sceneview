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

Add `implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below. To see it running, open [Lines & curves](https://sceneview.dev/open/?demo=lines-paths) in the Android demo app.

!!! example "Prompt for a coding agent"
    Place camera-facing 3D text pills, custom bitmap billboards, and scene-anchored floor text in a Jetpack Compose 3D scene.

</div>
<div class="sv-recipe-lead__media" markdown="1">

![The word SceneView in cyan italics above the words Hello 3D in white, on black](../assets/images/recipes/text-labels.webp){ width=640 height=480 }

Two `TextNode` labels that face the camera.
{ .sv-shot-cap }

</div>
</div>

## Android (Kotlin + Jetpack Compose)

```kotlin
import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine

@Composable
fun TextLabels(markerBitmap: Bitmap) {
    val engine = rememberEngine()
    val cameraNode = rememberCameraNode(engine)

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        cameraNode = cameraNode,
        // Your screen shows behind the labels, and they cast no shadow.
        stage = SceneStage(groundShadow = false),
    ) {
        // 1. This label follows the camera automatically.
        TextNode("Spline · 4.23 m", height = 0.12f, position = Position(y = 0.41f))

        // 2. This caption lies on the floor and fits in 80 cm even in translation.
        TextNode(
            text = "Ground track · 3.80 m",
            color = Color(0xFF6477A0),
            backgroundColor = Color.Transparent,
            height = 0.12f,
            maxWidth = 0.80f,
            position = Position(z = 0.66f),
            rotation = Rotation(x = -90f),
        )

        // 3. Custom vector-drawn BillboardNode (e.g. rounded capsule + status dot + pointer)
        BillboardNode(
            bitmap = markerBitmap,
            widthMeters = 0.50f,
            heightMeters = 0.1875f,
            position = Position(y = 0.15f),
            cameraPositionProvider = { cameraNode.worldPosition },
            apply = {
                isShadowCaster = false
                isShadowReceiver = false
            },
        )
    }
}
```

## Key concepts

| Concept | Android |
| --- | --- |
| Text node | `TextNode("Hello")` (Android 4.88+) |
| Text color | `color = Color.White` |
| Typeface | `typeface = Typeface.create("serif", Typeface.ITALIC)` |
| Facing the camera | Omit `rotation` |
| Parallel to the screen, for labels off to the side | `cameraPositionProvider = { cameraNode.worldPosition + cameraNode.worldQuaternion * Position(z = 100f) }` |
| Scene-placed text | `rotation = Rotation(...)` |
| Custom shapes/pins | `BillboardNode(bitmap = customBitmap)` |
| Background | `backgroundColor = Color.Transparent` |
| Size (meters) | `height` including padding, optional `maxWidth` preserves the aspect ratio |
| Text rendering | Canvas → texture quad |

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/text-labels.md)
