---
title: Blender → SceneView asset pipeline
description: Export a GLB from Blender and load it on Android, Android TV, web or desktop.
---

# Blender → SceneView asset pipeline

Export one GLB from Blender for Android, Android TV, web and the Compose Multiplatform desktop viewer.
Android is Stable; Android TV, web and desktop are Alpha.

## Step 1 — Export from Blender

![Blender exports one glTF Binary file, which loads on Android (Stable) and on Android TV, web and desktop (Alpha)](../assets/images/recipes/diagram-blender-pipeline-light.svg){ .sv-theme-light width=460 height=255 loading=lazy }![Blender exports one glTF Binary file, which loads on Android (Stable) and on Android TV, web and desktop (Alpha)](../assets/images/recipes/diagram-blender-pipeline-dark.svg){ .sv-theme-dark width=460 height=255 loading=lazy }
{ .sv-diagram }

Choose **File → Export → glTF 2.0**, then **glTF Binary (.glb)** to keep textures in one file.
Bake displacement into a normal map before export. Check material colors, scale and animations in the exported model.

## Step 2 — Load on Android

Copy the file to `src/main/assets/models/car.glb` and load it in a composable:

```kotlin
@Composable
fun CarViewer() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val model = rememberModelInstance(modelLoader, "models/car.glb")

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader
    ) {
        model?.let {
            ModelNode(modelInstance = it, scaleToUnits = 1.0f)
        }
    }
}
```

Filament JNI calls must run on the main thread. `rememberModelInstance` handles loading and lifecycle for you.

## Web and desktop

The same GLB works in the [Web quickstart](../quickstart-web.md) and the
[Compose Multiplatform viewer](../compose-multiplatform.md).

## See also

- [Model formats](../formats.md)
- [Load a model from a URL](../recipes.md#load-a-model-from-a-url)
- [Free 3D models](../free-3d-models.md)
