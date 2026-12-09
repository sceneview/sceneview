---
title: Compose Multiplatform desktop viewer (Alpha)
description: Load a GLB in a Compose Multiplatform Android or desktop app using the published sceneview-compose viewer.
---

# Compose Multiplatform desktop viewer (Alpha)

`sceneview-compose` provides a `SceneViewer` composable for Android and desktop.
Desktop is **Alpha**, requires **JDK 21+**, and renders with Filament through
filament-kmp. Test on your target operating systems before adopting it.

## Add the viewer

In your Compose Multiplatform project's `commonMain` dependencies, with Maven Central
configured, add:

```kotlin
implementation("io.github.sceneview:sceneview-compose:{{ sceneview_version }}")
```

## Show a model

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.compose.ModelSource
import io.github.sceneview.compose.SceneViewer

@Composable
fun ModelScreen() {
    SceneViewer(
        model = ModelSource.Url("https://raw.githubusercontent.com/KhronosGroup/glTF-Sample-Assets/main/Models/ToyCar/glTF-Binary/ToyCar.glb"),
        modifier = Modifier.fillMaxSize(),
        onError = { error -> println("Model load failed: $error") },
    )
}
```

The example model is the Khronos Toy Car (CC0). Use your own HTTPS GLB URL. Keep `onError` so a failed load can be distinguished from
one still loading; replace the log with your app's error UI. Orbit, zoom, lighting,
environments and model tap detection are part of the viewer subset.

On desktop, package a multi-file `.gltf` with its buffers and images alongside it
in the JAR. The viewer resolves relative URIs in `buffers` and `images` and
preserves metadata URIs. For an external image, the data URI uses the lowercase
base type from `mimeType` and drops any parameters. If the base type is missing
or invalid, the viewer checks the file signature, then the filename extension.
A PNG named `.webp` therefore loads as PNG when the model omits `mimeType`.

Use self-contained models for GLB, `ModelSource.Bytes` and `ModelSource.Url`.
A texture available only as WebP does not render on desktop. Include a PNG or
JPEG source for that texture.

Desktop allows up to 64 concurrent model downloads. Set the JVM property
`kotlinx.coroutines.io.parallelism` to a lower value to reduce that limit.

## Run the sample

The [desktop sample](https://github.com/sceneview/sceneview/tree/main/samples/desktop-demo)
includes a complete Compose Desktop host. To run it from a source checkout:

```bash
git clone https://github.com/sceneview/sceneview.git
cd sceneview
./gradlew :samples:desktop-demo:run
```

The sample build uses project dependencies because it develops the SDK itself; your
app uses the published dependency above.

## Scope

This viewer has no AR, custom materials, post-processing or full Android node catalogue.
Use [the Android SDK](quickstart.md) for those Android features and
[AR Compose](codelabs/codelab-ar-compose.md) for ARCore.
The retained iOS host depends on the [end-of-life Apple SDK](end-of-life.md).
