---
# Generated from samples/recipes/camera-path.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/camera-path.md
title: "Camera Paths with Playback Controls"
description: "Fly a camera through a row of gates and scrub back to any point in the flight. Jetpack Compose code for SceneView {{ sceneview_version }}, imports included."
---

# Camera Paths with Playback Controls

Fly a camera through a row of gates and scrub back to any point in the flight.

Add `implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below. To see it running, open [Camera paths](https://sceneview.dev/open/?demo=camera-path) in the Android demo app.

!!! example "Prompt for a coding agent"
    Build a Jetpack Compose camera flight through 3D rings with SceneView. Place the camera keyframes at the ring centers, add a pause and play button, and let me drag a slider to inspect any frame.

## Android (Kotlin + Jetpack Compose)

The flight starts by itself: the camera goes through three rings and stops facing the fourth. Drag the slider to pause midflight. Play resumes from there or replays the flight at the end.

```kotlin
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.camera.CameraPose
import io.github.sceneview.camera.CameraPoseKeyframe
import io.github.sceneview.camera.CameraPosePath
import io.github.sceneview.camera.applyPose
import io.github.sceneview.camera.rememberCameraPathPlayer
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine

@OptIn(ExperimentalSceneViewApi::class)
@Composable
fun RingFlight() {
    val rings = remember {
        listOf(
            Position(), Position(0.18f, 0.25f, -2f),
            Position(-0.15f, -0.2f, -4f), Position(-0.15f, -0.2f, -6f),
        )
    }
    val path = remember {
        val stops = listOf(Position(z = 2f)) + rings.dropLast(1)
        CameraPosePath(stops.mapIndexed { i, eye ->
            CameraPoseKeyframe(CameraPose(eye), seconds = i * 2f)
        })
    }
    val player = rememberCameraPathPlayer(path)
    val engine = rememberEngine()
    val camera = rememberCameraNode(engine) { applyPose(player.pose) }
    val fly: (Long) -> Unit = { camera.applyPose(player.advanceFrame(it)) }

    Column(Modifier.fillMaxSize()) {
        SceneView(
            modifier = Modifier.weight(1f),
            engine = engine,
            cameraNode = camera,
            cameraManipulator = null,
            autoCenterContent = false,
            stage = SceneStage.Studio,
            onAnimationFrame = if (player.isPlaying) fly else null,
        ) {
            val gold = remember(materialLoader) { materialLoader.createColorInstance(Color(0xFFFFB443)) }
            for (ring in rings) {
                TorusNode(
                    majorRadius = 0.32f, minorRadius = 0.035f, majorSegments = 96,
                    materialInstance = gold, position = ring, rotation = Rotation(x = 90f),
                )
            }
        }
        Row(Modifier.padding(16.dp), Arrangement.spacedBy(16.dp)) {
            Button(onClick = player::toggle) { Text(if (player.isPlaying) "Pause" else "Play") }
            Slider(value = player.progress, onValueChange = { fraction ->
                player.pause()
                player.seekTo(fraction * player.durationSeconds)
                camera.applyPose(player.pose)
            })
        }
    }
}
```

## How the flight works

- Each `CameraPose` looks down the negative Z axis by default. The path curves through the stops two seconds apart. Move a ring and its keyframe moves with it.
- `autoCenterContent = false` keeps the rings at their world coordinates. `cameraManipulator = null` gives the path control of the camera.
- `stage` shows your screen behind the rings and lays a shadow under each. The camera is yours: from 4.88, passing one leaves the rest of the stage in place.
- `rememberCameraPathPlayer(path, autoPlay = false)` waits for the Play button.
- `onAnimationFrame` drives playback. Setting it to `null` lets rendering stop when paused, so the slider applies the new pose directly.

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/camera-path.md)
