---
# Generated from samples/recipes/animated-model.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/animated-model.md
title: "Animated Model with Controls"
description: "Load an animated model and control its animation playback. A complete Jetpack Compose sample for SceneView {{ sceneview_version }}, imports included."
---

# Animated Model with Controls

Load an animated model and control its animation playback.

Add `implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below. To see it running, open [Animation](https://sceneview.dev/open/?demo=animation-physics) in the Android demo app.

!!! example "Prompt for a coding agent"
    Display an animated 3D GLB model in Jetpack Compose with a button to stop and restart its animations.

## Android (Kotlin + Jetpack Compose)

```kotlin
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.sceneview.SceneView
import io.github.sceneview.node.ModelNode as ModelNodeImpl
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun AnimatedModelViewer() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val model = rememberModelInstance(modelLoader, "models/astronaut.glb")
    var modelNode by remember { mutableStateOf<ModelNodeImpl?>(null) }
    var isPlaying by remember { mutableStateOf(true) }

    LaunchedEffect(modelNode, isPlaying) {
        val node = modelNode?.takeIf { !it.isModelDestroyed } ?: return@LaunchedEffect
        if (isPlaying) {
            for (i in 0 until node.animationCount) node.playAnimation(i)
        } else {
            node.playingAnimations.clear()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        SceneView(modifier = Modifier.fillMaxSize(), engine = engine, modelLoader = modelLoader) {
            model?.let { instance ->
                ModelNode(
                    modelInstance = instance,
                    scaleToUnits = 1.0f,
                    autoAnimate = true,
                    apply = { modelNode = this },
                )
            }
        }
        Button(
            onClick = { isPlaying = !isPlaying },
            modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
        ) {
            Text(if (isPlaying) "Pause" else "Play")
        }
    }
}
```

## Key Points

- `autoAnimate = true` starts all animations in the glTF file on creation
- `autoAnimate` is only read when the `ModelNode` is created; capture the node via `apply = { modelNode = this }` and call `playAnimation(i)` / `playingAnimations.clear()` (or `setAnimationSpeed(i, 0f)`) to toggle playback from Compose state
- Clearing `playingAnimations` lets `SceneView`'s default `FrameRatePolicy.OnDemand()` park the render loop while paused
- For named clips, pass `animationName = "Walk"` on `ModelNode` or access `modelInstance.animator` directly

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/animated-model.md)
