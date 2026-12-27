---
# Generated from samples/recipes/ar-wall-placement.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/ar-wall-placement.md
title: "AR Wall Placement"
description: "Hang a framed picture, TV, clock or shelf on a real wall and drag it along the wall. Jetpack Compose code for SceneView {{ sceneview_version }}, imports included."
---

# AR Wall Placement

Hang a framed picture, TV, clock or shelf on a real wall and drag it along the wall.

Add `implementation("io.github.sceneview:arsceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below. To see it running, open [Place a model](https://sceneview.dev/open/?demo=ar-placement) in the Android demo app.

!!! example "Prompt for a coding agent"
    Build an Android AR screen in Jetpack Compose that hangs a framed picture on a wall automatically and lets the user drag it along the wall.

![Front view of the framed picture: 0.5 m wide with a 2 cm border, its origin at the bottom center of the back, +Y up and +Z toward the room](../assets/images/recipes/diagram-ar-wall-placement-light.svg){ .sv-theme-light width=460 height=296 }![Front view of the framed picture: 0.5 m wide with a 2 cm border, its origin at the bottom center of the back, +Y up and +Z toward the room](../assets/images/recipes/diagram-ar-wall-placement-dark.svg){ .sv-theme-dark width=460 height=296 }
{ .sv-diagram }

## Android (Kotlin + Jetpack Compose)

Needs SceneView 4.84 or later: before it, `ImageNode` keeps its first size when `width` changes.

In the Android demo, select **Wall** in **Place a model**, then open **Get the code**.

Pass a bitmap and the outer frame width in meters to `ARPictureOnWall`. Allow more than
4 cm for the two 2 cm borders. The picture keeps its aspect ratio. Point the camera at a
wall and move slowly until ARCore detects a vertical plane. The picture appears without a tap.
The bottom center of the frame rests against the wall, with +Y up and +Z facing the room.

```kotlin
import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import io.github.sceneview.ar.AutoPlacementNode
import io.github.sceneview.ar.AutoPlacementScene
import io.github.sceneview.ar.PlacementSurface
import io.github.sceneview.ar.rememberAutoPlacementState
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.node.Node
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader

@Composable
fun ARPictureOnWall(picture: Bitmap, width: Float = 0.5f) { // meters
    val border = 0.02f
    require(width > 2 * border)
    val imageWidth = width - 2 * border
    val imageSize = Size(imageWidth, imageWidth * picture.height / picture.width)
    val frame = Size(width, imageSize.y + 2 * border, 0.02f)

    val engine = rememberEngine()
    val materialLoader = rememberMaterialLoader(engine)
    val state = rememberAutoPlacementState()
    val wood = remember(materialLoader) {
        materialLoader.createColorInstance(Color(0xFF3B2A1E), roughness = 0.7f)
    }

    // Finds a wall, coaches the user meanwhile, and hangs the content there without a tap.
    // A drag slides it along the wall, or onto another one.
    AutoPlacementScene(
        assetReady = true,
        modifier = Modifier.fillMaxSize(),
        state = state,
        surface = PlacementSurface.WALL,
        engine = engine,
        materialLoader = materialLoader,
        groundShadows = false,
    ) { placement ->
        // Origin: the bottom center of the back, on the wall. +Y is up, +Z faces the room.
        AutoPlacementNode(placement, state) {
            CubeNode(
                size = frame,
                position = Position(y = frame.y / 2f, z = frame.z / 2f),
                materialInstance = wood,
                apply = { moveAsOne() },
            )
            ImageNode(
                bitmap = picture,
                size = imageSize,
                normal = Direction(z = 1f),
                position = Position(y = frame.y / 2f, z = frame.z + 0.001f),
                apply = { moveAsOne() },
            )
        }
        // A GLB instead (a TV, a clock, a shelf), authored with +Y up and +Z to the front:
        // AutoPlacementModel(placement, state, modelInstance, size = PlacementSize.RealWorld)
    }
}

// A touch on any part moves the whole placement, never the part alone.
private fun Node.moveAsOne() {
    isEditable = true
    isPositionEditable = false
    isRotationEditable = false
    isScaleEditable = false
}
```

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/ar-wall-placement.md)
