---
# Generated from samples/recipes/spatial-audio.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/spatial-audio.md
title: "Spatial Audio"
description: "Hear a bell cross from left to right with a moving ball. Jetpack Compose code for SceneView {{ sceneview_version }}, imports included."
---

# Spatial Audio

Hear a bell cross from left to right with a moving ball.

Add `implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below. To see it running, open [Spatial audio](https://sceneview.dev/open/?demo=spatial-audio) in the Android demo app.

!!! example "Prompt for a coding agent"
    Build a Jetpack Compose scene with a ball moving from left to right. Make a looping mono bell follow the ball, listen from the camera, and pause playback when the screen stops.

## Android (Kotlin + Jetpack Compose)

Save [this mono bell sound](https://raw.githubusercontent.com/sceneview/sceneview/main/assets/audio/bell.wav) as `app/src/main/assets/audio/bell.wav`. Put on headphones. The bell starts on your left, crosses in front of you and continues to the right, even when the ball moves off screen. Drag to hear it from another angle.

```kotlin
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.audio.SpatialAudioNode
import io.github.sceneview.audio.rememberAudioSource
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.rememberCameraManipulator

@Composable
fun MovingBell() {
    SceneView(
        modifier = Modifier.fillMaxSize(),
        stage = SceneStage(groundShadow = false),
        cameraManipulator = rememberCameraManipulator(orbitHomePosition = Position(z = 1f)),
        autoCenterContent = false,
    ) {
        val blue = remember(materialLoader) { materialLoader.createColorInstance(Color(0xFF1346D1)) }
        val gold = remember(materialLoader) { materialLoader.createColorInstance(Color(0xFFFFB443)) }
        val x by rememberInfiniteTransition().animateFloat(
            initialValue = -1f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(5000, easing = LinearEasing), RepeatMode.Reverse),
        )
        val position = Position(x = x)

        CylinderNode(
            radius = 0.01f, height = 2f, rotation = Rotation(z = 90f),
            materialInstance = blue, position = Position(y = -0.1f),
        )
        SphereNode(radius = 0.09f, materialInstance = gold, position = position)
        rememberAudioSource("audio/bell.wav")?.let {
            SpatialAudioNode(source = it, position = position, loop = true)
        }
    }
}
```

## What moves the sound

- From 4.88, each 3D or AR scene listens from its camera and pauses playback when the screen stops. The camera starts one meter from the middle of the rail.
- Give the sphere and the sound the same world `position`. Moving a parent node alone leaves the sound behind.

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/spatial-audio.md)
