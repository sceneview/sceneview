---
title: Android Quickstart — SceneView 3D & AR SDK
description: "Set up SceneView in your Android project in 10 minutes. Add a 3D model viewer with orbit camera, HDR lighting, and gesture controls using Jetpack Compose."
---

# Quickstart

In about 10 minutes, you can build a 3D model viewer with **SceneView 4.82.1**.
Drag to orbit the model, pinch to zoom and use two fingers to pan.

```kotlin
// app/build.gradle.kts
dependencies {
    implementation("io.github.sceneview:sceneview:4.82.1") // 3D
    // For AR, use this instead. It includes 3D.
    // implementation("io.github.sceneview:arsceneview:4.82.1")
    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
}
```

```kotlin
import androidx.compose.runtime.Composable
import io.github.sceneview.SceneView
import io.github.sceneview.rememberModelInstance

@Composable
fun ModelScreen() {
    SceneView {
        rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/ToyCar.glb")?.let { instance ->
            ModelNode(modelInstance = instance, scaleToUnits = 1.0f, autoAnimate = true)
        }
    }
}
```

Inside `SceneView`, the scope provides `modelLoader` and the `ModelNode` composable.
No node import is needed. `io.github.sceneview.node.ModelNode` is the underlying class.

Use the 4.x Compose API for new code. Do not use 2.x or 3.x APIs such as
`Scene`, `ARScene`, `rememberNodes` and `childNodes`.

Check the requirements below, then follow Steps 1 to 5. This screen loads the
hosted Toy Car; Step 3 puts it in your app. Step 4 creates the engine and loaders explicitly so the screen can share them.

![The Khronos Toy Car rendered by SceneView](/assets/home/vp-car.webp){ width="480" height="240" }

*The Toy Car from Step 3, rendered by Filament, the engine behind SceneView (captured from the browser preview).*

---

## Prerequisites

- An Android Studio release that supports **Android Gradle Plugin 9.4** and **JDK 21**
- An Android device or emulator running **API 24+** with OpenGL ES 3.0
- Basic familiarity with Kotlin and Jetpack Compose

## Requirements

The Gradle example below targets JVM 21. Starting with SceneView 4.80.0, you can
also target JVM 11. The Android libraries declare `minCompileSdk` 35 and emit
Kotlin 2.2 metadata, but Filament still sets higher requirements for your app.

| Setting | Value | Why |
|---|---|---|
| `compileSdk` | **37** | Filament 1.76+ requires 37. |
| `minSdk` | **24** or higher | The SDK's own `minSdk`. |
| Android Gradle Plugin | **9.4.1** | Tested by `consumer-floor.yml` with `compileSdk` 37. |
| Kotlin | **2.3** or newer | Filament requires Kotlin 2.3+. CI uses 2.3.20. |
| App JVM target (Java and Kotlin) | **11** or **21** | CI builds `rememberNode` and `Position` arithmetic at both targets. |
| Gradle | **9.9.2** | Consumer-floor CI uses this version with AGP 9.4.1. |
| Compose BOM | **2026.09.00** | With activity-compose 1.13.0 in the consumer-floor project. |
| Gradle JDK | **21** | CI runs Gradle on JDK 21 for both app targets. |
| Filament inline math | **JVM target 21** | These functions contain JVM 21 bytecode. Set both app targets to 21 if you call them. |

**Older toolchain?** On compileSdk 36 with AGP 8.9.1 and JVM target 21, use
SceneView **4.34.0** for Kotlin 2.3 or **4.18.0** for Kotlin 2.2.
On Kotlin 2.1 or older, upgrade Kotlin first. Avoid SceneView 2.x for new code. Its API differs and
versions through 2.2.1 lack 16 KB page alignment.
An existing app on 2.0.1 to 2.2.1 can [change the version to 2.3.5](upgrading-from-2-3.md#from-20-21-or-22) and keep its 2.x code.

AGP 9 enables built-in Kotlin. In the root `build.gradle.kts`, set the KGP dependency
and matching Compose compiler plugin, following the [AGP migration instructions](https://developer.android.com/build/releases/agp-9-0-0-release-notes#runtime-dependency-on-kotlin-gradle-plugin).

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

With built-in Kotlin, apply only the Android application and Compose compiler plugins
in the app module. Do not apply `org.jetbrains.kotlin.android`. CI builds this
configuration, and also the legacy one: both `android.builtInKotlin=false` and
`android.newDsl=false`, with the Kotlin Android plugin applied.

For a complete project including settings, dependencies, launcher and manifest,
call MCP `get_setup(type="3d")`, or `get_setup(type="ar")` for a 3D viewer with an
AR Optional screen.

In the app module's `build.gradle.kts`, use the settings below. For target 11,
replace both `VERSION_21` values with `VERSION_11` and `JVM_21` with `JVM_11`.

```kotlin
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

android {
    compileSdk = 37

    defaultConfig {
        minSdk = 24
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_21)
    }
}
```

## Step 1: Create a new project

1. Open Android Studio and select **New Project**.
2. Choose the **Empty Activity** template (the one that generates a `ComponentActivity` with `setContent`).
3. Set the minimum SDK to **API 24**.
4. Finish the wizard and let Gradle sync.
5. Set `compileSdk = 37` and match the Java and Kotlin targets as shown in [Requirements](#requirements).

You should have a working Compose app that displays "Hello Android" or similar.

---

## Step 2: Add the dependency

Open your **app-level** `build.gradle.kts` and add SceneView:

```kotlin
dependencies {
    implementation("io.github.sceneview:sceneview:4.82.1")
}
```

Sync Gradle.

To check for a newer release, look at [Maven Central](https://central.sonatype.com/artifact/io.github.sceneview/sceneview) or [`maven-metadata.xml`](https://repo1.maven.org/maven2/io/github/sceneview/sceneview/maven-metadata.xml).
The search.maven.org index is stale: it still shows an old 2.x release as the latest.

---

## Step 3: Add a 3D model

You need a glTF/GLB file in the assets folder. The **Toy Car** from the Khronos glTF Sample Assets (CC0) is a good first model.

1. Create the directory `app/src/main/assets/models/`.
2. Download the model:
    - [ToyCar.glb](https://raw.githubusercontent.com/KhronosGroup/glTF-Sample-Assets/main/Models/ToyCar/glTF-Binary/ToyCar.glb)
3. Save it as `app/src/main/assets/models/toy_car.glb`.

You can also load the hosted file directly with `rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/ToyCar.glb")`. The library merges the INTERNET permission. MCP `search_models` can find other reachable files with their licenses and authors.

!!! tip
    Any `.glb` or `.gltf` file works. If you have your own model, drop it in the same folder and update the path in the next step.

---

## Step 4: Write the SceneView composable

Replace the contents of `MainActivity.kt` with the following:

```kotlin
package com.example.my3dapp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val engine = rememberEngine()
            val modelLoader = rememberModelLoader(engine)
            val environmentLoader = rememberEnvironmentLoader(engine)

            SceneView(
                modifier = Modifier.fillMaxSize(),
                engine = engine,
                modelLoader = modelLoader,
                environmentLoader = environmentLoader
            ) {
                rememberModelInstance(modelLoader, "models/toy_car.glb")
                    ?.let { instance ->
                        ModelNode(
                            modelInstance = instance,
                            scaleToUnits = 1.0f,
                            autoAnimate = true,
                        )
                    }
            }
        }
    }
}
```

That is the entire app. Here is what each piece does:

| Call | Purpose |
|---|---|
| `rememberEngine()` | Creates the Filament rendering engine (one per screen) |
| `rememberModelLoader(engine)` | Loads glTF/GLB models from assets |
| `rememberEnvironmentLoader(engine)` | Loads HDR environment maps for lighting |
| `cameraManipulator` | Optional: `SceneView` orbits, pans and zooms by default; pass `rememberCameraManipulator(…)` to tune it, `null` to turn gestures off |
| `SceneView { }` | The 3D viewport composable — nodes go inside the trailing lambda |
| `rememberModelInstance(...)` | Asynchronously loads a model; returns `null` until ready or after a failure |
| `ModelNode(...)` | Places the loaded model in the scene |

!!! warning "Always handle the null case"
    `rememberModelInstance` returns `null` while loading or after a failure. The `?.let` pattern shown above is the idiomatic way to handle this. Do not force-unwrap with `!!`.

### Loading state and errors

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
    val state = key(retry) { rememberModelLoadState(modelLoader, "models/toy_car.glb") }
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

---

## Step 5: Run it

1. Click **Run** (or press `Shift+F10`).
2. After a brief loading moment, you will see the Toy Car rendered in your viewport.
3. **Drag** to orbit around the model, **pinch** to zoom, and **two-finger drag** to pan.

That is a complete physically-based 3D viewer in one short file.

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

- **Explore a model in your browser** — Open the [Playground](/playground.html), choose a model and inspect the code for the displayed scene.
- **Try it on a device** — Install the [SceneView Android demo on Google Play](https://play.google.com/store/apps/details?id=io.github.sceneview.demo) to explore 3D and AR.

- **Add HDR lighting** — Download a `.hdr` environment map into `src/main/assets/environments/` and pass `rememberHDREnvironment(environmentLoader, "environments/sky_2k.hdr") ?: rememberEnvironment(environmentLoader)` to the `environment` parameter of `SceneView`.
- **Change Filament objects** — Materials, post-processing and the render loop: [Filament in Jetpack Compose](filament-jetpack-compose.md).
- **Try AR** — Place a model in the real world with [`AutoPlacementScene`](cheatsheet.md#automatic-placement-recommended).
- **Need a custom 3D model?** — See the [Blender pipeline](recipes/blender-pipeline.md) for authoring a model in Blender and exporting `.glb` for SceneView.
- **Explore the samples** — The [samples page](samples.md) covers model animation, camera manipulation, cloud anchors, and more.
- **Browse the API** — Read [`llms.txt`](https://github.com/sceneview/sceneview/blob/main/llms.txt) — the reference written for AI assistants: every node, the loaders and the recipes.
- **Building for Apple platforms?** — The SwiftUI package is end of life. See [End of life](end-of-life.md) for RealityKit and Quick Look alternatives.
