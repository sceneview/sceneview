---
title: Recipes — SceneView Cookbook
description: "Copy-paste code patterns for SceneView: model loading, animations, camera control, gestures, lighting, AR placement, Compose UI integration and materials."
---

# Recipes / Cookbook

Copy-paste patterns for common SceneView tasks, using **SceneView {{ sceneview_version }}** and Jetpack Compose.
A block that shows no import takes its names from the packages listed in [`llms-full.txt`](https://sceneview.dev/llms-full.txt), under “Imports”.

[Complete samples](#complete-samples) · [Guides](#standalone-recipes) · [Loading](#loading-display) · [Animation](#animation) · [Camera](#camera) · [Interaction](#interaction) · [Lighting](#lighting-environment) · [AR](#ar-patterns) · [Layout](#layout-composition) · [Materials](#materials)
{ .sv-recipe-jump }

## Complete samples

One Kotlin file each, imports included, compiled against the current SDK. Shorter excerpts after them show variations. Each page also gives the prompt that asks a coding agent for the same screen.

<!-- recipe-pages:start -->

3D models
{ .sv-gallery-heading }

<div class="sv-recipe-cards" markdown="1">

- [![A toy car on a red velvet cloth, standing on a plain studio background](assets/images/recipes/model-viewer-light.webp){ .sv-theme-light width=640 height=480 loading=lazy }![A toy car on a red velvet cloth, standing on a plain studio background](assets/images/recipes/model-viewer-dark.webp){ .sv-theme-dark width=640 height=480 loading=lazy } **Display a 3D GLB model in Jetpack Compose**](recipes/model-viewer.md) Show a 3D GLB or glTF model in Jetpack Compose that the user can orbit, zoom and pan, rendered by Google Filament.
- [![An orange chair, a wooden desk and a floor lamp side by side in one scene](assets/images/recipes/multi-model.webp){ width=640 height=480 loading=lazy } **Multi-Model Scene**](recipes/multi-model.md) Display multiple 3D models in a single scene with different positions.
- [![A low-poly fox seen from the front while it walks, above a Pause button](assets/images/recipes/animated-model.webp){ width=640 height=825 loading=lazy } **Animated Model with Controls**](recipes/animated-model.md) Load an animated model and control its animation playback.
- [![A cylinder, a cube and a sphere in the same blue-gray, with their shadows on a light floor](assets/images/recipes/procedural-geometry.webp){ width=640 height=481 loading=lazy } **Procedural Geometry**](recipes/procedural-geometry.md) Create 3D shapes without any model files.
- [![The word SceneView in cyan italics above the words Hello 3D in white, on black](assets/images/recipes/text-labels.webp){ width=640 height=480 loading=lazy } **3D Text Labels**](recipes/text-labels.md) Add floating text labels in a 3D scene.
- [![Red balls bouncing on a gray floor](assets/images/recipes/physics.webp){ width=640 height=480 loading=lazy } **Physics Simulation**](recipes/physics.md) Add gravity and bounce physics to objects in a scene.

</div>

Interaction and lighting
{ .sv-gallery-heading }

<div class="sv-recipe-cards" markdown="1">

- [![An orange lounge chair in 3D above its name, a sentence and a View in your space button](assets/images/recipes/product-page-light.webp){ .sv-theme-light width=640 height=757 loading=lazy }![An orange lounge chair in 3D above its name, a sentence and a View in your space button](assets/images/recipes/product-page-dark.webp){ .sv-theme-dark width=640 height=757 loading=lazy } **Product Page**](recipes/product-page.md) Build a product page with a 3D hero that rotates as the page scrolls and a View in your space AR button.
- [![A gold and black watch whose face is now blue, above buttons that change its colors](assets/images/recipes/product-configurator.webp){ width=640 height=885 loading=lazy } **3D Product Configurator**](recipes/product-configurator.md) Build a 3D product configurator in Jetpack Compose: tap a part to change its color or finish, and switch the glTF variants.
- [![A chair whose fabric has turned blue while its wood keeps its color](assets/images/recipes/model-parts-light.webp){ .sv-theme-light width=640 height=480 loading=lazy }![A chair whose fabric has turned blue while its wood keeps its color](assets/images/recipes/model-parts-dark.webp){ .sv-theme-dark width=640 height=480 loading=lazy } **Tap a Part of a Model**](recipes/model-parts.md) Tell which part of a 3D glTF model the user tapped, tint it, show its name and exact hit coordinates, and place a surface marker.
- [![An orange chair being turned, with a ring around its legs and a badge that reads minus 29 degrees](assets/images/recipes/editable-model.webp){ width=640 height=480 loading=lazy } **Editable Model**](recipes/editable-model.md) Let the user drag, rotate, and scale a 3D model with gestures.
- [![A toy car on a red cloth in front of a garden photo](assets/images/recipes/environment-lighting.webp){ width=640 height=480 loading=lazy } **Environment Lighting**](recipes/environment-lighting.md) Light a scene with a 360° photo or an HDR file: sky, reflections and sun.
- [![A brown motorcycle helmet on a white page, with only its shadow under it](assets/images/recipes/ground-shadow-catcher.webp){ width=640 height=480 loading=lazy } **Ground Shadow Catcher**](recipes/ground-shadow-catcher.md) Show a soft contact shadow under a model in a non-AR `SceneView`, without a visible floor.
- [![Two wall clocks: the left one has a soft shadow on the wall, the right one has none](assets/images/nodes/contact-shadow-wall-light.webp){ .sv-theme-light width=600 height=433 loading=lazy }![Two wall clocks: the left one has a soft shadow on the wall, the right one has none](assets/images/nodes/contact-shadow-wall-dark.webp){ .sv-theme-dark width=600 height=433 loading=lazy } **Contact Shadow**](recipes/contact-shadow.md) Ground an object against a surface — including a wall — with a soft contact shadow, without a shadow-casting light aimed at that surface.

</div>

AR
{ .sv-gallery-heading }

<div class="sv-recipe-cards" markdown="1">

- [![An orange chair on the wood floor of a real room, seen through an AR camera](assets/images/recipes/ar-tap-to-place.webp){ width=640 height=640 loading=lazy } **AR Placement**](recipes/ar-tap-to-place.md) Place a 3D model on a real surface at its real size, without a tap.
- [![An orange chair in 3D on a plain studio background](assets/images/recipes/ar-without-arcore-light.webp){ .sv-theme-light width=640 height=480 loading=lazy }![An orange chair in 3D on a plain studio background](assets/images/recipes/ar-without-arcore-dark.webp){ .sv-theme-dark width=640 height=480 loading=lazy } **AR When ARCore Is Missing**](recipes/ar-without-arcore.md) Show AR on a phone with ARCore and the same model in 3D on a phone without it, with no crash.
- [![A street lamp on the wood floor of a real room, with a blue outline around the floor and a label that gives its size](assets/images/recipes/ar-plane-node.webp){ width=640 height=604 loading=lazy } **AR Plane Node & Room Surfaces**](recipes/ar-plane-node.md) Detect floors, tables, and walls with live growing outlines and a 3D model anchored onto them.
- [![Drawing of a framed picture on a wall](assets/images/recipes/icon-ar-wall-placement.svg){ width=320 height=240 loading=lazy } **AR Wall Placement**](recipes/ar-wall-placement.md) Hang a framed picture, TV, clock or shelf on a real wall and drag it along the wall.
- [![Drawing of a camera view with an answer under it](assets/images/recipes/icon-point-and-ask.svg){ width=320 height=240 loading=lazy } **Point & Ask**](recipes/point-and-ask.md) Build an AR app where the user taps and AI explains what the camera sees.
- [![Drawing of a face covered by a mesh](assets/images/recipes/icon-ar-face.svg){ width=320 height=240 loading=lazy } **AR Face Filter**](recipes/ar-face.md) Apply a 3D AR face filter overlay using the front camera.
- [![The same orange chair in the same room three times: darker, as placed, then brighter, while the room looks the same](assets/images/recipes/camera-exposure.webp){ width=1280 height=477 loading=lazy } **Object Exposure in AR**](recipes/camera-exposure.md) My AR object is too dark or too bright in the room, or the camera image itself is too dark.

</div>

More recipes
{ .sv-gallery-heading }

<div class="sv-recipe-cards" markdown="1">

- [**Camera Paths with Playback Controls**](recipes/camera-path.md) Fly a camera through a row of gates and scrub back to any point in the flight.
- [**Custom Geometry**](recipes/custom-geometry.md) Build a knotted ribbon from vertices and triangles and change its width as you drag.
- [**Frame Rate and Node Count**](recipes/debug-overlay.md) Watch the frame rate as you add 3D objects and see when rendering goes idle.
- [**Finger Drawing in 3D**](recipes/finger-drawing.md) Draw a stroke with one finger, orbit it, then draw from another angle.
- [**Model Thumbnails**](recipes/model-thumbnails.md) Render two views of each GLB as transparent images in a Compose grid.
- [**Spatial Audio**](recipes/spatial-audio.md) Hear a sound move from ear to ear as its source circles you in 3D.
- [**Gaussian Splat Viewer**](recipes/splat-preview.md) Orbit a Gaussian splat capture and adjust how many points the phone draws.
- [**Interactive Compose UI in 3D**](recipes/two-d-in-three-d.md) Switch a sphere's material by tapping a Compose button in the 3D scene.

</div>

<!-- recipe-pages:end -->

## Standalone recipes

<div class="sv-recipe-cards" markdown="1">

- [![A white ring lying on a wood floor covered with dots, in an AR camera view](assets/images/recipes/ar-reticle.webp){ width=640 height=672 loading=lazy } **Tap to place a 3D model with ARCore in Jetpack Compose**](recipes/tap-to-place-ar-compose.md) Anchor a GLB at each tap on a detected plane with `ARSceneView` and `placementHit`.
- [![A room seen through an AR camera, with white dots across the floor](assets/images/recipes/ar-plane-detection.webp){ width=640 height=800 loading=lazy } **Detect and visualize ARCore planes in Jetpack Compose**](recipes/ar-plane-detection-compose.md) Track horizontal/vertical surfaces and attach custom `PlaneNode` markers.
- [![Drawing of a pin on a globe](assets/images/recipes/icon-arcore-geospatial-compose.svg){ width=320 height=240 loading=lazy } **Use the ARCore Geospatial API in Jetpack Compose (anchors by latitude and longitude)**](recipes/arcore-geospatial-compose.md) Wait for `Earth` tracking and place WGS84, Terrain, or Rooftop anchors.
- [![An orange chair on the wood floor of a real room, near a plant, seen through an AR camera](assets/images/recipes/ar-furniture.webp){ width=640 height=640 loading=lazy } **Build an AR furniture placement app on Android with Jetpack Compose**](recipes/ar-furniture-placement-compose.md) Real-size GLB furniture, a Compose catalog, floor dragging, vertical-axis rotation, contact shadows and removable pieces.
- [![Drawing of a path that splits in two](assets/images/recipes/icon-ar-product-viewer-unity-or-native.svg){ width=320 height=240 loading=lazy } **Unity or a native Android library for a simple AR product viewer?**](recipes/ar-product-viewer-unity-or-native.md) Place a product with SceneView or open Google's Scene Viewer, and compare both with Unity and raw ARCore.
- [![Drawing of a phone and a headset](assets/images/recipes/icon-android-mobile-jetpack-xr-bridge.svg){ width=320 height=240 loading=lazy } **Share scene content between Android mobile and Jetpack XR**](recipes/android-mobile-jetpack-xr-bridge.md) Reuse `SceneScope` models across mobile `SceneView`, legacy `PlacementScene`, and XR.
- [![Drawing of a 3D model going to a phone](assets/images/recipes/icon-blender-pipeline.svg){ width=320 height=240 loading=lazy } **Blender asset pipeline**](recipes/blender-pipeline.md) Export one GLB from Blender and load it on Android, Android TV, web or desktop.
- [![Drawing of a funnel](assets/images/recipes/icon-measure-ar-funnel.svg){ width=320 height=240 loading=lazy } **Measure your AR funnel**](recipes/measure-ar-funnel.md) Count sessions, tracking ready, first placements, tracking losses and failures in your own analytics.

</div>

---

## Loading & Display

### Load a model from a URL

Use the HTTPS link to a downloadable model file from your asset provider.

`rememberModelInstance` accepts both **asset paths** and **https URLs**.
It returns `null` while the file downloads and if the load fails.

```kotlin
@Composable
fun RemoteModelScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        stage = SceneStage.Studio,   // your screen behind the model, a soft shadow under it
    ) {
        val instance = rememberModelInstance(
            modelLoader,
            "https://example.com/models/robot.glb"
        )
        instance?.let {
            ModelNode(modelInstance = it, scaleToUnits = 1.0f)
        }
    }
}
```

### Load multiple models

Call `rememberModelInstance` once per model. Each loads independently and appears
when ready.

```kotlin
@Composable
fun MultiModelScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader
    ) {
        val toyCar = rememberModelInstance(modelLoader, "models/toy_car.glb")
        val fox    = rememberModelInstance(modelLoader, "models/Fox.glb")

        toyCar?.let {
            ModelNode(
                modelInstance = it,
                scaleToUnits = 1.0f,
                position = Position(x = -1f, z = -2f)
            )
        }
        fox?.let {
            ModelNode(
                modelInstance = it,
                scaleToUnits = 1.0f,
                position = Position(x = 1f, z = -2f),
                autoAnimate = true
            )
        }
    }
}
```

### Show a loading indicator while model loads

`rememberModelInstance` returns `null` until the first successful load. The spinner below
stays visible if the file is missing. To show an error or offer a retry, use
[`rememberModelLoadState`](#show-load-progress-and-errors-for-large-models).

```kotlin
@Composable
fun ModelWithLoadingIndicator() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    val instance = rememberModelInstance(modelLoader, "models/large_scene.glb")

    Box(modifier = Modifier.fillMaxSize()) {
        SceneView(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            modelLoader = modelLoader
        ) {
            instance?.let {
                ModelNode(modelInstance = it, scaleToUnits = 1.0f)
            }
        }

        // Overlay a spinner while the model is still null
        if (instance == null) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center)
            )
        }
    }
}
```

### Show load progress and errors for large models

Generated or scanned models are often 5–60 MB with 4K textures. `rememberModelLoadState` reports
how far the load is (`Reading` the file, `Creating` the asset, decoding `Textures`) and why it
failed, instead of a bare `null`. `Ready` normally arrives once every texture is final, so the
model does not pop in untextured. The exception is a stall: if no texture makes progress for 10 s,
`Ready` arrives with a texture possibly still decoding, and the stall is logged.

```kotlin
@Composable
fun GeneratedModel(url: String) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    when (val state = rememberModelLoadState(modelLoader, url)) {
        is ModelLoadState.Loading -> LinearProgressIndicator(
            progress = { state.progress.fraction }
        )
        is ModelLoadState.Ready -> SceneView(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            modelLoader = modelLoader
        ) {
            ModelNode(modelInstance = state.instance, scaleToUnits = 1.0f)
        }
        is ModelLoadState.Failed -> Text(
            if (state.error is UnsupportedGltfExtensionException) "This model format is not supported"
            else "Could not load the model"
        )
    }
}
```

Outside Compose, `modelLoader.awaitModelInstance(location) { progress -> }` waits for textures
(or a stall) and rethrows the original exception if reading the main file fails.
A missing external `.bin` gives an `IllegalArgumentException`. A missing texture is skipped.

To load a fallback on a read error, check `loadModel` or `loadModelInstance` for `null`, or
`loadInstancedModel` for an empty list. The same checks cover a model Filament cannot parse.

### Switch between models dynamically

Keep the scene, camera and loader in composition. Change the path passed to
`rememberModelInstance`. A `key(path)` around the call would remove the old model
immediately. The same call keeps the last successful instance visible while the next
one loads and if it fails. Fit the instance on screen using its own bounds.

```kotlin
val models = listOf("models/toy_car.glb", "models/Fox.glb")

@Composable
fun ModelSwitcherScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    var selectedIndex by remember { mutableIntStateOf(0) }
    val instance = rememberModelInstance(modelLoader, models[selectedIndex])

    Box(modifier = Modifier.fillMaxSize()) {
        SceneView(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            modelLoader = modelLoader
        ) {
            instance?.let {
                ModelNode(modelInstance = it, scaleToUnits = 1f)
            }
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            models.forEachIndexed { index, name ->
                FilterChip(
                    selected = index == selectedIndex,
                    onClick = { selectedIndex = index },
                    label = { Text(name.substringAfterLast("/")) }
                )
            }
        }
    }
}
```

For a loading indicator on the tapped button, track the request separately. A non-null
instance can still be the previous pick. The Android demo's
[model picker helper](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/src/main/java/io/github/sceneview/demo/common/ModelSwitch.kt)
waits for textures, swaps the model and its framing together, and offers a retry on failure.
During a switch, allow memory for the visible model plus one incoming model. The helper
releases the old model once the scene applies its replacement.

---

## Animation

### Auto-play all animations

Set `autoAnimate = true` on `ModelNode`. All glTF animations play simultaneously.

```kotlin
SceneView(engine = engine, modelLoader = modelLoader) {
    rememberModelInstance(modelLoader, "models/Fox.glb")?.let { instance ->
        ModelNode(
            modelInstance = instance,
            scaleToUnits = 1.0f,
            autoAnimate = true
        )
    }
}
```

### Play a specific animation by name

Set `autoAnimate = false` and pass the animation name. The name must match one
defined in the glTF file.

```kotlin
var currentAnimation by remember { mutableStateOf("Walk") }

SceneView(engine = engine, modelLoader = modelLoader) {
    rememberModelInstance(modelLoader, "models/Fox.glb")?.let { instance ->
        ModelNode(
            modelInstance = instance,
            scaleToUnits = 1.0f,
            autoAnimate = false,
            animationName = currentAnimation,
            animationLoop = true,
            animationSpeed = 1f
        )
    }
}

// Change currentAnimation to "Idle", "Run", etc. to switch animations.
```

### Loop an animation

Set `animationLoop = true` (and `animationSpeed`) with a named animation (`animationName`). Note that `autoAnimate = true` ignores `animationLoop` and `animationSpeed` and always loops all clips at `1f` speed.

```kotlin
SceneView(engine = engine, modelLoader = modelLoader) {
    rememberModelInstance(modelLoader, "models/Fox.glb")?.let { instance ->
        ModelNode(
            modelInstance = instance,
            scaleToUnits = 1.0f,
            autoAnimate = false,
            animationName = "Walk",
            animationLoop = true,
            animationSpeed = 1.5f  // 1.5x speed
        )
    }
}
```

### Orbit the camera around a model (turntable)

Use Compose's `rememberInfiniteTransition` with SceneView's `animateRotation`
extension (`import io.github.sceneview.animation.Transition.animateRotation`) to spin a
pivot node that carries the camera, then apply the rotation via `onAnimationFrame` with
`cameraManipulator = null` so the default manipulator does not overwrite the scripted camera.
The model stays still and the camera circles it, so the lighting on the model does not turn.

```kotlin
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.animation.Transition.animateRotation
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberNode

@Composable
fun TurntableScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    val centerNode = rememberNode(engine)

    val cameraNode = rememberCameraNode(engine) {
        position = Position(y = -0.5f, z = 2.0f)
        lookAt(centerNode)
        centerNode.addChildNode(this)
    }

    val transition = rememberInfiniteTransition(label = "Spin")
    val rotation by transition.animateRotation(
        initialValue = Rotation(y = 0f),
        targetValue = Rotation(y = 360f),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 7000)
        )
    )

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        cameraNode = cameraNode,
        cameraManipulator = null,
        onAnimationFrame = {
            centerNode.rotation = rotation
            cameraNode.lookAt(centerNode)
        }
    ) {
        rememberModelInstance(modelLoader, "models/toy_car.glb")?.let {
            ModelNode(modelInstance = it, scaleToUnits = 1.0f)
        }
    }
}
```

### Animate position with Compose

Drive a node's `position` from standard Compose animation APIs.

```kotlin
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun BouncingModelScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    val transition = rememberInfiniteTransition(label = "Bounce")
    val yOffset by transition.animateFloat(
        initialValue = 0f,
        targetValue = 0.5f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "Y"
    )

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader
    ) {
        rememberModelInstance(modelLoader, "models/toy_car.glb")?.let {
            ModelNode(
                modelInstance = it,
                scaleToUnits = 1.0f,
                position = Position(y = yOffset, z = -2f)
            )
        }
    }
}
```

---

## Camera

### Orbit camera at a chosen distance

Use `rememberCameraManipulator` with `orbitRadius` — the camera starts that many meters from
the target, along the default 3/4 viewing angle (`orbitRadius = 2.78f` is the stock
framing). The user can orbit, pan, and zoom.

```kotlin
SceneView(
    modifier = Modifier.fillMaxSize(),
    engine = engine,
    modelLoader = modelLoader,
    cameraManipulator = rememberCameraManipulator(orbitRadius = 4.5f)
) {
    // nodes here
}
```

To place the eye yourself, pass `orbitHomePosition` (the initial eye position) and
`targetPosition` instead:

```kotlin
val cameraManipulator = rememberCameraManipulator(
    // Absolute eye position. Targets the origin here, so |orbitHomePosition| ≈ 4.47 m
    // is the distance the subject is framed from.
    orbitHomePosition = Position(x = 0f, y = 2f, z = 4f),
    targetPosition = Position(x = 0f, y = 0f, z = 0f)
)
```

!!! warning "`orbitHomePosition` is an absolute eye position, and its **length** is your framing distance"

    Filament's `OrbitManipulator` uses `orbitHomePosition` verbatim as the eye
    (`mEye = mProps.orbitHomePosition`, default `(0, 0, 1)`); it is never re-based on
    `targetPosition`, which only sets the orbit pivot and the initial look direction.

    On top of that, `SceneView`'s default `autoCenterContent = true` translates the DSL
    content so its bounding-box center lands on the **world origin**. The distance your
    subject is framed from is therefore `|orbitHomePosition|` — the coordinates you gave
    your nodes do not survive, and `targetPosition` does not enter into it:

    ```kotlin
    // Frames from |(0, 0.2, 1.2)| ≈ 1.22 m — NOT the 2.7 m that
    // |orbitHomePosition − targetPosition| suggests.
    rememberCameraManipulator(
        orbitHomePosition = Position(0f, 0.2f, 1.2f),
        targetPosition = Position(0f, 0f, -1.5f)
    )
    ```

    Prefer `rememberCameraManipulator(orbitRadius = …)`, which takes the distance directly;
    otherwise pass a vector of that **length**, or set
    `autoCenterContent = false` so authored world positions survive (the framing distance
    then becomes `|orbitHomePosition − contentCenter|`). Both readings coincide when the
    target is the origin — which is why every example on this page looks fine and why the
    discrepancy is hidden in origin-centered examples.

    The built-in double-tap toggles close-up/home, returning to the initial framing
    on the second double-tap; `onDoubleTap` also reaches your callback.

### Fixed camera looking at a point

Use `rememberCameraNode` instead of a manipulator for a static viewpoint.

```kotlin
val cameraNode = rememberCameraNode(engine) {
    position = Position(x = 3f, y = 2f, z = 5f)
    lookAt(Position(0f, 0f, 0f))
}

SceneView(
    modifier = Modifier.fillMaxSize(),
    engine = engine,
    modelLoader = modelLoader,
    cameraNode = cameraNode,
    cameraManipulator = null  // disable orbit gestures
) {
    // nodes here
}
```

### Smooth camera transition

Use `node.transform()` with `smooth = true` to animate the camera to a new
position. Disable the default manipulator (`cameraManipulator = null`) and tick
`cameraNode.onFrame(it)` in `onAnimationFrame` so the smooth interpolation runs:

```kotlin
val cameraNode = rememberCameraNode(engine) {
    position = Position(0f, 2f, 5f)
    lookAt(Position(0f, 0f, 0f))
}

// Call this from a button click or any event:
fun flyToPosition(target: Position) {
    cameraNode.transform(
        position = target,
        smooth = true,
        smoothSpeed = 3f
    )
}

SceneView(
    modifier = Modifier.fillMaxSize(),
    engine = engine,
    modelLoader = modelLoader,
    cameraNode = cameraNode,
    cameraManipulator = null,
    onAnimationFrame = { frameTimeNanos -> cameraNode.onFrame(frameTimeNanos) }
) {
    // ...
}
```

### Limit zoom range

Pass a custom `creator` to `rememberCameraManipulator`. On the default orbit manipulator,
`minZoomDistanceFactor` and `maxZoomDistanceFactor` clamp the camera distance as multiples of
its starting distance. The pinch follows the fingers on every screen (fingers spread by 1.4,
camera 1.4 times closer); `pinchZoomSensitivity` makes it zoom further or less for the same spread. Combine with
`editableScaleRange` on interactive nodes to limit pinch-to-scale on individual objects.

```kotlin
// On the scene level — clamp the orbit camera distance and tune the zoom speed
SceneView(
    modifier = Modifier.fillMaxSize(),
    engine = engine,
    modelLoader = modelLoader,
    cameraManipulator = rememberCameraManipulator(
        creator = {
            CameraGestureDetector.DefaultCameraManipulator(
                eyePosition = Position(0f, 1f, 3f),
                targetPosition = Position(0f, 0f, 0f),
            ).apply {
                pinchZoomSensitivity = 2f     // default 1 follows the fingers; 2 zooms twice as far
                minZoomDistanceFactor = 0.5f  // no closer than half the starting distance
                maxZoomDistanceFactor = 2f    // no farther than twice the starting distance
            }
        }
    )
) {
    // On a per-node level — clamp pinch-to-scale range
    rememberModelInstance(modelLoader, "models/toy_car.glb")?.let {
        ModelNode(
            modelInstance = it,
            scaleToUnits = 1.0f,
            isEditable = true,
            apply = { editableScaleRange = 0.5f..2.0f }
        )
    }
}
```

---

## Interaction

### Tap to select a node

Use `onGestureListener` with `onSingleTapConfirmed`. The `node` parameter is
the tapped node (or `null` if the user tapped empty space).

```kotlin
var selectedNode by remember { mutableStateOf<String?>(null) }

SceneView(
    modifier = Modifier.fillMaxSize(),
    engine = engine,
    modelLoader = modelLoader,
    onGestureListener = rememberOnGestureListener(
        onSingleTapConfirmed = { event, node ->
            selectedNode = node?.name
        }
    )
) {
    rememberModelInstance(modelLoader, "models/toy_car.glb")?.let {
        ModelNode(
            modelInstance = it,
            scaleToUnits = 1.0f,
            apply = { name = "toy_car" }
        )
    }
}
```

### Drag to move a node

`isEditable = true` enables pinch-to-scale and two-finger rotate; `isPositionEditable`
defaults to `false` on `ModelNode`. A drag slides a node over the collision shape of its
**parent**: enable `isPositionEditable = true` inside `apply` and place the model under a
`PlaneNode` (at the root of the scene it takes the drag and does not move). In AR, set
`apply = { isEditable = true }` on the `AnchorNode` instead: its drag follows the detected planes.

```kotlin
SceneView(engine = engine, modelLoader = modelLoader) {
    PlaneNode(size = Size(x = 5f, z = 5f)) {
        rememberModelInstance(modelLoader, "models/toy_car.glb")?.let {
            ModelNode(
                modelInstance = it,
                scaleToUnits = 1.0f,
                isEditable = true,
                apply = { isPositionEditable = true } // enables drag across parent surface
            )
        }
    }
}
```

### Pinch to scale

`isEditable = true` enables pinch-to-scale automatically. Use
`editableScaleRange` to clamp the allowed range.

```kotlin
SceneView(engine = engine, modelLoader = modelLoader) {
    rememberModelInstance(modelLoader, "models/toy_car.glb")?.let {
        ModelNode(
            modelInstance = it,
            scaleToUnits = 0.5f,
            isEditable = true,
            apply = {
                editableScaleRange = 0.2f..2.0f
            }
        )
    }
}
```

### Double-tap to reset

Use the `onDoubleTap` gesture callback to reset a node's transform.

```kotlin
SceneView(
    modifier = Modifier.fillMaxSize(),
    engine = engine,
    modelLoader = modelLoader,
    onGestureListener = rememberOnGestureListener(
        onDoubleTap = { event, node ->
            node?.apply {
                position = Position(0f, 0f, -2f)
                rotation = Rotation(0f)
                scale = Scale(1f)
            }
        }
    )
) {
    rememberModelInstance(modelLoader, "models/toy_car.glb")?.let {
        ModelNode(
            modelInstance = it,
            scaleToUnits = 1.0f,
            isEditable = true
        )
    }
}
```

### Long-press context menu

Combine `onLongPress` with Compose state to show a dropdown or bottom sheet.

```kotlin
var showMenu by remember { mutableStateOf(false) }
var menuNode by remember { mutableStateOf<String?>(null) }

Box(modifier = Modifier.fillMaxSize()) {
    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        onGestureListener = rememberOnGestureListener(
            onLongPress = { event, node ->
                node?.let {
                    menuNode = it.name
                    showMenu = true
                }
            }
        )
    ) {
        rememberModelInstance(modelLoader, "models/toy_car.glb")?.let {
            ModelNode(
                modelInstance = it,
                scaleToUnits = 1.0f,
                apply = { name = "toy_car" }
            )
        }
    }

    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
        DropdownMenuItem(text = { Text("Delete ${menuNode}") }, onClick = { showMenu = false })
        DropdownMenuItem(text = { Text("Duplicate") }, onClick = { showMenu = false })
    }
}
```

---

## Lighting & Environment

### HDR environment from assets

Place your `.hdr` file in the `assets/environments/` folder.

```kotlin
val engine = rememberEngine()
val modelLoader = rememberModelLoader(engine)
val environmentLoader = rememberEnvironmentLoader(engine)

val studioLight = rememberEnvironment(environmentLoader) // built in, no file
// null while it loads, or if the file is missing
val sky = rememberHDREnvironment(environmentLoader, "environments/sky_2k.hdr")

SceneView(
    modifier = Modifier.fillMaxSize(),
    engine = engine,
    modelLoader = modelLoader,
    environment = sky ?: studioLight,
    mainLightNode = rememberMainLightNode(engine) { intensity = 20_000f }
) {
    // nodes here
}
```

### Dynamic time-of-day lighting

Use `DynamicSkyNode` to simulate a sun that moves across the sky.

```kotlin
var timeOfDay by remember { mutableFloatStateOf(14f) } // 0-24

SceneView(
    modifier = Modifier.fillMaxSize(),
    engine = engine,
    modelLoader = modelLoader,
    // DynamicSkyNode provides the sun; drop the default lights
    mainLightNode = null,
    fillLightNode = null
) {
    DynamicSkyNode(
        timeOfDay = timeOfDay,   // 0=midnight, 6=sunrise, 12=noon, 18=sunset
        turbidity = 2f,          // atmospheric haze [1-10]
        sunIntensity = 110_000f
    )

    rememberModelInstance(modelLoader, "models/toy_car.glb")?.let {
        ModelNode(modelInstance = it, scaleToUnits = 1.0f)
    }
}

// Drive timeOfDay from a Slider, animation, or system clock.
```

### Add fog

Use `FogNode` with a `rememberView` reference.

```kotlin
val engine = rememberEngine()
val modelLoader = rememberModelLoader(engine)
val view = rememberView(engine)

var fogEnabled by remember { mutableStateOf(true) }

SceneView(
    modifier = Modifier.fillMaxSize(),
    engine = engine,
    modelLoader = modelLoader,
    view = view
) {
    FogNode(
        view = view,
        density = 0.05f,
        height = 1.0f,
        color = Color(0xFFCCDDFF),
        enabled = fogEnabled
    )

    // scene content...
}
```

### Multiple lights in a scene

Combine the main directional light with additional point or spot lights using
`LightNode`. Remember: `apply` is a **named parameter**, not a trailing lambda.

```kotlin
SceneView(
    modifier = Modifier.fillMaxSize(),
    engine = engine,
    modelLoader = modelLoader,
    mainLightNode = rememberMainLightNode(engine) { intensity = 50_000f }
) {
    // Warm point light on the left
    LightNode(
        type = LightManager.Type.POINT,
        position = Position(x = -2f, y = 2f, z = 0f),
        apply = {
            color(1.0f, 0.8f, 0.6f)
            intensity(80_000f)
            falloff(10.0f)
        }
    )

    // Cool point light on the right
    LightNode(
        type = LightManager.Type.POINT,
        position = Position(x = 2f, y = 2f, z = 0f),
        apply = {
            color(0.6f, 0.8f, 1.0f)
            intensity(80_000f)
            falloff(10.0f)
        }
    )

    // Spot light from above
    LightNode(
        type = LightManager.Type.FOCUSED_SPOT,
        position = Position(y = 3f),
        apply = {
            intensity(100_000f)
            falloff(8.0f)
            castShadows(true)
        }
    )

    rememberModelInstance(modelLoader, "models/toy_car.glb")?.let {
        ModelNode(modelInstance = it, scaleToUnits = 1.0f)
    }
}
```

---

## AR Patterns

### Tap-to-place on a plane

Tap the screen to place a model on a detected AR plane.
For real-size product placement with a furniture catalog, see [AR furniture placement in Compose](recipes/ar-furniture-placement-compose.md).

```kotlin
@Composable
fun TapToPlaceScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    var anchor by remember { mutableStateOf<Anchor?>(null) }
    var frame by remember { mutableStateOf<Frame?>(null) }

    val instance = rememberModelInstance(modelLoader, "models/toy_car.glb")

    ARSceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        planeRenderer = true,
        sessionConfiguration = { session, config ->
            config.depthMode = Config.DepthMode.AUTOMATIC
            config.instantPlacementMode = Config.InstantPlacementMode.LOCAL_Y_UP
            config.lightEstimationMode = Config.LightEstimationMode.ENVIRONMENTAL_HDR
        },
        onSessionUpdated = { _, updatedFrame -> frame = updatedFrame },
        onGestureListener = rememberOnGestureListener(
            onSingleTapConfirmed = { event, node ->
                if (node == null) {
                    frame?.hitTest(event.x, event.y)
                        ?.firstOrNull { it.isValid(depthPoint = false, point = false) }
                        ?.createAnchorOrNull()
                        ?.let { anchor = it }
                }
            }
        )
    ) {
        anchor?.let { a ->
            key(a) { // before 4.83.1, the model disappears without it
                AnchorNode(anchor = a) {
                    instance?.let {
                        ModelNode(
                            modelInstance = it,
                            scaleToUnits = 0.5f,
                            isEditable = true
                        )
                    }
                }
            }
        }
    }
}
```

### Place multiple objects

Store a list of anchors. Each tap adds a new anchor with its own model.

```kotlin
@Composable
fun MultiPlaceScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    var anchors by remember { mutableStateOf(listOf<Anchor>()) }
    val latestFrame = remember { arrayOfNulls<Frame>(1) }

    ARSceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        planeRenderer = true,
        sessionConfiguration = { session, config ->
            config.instantPlacementMode = Config.InstantPlacementMode.LOCAL_Y_UP
            config.lightEstimationMode = Config.LightEstimationMode.ENVIRONMENTAL_HDR
        },
        onSessionUpdated = { _, updatedFrame -> latestFrame[0] = updatedFrame },
        onGestureListener = rememberOnGestureListener(
            onSingleTapConfirmed = { event, node ->
                if (node == null) {
                    latestFrame[0]?.hitTest(event.x, event.y)
                        ?.firstOrNull { it.isValid(depthPoint = false, point = false) }
                        ?.createAnchorOrNull()
                        ?.let { anchors = anchors + it }
                }
            }
        )
    ) {
        anchors.forEach { a ->
            key(a) {
                AnchorNode(anchor = a) {
                    // Each ModelNode must own its own ModelInstance
                    rememberModelInstance(modelLoader, "models/toy_car.glb")?.let {
                        ModelNode(
                            modelInstance = it,
                            scaleToUnits = 0.3f,
                            isEditable = true
                        )
                    }
                }
            }
        }
    }
}
```

### Show a reticle cursor

Use `HitResultNode` with the screen center coordinates to show a cursor that
tracks the detected surface.

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import com.google.ar.core.Config
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelLoader

@Composable
fun ReticleScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val view = LocalView.current

    ARSceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        materialLoader = materialLoader,
        planeRenderer = true,
        sessionConfiguration = { _, config ->
            config.lightEstimationMode = Config.LightEstimationMode.ENVIRONMENTAL_HDR
        }
    ) {
        HitResultNode(
            xPx = view.width / 2f,
            yPx = view.height / 2f
        ) {
            SphereNode(radius = 0.02f)
        }
    }
}
```

### Track a real-world image

Use `AugmentedImageNode` to overlay 3D content on a detected real-world image.

```kotlin
import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.google.ar.core.AugmentedImage
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.arcore.addAugmentedImage
import io.github.sceneview.ar.arcore.getUpdatedAugmentedImages
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun ImageTrackingScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val context = LocalContext.current

    var augmentedImages by remember {
        mutableStateOf<Map<String, AugmentedImage>>(emptyMap())
    }

    ARSceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        sessionConfiguration = { session, config ->
            config.addAugmentedImage(
                session,
                "target",
                context.assets.open("augmentedimages/target.jpg")
                    .use(BitmapFactory::decodeStream)
            )
        },
        onSessionUpdated = { _, frame ->
            frame.getUpdatedAugmentedImages().forEach { image ->
                augmentedImages = augmentedImages.toMutableMap().apply {
                    this[image.name] = image
                }
            }
        }
    ) {
        augmentedImages.values.forEach { image ->
            key(image.name) {
                AugmentedImageNode(augmentedImage = image) {
                    rememberModelInstance(modelLoader, "models/rabbit.glb")?.let {
                        ModelNode(
                            modelInstance = it,
                            scaleToUnits = image.extentX
                        )
                    }
                }
            }
        }
    }
}
```

### Face filter with front camera

Use the front camera with `AugmentedFaceNode` for face mesh effects.

```kotlin
@Composable
fun FaceFilterScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)

    var trackedFaces by remember {
        mutableStateOf(listOf<AugmentedFace>())
    }

    val faceMaterial = remember(materialLoader) {
        materialLoader.createColorInstance(
            colorOf(r = 0.5f, g = 0.8f, b = 1.0f, a = 0.4f)
        )
    }

    ARSceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        materialLoader = materialLoader,
        sessionFeatures = setOf(Session.Feature.FRONT_CAMERA),
        sessionCameraConfig = ::frontCameraConfig,
        augmentedFaceMode = Config.AugmentedFaceMode.MESH3D,
        onSessionUpdated = { session, _ ->
            trackedFaces = session.getAllTrackables(AugmentedFace::class.java)
                .filter { it.trackingState == TrackingState.TRACKING }
        }
    ) {
        trackedFaces.forEach { face ->
            AugmentedFaceNode(
                augmentedFace = face,
                meshMaterialInstance = faceMaterial
            )
        }
    }
}
```

---

## Layout & Composition

### 3D viewer in a scrollable list

Wrap the `SceneView` in a fixed-height container inside a `LazyColumn` (use `surfaceType = SurfaceType.TextureSurface` so it scrolls inline inside `Card`s).

Every live scene has its own surface, its own model and its own rendering. For more than a few products, show images from [`rememberModelThumbnail`](cheatsheet.md#thumbnails-off-screen-no-view) and open one live viewer on tap.

```kotlin
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.sceneview.SceneView
import io.github.sceneview.SurfaceType
import io.github.sceneview.math.Position
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

data class Product(val name: String, val modelPath: String)

@Composable
fun ProductListScreen(products: List<Product>) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(products) { product ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Column {
                    val instance = rememberModelInstance(modelLoader, product.modelPath)
                    SceneView(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(250.dp),
                        surfaceType = SurfaceType.TextureSurface,
                        engine = engine,
                        modelLoader = modelLoader,
                        cameraManipulator = rememberCameraManipulator(
                            orbitHomePosition = Position(0f, 0.5f, 2f),
                            targetPosition = Position(0f)
                        )
                    ) {
                        instance?.let {
                            ModelNode(
                                modelInstance = it,
                                scaleToUnits = 1.0f
                            )
                        }
                    }
                    Text(
                        product.name,
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }
        }
    }
}
```

### Split screen: 3D + Compose UI

Use a `Column` or `Row` to place the 3D viewport alongside regular Compose UI.

```kotlin
@Composable
fun SplitScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    var scale by remember { mutableFloatStateOf(1.0f) }

    Column(modifier = Modifier.fillMaxSize()) {
        // Top half: 3D scene
        SceneView(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            engine = engine,
            modelLoader = modelLoader
        ) {
            rememberModelInstance(modelLoader, "models/toy_car.glb")?.let {
                // scaleToUnits is read once: the slider scales the parent.
                Node(scale = Scale(scale)) {
                    ModelNode(modelInstance = it, scaleToUnits = 1f)
                }
            }
        }

        // Bottom half: Controls
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(16.dp)
        ) {
            Text("Scale: %.1f".format(scale))
            Slider(
                value = scale,
                onValueChange = { scale = it },
                valueRange = 0.1f..3.0f
            )
        }
    }
}
```

### Overlay Compose UI on 3D scene

Use a `Box` to layer Compose widgets on top of the `SceneView`.

<div class="sv-node-demo" markdown="1">
<div class="sv-node-demo__media" markdown="1">

![A 3D scene with the title Model Viewer at the top and a plus button at the bottom right](assets/images/recipes/overlay.webp){ width=640 height=708 loading=lazy }

</div>
<div class="sv-node-demo__code" markdown="1">

```kotlin
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.sceneview.SceneView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun OverlayScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    Box(modifier = Modifier.fillMaxSize()) {
        SceneView(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            modelLoader = modelLoader
        ) {
            rememberModelInstance(modelLoader, "models/toy_car.glb")?.let {
                ModelNode(modelInstance = it, scaleToUnits = 1.0f)
            }
        }

        // Floating action button overlay
        FloatingActionButton(
            onClick = { /* action */ },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
        ) {
            Text("+")
        }

        // Top status bar overlay
        Surface(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 48.dp),
            color = Color.Black.copy(alpha = 0.5f),
            shape = RoundedCornerShape(50)
        ) {
            Text(
                "Model Viewer",
                color = Color.White,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
            )
        }
    }
}
```

</div>
</div>

### ViewNode: Compose inside 3D space

Use `ViewNode` to render Compose UI as a texture mapped onto a plane in the 3D
scene.

```kotlin
@Composable
fun ViewNodeScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val windowManager = rememberViewNodeManager()

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        viewNodeWindowManager = windowManager
    ) {
        ViewNode(windowManager = windowManager) {
            Card(
                modifier = Modifier.padding(8.dp),
                colors = CardDefaults.cardColors(
                    containerColor = Color.White.copy(alpha = 0.9f)
                )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Hello 3D World!", style = MaterialTheme.typography.titleLarge)
                    Text("This is a Compose Card rendered in 3D space.")
                }
            }
        }

        rememberModelInstance(modelLoader, "models/toy_car.glb")?.let {
            ModelNode(
                modelInstance = it,
                scaleToUnits = 1.0f,
                position = Position(x = 1f)
            )
        }
    }
}
```

---

## Materials

### Create a solid color material

Use `materialLoader.createColorInstance()` to create a solid PBR color material
(or `createUnlitColorInstance()` for a flat, unlit color). Use `colorOf()` to convert from Compose `Color`.

```kotlin
val engine = rememberEngine()
val materialLoader = rememberMaterialLoader(engine)

val redMaterial = remember(materialLoader) {
    materialLoader.createColorInstance(colorOf(Color.Red))
}

val customMaterial = remember(materialLoader) {
    materialLoader.createColorInstance(
        colorOf(r = 0.2f, g = 0.6f, b = 1.0f, a = 1.0f)
    )
}
```

### Apply a material to geometry nodes

Pass the `materialInstance` to any geometry node: `CubeNode`, `SphereNode`,
`CylinderNode`, `PlaneNode`, `LineNode`, or `PathNode`.

<div class="sv-node-demo" markdown="1">
<div class="sv-node-demo__media" markdown="1">

![A red cube, a blue sphere and a green cylinder above a gray floor](assets/images/recipes/materials.webp){ width=640 height=480 loading=lazy }

</div>
<div class="sv-node-demo__code" markdown="1">

```kotlin
@Composable
fun MaterialDemoScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)

    val redMaterial = remember(materialLoader) {
        materialLoader.createColorInstance(colorOf(Color.Red))
    }
    val blueMaterial = remember(materialLoader) {
        materialLoader.createColorInstance(colorOf(Color.Blue))
    }
    val greenMaterial = remember(materialLoader) {
        materialLoader.createColorInstance(colorOf(Color.Green))
    }

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        materialLoader = materialLoader
    ) {
        CubeNode(
            size = Size(0.5f, 0.5f, 0.5f),
            materialInstance = redMaterial,
            position = Position(x = -1f, z = -2f)
        )
        SphereNode(
            radius = 0.3f,
            materialInstance = blueMaterial,
            position = Position(x = 0f, z = -2f)
        )
        CylinderNode(
            radius = 0.2f,
            height = 0.8f,
            materialInstance = greenMaterial,
            position = Position(x = 1f, z = -2f)
        )
        PlaneNode(
            size = Size(x = 5f, z = 5f),
            materialInstance = remember(materialLoader) {
                materialLoader.createColorInstance(colorOf(rgb = 0.3f))
            },
            position = Position(y = -0.5f)
        )
    }
}
```

</div>
</div>
