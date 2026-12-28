---
# Generated from samples/recipes/spatial-audio.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/spatial-audio.md
title: "Spatial Audio"
description: "Hear a sound move from ear to ear as its source circles you in 3D. Jetpack Compose code for SceneView {{ sceneview_version }}, imports included."
---

# Spatial Audio

Hear a sound move from ear to ear as its source circles you in 3D.

Add `implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below. To see it running, open [Spatial audio](https://sceneview.dev/open/?demo=spatial-audio) in the Android demo app.

!!! example "Prompt for a coding agent"
    Build a Jetpack Compose scene with a ball orbiting a listener. Make a looping mono sound follow the ball, turn the listener with the camera, and pause playback when the app goes into the background.

## Android (Kotlin + Jetpack Compose)

Save [this mono bell sound](https://raw.githubusercontent.com/sceneview/sceneview/main/assets/audio/bell.wav) as `app/src/main/assets/audio/bell.wav`. With headphones on, you sit at the small ball in the center and the bell circles you. Drag to turn the camera and listen for the change in stereo balance.

```kotlin
import androidx.compose.animation.core.LinearEasing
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
import io.github.sceneview.audio.AudioListener
import io.github.sceneview.audio.SpatialAudioNode
import io.github.sceneview.audio.rememberAudioSource
import io.github.sceneview.math.Position
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun OrbitingSound() {
    SceneView(
        modifier = Modifier.fillMaxSize(),
        stage = SceneStage.Studio,
        autoCenterContent = false,
    ) {
        AudioListener(position = Position())
        val blue = remember(materialLoader) { materialLoader.createColorInstance(Color(0xFF1346D1)) }
        val gold = remember(materialLoader) { materialLoader.createColorInstance(Color(0xFFFFB443)) }
        val angle by rememberInfiniteTransition().animateFloat(
            initialValue = 0f, targetValue = 2f * PI.toFloat(),
            animationSpec = infiniteRepeatable(tween(8000, easing = LinearEasing)),
        )
        val position = Position(0.4f * cos(angle), 0f, 0.4f * sin(angle))

        CylinderNode(
            radius = 0.5f, height = 0.02f, sideCount = 96,
            materialInstance = blue, position = Position(y = -0.1f),
        )
        SphereNode(radius = 0.05f, materialInstance = gold)
        SphereNode(radius = 0.09f, materialInstance = gold, position = position)
        rememberAudioSource("audio/bell.wav")?.let {
            SpatialAudioNode(source = it, position = position, loop = true)
        }
    }
}
```

## What moves the sound

- From 4.88, sounds follow the scene's camera and pause when the screen stops. Here `AudioListener(position = Position())` puts your ears at the center of the orbit so the bell passes each ear. Omit it to listen from the camera in 3D or AR.
- Give the sphere and the sound the same world `position`. Moving a parent node alone leaves the sound behind.

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/spatial-audio.md)
