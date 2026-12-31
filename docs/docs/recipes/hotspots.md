---
# Generated from samples/recipes/hotspots.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/hotspots.md
title: "Hotspots on a 3D Model"
description: "Add numbered, tappable annotations to a 3D model in Jetpack Compose and hide them when the model turns away."
---

# Hotspots on a 3D Model

Add numbered, tappable annotations to a 3D model in Jetpack Compose and hide them when the model turns away.

Add `implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below. To see it running, open [Configurator](https://sceneview.dev/open/?demo=product-configurator) in the Android demo app.

!!! example "Prompt for a coding agent"
    Show a watch with two accessible hotspots in SceneView. Tap a dot to read a note, orbit and pinch to zoom, and tap the model to find coordinates for a new point of interest.

## Android (Kotlin + Jetpack Compose)

Needs SceneView 4.88 or later for `Hotspot`.

Tap **1** on the crown or **2** on the bezel. Tap again to close the note.
Drag the watch around until you see its back. Neither button should be in the way.

```kotlin
import android.util.Log
import androidx.compose.runtime.Composable
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position

@Composable
fun WatchHotspots() {
    SceneView(stage = SceneStage.Studio) {
        val url = "https://sceneview.dev/models/platforms/ChronographWatch.glb"
        ModelNode(url, scaleToUnits = 1f, autoAnimate = false, onPartTap = { hit ->
            if (hit.isExact) {
                val p = hit.part.node.getLocalPosition(hit.worldPosition)
                Log.d("Hotspot", "Position(${p.x}f, ${p.y}f, ${p.z}f)")
            }
        }) {
            Hotspot(Position(2.13f, 0f, 0.99221f), "Pull the crown to set the time.", number = 1)
            Hotspot(Position(-0.72f, 1.65f, 1.13335f), "The raised bezel protects the glass.", number = 2)
        }
    }
}
```

[Chronograph Watch](https://github.com/KhronosGroup/glTF-Sample-Assets/tree/main/Models/ChronographWatch)
by Darmstadt Graphics Group GmbH, adapted by Eric Chadwick from
[Chronograph Watch Mudmaster](https://skfb.ly/oAsPA) by graphiccompressor,
[CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).

For automatic AR placement, put the same `Hotspot` calls in `AutoPlacementScene(url) { … }`. The block receives a `ModelScope`, just like `ModelNode`. Keep the points directly on the model. A nested `Node` has its own coordinate system. Use `onState = { … }` for file loading.

## Run your code instead of a note

Pass `onClick` to open a sheet or select a part: `Hotspot(position, "Crown", onClick = { showSheet = true })`.
No note opens, and the text is only what TalkBack reads. The dot covers its point.
For words in plain sight, such as a price, declare a `TextNode` a little higher:
`TextNode("$129", position = position + Position(y = 0.3f))`.

## Find a point by touch

1. Hold the model still. For a model with animation clips, set `autoAnimate = false` while choosing the point.
2. Tap the surface between the buttons. Filter Logcat by `Hotspot` and copy the whole `Position(…)` into a third `Hotspot`. `number` is optional: without it, the button is a plain dot. The conversion undoes the model's placement, scale and centering.
3. Remove `onPartTap` and the `Log` import when you have your points. Each annotation takes one line inside `ModelNode { }`. It needs no import.

For a piece that moves inside the file, such as a door, log `hit.part.name` and use
`hit.part.renderableNode.getLocalPosition(hit.worldPosition)` in step 2. Pass the name as
`part = "Door"` and the copied position to the same call. The name must identify one glTF node.
This follows the node's animation, including a named joint. Skin stretching and morph targets
can move a vertex independently of the node.

## What stays on screen

- Each button keeps a 48 dp touch target as you zoom. TalkBack reads the number and text. Use `onOpenChange = { open -> … }` to stop a turntable while a note is open, or to select the part as its note opens.
- The note opens next to the button, preferably away from the model's center on screen. It leaves a margin inside `contentPadding`. As you orbit, it keeps its side while it fits, then switches sides if another has room for the full width and up to three lines.
- On a small card, if no side has room for a readable line, the note can cover the button. Tap the note to close it. Long notes scroll and keep your place when the button passes behind the model.
- The model's own triangles, including glass, hide the button and its note, which come back together. It also disappears when its touch target would cross the visible edge. Other objects and AR depth do not hide it.
- `Hotspot` shares the triangles used by [Tap a Part of a Model](model-parts.md). Without triangles nothing can hide the button: it stays in front, even from behind, and Logcat says so. For a buffer or a file you cannot read twice, set `modelLoader.keepPartTriangles = true` before loading. Draco, meshopt and models over one million triangles have none.
- The button is part of the screen and needs no render loop. For a panel that grows with the model, see [Interactive Compose UI in 3D](two-d-in-three-d.md).

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/hotspots.md)
