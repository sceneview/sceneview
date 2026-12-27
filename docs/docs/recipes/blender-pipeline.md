---
title: Blender → SceneView asset pipeline
description: Export a GLB from Blender and load it on Android, Android TV, web or desktop.
---

# Blender → SceneView asset pipeline

Export one GLB from Blender for Android, Android TV, web and the Compose Multiplatform desktop viewer.
Android is Stable; Android TV, web and desktop are Alpha.

## Step 1 — Export from Blender

<div class="sv-diagram-box">
<svg class="sv-diagram" viewBox="0 0 720 240" role="img" aria-label="Blender to SceneView GLB export pipeline: apply transforms, bake Principled BSDF, export binary glTF 2.0" xmlns="http://www.w3.org/2000/svg"><rect x="18" y="34" width="204" height="172" rx="10" fill="var(--surface)" stroke="var(--hairline)" stroke-width="1.2"/><text x="120" y="60" text-anchor="middle" fill="var(--brand-sceneview-text)" font-size="10.5" font-weight="700" letter-spacing="0.06em">1. BLENDER PREP</text><text x="120" y="92" text-anchor="middle" fill="var(--text)" font-size="13" font-weight="600">1 unit = 1 meter</text><text x="120" y="118" text-anchor="middle" fill="var(--text-dim)" font-size="11.5">Ctrl+A Apply Scale/Rot</text><text x="120" y="140" text-anchor="middle" fill="var(--text-dim)" font-size="11.5">Principled BSDF materials</text><text x="120" y="162" text-anchor="middle" fill="var(--text-dim)" font-size="11.5">Pivot at bottom center (y=0)</text><line x1="222" y1="120" x2="258" y2="120" stroke="var(--brand-sceneview-text)" stroke-width="1.6"/><polygon points="258,120 251.8,123.2 251.8,116.8" fill="var(--brand-sceneview-text)"/><rect x="264" y="34" width="204" height="172" rx="10" fill="var(--surface-raised)" stroke="var(--brand-sceneview-text)" stroke-width="1.4"/><text x="366" y="60" text-anchor="middle" fill="var(--brand-sceneview-text)" font-size="10.5" font-weight="700" letter-spacing="0.06em">2. EXPORT .GLB</text><text x="366" y="92" text-anchor="middle" class="sv-svg-mono" fill="var(--text-dim)" font-size="10.5">glTF 2.0 Binary (.glb)</text><text x="366" y="118" text-anchor="middle" fill="var(--text-dim)" font-size="11.5">+Y Up enabled</text><text x="366" y="140" text-anchor="middle" fill="var(--text-dim)" font-size="11.5">Embedded PBR textures</text><text x="366" y="162" text-anchor="middle" fill="var(--text-dim)" font-size="11.5">Optional Draco compression</text><line x1="468" y1="120" x2="504" y2="120" stroke="var(--brand-sceneview-text)" stroke-width="1.6"/><polygon points="504,120 497.8,123.2 497.8,116.8" fill="var(--brand-sceneview-text)"/><rect x="510" y="34" width="192" height="172" rx="10" fill="var(--surface)" stroke="var(--hairline)" stroke-width="1.2"/><text x="606" y="60" text-anchor="middle" fill="var(--brand-sceneview-text)" font-size="10.5" font-weight="700" letter-spacing="0.06em">3. SCENEVIEW</text><text x="606" y="92" text-anchor="middle" fill="var(--text)" font-size="13" font-weight="600">Same asset across</text><text x="606" y="118" text-anchor="middle" class="sv-svg-mono" fill="var(--text-dim)" font-size="10.5">assets/models/item.glb</text><text x="606" y="142" text-anchor="middle" fill="var(--text-dim)" font-size="11.5">Renders identically in</text><text x="606" y="162" text-anchor="middle" fill="var(--text-dim)" font-size="11.5">Android, Compose &amp; Web</text></svg>
<p class="sv-shot-cap">Blender glTF 2.0 binary (.glb) export workflow preserving meter scale, +Y up, and baked Principled BSDF materials.</p>
</div>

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
