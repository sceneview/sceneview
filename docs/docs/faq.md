---
title: FAQ — SceneView 3D & AR SDK
description: "SceneView questions: setup, formats, AR and performance for Android, Android TV, the web and desktop, plus end-of-life package support."
---

# FAQ

## General

### What is SceneView?

SceneView is a declarative 3D and AR SDK for Android, Android TV, the web and desktop. On Android, it wraps Google Filament (rendering) and ARCore (augmented reality) in Jetpack Compose composables. Android TV, web and desktop are Alpha. Apple, Flutter and React Native are end of life since 4.68.0. See [End of life](end-of-life.md).

### Is it free?

Yes. SceneView is open source under the [Apache 2.0 license](https://github.com/sceneview/sceneview/blob/main/LICENSE). Free for personal and commercial use.

### What's the relationship to Sceneform?

Google created Sceneform and archived it in 2020. SceneView started as a community continuation, then was completely rewritten in v3.0 as a Compose-native library. It's not a fork — it's a new codebase.

### What Android versions are supported?

**Min SDK 24** (Android 7.0).

---

## Setup

### Do I need to install the NDK?

No. SceneView bundles pre-compiled native libraries. No NDK or CMake setup required.

### Can I use it without Compose?

Yes, from any View-based screen. The API is composables, and a composable runs inside a Fragment or an XML layout through a `ComposeView`; the app module needs the Compose build feature, not a Compose rewrite. Here `container` is the `ViewGroup` that hosts the scene:

```kotlin
container.addView(
    ComposeView(context).apply {
        setContent {
            val engine = rememberEngine()
            val modelLoader = rememberModelLoader(engine)
            SceneView(modifier = Modifier.fillMaxSize(), engine = engine, modelLoader = modelLoader) {
                rememberModelInstance(modelLoader, "models/helmet.glb")?.let {
                    ModelNode(modelInstance = it, scaleToUnits = 1.0f)
                }
            }
        }
    }
)
```

Do not use SceneView 2.x for this: it is no longer maintained, and 4.x replaced its API (`Scene(childNodes = …)`, `ARScene`, `rememberNodes`). See [SceneView 2.x to 4.x, name by name](upgrading-from-2-3.md#sceneview-2x-to-4x-name-by-name).

### Should I use Filament directly or SceneView in Compose?

SceneView, to show models in a Compose screen: it runs Filament for you and leaves the Filament objects open. Filament directly, when you own the render loop or share one renderer across platforms. See [Filament in Jetpack Compose](filament-jetpack-compose.md).

### Does it work with Kotlin Multiplatform / Compose Multiplatform?

Yes. `io.github.sceneview:sceneview-compose` gives `commonMain` code a `SceneViewer(model = ModelSource.Asset("models/helmet.glb"))` composable that renders with Filament on Android and desktop (glTF / GLB); the retained iOS host depends on end-of-life SceneViewSwift. It is a viewer (load, orbit, light, tap), not AR. See [Compose Multiplatform](compose-multiplatform.md).

### What model formats are supported?

See [Model formats](formats.md) for the supported formats, conversion behavior and limits on each platform.

### Where do I put my model files?

In `src/main/assets/models/`. Reference them by path: `"models/helmet.glb"`.

---

## 3D

The snippets in this section run inside a composable that declares the engine and the model
loader, as in the [quickstart](quickstart.md):
`val engine = rememberEngine()` and `val modelLoader = rememberModelLoader(engine)`.

### Why is there a black rectangle around my model?

It is the default background. Ask for the stage: `SceneView(stage = SceneStage.Studio) { … }` shows your
screen behind the model, lays a soft shadow under it and frames it. If you pass your own `environment`,
lights or camera, use `surfaceType = SurfaceType.TextureSurface` with `isOpaque = false`.

### How do I change a model's position at runtime?

Use Compose state:

```kotlin
val model = rememberModelInstance(modelLoader, "models/helmet.glb")
var pos by remember { mutableStateOf(Position(0f, 0f, -2f)) }

SceneView(engine = engine, modelLoader = modelLoader) {
    model?.let {
        ModelNode(modelInstance = it, position = pos)
    }
}

// Update pos from a button, slider, or animation — the node moves automatically.
```

### How do I know which part of a model was tapped?

Give `ModelNode` an `onPartTap`: `hit.part` is the part under the finger, and `hit.part.setColor(color)`
colors only that part. See [3D product configurator](product-configurator.md) and the recipe
[Tap a part of a model](recipes/model-parts.md).

### How do I play a specific animation?

```kotlin
val character = rememberModelInstance(modelLoader, "models/character.glb")

SceneView(engine = engine, modelLoader = modelLoader) {
    character?.let { instance ->
        ModelNode(
            modelInstance = instance,
            autoAnimate = false,
            animationName = "Walk",   // name from the glTF file
            animationLoop = true,
            animationSpeed = 1f
        )
    }
}
```

### Can I render multiple models?

Yes — just add multiple `ModelNode` calls inside `SceneView { }`:

```kotlin
val helmet = rememberModelInstance(modelLoader, "models/helmet.glb")
val sword = rememberModelInstance(modelLoader, "models/sword.glb")

SceneView(engine = engine, modelLoader = modelLoader) {
    helmet?.let { ModelNode(modelInstance = it, position = Position(x = -1f)) }
    sword?.let { ModelNode(modelInstance = it, position = Position(x = 1f)) }
}
```

### How do I add lighting?

Use `LightNode` with the **named** `apply` parameter:

```kotlin
SceneView(engine = engine, modelLoader = modelLoader) {
    LightNode(
        type = LightManager.Type.SUN,
        apply = { intensity(30_000f); castShadows(true) }
    )
}
```

Or use `rememberMainLightNode(engine) { intensity = 30_000f }` as the `mainLightNode` parameter of `SceneView`. The default light has 10,000 lux.

### What is `scaleToUnits`?

It scales the model so its longest dimension equals the given value in meters. `scaleToUnits = 1.0f` means the model fits in a 1-meter bounding box. This normalizes models of any original size.

---

## AR

### Does AR work on emulators?

Partially. ARCore has limited emulator support. For reliable AR development, use a [physical device with ARCore support](https://developers.google.com/ar/devices).

### What happens on a phone without ARCore?

The app does not crash. `ARSceneView` and `AutoPlacementScene` never open an ARCore session on a phone that
cannot run one. When Google Play Services for AR is missing or too old, they show a card with an **Install**
or **Update** button. When the phone does not support AR at all, `onARCoreAvailability` receives
`ARCoreAvailability.Unsupported`: show the same model in 3D with `SceneView { }`.
The recipe [AR when ARCore is missing](recipes/ar-without-arcore.md) is that whole screen, with the two
manifest lines that let such phones install the app.

### Should I use SceneView or Jetpack XR on a phone?

SceneView, to show a 3D model in the room: on a phone, ARCore for Jetpack XR tracks but draws nothing, and Compose for XR and SceneCore are made for Android XR headsets and wired glasses. See [SceneView or ARCore for Jetpack XR](ar-android-phone-sceneview-or-jetpack-xr.md).

### How do I detect when the user taps a plane?

Keep the latest ARCore `Frame`, then hit-test it on a confirmed single tap that landed on
empty space (`node == null`). Don't place on `ACTION_UP` in `onTouchEvent`: it also fires at
the end of every drag and pinch, and returning `true` there swallows the model's gestures.

```kotlin
import androidx.compose.runtime.key
import com.google.ar.core.Anchor
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import io.github.sceneview.ar.arcore.createAnchorOrNull
import io.github.sceneview.rememberOnGestureListener

var anchor by remember { mutableStateOf<Anchor?>(null) }
val latestFrame = remember { arrayOfNulls<Frame>(1) } // written every frame: not Compose state

ARSceneView(
    onSessionUpdated = { _, frame -> latestFrame[0] = frame },
    onGestureListener = rememberOnGestureListener(
        onSingleTapConfirmed = { event, node ->
            if (node == null) { // empty space, not a placed model
                latestFrame[0]?.hitTest(event)
                    ?.firstOrNull { (it.trackable as? Plane)?.isPoseInPolygon(it.hitPose) == true }
                    ?.createAnchorOrNull()
                    // key(a) below: before 4.83.1, a model without it disappears when the anchor changes.
                    ?.let { anchor = it }
            }
        }
    )
) {
    anchor?.let { a -> key(a) { AnchorNode(anchor = a) { /* your ModelNode */ } } }
}
```

### Can I track real-world images?

Yes — use `AugmentedImageNode` with an `AugmentedImageDatabase`. See the [Samples page](samples.md) for an example.

---

## Performance

### What FPS should I expect?

Frame rate depends on the device, the models and the effects you enable. Profile on your target devices; see the [Performance guide](performance.md).

### How much does SceneView add to APK size?

The size depends on the ABIs you ship; measure it with Android Studio's APK Analyzer. AR features also need the Google Play Services for AR app on the device.

### Can I share the Engine across screens?

`rememberEngine()` already shares a single process-wide Filament `Engine` by default across all `SceneView` / `ARSceneView` screens and keeps it alive across transitions. You only need to hoist `engine` (e.g., via `CompositionLocal`) if you also want to share loaders/resources explicitly or use a custom engine factory.

---

## Apple, Flutter and React Native

### Does SceneView support iOS, Flutter or React Native?

No longer. SceneViewSwift (iOS, macOS, visionOS), `flutter_sceneview` and `@sceneview-sdk/react-native`
are end of life: 4.68.0 is the last release, and published versions stay installable. See
[End of life](end-of-life.md) for what keeps working and how to move on.

---

## Troubleshooting

See the full [Troubleshooting guide](troubleshooting.md) for detailed solutions to common issues.

## Release cadence

Releases are published without a fixed schedule. See the [changelog](changelog.md) for dates and changes.
