# SceneView Samples — Recipe Index

This directory contains sample apps demonstrating SceneView capabilities across Android, Web and Desktop. The iOS, Flutter and React Native samples are kept for existing users: those SDKs reached end of life at 4.68.0 ([DEPRECATION.md](../DEPRECATION.md)).

> **Sample apps are English-only — do not add localized resources.** They are technical demonstrations for developers; localization adds maintenance and test-matrix cost for zero practical value (see [#1294](https://github.com/sceneview/sceneview/issues/1294)).

## Quick reference — "I want to..."

The sample names below (except `android-starter` and `android-demo`) are `sceneview-mcp` sample IDs — fetch the full code with the MCP `get_sample` tool — not directories under `samples/`.

| I want to... | Sample | Key code |
|---|---|---|
| Start from the smallest runnable app | [`android-starter`](android-starter/) | One `SceneView { }` screen, one model |
| Show a 3D model with orbit camera | `model-viewer` | `SceneView { ModelNode(modelInstance) }` |
| Place a model in AR on a surface | `ar-model-viewer` | `AutoPlacementScene(assetReady = …) { AutoPlacementModel(…) }` |
| Control camera orbit/pan/zoom | `camera-manipulator` | `rememberCameraManipulator()` |
| Draw lines and curves | `line-path` | `LineNode(start, end)`, `PathNode(points)` |
| Add text labels in 3D | `text-labels` | `TextNode(text = "Label")` |
| Procedural sky + fog atmosphere | `dynamic-sky` | `DynamicSkyNode`, `FogNode` |
| Add physics (gravity, bounce) | `physics-demo` | Tap-to-spawn with Euler integration |
| Bloom, DoF, SSAO effects | `post-processing` | View options (bloomOptions, etc.) |
| Local reflections / IBL zones | `reflection-probe` | `ReflectionProbeNode` |
| Detect real-world images in AR | `ar-augmented-image` | `AugmentedImageNode(image)` |
| Share AR anchors across devices | `ar-cloud-anchor` | `CloudAnchorNode(anchor)` |
| Build a full demo app | `android-demo` | 3-tab Material 3 app (Showcase, AR View, About) |

## Samples by category

### 3D Scenes

| Sample | Description | Complexity |
|---|---|---|
| `model-viewer` | Load a glTF/GLB model, HDR environment, orbit camera, animations | Beginner |
| `camera-manipulator` | Orbit, pan, zoom camera with gesture and collision hit-testing | Beginner |
| `line-path` | LineNode, PathNode, procedural curves, animated sine waves | Intermediate |
| `text-labels` | World-space text labels with face-to-camera constraints | Intermediate |
| `dynamic-sky` | Procedural sky + fog atmosphere, real-time parameter sliders | Advanced |
| `physics-demo` | Tap-to-spawn spheres with gravity, bounce, Euler integration | Advanced |
| `post-processing` | Bloom, Depth of Field, SSAO, fog — all post-processing effects | Advanced |
| `reflection-probe` | ReflectionProbeNode, zone-based IBL switching | Advanced |

### Augmented Reality

| Sample | Description | Complexity |
|---|---|---|
| `ar-model-viewer` | Tap-to-place on planes, model picker, pinch/rotate | Beginner |
| `ar-augmented-image` | Image detection, overlay 3D content on real images | Intermediate |
| `ar-cloud-anchor` | Persistent cross-device anchors via Google Cloud | Advanced |

### Showcase

| Sample | Description |
|---|---|
| `android-starter` | The smallest runnable app: one Compose screen, one model loaded from a URL. `./gradlew :samples:android-starter:installDebug` |
| `android-demo` | Play Store demo app — Showcase, AR View, About tabs (45 demos in 6 catalogue sections, 43 listed on a phone; Material 3) |

## Common recipes (copy-paste ready)

### Minimal 3D model viewer

```kotlin
@Composable
fun ModelViewer() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val model = rememberModelInstance(modelLoader, "models/helmet.glb")

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        cameraManipulator = rememberCameraManipulator()
    ) {
        model?.let { ModelNode(modelInstance = it, scaleToUnits = 1f, autoAnimate = true) }
    }
}
```

### Minimal AR: place on the first floor found

```kotlin
@Composable
fun ARFirstFloor() {
    var anchor by remember { mutableStateOf<Anchor?>(null) }
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val model = rememberModelInstance(modelLoader, "models/chair.glb")

    ARSceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        planeRenderer = true,
        onSessionUpdated = { _, frame ->
            if (anchor == null) {
                anchor = frame.getUpdatedPlanes()
                    .firstOrNull { it.type == Plane.Type.HORIZONTAL_UPWARD_FACING }
                    ?.let { it.createAnchorOrNull(it.centerPose) }
            }
        }
    ) {
        anchor?.let { a ->
            AnchorNode(anchor = a) {
                model?.let { ModelNode(modelInstance = it, scaleToUnits = 0.5f) }
            }
        }
    }
}
```

### Procedural geometry (no model files)

```kotlin
@Composable
fun ProceduralScene() {
    val engine = rememberEngine()
    val materialLoader = rememberMaterialLoader(engine)
    val material = remember(materialLoader) {
        materialLoader.createColorInstance(Color.Gray, metallic = 0f, roughness = 0.4f)
    }

    SceneView(modifier = Modifier.fillMaxSize(), engine = engine) {
        CubeNode(size = Size(0.5f), materialInstance = material)
        SphereNode(radius = 0.3f, materialInstance = material,
            position = Position(x = 1f))
        CylinderNode(radius = 0.2f, height = 0.8f, materialInstance = material,
            position = Position(x = -1f))
    }
}
```

### Embed Compose UI in 3D

```kotlin
@Composable
fun ComposeIn3D() {
    val engine = rememberEngine()
    val windowManager = rememberViewNodeManager()

    SceneView(modifier = Modifier.fillMaxSize(), engine = engine) {
        ViewNode(windowManager = windowManager) {
            Card { Text("Hello from 3D!") }
        }
    }
}
```

### Animated model with controls

```kotlin
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.node.ModelNode as ModelNodeImpl
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun AnimatedModel() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val model = rememberModelInstance(modelLoader, "models/character.glb")
    var modelNode by remember { mutableStateOf<ModelNodeImpl?>(null) }
    var isPlaying by remember { mutableStateOf(true) }

    // autoAnimate is read once, when the node is created: start and stop on the node itself.
    LaunchedEffect(modelNode, isPlaying) {
        val node = modelNode?.takeIf { !it.isModelDestroyed } ?: return@LaunchedEffect
        if (isPlaying) {
            for (index in 0 until node.animationCount) node.playAnimation(index)
            node.requestRender() // a paused scene sleeps, and a new clip does not wake it
        } else {
            node.playingAnimations.clear()
        }
    }

    Column {
        SceneView(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            engine = engine, modelLoader = modelLoader
        ) {
            model?.let {
                ModelNode(modelInstance = it, autoAnimate = false, apply = { modelNode = this })
            }
        }
        Button(onClick = { isPlaying = !isPlaying }) {
            Text(if (isPlaying) "Pause" else "Play")
        }
    }
}
```

### Multiple models in a scene

```kotlin
@Composable
fun MultiModelScene() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val helmet = rememberModelInstance(modelLoader, "models/helmet.glb")
    val car = rememberModelInstance(modelLoader, "models/car.glb")

    SceneView(modifier = Modifier.fillMaxSize(), engine = engine, modelLoader = modelLoader) {
        helmet?.let { ModelNode(modelInstance = it, scaleToUnits = 0.5f,
            position = Position(x = -0.5f)) }
        car?.let { ModelNode(modelInstance = it, scaleToUnits = 0.5f,
            position = Position(x = 0.5f)) }
    }
}
```

## Sample apps by platform

| Directory | Platform | Build command | Verified |
|---|---|---|---|
| `android-demo/` | Android (Jetpack Compose) | `./gradlew :samples:android-demo:bundleRelease` | ✓ |
| `android-tv-demo/` | Android TV | `./gradlew :samples:android-tv-demo:assembleDebug` | ✓ |
| `android-auto-demo/` | Android Auto (parked app) — prototype, not verified in a car | `./gradlew :samples:android-auto-demo:assembleDebug` | |
| `ios-demo/` | iOS (SwiftUI) — end of life: SceneViewSwift 4.68.0 is the last SDK release and 4.69.10 the last App Store build ([DEPRECATION.md](../DEPRECATION.md)) | `open samples/ios-demo/SceneViewDemo.xcodeproj` | |
| `web-demo/` | Web (static site + Filament.js) | `cd samples/web-demo && cp ../../website-static/js/sceneview.js site/js/sceneview.js && npx http-server site -p 8080` — see [`web-demo/README.md`](web-demo/README.md) | |
| `desktop-demo/` | Desktop (Compose) — `SceneViewer` via filament-kmp, JDK 21+ | `./gradlew :samples:desktop-demo:run` | |
| `flutter-demo/` | Flutter — end of life, 4.68.0 is the last release ([DEPRECATION.md](../DEPRECATION.md)) | `cd samples/flutter-demo && flutter build apk --debug` | |
| `react-native-demo/` | React Native — end of life, 4.68.0 is the last release ([DEPRECATION.md](../DEPRECATION.md)) | See [`react-native-demo/SETUP.md`](react-native-demo/SETUP.md) — one-time bridge build + pod install required before first `run-android`/`run-ios` | scaffold only |

"Verified" means the command produced a successful build on a clean
checkout of `main` when the Android rows were last checked (2026-04-11).
The web command changed in October 2026 (#4753) and has not been
re-checked since. The end-of-life samples are kept as they were and are
no longer checked.

### Platform-specific notes

- **Android / Android TV**: copy the root `local.properties` into the
  worktree or export `ANDROID_HOME=~/Library/Android/sdk` before running
  `./gradlew`.
- **Web**: a plain static site, not a Gradle module (see
  `settings.gradle`). Stage `website-static/js/sceneview.js` into
  `site/js/` before serving it; see
  [`web-demo/README.md`](web-demo/README.md).
- **Flutter**: the plugin uses Kotlin 2.0 + Compose Compiler Gradle
  plugin (`org.jetbrains.kotlin.plugin.compose`). No action needed in
  the demo itself; the plugin is wired in
  `flutter/sceneview_flutter/android/build.gradle`.
- **React Native**: native scaffolding is present under `android/` and
  `ios/` with the SceneView namespace `io.github.sceneview.demo.rn`.
  Before first run, build the linked bridge module and install pods —
  see `react-native-demo/SETUP.md` for the exact command sequence.

## Asset integrity

All demo apps are verified by
`.claude/scripts/validate-demo-assets.sh`, which:

- Scans every Kotlin, Swift, Dart, and TypeScript source file under
  `samples/` for glb, gltf, usdz, and hdr string literals, plus the
  Swift-only patterns `asset: "name"` and `ModelNode.load("name")`
  where the `.usdz` suffix is implicit.
- Expands `$CDN/` prefixes to the real GitHub release URL and follows
  redirects when verifying CDN availability (`curl -L`).
- Checks every bundled reference against `src/main/assets/`,
  `Models/`, `src/jsMain/resources/`, and similar platform-specific
  asset directories.

Nothing runs the validator automatically since #3244 removed the local
harness (`pre-push-check.sh`, `quality-gate.sh`) — run it by hand before
touching demo assets. Its could-not-run contract (no `curl` → exit 2, never
a pass and never a "broken CDN") is self-tested by
`.claude/scripts/test-validate-demo-assets.sh`, which `ci.yml` runs
next to the other shell self-test.

To run it manually:

```bash
bash .claude/scripts/validate-demo-assets.sh            # full
bash .claude/scripts/validate-demo-assets.sh --android  # one platform
bash .claude/scripts/validate-demo-assets.sh --no-cdn   # skip CDN HEAD
```

A passing run reports `102 bundled, 55 CDN checked` — if those numbers
drop, a reference was deleted silently and should be investigated.

## Shared module

`samples/common/` contains shared helpers (theme, icons, navigation) used across all Android samples.

## Package naming convention

New Android/JVM-based sample apps use the `io.github.sceneview.demo.*`
prefix. Sub-packages match the sample dimension:

| Sample | Namespace |
|---|---|
| `android-demo/` | `io.github.sceneview.demo` + `.ai`, `.common`, `.demos`, `.feedback`, `.fragments`, `.sketchfab`, `.sources`, `.theme`, `.ui`, `.update`, `.whatsnew` |
| `react-native-demo/` (Android host) | `io.github.sceneview.demo.rn` |
| New samples | `io.github.sceneview.demo.<short-name>` |

One legacy exception: `android-tv-demo/` uses
`io.github.sceneview.sample.tv` for both its Kotlin package and
`applicationId`. This predates the `demo.*` convention. It is
intentionally NOT renamed because `applicationId` is the Play Store
identity for the published TV demo — changing it would break the
install path for every existing user. The Kotlin package could be
renamed independently of `applicationId`, but since no test or
downstream consumer depends on the TV package name, the churn is not
worth the benefit.

**When adding a new sample:** pick `io.github.sceneview.demo.<short>`
from the start, so the inconsistency ends with the TV demo.

## Running the Android demo

```bash
./gradlew :samples:android-demo:assembleDebug
adb install samples/android-demo/build/outputs/apk/debug/android-demo-debug.apk
```

Install and launch (useful for agent-driven workflows):

```bash
adb install -r samples/android-demo/build/outputs/apk/debug/android-demo-debug.apk
adb shell am start -n io.github.sceneview.demo.qa/io.github.sceneview.demo.MainActivity
```

A debug build installs as its own app, `io.github.sceneview.demo.qa` (label "SV QA"),
next to the Play Store one; the activity keeps the `io.github.sceneview.demo` namespace,
so it is spelled in full after the `/`.

> ⚠️ **Not `android run`.** Google's `android` CLI has a measured install
> no-op: it prints `App loaded:` / `Debuggable: true`, then rejects an activity
> the platform resolves fine, **and exits 0 having installed nothing** — leaving
> the previous build on the device. Seen three times in this repo (#2796, #2854,
> #2990). Use `adb install -r` and check the install actually landed:
> `adb shell dumpsys package io.github.sceneview.demo.qa | grep lastUpdateTime`.
