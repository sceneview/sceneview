---
title: Android Quickstart — SceneView 3D & AR SDK
description: "Show a 3D model in a new Android project: one dependency line and one Kotlin file. Orbit, zoom and light work by default. Jetpack Compose, Filament and ARCore."
---

# Quickstart

A 3D model you can turn with a finger, in a new Android project: one dependency line and one file.
CI repeats these steps on Google's current project template, with **SceneView 4.83.1**.

## Step 1: Create a new project

In Android Studio, choose **New Project**, then **Empty Activity** (the Compose one), and keep a
minimum SDK of **API 24** or higher.

Or from a terminal, with the [Android CLI](https://developer.android.com/tools/agents/android-cli):

```bash
android create --name=My3D --output=My3D empty-activity
```

Adding SceneView to an existing app? Check the [requirements](#requirements) first:
`compileSdk` 37 and Kotlin 2.3 or newer.

## Step 2: Add the dependency

In `app/build.gradle.kts`, add one line, then sync:

```kotlin
dependencies {
    implementation("io.github.sceneview:sceneview:4.83.1")
}
```

For AR, use `arsceneview` instead. It includes the 3D library:

```kotlin
dependencies {
    implementation("io.github.sceneview:arsceneview:4.83.1")
}
```

If the build then asks for `compileSdk` 37, your project comes from an older template: see the
[requirements](#requirements).

## Step 3: Add a 3D model

Open `MainActivity.kt`, keep its first line (`package …`) and replace the rest:

```kotlin
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.rememberModelInstance

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { ModelScreen() }
    }
}

@Composable
fun ModelScreen() {
    SceneView(modifier = Modifier.fillMaxSize()) {
        rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/ToyCar.glb")?.let {
            ModelNode(modelInstance = it, scaleToUnits = 1f)
        }
    }
}
```

- `SceneView { }` is the 3D view. Its scope provides `modelLoader` and the node composables, so
  `ModelNode` needs no import.
- `rememberModelInstance` loads the file and returns `null` until it is ready: keep the `?.let`,
  never `!!`.
- `scaleToUnits = 1f` makes the longest side of the model 1 meter.

## Step 4: Run it

Click **Run**. The model is the Khronos Toy Car (CC0, 2 MB), downloaded on first launch. Drag to
orbit, pinch to zoom, and use two fingers to pan.

![Two captures of the app: the Toy Car seen from the front on a black background, then turned a quarter with a finger](/assets/docs/quickstart-toy-car.webp){ width="720" height="360" }

*This page's code, running on an Android 13 emulator: at launch, then after a drag.*

An emulator with OpenGL ES 3.0 works too. For AR, use a phone that supports ARCore.

---

## Put the model in your app

The scene is black by default, with the model front-on. From 4.84, one argument places it in your
screen (`import io.github.sceneview.SceneStage`):

```kotlin
SceneView(
    modifier = Modifier.fillMaxSize(),
    stage = SceneStage.Studio
) {
    rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/ToyCar.glb")?.let {
        ModelNode(modelInstance = it, scaleToUnits = 1f)
    }
}
```

![Two captures: the Toy Car seen from three-quarters above, on a light screen then on a dark one, with a faint shadow under it](/assets/docs/quickstart-stage.webp){ width="720" height="360" }

*The same scene with `SceneStage.Studio`, on an Android emulator: over a light screen, then over a dark one.*

Nothing is drawn behind the model, so your background shows; a soft shadow grounds it and follows
it when it turns or moves; and the camera starts three-quarters above it, with margins sized to
the view. A scene that passes its own `environment`, lights or camera is not staged: it renders
what you set.

The shadow is tuned to the system theme. If your app forces a dark or a light screen, say it:
`stage = SceneStage(darkBackground = true)`.

For a photographic background and richer light, load an [HDR environment](recipes/environment-lighting.md).

## Use your own model

Save a `.glb` file as `app/src/main/assets/models/my_model.glb` and pass its path:

```kotlin
SceneView {
    rememberModelInstance(modelLoader, "models/my_model.glb")?.let {
        ModelNode(modelInstance = it, scaleToUnits = 1f, autoAnimate = true)
    }
}
```

`autoAnimate = true` plays the animations of the file. `.gltf`, `.stl` and `.3mf` files load too, and
so does any `https://` address. You can check a file in the [browser viewer](/view.html) first.

## Loading state and errors

`rememberModelInstance` returns `null` while loading or after a failure; use
`rememberModelLoadState` to tell them apart. Keep the scene visible and overlay its status.
Incrementing `retry` changes the composition `key` and starts a fresh load of the same path;
recomposition alone does not retry.

For an optional loading and retry overlay, call this composable from `setContent`:

```kotlin
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.github.sceneview.ModelLoadState
import io.github.sceneview.SceneView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberModelLoadState

@Composable
fun ModelScreenWithLoading() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    var retry by remember { mutableIntStateOf(0) }
    val state = key(retry) { rememberModelLoadState(modelLoader, "https://sceneview.dev/models/platforms/ToyCar.glb") }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        SceneView(modifier = Modifier.fillMaxSize(), engine = engine, modelLoader = modelLoader) {
            if (state is ModelLoadState.Ready) {
                ModelNode(modelInstance = state.instance, scaleToUnits = 1f, autoAnimate = true)
            }
        }
        when (state) {
            is ModelLoadState.Loading -> CircularProgressIndicator()
            is ModelLoadState.Failed -> Button(onClick = { retry++ }) { Text("Load failed. Retry") }
            is ModelLoadState.Ready -> Unit
        }
    }
}
```

## Share the engine and the loaders

`SceneView` creates its own Filament engine and loaders. Create them yourself when two scenes share
them, or when code outside the scene needs them:

```kotlin
val engine = rememberEngine()
val modelLoader = rememberModelLoader(engine)
val environmentLoader = rememberEnvironmentLoader(engine)

SceneView(
    modifier = Modifier.fillMaxSize(),
    engine = engine,
    modelLoader = modelLoader,
    environmentLoader = environmentLoader
) {
    rememberModelInstance(modelLoader, "models/my_model.glb")?.let {
        ModelNode(modelInstance = it, scaleToUnits = 1f)
    }
}
```

The camera orbits, pans and zooms by default. Pass `rememberCameraManipulator(…)` as
`cameraManipulator` to tune it, or `null` to turn the gestures off.

---

## Requirements

A project created today with the current template meets them all.

| Setting | Minimum | Good to know |
|---|---|---|
| `compileSdk` | **37** | Required by Filament 1.76 and newer. |
| `minSdk` | **24** | |
| Kotlin | **2.3** | Required by Filament. Tested with 2.3.20. |
| Android Gradle Plugin | **9.0.1** | Tested with 9.0.1 and 9.4.1. With 9.0.1, Gradle only warns that `compileSdk` 37 is newer than the plugin. |
| Java and Kotlin target | **11** | Tested with 11, 17 and 21. Calling Filament's own inline math functions needs 21. |
| JDK that runs Gradle | **21** | The one bundled with Android Studio. |
| Compose BOM | the one of your project | Tested with 2026.03.01 and 2026.09.00. |

These versions build on CI every week, in a stand-alone app on the published artifacts.

### An older project

On `compileSdk` 36 with AGP 8.9.1 and JVM target 21, use SceneView **4.34.0** with Kotlin 2.3 or
**4.18.0** with Kotlin 2.2. On Kotlin 2.1 or older, upgrade Kotlin first.
An existing app on 2.0.1 to 2.2.1 can [change the version to 2.3.5](upgrading-from-2-3.md#from-20-21-or-22) and keep its 2.x code.

New code uses the 4.x Compose API. Do not use 2.x or 3.x APIs such as
`Scene`, `ARScene`, `rememberNodes` and `childNodes`: AI assistants still suggest them.

### Set Kotlin yourself

AGP 9 has Kotlin built in. To choose its version, set the Kotlin plugin and the matching Compose
compiler in the root `build.gradle.kts`, following the
[AGP migration instructions](https://developer.android.com/build/releases/agp-9-0-0-release-notes#runtime-dependency-on-kotlin-gradle-plugin):

```kotlin
buildscript {
    repositories { google(); mavenCentral() }
    dependencies { classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.3.20") }
}
plugins {
    id("com.android.application") version "9.4.1" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.3.20" apply false
}
```

Then apply only the Android application and Compose compiler plugins in the app module, not
`org.jetbrains.kotlin.android`. The older setup also builds: `android.builtInKotlin=false` and
`android.newDsl=false`, with the Kotlin Android plugin applied.

### Which version is the latest?

[Maven Central](https://central.sonatype.com/artifact/io.github.sceneview/sceneview) and
[`maven-metadata.xml`](https://repo1.maven.org/maven2/io/github/sceneview/sceneview/maven-metadata.xml)
are up to date. The search.maven.org index is stale: it still shows an old 2.x release as the latest.

---

## Permissions and AR manifest

What the SDK adds to your merged manifest, and what an AR app declares.

### Permissions the SDK adds

The `sceneview` library declares `INTERNET` (to load models from a URL) and `VIBRATE` (for
haptic feedback); both merge into your app's manifest. They are normal permissions, granted at
install time with no prompt. An app that does not want one removes it with
`tools:node="remove"`:

```xml
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:tools="http://schemas.android.com/tools">
    <uses-permission android:name="android.permission.VIBRATE" tools:node="remove" />
</manifest>
```

`arsceneview` also declares `CAMERA`, so an AR app does not need to declare it again.

### AR manifest

`arsceneview` declares `com.google.ar.core` as `optional` in its own manifest. It leaves the
camera features to the app.

- **AR Optional** (the app also works without AR): declare the AR camera and the camera as
  optional features. Without them, the `CAMERA` permission implies a required camera.

```xml
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <uses-feature android:name="android.hardware.camera.ar" android:required="false" />
    <uses-feature android:name="android.hardware.camera" android:required="false" />
</manifest>
```

- **AR Required** (the app cannot run without ARCore): override the library's value with
  `tools:replace`. Without it, the manifest merger fails.

```xml
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:tools="http://schemas.android.com/tools">
    <uses-feature android:name="android.hardware.camera.ar" android:required="true" />
    <application>
        <meta-data
            android:name="com.google.ar.core"
            android:value="required"
            tools:replace="android:value" />
    </application>
</manifest>
```

---

## Next steps

- **Try AR** — Place a model in the real world with [`AutoPlacementScene`](cheatsheet.md#automatic-placement-recommended).
- **Read a complete app** — The [starter sample](https://github.com/sceneview/sceneview/tree/main/samples/android-starter) is this page as a project. With an AI assistant, SceneView's [MCP server](https://github.com/sceneview/sceneview/tree/main/mcp#readme) writes one for you: `get_setup(type="3d")` or `get_setup(type="ar")`.
- **Explore a model in your browser** — Open the [Playground](/playground.html), choose a model and inspect the code for the displayed scene.
- **Try it on a device** — Install the [SceneView Android demo on Google Play](https://play.google.com/store/apps/details?id=io.github.sceneview.demo) to explore 3D and AR.
- **Add HDR lighting** — Download a `.hdr` environment map into `src/main/assets/environments/` and pass `rememberHDREnvironment(environmentLoader, "environments/sky_2k.hdr") ?: rememberEnvironment(environmentLoader)` to the `environment` parameter of `SceneView`.
- **Change Filament objects** — Materials, post-processing and the render loop: [Filament in Jetpack Compose](filament-jetpack-compose.md).
- **Need a custom 3D model?** — See the [Blender pipeline](recipes/blender-pipeline.md) for authoring a model in Blender and exporting `.glb` for SceneView.
- **Explore the samples** — The [samples page](samples.md) covers model animation, camera manipulation, cloud anchors, and more.
- **Browse the API** — Read [`llms.txt`](https://github.com/sceneview/sceneview/blob/main/llms.txt) — the reference written for AI assistants: every node, the loaders and the recipes.
- **Building for Apple platforms?** — The SwiftUI package is end of life. See [End of life](end-of-life.md) for RealityKit and Quick Look alternatives.
