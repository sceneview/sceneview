---
title: Blender → SceneView asset pipeline
description: Export a GLB from Blender and load it on Android, web or desktop.
---

# Blender → SceneView asset pipeline

Export one GLB from Blender for Android, web and the Compose Multiplatform desktop viewer.
Android is Stable; web and desktop are Alpha.

## Step 1 — Export from Blender

Choose **File → Export → glTF 2.0**, then **glTF Binary (.glb)** to keep textures in one file.
Bake displacement into a normal map before export. Check material colours, scale and animations in the exported model.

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
        modelLoader = modelLoader,
        cameraManipulator = rememberCameraManipulator()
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
