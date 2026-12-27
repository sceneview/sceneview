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
import android.graphics.Typeface
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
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
        // 1. Camera-facing TextNode pill (keep widthMeters / heightMeters at 4:1)
        TextNode(
            text = "Spline · 4.23 m",
            fontSize = 56f,
            textColor = android.graphics.Color.WHITE,
            backgroundColor = 0xED121722.toInt(),
            widthMeters = 0.76f,
            heightMeters = 0.19f,
            position = Position(y = 0.41f),
            cameraPositionProvider = { cameraNode.worldPosition },
            apply = {
                isShadowCaster = false
                isShadowReceiver = false
            },
        )
        // 2. Scene-placed flat TextNode: no cameraPositionProvider, anchored to the floor
        Node(position = Position(z = 0.66f), rotation = Rotation(x = -90f)) {
            TextNode(
                text = "Ground track · 3.80 m",
                fontSize = 48f,
                textColor = 0xFF6477A0.toInt(), // readable on a light and on a dark screen
                backgroundColor = android.graphics.Color.TRANSPARENT,
                typeface = Typeface.DEFAULT_BOLD,
                widthMeters = 0.80f,
                heightMeters = 0.20f,
                apply = {
                    isShadowCaster = false
                    isShadowReceiver = false
                },
            )
        }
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
| Text node | `TextNode(text = "...", fontSize = 48f)` |
| Text color | `textColor = android.graphics.Color.WHITE` |
| Typeface | `typeface = Typeface.create("serif", Typeface.ITALIC)` |
| Facing the camera | `cameraPositionProvider = { cameraNode.worldPosition }` |
| Parallel to the screen, for labels off to the side | `cameraPositionProvider = { cameraNode.worldPosition + cameraNode.worldQuaternion * Position(z = 100f) }` |
| Scene-placed text | `cameraPositionProvider = null` + `Rotation(...)` |
| Custom shapes/pins | `BillboardNode(bitmap = customBitmap)` |
| Background | `backgroundColor = 0xCC000000.toInt()` (or `TRANSPARENT`) |
| Size (meters) | `widthMeters`, `heightMeters` (`4:1` matches `TextNode`'s bitmap) |
| Text rendering | Canvas → texture quad |

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/text-labels.md)
