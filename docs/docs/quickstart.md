---
title: Android Quickstart — SceneView 3D & AR SDK
description: "Put a 3D or AR chair in your Jetpack Compose screen or existing XML Fragment before tonight. One dependency line, Filament PBR rendering, touch gestures, and ARCore placement."
---

# Quickstart

Show a **3D chair** (`SheenChair.glb`) or your own `.glb` model in an Android screen — in a new Jetpack Compose project or an existing XML layout via `ComposeView` — in minutes. Drag to orbit, pinch to zoom, and switch to AR placement whenever you want the floor under it. CI repeats these steps on Google's current project template, with **SceneView 4.85.0**.

<div class="sv-chip-row">
  <span class="sv-chip">Android Stable</span>
  <span class="sv-chip">Compose &amp; Views</span>
  <span class="sv-chip">Filament PBR</span>
  <span class="sv-chip">Apache-2.0</span>
</div>

<div class="sv-doc-hero" markdown="1">
<div class="sv-doc-hero__media" markdown="1">

![Orange upholstered armchair rendered on Android with SceneView in Studio dark theme](assets/images/guides/chair-studio-dark.webp){ .sv-theme-dark width="860" height="484" }
![Orange upholstered armchair rendered on Android with SceneView in Studio light theme](assets/images/guides/chair-studio-light.webp){ .sv-theme-light width="860" height="484" }

<p class="sv-shot-cap">On Android with SceneView (<code>stage = SceneStage.Studio</code>): your screen shows behind the chair, with a soft shadow under it.</p>

</div>
<div class="sv-doc-hero__panel" markdown="1">

<div class="sv-stat-card" markdown="1">
<span class="sv-stat-card__kicker">1 · 3D viewer in Compose or XML</span>
<p class="sv-stat-card__title">Module <code>sceneview</code></p>
<p>Orbit, pinch-zoom, pan, and studio shadow over your UI (via <code>SceneView</code> or <code>ComposeView</code>).</p>
</div>

<div class="sv-stat-card" markdown="1">
<span class="sv-stat-card__kicker">2 · Add AR room placement</span>
<p class="sv-stat-card__title">Module <code>arsceneview</code></p>
<p>Includes 3D plus ARCore tracking and <code>AutoPlacementScene</code> to place the chair at real size.</p>
</div>

<div class="sv-action-row">
  <a class="md-button md-button--primary" href="#step-2-show-the-chair-in-your-app">Copy Compose code</a>
  <a class="md-button" href="#ar-chair">AR placement</a>
</div>

</div>
</div>

---

## Step 1: Add the dependency

Open **`app/build.gradle.kts`** in your existing Android project (or create a fresh **Empty Activity (Compose)** project, `minSdk` 24+) and add one line, then click **Sync Now**:

```kotlin
dependencies {
    implementation("io.github.sceneview:sceneview:4.85.0")
}
```

For AR (`AutoPlacementScene` and `ARSceneView`), use `arsceneview` instead — it includes the 3D library:

```kotlin
dependencies {
    implementation("io.github.sceneview:arsceneview:4.85.0")
}
```

If the build asks for `compileSdk` 37 or Kotlin 2.3+, see the [requirements](#requirements) below.

<details markdown="1">
<summary>Starting a brand-new project from Android Studio or terminal?</summary>

Choose **New Project → Empty Activity** (Compose) with minimum SDK **API 24**, or run from the [Android CLI](https://developer.android.com/tools/agents/android-cli):

```bash
android create --name=My3D --output=My3D empty-activity
```

</details>

---

## Step 2: Show the chair in your app

Open `MainActivity.kt`, keep its first line (`package …`), and replace the rest:

```kotlin
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneStage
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
    SceneView(modifier = Modifier.fillMaxSize(), stage = SceneStage.Studio) {
        rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/SheenChair.glb")?.let {
            ModelNode(modelInstance = it, scaleToUnits = 1f)
        }
    }
}
```

- **`SceneView { }`** manages the Filament surface and lifecycle automatically; its scope supplies `modelLoader` and node composables such as `ModelNode`.
- **`stage = SceneStage.Studio`** shows [your screen behind the model](#stage) and adds a soft contact shadow.
- **`rememberModelInstance`** returns `null` while loading asynchronously: always keep `?.let`, never `!!`.
- **`scaleToUnits = 1f`** normalizes the chair's longest side to 1 meter.

### Already in an XML layout or Fragment? (`ComposeView`)

Do not rewrite your Fragment or XML screen to Compose first. Drop a `ComposeView` right inside your existing layout:

```xml
<!-- res/layout/fragment_product.xml -->
<androidx.compose.ui.platform.ComposeView
    android:id="@+id/chair_canvas"
    android:layout_width="match_parent"
    android:layout_height="360dp" />
```

Then mount the chair inside your Activity or Fragment (`composeView = findViewById(R.id.chair_canvas)`):

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.rememberModelInstance

fun bindChairCanvas(chairCanvas: ComposeView) {
    chairCanvas.setContent {
        SceneView(modifier = Modifier.fillMaxSize(), stage = SceneStage.Studio) {
            rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/SheenChair.glb")?.let {
                ModelNode(modelInstance = it, scaleToUnits = 1f)
            }
        }
    }
}
```

### Put the chair on the floor in AR (`AutoPlacementScene`) { #ar-chair }

With `arsceneview` from Step 1, switch `SceneView` to `AutoPlacementScene`. SceneView guides the user to scan a floor, handles camera permission + ARCore checks, places the chair at real-world dimensions, and wires drag, twist, and pinch gestures:

<div class="sv-split" markdown="1">
<div markdown="1">

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.ar.AutoPlacementModel
import io.github.sceneview.ar.AutoPlacementScene
import io.github.sceneview.ar.PlacementSize
import io.github.sceneview.ar.rememberAutoPlacementState
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun ChairARScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val chair = rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/SheenChair.glb")
    val state = rememberAutoPlacementState()

    AutoPlacementScene(
        assetReady = chair != null,
        modifier = Modifier.fillMaxSize(),
        state = state,
        engine = engine,
        modelLoader = modelLoader,
    ) { placement ->
        chair?.let {
            AutoPlacementModel(placement, state, it, size = PlacementSize.RealWorld)
        }
    }
}
```

</div>
<div class="sv-shot-box sv-shot-box--portrait" markdown="1">

![Armchair placed on a real room tiled floor in Android AR with SceneView](assets/images/guides/chair-ar-floor.webp){ width="600" height="820" loading="lazy" }

<p class="sv-shot-cap">Chair placed at real-world scale in AR from the SceneView Android demo app.</p>

</div>
</div>

---

## Step 3: Run and customize

Hit **Run** on a physical device or an emulator with OpenGL ES 3.0. On first launch, the sample downloads the Khronos **SheenChair** (CC-BY, ~4 MB — hosted cleanly for prototyping; bundle your own asset before release). Drag with one finger to orbit, pinch to zoom, and drag with two fingers to pan.

### Your screen behind the model { #stage }

`stage = SceneStage.Studio` (from **4.84**) puts the chair straight over your Compose or XML background with no black box:

- Without `stage`, the scene is an opaque black view with the model front-on.
- **Contact shadow**: a soft procedural shadow grounds the chair and moves with it.
- **Forced theme override**: shadow intensity tracks the system theme automatically; if your Activity forces dark or light mode regardless of OS setting, pass `stage = SceneStage(darkBackground = true)`.
- **Custom lighting / camera**: from 4.88, your own light, `environment` or `cameraNode` replaces that part of the stage and keeps your screen and the shadow. Before, they turned the stage off. For custom HDRI lighting, see the [environment lighting recipe](recipes/environment-lighting.md).

### Fit the model in the available space

From 4.88 on Android, `SceneView { ModelNode(instance) }` starts the default orbit with the
model in view, even when the file uses centimetres. Keep the camera and `autoCenterContent`
at their defaults. For this front view, put a single model in the scene and omit
`scaleToUnits` and `scale`. Adding a floor or a second model keeps the old camera distance.
Studio frames the whole scene from three quarters. Once you start dragging or zooming, you
control the camera. Switching models keeps your viewing angle.

An orbit leaves room for a horizontal turn, including sampled animation poses. A long object
seen end-on can therefore start smaller. To fill the opening view, use
`SceneView(framingPadding = 0f) { ModelNode(instance) }`. Turning the camera can then crop
the object. Use a negative value such as
`-0.1f` for an intentional close-up that can crop the edges. A panel covering the view
belongs in `contentPadding`.

### Recenter the camera

From 4.86, call `camera.recenter()` to return to the starting angle. Studio measures the
current content and available space again. The camera glides back while the model keeps
playing its animation. Pressing the button again leaves the glide in progress. Dragging or
pinching takes control immediately, even with a finger that was already down.

```kotlin
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberSceneCameraState

@Composable
fun ChairWithRecenter() {
    val camera = rememberSceneCameraState()
    Box(Modifier.fillMaxSize()) {
        SceneView(modifier = Modifier.fillMaxSize(), stage = SceneStage.Studio, cameraState = camera) {
            rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/SheenChair.glb")?.let {
                ModelNode(modelInstance = it, scaleToUnits = 1f)
            }
        }
        Button(onClick = camera::recenter, modifier = Modifier.align(Alignment.BottomCenter)) {
            Text("Recenter")
        }
    }
}
```

For a double tap, import `io.github.sceneview.rememberOnGestureListener` and pass
`onGestureListener = rememberOnGestureListener(onDoubleTap = { _, _ -> camera.recenter() })`
to the same `SceneView`. With `rememberCameraManipulator(…)`, the same call returns to the
orbit's configured eye and target.

Use one state per `SceneView`. If two views share a state, SceneView warns and the most
recently attached view receives requests. When either view leaves, the other stays connected.
Call `recenter()` on the main thread while the view is on screen. If the state is detached,
`cameraManipulator = null` or the camera cannot return home, Logcat gives a hint once under
`SceneView`. A custom `CameraGestureDetector.CameraManipulator` can override
`fun recenter(): Boolean` and return `true` when it handles the request, even if already home.

### Use your own model

Save a `.glb` file as `app/src/main/assets/models/my_model.glb` and pass its path:

```kotlin
SceneView(modifier = Modifier.fillMaxSize(), stage = SceneStage.Studio) {
    rememberModelInstance(modelLoader, "models/my_model.glb")?.let {
        ModelNode(modelInstance = it, scaleToUnits = 1f, autoAnimate = true)
    }
}
```

`autoAnimate = true` plays the animations of the file. `.gltf`, `.stl`, `.3mf`, `.obj`, and `.ply` files load too, and so does any `https://` address. You can check a file in the [browser viewer](/view.html) first.

### Loading state and errors

`rememberModelInstance` returns `null` while loading or after a failure; use `rememberModelLoadState` to tell them apart. Keep the scene visible and overlay its status. Incrementing `retry` changes the composition `key` and starts a fresh load of the same path; recomposition alone does not retry. Call `ModelScreenWithLoading()` from `setContent`:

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
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberModelLoadState

@Composable
fun ModelScreenWithLoading() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    var retry by remember { mutableIntStateOf(0) }
    val state = key(retry) {
        rememberModelLoadState(modelLoader, "https://sceneview.dev/models/platforms/SheenChair.glb")
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        SceneView(modifier = Modifier.fillMaxSize(), engine = engine, modelLoader = modelLoader, stage = SceneStage.Studio) {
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

### Share the engine and the loaders

Each `SceneView` creates its own Filament `Engine` by default. Hoist `rememberEngine()`, `rememberModelLoader(engine)`, and `rememberEnvironmentLoader(engine)` when sharing loaders across tabs, RecyclerView items, or product variants:

```kotlin
val engine = rememberEngine()
val modelLoader = rememberModelLoader(engine)
val environmentLoader = rememberEnvironmentLoader(engine)

SceneView(
    modifier = Modifier.fillMaxSize(),
    engine = engine,
    modelLoader = modelLoader,
    environmentLoader = environmentLoader,
) {
    rememberModelInstance(modelLoader, "models/my_model.glb")?.let {
        ModelNode(modelInstance = it, scaleToUnits = 1f)
    }
}
```

Pass `rememberCameraManipulator(…)` as `cameraManipulator` to constrain zoom/orbit, or `null` for a non-interactive hero thumbnail.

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

AGP 9 has Kotlin built in. To pin its version explicitly, set the Kotlin plugin and matching Compose compiler in your root `build.gradle.kts` per the [AGP 9 migration notes](https://developer.android.com/build/releases/agp-9-0-0-release-notes#runtime-dependency-on-kotlin-gradle-plugin):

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

Apply only `com.android.application` and `org.jetbrains.kotlin.plugin.compose` in `:app`, not `org.jetbrains.kotlin.android` (unless opting out with `android.builtInKotlin=false` and `android.newDsl=false`).

### Which version is the latest?

[Maven Central](https://central.sonatype.com/artifact/io.github.sceneview/sceneview) and
[`maven-metadata.xml`](https://repo1.maven.org/maven2/io/github/sceneview/sceneview/maven-metadata.xml)
are always current. Avoid `search.maven.org`, whose stale index stops at 2.x.

---

## Permissions and AR manifest

### Permissions the SDK adds

`sceneview` declares normal install-time permissions `INTERNET` and `VIBRATE`. Strip either with `tools:node="remove"` if your app is strictly offline or needs no haptics:

```xml
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:tools="http://schemas.android.com/tools">
    <uses-permission android:name="android.permission.VIBRATE" tools:node="remove" />
</manifest>
```

`arsceneview` also declares `CAMERA` and `com.google.ar.core` as `optional`.

### AR manifest

- **AR Optional** (default: fall back cleanly on phones without ARCore): keep the camera features optional so Play Store devices without AR can still install your app:

```xml
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <uses-feature android:name="android.hardware.camera.ar" android:required="false" />
    <uses-feature android:name="android.hardware.camera" android:required="false" />
</manifest>
```

See [AR when ARCore is missing](recipes/ar-without-arcore.md) for the exact Compose fallback.

- **AR Required** (ARCore devices only): override SceneView's optional metadata with `tools:replace`:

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

- **Let users swap fabric or wood finishes** — [3D product configurator](product-configurator.md) (`onPartTap` and `KHR_materials_variants`).
- **Compare alternatives for your team** — [SceneView vs. Unity, model-viewer, Filament & WebView](comparison.md).
- **Coming from Sceneform?** — [Sceneform replacement guide](sceneform-replacement.md).
- **Complete starter project or AI scaffolding** — [Android starter sample](https://github.com/sceneview/sceneview/tree/main/samples/android-starter) or [SceneView MCP](https://github.com/sceneview/sceneview/tree/main/mcp#readme) (`get_setup(type="3d")` / `get_setup(type="ar")`).
- **Preview on your browser or phone** — [Playground](/playground.html) or [SceneView Android Demo on Google Play](https://play.google.com/store/apps/details?id=io.github.sceneview.demo).
- **Add HDR lighting** — Download a `.hdr` environment map into `src/main/assets/environments/` and pass `rememberHDREnvironment(environmentLoader, "environments/sky_2k.hdr") ?: rememberEnvironment(environmentLoader)` to the `environment` parameter of `SceneView`.
- **Full API reference for AI assistants** — [`llms.txt`](https://github.com/sceneview/sceneview/blob/main/llms.txt) and [Nodes reference](nodes.md).
- **Building for Apple platforms?** — The SwiftUI package is end of life. See [End of life](end-of-life.md) for RealityKit and Quick Look alternatives.
