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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.LifecycleStartEffect
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.audio.AudioController
import io.github.sceneview.audio.SpatialAudioNode
import io.github.sceneview.audio.rememberAudioSource
import io.github.sceneview.audio.setSpatialAudioListenerPose
import io.github.sceneview.math.Position
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun OrbitingSound() {
    val engine = rememberEngine()
    val camera = rememberCameraNode(engine)
    val bell = rememberAudioSource("audio/bell.wav")
    var player by remember { mutableStateOf<AudioController?>(null) }
    // Without this, the loop rings on after the app leaves the screen.
    LifecycleStartEffect(player) {
        player?.play()
        onStopOrDispose { player?.pause() }
    }

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        cameraNode = camera,
        stage = SceneStage.Studio,
        autoCenterContent = false,
        onFrame = {
            // Your ears stay in the center and turn with the camera.
            setSpatialAudioListenerPose(Position(), camera.forwardDirection, camera.upDirection)
        },
    ) {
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
        bell?.let {
            SpatialAudioNode(source = it, position = position, loop = true, apply = { player = this })
        }
    }
}
```

## What moves the sound

- The stage frames the scene with your camera: from 4.88, you can pass one just to read where it looks.
- The listener sits in the center of the disc and turns with the camera. A camera that looks at the whole scene stands too far away for the sound to change ears. In a first-person view, listen from the camera: replace `Position()` with `camera.worldPosition`.
- Give the sphere and the sound the same `position`, in world space. Moving a parent node alone leaves the sound behind.
- `apply` hands you the `AudioController`: `play`, `pause`, `stop` and `seekTo`.

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/spatial-audio.md)
