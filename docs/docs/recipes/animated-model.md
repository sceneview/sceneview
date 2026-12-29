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
<div class="sv-recipe-lead__media" markdown="1">

![A low-poly fox seen from the front while it walks, above a Pause button](../assets/images/recipes/animated-model.webp){ width=640 height=825 }

The fox plays its walk clip until you tap Pause.
{ .sv-shot-cap }

</div>
</div>

## Android (Kotlin + Jetpack Compose)

From 4.88, keep `animationName = "Walk"` and change `animationSpeed` to pause and resume. The button becomes available when the model loads.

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
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun AnimatedModelViewer() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    // Fox: PixelMannen, tomkranis, AsoboStudio and scurest (CC BY 4.0).
    val model = rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/Fox.glb")
    var isPlaying by remember(model) { mutableStateOf(true) }

    Box(modifier = Modifier.fillMaxSize()) {
        SceneView(modifier = Modifier.fillMaxSize(), engine = engine, modelLoader = modelLoader) {
            model?.let { instance ->
                ModelNode(
                    modelInstance = instance,
                    scaleToUnits = 1.0f,
                    animationName = "Walk",
                    animationSpeed = if (isPlaying) 1f else 0f,
                )
            }
        }
        Button(
            enabled = model != null,
            onClick = { isPlaying = !isPlaying },
            modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
        ) {
            Text(if (isPlaying) "Pause" else "Play")
        }
    }
}
```

## Key Points

- Use the hosted Fox model or download it into `src/main/assets/models/`.
- Change `animationName` to switch clips. Keep the name and set `animationSpeed` to `-1f` to play backward from the current pose.
- For a clip started with `node.playAnimation(clip)`, use `node.setAnimationSpeed(clip, 0f)` to pause and `node.setAnimationSpeed(clip, 1f)` to resume. Calling `playAnimation` again restarts the clip.
- Attribute [Fox](https://github.com/KhronosGroup/glTF-Sample-Assets/tree/main/Models/Fox) to PixelMannen (model), tomkranis (rigging and animation), AsoboStudio and scurest (glTF conversion), CC BY 4.0.

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/animated-model.md)
