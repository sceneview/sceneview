---
title: Upgrading from SceneView 2.x or 3.x to 4.x
description: "Move an Android app from SceneView 2.x or 3.x to 4.x: API changes with before/after code, the Filament and ARCore updates, and the Engine.nDestroyEngine ANR."
---

# Upgrading from SceneView 2.x or 3.x to 4.x

Target **SceneView 4.83.1**. Replace your old dependency with the 3D or AR artifact.

```kotlin
// app/build.gradle.kts
dependencies {
    implementation("io.github.sceneview:sceneview:4.83.1") // 3D
    // For AR, use this instead. It includes 3D.
    // implementation("io.github.sceneview:arsceneview:4.83.1")
}
```

Use the 4.x Compose API for new code. Do not use 2.x or 3.x APIs such as
`Scene`, `ARScene`, `rememberNodes` and `childNodes`.

!!! tip "Fixed-price migration by the maintainers"
    Want the maintainers to map or execute your upgrade from 2.x or 3.x? Check your APK or Gradle file locally with the free [16 KB readiness checker](/16kb/), or buy a fixed-price
    [$500 Migration diagnostic](https://opencollective.com/sceneview/contribute/migration-audit-2-x-to-4-x-108798) ([sample report](/migration-diagnostic-sample.html))
    then a [$1,900 Migration PR](https://opencollective.com/sceneview/contribute/migration-pr-after-the-diagnostic-108802) (after the diagnostic)
    on Open Collective — details and support contracts on [For teams](/teams.html).

For a model at `app/src/main/assets/models/helmet.glb`, the complete viewer is a single composable.

```kotlin
import androidx.compose.runtime.Composable
import io.github.sceneview.SceneView
import io.github.sceneview.rememberModelInstance

@Composable
fun ModelScreen() {
    SceneView {
        rememberModelInstance(modelLoader, "models/helmet.glb")?.let { instance ->
            ModelNode(modelInstance = instance, scaleToUnits = 1.0f, autoAnimate = true)
        }
    }
}
```

Inside `SceneView`, the scope provides `modelLoader` and the `ModelNode` composable.
No node import is needed. `io.github.sceneview.node.ModelNode` is the underlying class.

[Step 2](#step-2-235-to-4x) covers the API changes and build requirements.
To stay on 2.x, see [Step 1](#step-1-230-231-to-235).

!!! warning "SceneView 2.2.1 and older: Google Play deadline"
    SceneView 2.2.1 and older pull Filament 1.52 or older, whose native library is aligned on 4 KB
    pages. From **1 February 2027**, Google Play blocks updates of apps targeting Android 15+ that do
    not support 16 KB memory pages ([Android guide](https://developer.android.com/guide/practices/page-sizes)).
    2.3.0 and every later release are 16 KB aligned. Before that date, an app on 2.0.1 to 2.2.1 has two free ways out:

    - change the version to **2.3.5** and keep the 2.x API: [From 2.0, 2.1 or 2.2](#from-20-21-or-22);
    - move to **SceneView 4.83.1**, the only line that gets new features: [Step 2](#step-2-235-to-4x). See the
      [Quickstart](quickstart.md#requirements) for older toolchains.

    From 2.0.0 or older, go straight to 4.x.

Go straight from 2.3.5 to the latest 4.x. Do not stop at 3.x: 3.0.0 ships Filament **1.56.0**,
older than the 1.68.2 of 2.3.2 to 2.3.5.

## SceneView 2.x to 4.x, name by name

Use the right column for new code. [Step 2](#step-2-235-to-4x) shows before and after examples.

| SceneView 2.x | SceneView 4.x |
|---|---|
| `sceneview:2.3.0`, `arsceneview:2.3.0` (any 2.x or 3.x) | `io.github.sceneview:sceneview` and `io.github.sceneview:arsceneview` at **SceneView 4.83.1** (see [older toolchains](quickstart.md#requirements)) |
| `github.com/SceneView/sceneview-android` | `github.com/sceneview/sceneview` — the same repository, renamed; old links redirect. Docs: `https://sceneview.dev/` |
| `Scene(…)` (`io.github.sceneview.Scene`) | `SceneView(…) { … }` (`io.github.sceneview.SceneView`); `Scene` is deprecated |
| `ARScene(…)` (`io.github.sceneview.ar.ARScene`) | `ARSceneView(…) { … }` (`io.github.sceneview.ar.ARSceneView`); `ARScene` is deprecated |
| `childNodes = rememberNodes { add(node) }`, `childNodes = listOf(rememberNode { … })`, `val childNodes = rememberNodes()` then `childNodes += node` | declare each node as a composable in the trailing block: `SceneView { ModelNode(…) }` |
| `ModelNode(modelInstance = modelLoader.createModelInstance(assetFileLocation = "models/x.glb"), …)` | `rememberModelInstance(modelLoader, "models/x.glb")?.let { ModelNode(modelInstance = it, …) }` — `null` while loading or after a failure; `rememberModelLoadState` tells them apart |
| `rememberModelNode(modelLoader, modelFileLocation = …)` | the `rememberModelInstance(…)?.let { ModelNode(…) }` form above |
| `modelLoader.loadModelInstance(url)` in a `LaunchedEffect`, `loadModelInstanceAsync(url)` | `rememberModelInstance(modelLoader, "https://…/x.glb")` — the same call takes a URL |
| `import io.github.sceneview.node.ModelNode`, `import io.github.sceneview.ar.node.AnchorNode` to build nodes | no import: `ModelNode`, `AnchorNode`, `CubeNode`… are members of the `SceneView { }` / `ARSceneView { }` block |
| `AnchorNode(engine = engine, anchor = anchor)` + `anchorNode.addChildNode(modelNode)` | `AnchorNode(anchor = anchor) { ModelNode(…) }` — children go in the parent's trailing block |
| `childNodes -= node; node.destroy()`, `childNodes.clear()` | remove the item from the state the block reads; a node that leaves composition is destroyed |
| `node.apply { isEditable = true; isScaleEditable = false }` on a constructed node | `ModelNode(…, isEditable = true, apply = { isScaleEditable = false })` |
| tap to place: `onGestureListener = rememberOnGestureListener(onSingleTapConfirmed = { e, _ -> frame.hitTest(e.x, e.y)…createAnchorOrNull() … childNodes += AnchorNode(…) })` | `AutoPlacementScene(assetReady = instance != null, state = state) { placement -> instance?.let { AutoPlacementModel(placement, state, it) } }`. See [From PlacementScene to AutoPlacementScene](migration.md#from-placementscene-to-autoplacementscene). |
| `ARSceneView(view = rememberView(engine))`, `ARScene(view = rememberView(engine))` | omit `view =`, or pass `rememberARView(engine)` (`io.github.sceneview.rememberARView`): `rememberView` gives the 3D look (PBR Neutral, SSAO, bloom) and oversaturates the camera feed |
| `cameraManipulator = rememberCameraManipulator()` to get orbit and zoom | nothing: `SceneView` orbits on drag, zooms on pinch and pans on two fingers by default |
| `environment = environmentLoader.createHDREnvironment("environments/x.hdr")!!` | `environment = rememberHDREnvironment(environmentLoader, "environments/x.hdr") ?: rememberEnvironment(environmentLoader)` (`import io.github.sceneview.environment.rememberHDREnvironment`) |
| depth occlusion, "the property name depends on your version" | `ARSceneView(depthMode = Config.DepthMode.AUTOMATIC, sceneUnderstanding = SceneUnderstanding(occlusion = true))` (`io.github.sceneview.ar.scene.SceneUnderstanding`) |
| `sessionConfiguration = { session, config -> config.planeFindingMode = …; config.depthMode = … }` | still works; `ARSceneView(planeFindingMode = …, depthMode = …, instantPlacementMode = …, focusMode = …)` is the short form |

Unchanged in 4.x: `rememberEngine()`, `rememberModelLoader(engine)`, `rememberCameraNode(engine) { … }`,
`rememberARCameraNode(engine)`, `rememberView(engine)` for `SceneView` (in `ARSceneView`, omit
`view =` or pass `rememberARView(engine)`), `rememberCollisionSystem(view)`,
`rememberOnGestureListener(…)`; on `ARSceneView`, `planeRenderer`, `onSessionUpdated`,
`onTrackingFailureChanged` and `onGestureListener`; on `ModelNode`, `scaleToUnits`,
`centerOrigin` and `autoAnimate`; `HitResult.createAnchorOrNull()` and `HitResult.isValid(…)` in
`io.github.sceneview.ar.arcore`. Every `remember*` above is optional: `SceneView` and
`ARSceneView` create their own, and inside the block `engine` and `modelLoader` are in scope.

## What each release pins

Read from each release's published POM on Maven Central.

| Release | Filament | ARCore | Kotlin stdlib it depends on | Notes |
|---|---|---|---|---|
| 2.3.0 | 1.56.0 | 1.48.0 | 2.0.21 | |
| 2.3.1 | 1.66.0 | 1.51.0 | 2.2.21 | Materials regenerated, Fuel 3 |
| 2.3.2 | 1.68.2 | 1.52.0 | 2.3.0 | `keepScreenOn` moves to the view |
| 2.3.3 | 1.68.2 | 1.52.0 | 2.2.21 | Kotlin back to 2.2.x for older toolchains |
| 2.3.4 | 1.68.2 | 1.52.0 | 2.2.21 | ANR and ARCore-update fixes |
| **2.3.5** | 1.68.2 | 1.52.0 | 2.2.21 | Crash fixes when a screen or an `ImageNode` closes |
| 3.0.0 | 1.56.0 | 1.53.0 | 2.1.21 | Compose rewrite |
| 4.0.0 | 1.71.0 | 1.53.0 | 2.3.20 | |
| **SceneView 4.83.1** | 1.77.3 | 1.57.0 | 2.4.21 | Current release |

`sceneview` exposes Filament and `arsceneview` exposes ARCore as `api` dependencies: your app gets
these versions transitively. If your build also declares `com.google.ar:core` or
`com.google.android.filament:*`, remove that line or set it to the version in this table, so that
what your build file says matches what ships.

---

## Step 1 — 2.3.0 / 2.3.1 to 2.3.5

1. **Historical patch path: 2.3.0 / 2.3.1 → 2.3.5.** Same API family: a dependency bump, newer build floors and a few
   small edits. It brings the newer Filament and ARCore, fixes a crash on a failed ARCore update,
   and stops the main thread from waiting on Filament's teardown, the cause of the
   `Engine.nDestroyEngine` ANR, in views that create their own engine. 2.3.5 also fixes a crash when
   a screen closes ([1.9](#19-closing-a-screen-with-an-imagenode-no-longer-crashes-235)). Coming from 2.3.2 to 2.3.4,
   only the version number changes: Filament 1.68.2 and ARCore 1.52.0 are already the ones 2.3.5
   ships, and sections 1.2 to 1.6 do not apply.
   Coming from 2.3.1, Filament still moves from 1.66.0 to 1.68.2 and ARCore from 1.51.0 to
   1.52.0: sections 1.3 (your own materials), 1.4 and 1.6 apply, 1.2 and 1.5 are already done.
2. **2.3.5 → 4.x.** The Compose-only API. More work, covered here in summary and in detail in the
   [Migration Guide](migration.md#sceneview-2x-to-3x).

### From 2.0, 2.1 or 2.2

This is the shortest way to 16 KB pages. 2.3.5 keeps the 2.x API, Views and Compose: the seven official
samples of 2.1.0, 2.1.1, 2.2.0 and 2.2.1 build on it without a source change. 2.0.1 to 2.0.4 may need a
small edit, such as `rememberNodes(a, b)` → `rememberNodes { add(a); add(b) }`. 2.0.0 has an earlier API:
go to 4.x instead.

Change the version ([1.1](#11-dependency)) and raise the build floors ([1.2](#12-build-requirements)). Then
check what your app uses:

- **Compose with Kotlin 1.9.** From Kotlin 2.0, the Compose compiler comes with Kotlin: apply the
  `org.jetbrains.kotlin.plugin.compose` Gradle plugin at your Kotlin version, and delete
  `composeOptions { kotlinCompilerExtensionVersion = … }`.
- **Your own `.filamat` materials, `KTX1Loader` or textures.** See [1.3](#13-filament-1560-1682).
- **Your own camera manipulator.** Since 2.3.0, `SceneView` takes its own interface. Wrap Filament's `Manipulator`:

    ```kotlin
    import io.github.sceneview.gesture.CameraGestureDetector

    sceneView.cameraManipulator = CameraGestureDetector.DefaultCameraManipulator(manipulator)
    ```

- **`ViewNode2(imageReaderMaxImages = …)`.** Remove that parameter.
- **`FileLoader.fuelManager`.** See [1.5](#15-fileloaderfuelmanager-fileloaderhttploader-231).
- **Screen kept on.** See [1.6](#16-keep-screen-on-232).

Check the release APK or AAB with the [16 KB readiness checker](/16kb/): your other native libraries need
16 KB builds too.

### 1.1 Dependency

```kotlin
// Before
implementation("io.github.sceneview:sceneview:2.3.0")
implementation("io.github.sceneview:arsceneview:2.3.0")

// After
implementation("io.github.sceneview:sceneview:2.3.5")
implementation("io.github.sceneview:arsceneview:2.3.5")
```

The View API (`SceneView`, `ARSceneView` as Android views) and the Compose API (`Scene {}`,
`ARScene {}`, `childNodes = rememberNodes { }`) stay the same across 2.3.x, apart from the edits
below. Each one only applies if your app uses the feature it names.

### 1.2 Build requirements

2.3.0 builds with Java/JVM target 17 and Kotlin 2.0.21. From 2.3.1, SceneView is compiled for
JVM 21 and depends on Kotlin 2.2, so the app that uses 2.3.5 needs:

| Setting | 2.3.0 | 2.3.5 |
|---|---|---|
| JVM target (Java and Kotlin) and JDK | 17 | **21** |
| Kotlin | 2.0 | **2.1 or newer** (2.2 recommended) |
| `compileSdk` with `arsceneview` | 35 | **36** (its `androidx.core` 1.17.0 requires it) |
| Android Gradle Plugin with `arsceneview` | 8.x | **8.9.1 or newer** |

The JVM target matters because SceneView has public `inline` functions, and Kotlin refuses to
inline JVM 21 bytecode into a lower target.

```kotlin
android {
    compileSdk = 36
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

### 1.3 Filament 1.56.0 → 1.68.2

SceneView 2.3.1 moved to Filament 1.66.0 and regenerated every bundled `.filamat` with the
matching `matc`; 2.3.2 moved to 1.68.2.

**Your own materials.** A `.filamat` is compiled for one Filament material version. If your app
ships materials of its own, recompile them with `matc` from the
[Filament 1.68.2 release](https://github.com/google/filament/releases/tag/v1.68.2): the bundled
materials go from material version 56 in 2.3.0 to 66 in 2.3.1 and 68 in 2.3.2 to 2.3.5, and
Filament does not load a material built for another version. This applies coming from 2.3.1 too:
a material compiled for Filament 1.66.0 does not load in 1.68.2.

**`KTX1Loader` returns bundles.** If you call Filament's `KTX1Loader` yourself, take the object out
of the returned bundle, as SceneView's `EnvironmentLoader` does since 2.3.1:

```kotlin
// Before (Filament 1.56)
val indirectLight = KTX1Loader.createIndirectLight(engine, iblBuffer)
val skybox = KTX1Loader.createSkybox(engine, skyboxBuffer)

// After (Filament 1.66 and later)
val indirectLight = KTX1Loader.createIndirectLight(engine, iblBuffer).indirectLight
val skybox = KTX1Loader.createSkybox(engine, skyboxBuffer).skybox
```

**Textures you build yourself.** SceneView 2.3.1 added `Texture.Usage.GEN_MIPMAPPABLE` to the
textures it creates (`ImageTexture`, `LightEstimator`, `ARCameraStream`). If your code builds a Filament `Texture`
and generates its mipmaps, declare that usage too:

```kotlin
Texture.Builder()
    .sampler(Texture.Sampler.SAMPLER_CUBEMAP)
    .levels(0xff)
    .usage(Texture.Usage.DEFAULT or Texture.Usage.GEN_MIPMAPPABLE)
    .format(Texture.InternalFormat.R11F_G11F_B10F)
    .build(engine)
```

### 1.4 ARCore 1.48.0 → 1.52.0

2.3.1 ships ARCore 1.51.0, and 2.3.2 to 2.3.5 ship 1.52.0. No SceneView API change comes with
it. If your build declares `com.google.ar:core` itself, use 1.52.0 or above.

### 1.5 `FileLoader.fuelManager` → `FileLoader.httpLoader` (2.3.1)

2.3.1 moved the HTTP client from Fuel 2.3.1 to Fuel 3.0.0-alpha04, and the property that lets you configure
it changed name and type. To configure Fuel on those releases, declare the matching Fuel version
in your app.

```kotlin
// Before (2.3.0) — Fuel 2
FileLoader.fuelManager = FuelManager().apply {
    baseHeaders = mapOf("Authorization" to "Bearer $token")
}

// After (2.3.1 to 2.3.5) — Fuel 3, backed by OkHttp
FileLoader.httpLoader = FuelBuilder()
    .config(
        OkHttpClient.Builder()
            .addInterceptor { chain ->
                chain.proceed(
                    chain.request().newBuilder()
                        .header("Authorization", "Bearer $token")
                        .build()
                )
            }
            .build()
    )
    .build()
```

Behavior change: when an `http`/`https` load fails, `FileLoader.loadFileBuffer` now logs the
error and returns `null` instead of throwing. Code that caught the exception to show an error
should check for `null` instead.

If you are upgrading directly to 4.x, skip to section 2.6.

### 1.6 Keep-screen-on (2.3.2)

In 2.3.0 and 2.3.1, `SceneView` set `FLAG_KEEP_SCREEN_ON` on the whole Activity window when it
resumed. From 2.3.2, it sets `keepScreenOn = true` on the view itself when it is created: the
screen stays on only while the view is shown, and you can turn it off.

```kotlin
// View API
val sceneView = SceneView(context).apply {
    keepScreenOn = false
}
```

```kotlin
// Compose API (2.3.x)
Scene(
    onViewCreated = { keepScreenOn = false }
)
```

### 1.7 A failed ARCore update no longer crashes the app (2.3.4)

`ARSceneView.onFrame` called `Session.update()` without a guard, so an exception from ARCore (for
example a `FatalException` from its native side, or the camera being taken away) ended the
process. Since 2.3.4 that frame's AR update is skipped and logged once, the scene keeps
rendering, and the next frame tries again. It is not reported through
`onSessionFailed`, which keeps meaning that the session could not be created.

If you wrapped `onFrame` in a `try` in a subclass to work around this, you can remove it.
Exceptions thrown by your own `onSessionUpdated` still reach your app.

### 1.8 The `Engine.nDestroyEngine` ANR

**What it looks like.** An "Application Not Responding" report, often when a Dialog, Fragment or
Activity that holds a `SceneView` is closed, with the main thread here:

```text
pthread_join
  at com.google.android.filament.Engine.nDestroyEngine
  at com.google.android.filament.Engine.destroy
  at io.github.sceneview.EngineKt.safeDestroy
  at io.github.sceneview.SceneView.destroy
  at io.github.sceneview.SceneView.onDetachedFromWindow
```

Variants of the same wait: `Engine.nDestroyRenderer` instead of `nDestroyEngine`,
`Engine.flushAndWait` from `SurfaceCallback.onDetachedFromSurface`, and `Fence.wait` from
`SurfaceCallback.onResized`.

**Why it happens.** Filament renders on its own driver thread, which runs a queue of commands.
`Engine.destroy()` asks that thread to stop and joins it once it has run everything queued.
`Engine.destroyRenderer()` and `Engine.flushAndWait()` wait for the same queue. Up to 2.3.3,
`SceneView` called all three on the main thread with no time limit. When the queue is long —
typically a view closed right after it appeared, while its shaders are still being compiled —
the main thread waits past the ANR threshold.

**What 2.3.4 fixes.** For a `SceneView` or `ARSceneView` that creates its own engine (the default
with the View API):

- `destroy()` no longer blocks: it frees what it can at once, then destroys the renderer, the
  loaders, the engine and the EGL context, in the same order as before, as soon as Filament has
  run its queued work. With nothing queued, the usual case, all of it still happens before
  `destroy()` returns.
- `onDetachedFromSurface` waits at most 1 s, `onResized` at most 500 ms, and each logs a warning
  when it stops waiting.

Upgrading to 2.3.5 is enough for this path; no code change is needed.

**What 2.3.4 and 2.3.5 do not fix.** Compose `Scene {}` and `ARScene {}`, and any view that you give a
shared engine, wait exactly as in 2.3.3: `rememberEngine()` and the other `remember*` helpers still
destroy their objects synchronously when the composition leaves. If your ANR reports come from
Compose screens, the fix is in **4.40.0 and later**: engines destroy once queued work finishes
without blocking the UI thread, and since 4.77.0 the default `rememberEngine()` keeps a shared
process-wide engine alive across screens (avoiding destruction on close altogether), surface detach waits at
most 1 s and resize at most 250 ms. That is a reason to take Step 2.

### 1.9 Closing a screen with an `ImageNode` no longer crashes (2.3.5)

From 2.3.0 to 2.3.4, the app could abort in native code when:

- an `ImageNode` was destroyed in a scene that keeps rendering: `Invalid texture still bound to MaterialInstance`
  ([#630](https://github.com/sceneview/sceneview/issues/630));
- a screen closed without destroying a node that uses a material of its `MaterialLoader`, or closed with a
  `ViewNode2`: `destroying MaterialInstance … which is still in use by Renderable`
  ([#646](https://github.com/sceneview/sceneview/issues/646)).

2.3.5 fixes these cases, with the same API: only the version number changes. In 4.x, the `ImageNode`
crash is fixed since **4.52.0** ([#4285](https://github.com/sceneview/sceneview/issues/4285)).

---

## Step 2 — 2.3.5 to 4.x

### 2.1 Build requirements

Check these requirements before upgrading to **SceneView 4.83.1**.

| Setting | Value |
|---|---|
| `compileSdk` | 37 for Filament 1.76+ |
| `minSdk` | 24, unchanged |
| Android Gradle Plugin | 9.4.1 (tested in CI) |
| Kotlin | 2.3 or newer for Filament |
| Gradle JDK | 21 in CI |
| JVM target (Java and Kotlin) | 21, or 11 from 4.80.0 if you don't use Filament's inline math |

The [Quickstart](quickstart.md#requirements) explains each line and gives the
`build.gradle.kts` block.

```kotlin
// Before
implementation("io.github.sceneview:sceneview:2.3.5")
implementation("io.github.sceneview:arsceneview:2.3.5")

// After
implementation("io.github.sceneview:sceneview:4.83.1")
implementation("io.github.sceneview:arsceneview:4.83.1")
```

### 2.2 Filament 1.68.2 → 1.77.3, ARCore 1.52.0 → 1.57.0

As in Step 1: recompile your own `.filamat` with `matc` from
[Filament 1.77.3](https://github.com/google/filament/releases/tag/v1.77.3), and drop or raise any
Filament or ARCore pin in your build.

### 2.3 The Android views are gone: SceneView is Compose only

Since 3.0.0 there is no `FrameLayout` subclass to inflate from XML or build with a `Context`; in
4.x the composables are `SceneView` and `ARSceneView`. An app built on views hosts the scene in a
`ComposeView`:

```kotlin
// Before (2.3.x) — a View
val sceneView = SceneView(context)
container.addView(sceneView)
sceneView.addChildNode(
    ModelNode(
        modelInstance = sceneView.modelLoader.createModelInstance("models/helmet.glb"),
        scaleToUnits = 1.0f
    )
)
```

```kotlin
// After (4.x) — a composable, hosted in a ComposeView
container.addView(
    ComposeView(context).apply {
        setContent {
            val engine = rememberEngine()
            val modelLoader = rememberModelLoader(engine)
            val helmet = rememberModelInstance(modelLoader, "models/helmet.glb")
            SceneView(engine = engine, modelLoader = modelLoader) {
                helmet?.let { ModelNode(modelInstance = it, scaleToUnits = 1.0f) }
            }
        }
    }
)
```

`rememberModelInstance` loads in the background and returns `null` until the model is ready, so
the node appears once it is loaded.

### 2.4 Compose: `Scene` → `SceneView`, `childNodes` → content block

The 2.3.x composables were `Scene` and `ARScene`, fed with a node list. In 4.x they are
`SceneView` and `ARSceneView`, and nodes are composables declared in a trailing block. `Scene`
and `ARScene` still exist as deprecated aliases, including deprecated compatibility overloads that
still accept `childNodes`.

```kotlin
// Before (2.3.x)
val engine = rememberEngine()
val modelLoader = rememberModelLoader(engine)
Scene(
    modifier = Modifier.fillMaxSize(),
    engine = engine,
    modelLoader = modelLoader,
    childNodes = rememberNodes {
        add(
            ModelNode(
                modelInstance = modelLoader.createModelInstance("models/helmet.glb"),
                scaleToUnits = 1.0f
            )
        )
    }
)
```

```kotlin
// After (4.x)
val engine = rememberEngine()
val modelLoader = rememberModelLoader(engine)
val helmet = rememberModelInstance(modelLoader, "models/helmet.glb")
SceneView(
    modifier = Modifier.fillMaxSize(),
    engine = engine,
    modelLoader = modelLoader
) {
    helmet?.let { ModelNode(modelInstance = it, scaleToUnits = 1.0f) }
}
```

Child nodes follow the same rule: `parent.addChildNode(child)` becomes a node declared inside its
parent's trailing block. AR anchors work the same way: the `AnchorNode` is declared in the
`ARSceneView` block and driven by state. The [Migration Guide](migration.md#sceneview-2x-to-3x)
walks through anchors, `ViewNode` and the other node types with before/after code.

### 2.5 Rendering on demand (4.38.0)

A 2.3.x scene drew a frame on every display refresh for as long as it was shown. Since 4.38.0 the
default is `FrameRatePolicy.OnDemand()`: the library draws while something changes (touch, camera,
animation, loading, a node moved) and stops otherwise. Most apps need no change.

If you drive an animation yourself from `onFrame`, by changing a Filament object directly, move it
to `onAnimationFrame`. In 4.x, `onFrame` only observes presented frames and does not keep the
scene drawing; a non-null `onAnimationFrame` does, under the default `OnDemand()` policy. Pass
`null` instead while the animation is paused so the scene can stop drawing.

```kotlin
// Before (2.3.x) — every frame was drawn anyway
Scene(onFrame = { frameTimeNanos -> spin(frameTimeNanos) })

// After (4.x)
SceneView(
    onAnimationFrame = { frameTimeNanos -> spin(frameTimeNanos) }
)
```

Use `FrameRatePolicy.Continuous()` only for work driven outside that callback. See
[SceneView 4.37.x to 4.38.0](migration.md#sceneview-437x-to-4380-android-isrendering-replaced-by-frameratepolicy)
for what the library tracks and when `Continuous()` is the right choice.

### 2.6 Custom HTTP clients

Android uses `HttpURLConnection` by default. Remove any `FileLoader.httpLoader` or
`FileLoader.fuelManager` configuration. If your app needs its own client, set
`FileLoader.httpFetcher` once during app startup. For example, with an existing OkHttp client:

```kotlin
import io.github.sceneview.utils.FileLoader
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

fun configureDownloads(client: OkHttpClient) {
    FileLoader.httpFetcher = FileLoader.HttpFetcher { url, _ ->
        val request = Request.Builder().url(url).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            response.body.bytes()
        }
    }
}
```

The fetcher runs on `Dispatchers.IO` on cache misses. The second argument is an optional progress
callback that accepts fractions from 0 to 1. This example skips progress. `FileCache` keys entries
by URL, so clear the cache when switching accounts if the same URL can return private content.

`FileLoader.loadFileBuffer` and `ModelLoader.awaitModelInstance` throw `IOException` on HTTP
errors with the default client. From 4.84, check `loadModel` and `loadModelInstance` for
`null`, or `loadInstancedModel` for an empty list. `rememberModelInstance` still returns `null`
on failure.

### 2.7 Keep-screen-on

In 4.x, `ARSceneView` keeps the screen on while it is composed and restores the previous setting
when it leaves. A 3D-only `SceneView` no longer does: if your viewer needs it, set it on the host
view, for example from a `DisposableEffect` that sets `LocalView.current.keepScreenOn` and
restores it on dispose.

### 2.8 The `nDestroyEngine` ANR in 4.x

Since 4.40.0 the Compose path no longer waits on the main thread for the engine to be destroyed
(engines destroy asynchronously; since 4.77.0 the default `rememberEngine()` keeps a shared
process-wide engine alive across screens), and the surface waits are bounded (see
section 1.8). Nothing to change in your code.

---

## Checklist

| From | Change | Section |
|---|---|---|
| 2.3.0 / 2.3.1 | Bump to 2.3.5 | 1.1 |
| 2.3.0 | JVM target 21, Kotlin 2.1+; with `arsceneview`, `compileSdk` 36 and AGP 8.9.1+ | 1.2 |
| 2.3.0 / 2.3.1 | Recompile your own `.filamat` for Filament 1.68.2 | 1.3 |
| 2.3.0 | `KTX1Loader.create*(…)` → `.indirectLight` / `.skybox` | 1.3 |
| 2.3.0 | `FileLoader.fuelManager` → `FileLoader.httpLoader`; failed URL loads return `null` | 1.5 |
| 2.3.0 / 2.3.1 | Turn keep-screen-on off per view if needed | 1.6 |
| 2.3.5 | Raise `compileSdk`, AGP, Kotlin and JVM target | 2.1 |
| 2.3.5 | Recompile your own `.filamat` for Filament 1.77.3 | 2.2 |
| 2.3.5 | Views → composables, hosted in `ComposeView` if needed | 2.3 |
| 2.3.5 | `Scene` / `childNodes` → `SceneView { }` | 2.4 |
| 2.3.5 | Animation driven from `onFrame` → `onAnimationFrame` | 2.5 |
| 2.3.5 | Use `FileLoader.httpFetcher` for custom clients. On HTTP errors, `FileLoader.loadFileBuffer` and `awaitModelInstance` throw `IOException`. From 4.84, `loadModel` and `loadModelInstance` return `null` and `loadInstancedModel` returns an empty list. | 2.6 |

## Help with the upgrade

Stuck on a step, or want the upgrade done with your team? Questions go to [GitHub Discussions](https://github.com/sceneview/sceneview/discussions). For paid help on your own app (an upgrade from 2.x, a blocking crash, a custom feature), see [SceneView for teams](https://sceneview.dev/teams.html).
