---
# Generated from samples/recipes/animated-model.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/animated-model.md
title: "Animated Model with Controls"
description: "Load an animated model and control its animation playback. Jetpack Compose code for SceneView {{ sceneview_version }}, imports included."
---

# Animated Model with Controls

<div class="sv-recipe-lead" markdown="1">
<div class="sv-recipe-lead__meta" markdown="1">
Load an animated model and control its animation playback.

Add `implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below. To see it running, open [Animation](https://sceneview.dev/open/?demo=animation-physics) in the Android demo app.

!!! example "Prompt for a coding agent"
    Display an animated 3D GLB model in Jetpack Compose with a button to pause and resume one animation.
</div>
<figure class="sv-recipe-lead__media">
    <img class="sv-theme-light" src="/docs/assets/images/recipes/animated-fox-light.webp" width="320" height="714" decoding="async" alt="Khronos Fox glTF skeletal animation with Run timeline slider on Android">
    <img class="sv-theme-dark" src="/docs/assets/images/recipes/animated-fox-dark.webp" width="320" height="714" loading="lazy" decoding="async" alt="Khronos Fox glTF skeletal animation with Run timeline slider on Android">
<figcaption class="sv-shot-cap">Skeletal glTF animation playback with live clip selection and timeline scrubbing in light and dark themes.</figcaption>
</figure>
</div>

## Android (Kotlin + Jetpack Compose)

```kotlin
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
    // Fox: PixelMannen, tomkranis, AsoboStudio and scurest (CC BY 4.0).
    val model = rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/Fox.glb")
    val clip = 1 // Walk (Survey = 0, Run = 2)
    val nodeRef = remember(model) { arrayOfNulls<ModelNodeImpl>(1) }
    var isPlaying by remember(model) { mutableStateOf(true) }
    var pausedSeconds by remember(model) { mutableStateOf(0f) }

    Box(modifier = Modifier.fillMaxSize()) {
        SceneView(modifier = Modifier.fillMaxSize(), engine = engine, modelLoader = modelLoader) {
            model?.let { instance ->
                ModelNode(
                    modelInstance = instance,
                    scaleToUnits = 1.0f,
                    autoAnimate = false,
                    apply = {
                        nodeRef[0] = this
                        playAnimation(clip)
                    },
                )
            }
        }
        Button(
            enabled = model != null,
            onClick = {
                val node = nodeRef[0]?.takeIf { !it.isModelDestroyed } ?: return@Button
                if (isPlaying) {
                    val playing = node.playingAnimations[clip] ?: return@Button
                    pausedSeconds = (System.nanoTime() - playing.startTime) / 1_000_000_000f
                    pauseAt(node, clip, pausedSeconds)
                } else {
                    resumeFrom(node, clip, pausedSeconds)
                }
                isPlaying = !isPlaying
            },
            modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
        ) {
            Text(if (isPlaying) "Pause" else "Play")
        }
    }
}

// Single looping clip at normal speed. Call on the main thread.
private fun pauseAt(node: ModelNodeImpl, clip: Int, seconds: Float) {
    node.playingAnimations.clear()
    node.animator.applyAnimation(clip, seconds)
    node.animator.updateBoneMatrices()
    node.requestRender()
}

private fun resumeFrom(node: ModelNodeImpl, clip: Int, seconds: Float) {
    val start = System.nanoTime() - (seconds * 1_000_000_000L).toLong()
    node.playingAnimations[clip] = ModelNodeImpl.PlayingAnimation(startTime = start)
    node.requestRender()
}
```

## Key Points

- Fox is hosted by SceneView; use its HTTPS URL or download it into `src/main/assets/models/`.
- `autoAnimate = true` starts every clip together. Use `autoAnimate = false` and select a single clip by index, or use `animationName = "Walk"` to switch named clips declaratively.
- `apply` runs during composition, once on node creation. Store the node in a plain remembered holder, and change Compose state in the button callback.
- `pauseAt` holds the current pose and clears playback. `resumeFrom` restores the elapsed time. Changing the speed to zero and back jumps in time; calling `playAnimation` again restarts.
- Attribute [Fox](https://github.com/KhronosGroup/glTF-Sample-Assets/tree/main/Models/Fox) to PixelMannen (model), tomkranis (rigging and animation), AsoboStudio and scurest (glTF conversion), CC BY 4.0.

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/animated-model.md)
