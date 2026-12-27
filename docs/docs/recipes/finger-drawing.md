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
import android.view.MotionEvent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import dev.romainguy.kotlin.math.distance
import dev.romainguy.kotlin.math.dot
import io.github.sceneview.SceneView
import io.github.sceneview.geometries.Tube
import io.github.sceneview.gesture.Inertia
import io.github.sceneview.math.Position
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberView
import io.github.sceneview.utils.motionEventToRay
import kotlin.math.abs

@Composable
fun Sketchpad() {
    val engine = rememberEngine()
    val view = rememberView(engine)
    val camera = rememberCameraNode(engine)
    val strokes = remember { mutableStateListOf<List<Position>>() }
    val pen = remember { mutableStateListOf<Position>() }
    var drawing by remember { mutableStateOf(true) }

    // Intersect the touch ray with the plane through the origin facing the camera.
    fun point(event: MotionEvent): Position? {
        val ray = view.motionEventToRay(event) ?: return null
        val normal = camera.forwardDirection
        val d = dot(ray.direction, normal)
        if (abs(d) < 0.00001f) return null
        val t = -dot(ray.origin, normal) / d
        return if (t > 0f) ray.origin + ray.direction * t else null
    }

    Column(Modifier.fillMaxSize()) {
        SceneView(
            modifier = Modifier.weight(1f),
            engine = engine,
            view = view,
            cameraNode = camera,
            cameraManipulator = rememberCameraManipulator(orbitRadius = 2f, inertia = Inertia.None),
            autoCenterContent = false,
            onTouchEvent = { event, _ ->
                if (drawing) {
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            pen.clear()
                            point(event)?.let { pen.add(it) }
                        }
                        MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                            if (pen.isNotEmpty()) point(event)?.let {
                                if (distance(pen.last(), it) > 0.004f) pen.add(it)
                            }
                            if (event.actionMasked == MotionEvent.ACTION_UP) {
                                if (pen.size >= 2) strokes.add(pen.toList())
                                pen.clear()
                            }
                        }
                        MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> pen.clear()
                    }
                }
                drawing
            },
        ) {
            val ink = remember(materialLoader) { materialLoader.createColorInstance(Color(0xFF7D9BFF)) }
            for (line in strokes + listOf(pen.toList())) {
                if (line.size >= 2) TubeNode(
                    points = line, radius = 0.012f, capStyle = Tube.CapStyle.Round,
                    capacity = 256, materialInstance = ink,
                )
            }
        }
        Button(onClick = { drawing = !drawing }) { Text(if (drawing) "Orbit" else "Draw") }
    }
}
```

## Keeping the ink under your finger

- Returning `true` from `onTouchEvent` consumes the drag. In Orbit mode the camera gets the gesture. Turning off inertia stops the camera when you lift your finger.
- `autoCenterContent = false` keeps the first mark where you put it. Each new viewing angle gives you a different drawing plane through the same origin.
- A tube needs two points. `pen.toList()` gives it a new snapshot as the stroke grows. `capacity` reserves space for the first 256 points so each move can reuse the buffers.

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/finger-drawing.md)
