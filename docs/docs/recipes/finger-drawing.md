---
# Generated from samples/recipes/finger-drawing.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/finger-drawing.md
title: "Finger Drawing in 3D"
description: "Draw a stroke with one finger, orbit it, then draw from another angle. Jetpack Compose code for SceneView {{ sceneview_version }}, imports included."
---

# Finger Drawing in 3D

Draw a stroke with one finger, orbit it, then draw from another angle.

Add `implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below. To see it running, open [Draw in 3D](https://sceneview.dev/open/?demo=finger-drawing) in the Android demo app.

!!! example "Prompt for a coding agent"
    Build a Jetpack Compose 3D sketchpad with SceneView. Turn each drag into a rounded TubeNode under my finger and let me switch between drawing and orbiting the sketch.

## Android (Kotlin + Jetpack Compose)

Draw a circle. Tap Orbit, drag until the circle looks like a line, then tap Draw and add a second circle. Orbit again to see the two rings cross in space.

```kotlin
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.geometries.Tube
import io.github.sceneview.math.Position
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberView
import io.github.sceneview.utils.screenToPlane

@Composable
fun Sketchpad() {
    val engine = rememberEngine()
    val view = rememberView(engine)
    val strokes = remember { mutableStateListOf<List<Position>>() }
    var drawing by remember { mutableStateOf(true) }

    fun inSpace(finger: Offset) = view.screenToPlane(finger.x, finger.y, through = Position())

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            SceneView(
                modifier = Modifier.fillMaxSize(),
                engine = engine,
                view = view,
                autoCenterContent = false,
                stage = SceneStage(framing = false, groundShadow = false),
            ) {
                val ink = remember(materialLoader) { materialLoader.createColorInstance(Color(0xFF1346D1)) }
                for (points in strokes) {
                    if (points.size >= 2) TubeNode(
                        points = points, radius = 0.012f, capStyle = Tube.CapStyle.Round,
                        capacity = 256, materialInstance = ink,
                    )
                }
            }
            if (strokes.isEmpty()) Text("Draw a circle")
            // While it is there, this layer takes the drags instead of the camera.
            if (drawing) Box(Modifier.fillMaxSize().pointerInput(view) {
                detectDragGestures(
                    onDragStart = { strokes.add(listOfNotNull(inSpace(it))) },
                    onDrag = { finger, _ ->
                        // Another finger may have tapped Clear.
                        if (strokes.isNotEmpty()) {
                            strokes[strokes.lastIndex] += listOfNotNull(inSpace(finger.position))
                        }
                    },
                )
            })
        }
        Row(Modifier.padding(16.dp), Arrangement.spacedBy(16.dp)) {
            Button(onClick = { drawing = !drawing }) { Text(if (drawing) "Orbit" else "Draw") }
            OutlinedButton(onClick = strokes::clear) { Text("Clear") }
        }
    }
}
```

## Keeping the ink under your finger

- `screenToPlane` (4.88) faces the camera. Use `through = Position()` for this centered sketch or `through = node.worldPosition` for a node's depth. In AR, `through = cameraNode.worldPosition + cameraNode.forwardDirection * 0.35f` keeps the plane 35 cm in front of the phone.
- `autoCenterContent = false` and `framing = false` leave the sketch and the camera where they are as strokes are added. The stage still lets your screen show behind the ink.
- A tube needs two points. Each move replaces the stroke with a longer list, which is how `TubeNode` sees the change. `capacity` reserves space for the first 256 points so those moves reuse the buffers.

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/finger-drawing.md)
