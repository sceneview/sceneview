# flutter_sceneview

> **End of life:** SceneViewSwift, Flutter and React Native: **4.68.0 (November 2026)** is the last release. No new releases. See [DEPRECATION.md](https://github.com/sceneview/sceneview/blob/main/DEPRECATION.md).

[![License: Apache 2.0](https://img.shields.io/badge/License-Apache%202.0-blue.svg)](https://opensource.org/licenses/Apache-2.0)
[![GitHub](https://img.shields.io/badge/GitHub-sceneview%2Fsceneview-black)](https://github.com/sceneview/sceneview)

Flutter plugin for [SceneView](https://sceneview.dev) — 3D and AR scenes using native renderers.

| Platform | Renderer                          | Status                          |
|----------|-----------------------------------|---------------------------------|
| Android  | Filament (via Jetpack Compose)    | End of life at 4.68.0  |
| iOS      | RealityKit (via SceneViewSwift)   | End of life at 4.68.0  |

## Features

- Load and display 3D models (GLB/GLTF) using native renderers
- AR scenes with plane detection on Android (ARCore) and iOS (ARKit)
- AR tap-to-place: tap a surface to anchor a model, then drag, twist and pinch
  it — Android and iOS
- HDR environment lighting (Android; iOS support pending — #909)
- Orbit camera controls (touch gestures)
- `SceneViewController` for imperative commands
- Geometry and light node APIs — rendered natively on **Android**; the iOS
  RealityKit port is not yet bridged (#909)

> This plugin exposes a **subset** of the SceneView SDK. See the
> [Controller API](#controller-api) note and issue
> [#909](https://github.com/sceneview/sceneview/issues/909) for the full
> coverage map.

## Installation

> **Naming note:** this package publishes to pub.dev as **`flutter_sceneview`**
> ([#2735](https://github.com/sceneview/sceneview/issues/2735)). Two similar
> pub.dev names are *not* what you want, for different reasons:
> `sceneview` is this project's own pre-rename package, abandoned at 3.6.1 —
> ours, but years stale; `sceneview_flutter` is an unrelated third-party demo
> upload at 0.0.1. Neither receives updates.

In your `pubspec.yaml`:

```yaml
dependencies:
  flutter_sceneview: ^4.68.0
```

This tracks the latest version **published to pub.dev**, which lags the SDK's
`VERSION_NAME` whenever the `pub-publish` job has not shipped the newest
release yet. Do not raise it to match the Android SDK version: a caret range
against an unpublished version resolves to nothing and fails `flutter pub get`.

Or as a Git dependency (note: at tags `v4.24.0` and earlier the package name
was `sceneview_flutter` — the dependency key must match the name at the ref):

```yaml
dependencies:
  flutter_sceneview:
    git:
      url: https://github.com/sceneview/sceneview
      path: flutter/sceneview_flutter
      ref: main
```

Then run:

```sh
flutter pub get
```

### Android setup

Minimum SDK 24. In `android/app/build.gradle`:

```groovy
android {
    defaultConfig {
        minSdkVersion 24
    }
}
```

### iOS setup

Minimum iOS 18 (`SceneViewSwift`'s `Package.swift` requires iOS 18.0). In
`ios/Podfile`:

```ruby
platform :ios, '18.0'
```

The plugin's iOS bridge wraps `SceneViewSwift` (the RealityKit renderer), and
declares it as a **pod** dependency. `SceneViewSwift` is **not published to the
CocoaPods trunk**, so your `Podfile` has to say where it comes from — otherwise
`pod install` fails with `Unable to find a specification for 'SceneViewSwift'`.

Installing the plugin from pub.dev (no clone of the SDK repo):

```ruby
target 'Runner' do
  use_frameworks!
  pod 'SceneViewSwift',
      :podspec => 'https://raw.githubusercontent.com/sceneview/sceneview/main/SceneViewSwift.podspec'
  flutter_install_all_ios_pods File.dirname(File.realpath(__FILE__))
end
```

`:podspec =>` reads the spec from `main` while the *sources* still come from the
tag the spec pins (`:tag => "v#{s.version}"`), so the build stays reproducible.
The `:git => …, :tag => 'vX.Y.Z'` alternative works from **`v4.28.0`** onwards:
CocoaPods resolves `:git` by looking for `SceneViewSwift.podspec` at the root of
the checked-out tag, and `v4.27.0` and earlier do not carry it — a tag that old
fails with exactly the `Unable to find a specification` error this section
exists to prevent.

Working from a checkout of the SDK monorepo instead — point at the **repo root**,
which is where `SceneViewSwift.podspec` lives:

```ruby
  pod 'SceneViewSwift', :path => '<path-to>/sceneview'
```

> **Adding the Swift package to your Xcode project does not work**, and this
> README used to tell you to do exactly that. The bridge is itself a pod, so it
> compiles inside the generated `Pods.xcodeproj`, which cannot see a package
> added to `Runner.xcodeproj`; the build fails with
> `Unable to find module dependency: 'SceneViewSwift'`. The pod route is what
> makes `import SceneViewSwift` resolve.

`samples/flutter-demo/ios/Podfile` is a working reference.

> **Pick the tag to match the plugin, not the pub.dev range.** The two versions
> are resolved by different package managers and only the pub.dev one is allowed
> to lag: `ios/Classes/*.swift` compiles against whatever tag *your* app pins.
> The plugin builds on `SceneViewerHostView`, which landed **after** `v4.26.0` —
> no `SceneViewer*` type exists at that tag or earlier — and it calls the
> two-parameter `onTapEntity` (the tapped model root is the second parameter),
> so pin `v4.27.0` or newer.
>
> Nothing in this repository's CI will warn you: `bridge-ios-compile.yml`
> type-checks the plugin against the `SceneViewSwift` sources *in the repo*, not
> against the tag your app resolves. A stale pin therefore surfaces as a Swift
> compile error in your own build — loud and at build time, never a runtime
> surprise, but yours to notice.

> **iOS 3D models.** Call `controller.loadModel` in `onViewCreated`. The iOS bridge
> ignores `initialModels`. It forwards `loadModel` to `SceneViewerHostView`, which
> uses SceneViewSwift's glTF 2.0 importer for `.glb` and `.gltf` since 4.65.0.
> Add the model and any external buffers and images to the iOS app bundle,
> or use a self-contained model for an HTTP(S) URL. Files that require Draco or
> meshopt compression must be re-exported without it. RealityKit loads USD and
> `.reality`. [AR placement](#ar-tap-to-place) has a separate format check.

## Usage

### 3D Scene

```dart
import 'package:flutter_sceneview/flutter_sceneview.dart';

final controller = SceneViewController();

SceneView(
  controller: controller,
  onViewCreated: () {
    controller.setEnvironment('environments/studio_small.hdr');
    controller.loadModel(const ModelNode(modelPath: 'models/moto_helmet.glb'));
  },
)
```

### AR Scene

```dart
import 'package:flutter/foundation.dart' show TargetPlatform, defaultTargetPlatform;
import 'package:flutter_sceneview/flutter_sceneview.dart';

final chair = ModelNode(
  modelPath: defaultTargetPlatform == TargetPlatform.iOS
      ? 'models/chair.usdz'
      : 'models/chair.glb',
  scale: 0.5,
);

final controller = SceneViewController();

ARSceneView(
  controller: controller,
  planeDetection: true,
  onViewCreated: () {
    controller.loadModel(chair);
  },
)
```

### AR tap-to-place

Reuse `chair` from the AR example above. Each tap on a detected surface anchors a copy.
The user can then drag it with one finger, twist with two fingers to rotate it,
and pinch to scale it.

```dart
ARSceneView(
  placeOnTap: chair,
)
```

For control over each placement (which model, undo, gesture flags), take the
hit yourself and keep the returned handle:

```dart
final controller = SceneViewController();
final placed = <PlacedModel>[];

ARSceneView(
  controller: controller,
  onPlaneTap: (ARHitResult hit) async {
    placed.add(await controller.placeModel(
      hit,
      chair,
      rotatable: false, // editable / draggable / rotatable / scalable, all true by default
    ));
  },
);

// Later:
await controller.removePlacedModel(placed.removeLast());
```

- `ModelNode.scale` is the size of the model's **largest dimension in metres**
  once placed. `x` / `y` / `z` are ignored: the model sits bottom-centred on the
  hit point, facing the camera.
- Pinch scale is clamped to 0.25x–4x of the placed size. Dragging slides the
  model along detected planes and re-anchors it where it is released.
- Android accepts glTF/GLB assets and HTTPS URLs. On iOS, use a bundle resource
  or HTTP(S) URL ending in `.usdz`, `.usd`, `.usda`, `.usdc` or `.reality`.
  The iOS AR bridge also accepts extensionless names.
- The iOS AR bridge rejects other extensions, including `.glb` and `.gltf`, before
  loading. `placeModel` throws a `PlatformException` with code `UNSUPPORTED_FORMAT`.
  AR `loadModel` logs the rejection and skips the model. Other placement errors
  include `NOT_TRACKING` (Android), `NOT_READY` (iOS) and `LOAD_FAILED`.
- `ARHitResult` carries the world position (`x`, `y`, `z`), the rotation
  quaternion (`qx`, `qy`, `qz`, `qw`, +Y along the plane normal), `planeType`
  and `distance` from the camera.
- On iOS, setting `onPlaneTap` or `placeOnTap` replaces the legacy behaviour
  where a plane tap re-placed the last model loaded with `loadModel`.
- `clearScene()` also removes placed models.

### Controller API

| Method                                | Description                                              |
|----------------------------------------|----------------------------------------------------------|
| `loadModel(ModelNode)`                 | Load a model in a format supported by the current view   |
| `clearScene()`                         | Remove all models from the scene, placed models included |
| `placeModel(ARHitResult, ModelNode)`   | Anchor a model at an AR plane hit, with drag / rotate / scale gestures; returns a `PlacedModel` |
| `removePlacedModel(PlacedModel)`       | Remove one model placed with `placeModel`                |
| `setEnvironment(String path)`          | Set HDR environment for image-based lighting (Android; iOS accepts but does not apply it — #909) |
| `addGeometry(GeometryNode)`            | Add a geometry node — rendered on **Android**; iOS port pending (#909) |
| `addLight(LightNode)`                  | Add a light node — rendered on **Android**; iOS port pending (#909) |
| `setCameraControlMode(CameraControlMode)` | Change the camera mode at runtime (v4.3.0)            |
| `setAutoCenterContent(bool)`           | Toggle content auto-centring at runtime (v4.3.0)         |
| `isAttached`                           | Whether the controller is attached to a live view        |

> ⚠️ **Bridge coverage.** This plugin exposes a subset of the native SceneView
> SDK. `addGeometry` / `addLight` render natively on Android only; plane events
> and the HDR environment are forwarded on Android but not yet on iOS. Node taps
> reach `onTap` for `SceneView` (3D) on Android and iOS, carrying the model
> file's base name without extension — see "`onTap` on iOS — fixed (#3045)"
> below. For `ARSceneView` taps stay Android-only,
> since SceneViewSwift's `ARSceneView` exposes no entity hit-test hook
> ([#2051](https://github.com/sceneview/sceneview/issues/2051)).
> Camera positioning, `ViewNode` / `ImageNode` / `VideoNode` / `TextNode`,
> advanced AR anchors and the `sceneview-core` physics/geometry APIs are not
> bridged at all. The full gap is tracked in the
> [#909](https://github.com/sceneview/sceneview/issues/909) umbrella.

### Camera controls & content centring (v4.3.0)

`SceneView` accepts a `cameraControlMode` and `autoCenterContent`:

```dart
SceneView(
  controller: controller,
  cameraControlMode: CameraControlMode.pan, // .orbit | .pan | .firstPerson
  autoCenterContent: false,                 // default true
)
```

`CameraControlMode.pan` and `.firstPerson` are iOS-only in v4.3.0; on Android
they fall back to orbit. `autoCenterContent` is iOS-first — the Android side
is tracked in issue #1051.

### AR recording (v4.3.0 — iOS)

`ARRecorder` records an AR session to a `.mov` video (iOS via ReplayKit):

```dart
final recorder = ARRecorder(arController);

await recorder.startRecording();
// ... later ...
final path = await recorder.stopRecording();
await recorder.saveToPhotoLibrary(path);
```

`ARRecorder` is iOS-only; on Android every method throws an `UnsupportedError`
(ARCore session recording is tracked in issue #1051). The host iOS app must
declare `NSPhotoLibraryAddUsageDescription` in `Info.plist` to use
`saveToPhotoLibrary`.

### ModelNode properties

| Property    | Type     | Default | Description                         |
|-------------|----------|---------|-------------------------------------|
| `modelPath` | `String` | —       | Asset path or URL to the model      |
| `x`         | `double` | `0.0`   | X position in world space           |
| `y`         | `double` | `0.0`   | Y position in world space           |
| `z`         | `double` | `0.0`   | Z position in world space           |
| `scale`     | `double` | `1.0`   | Uniform scale factor                |

## Architecture

```
Flutter (Dart)
  |
  +-- PlatformView -----> Android: ComposeView + SceneView { }
  |                        (Filament renderer, SceneView SDK)
  |
  +-- PlatformView -----> iOS 3D: SceneViewerHostView + SceneViewSwift
  |                        (RealityKit renderer — the shared host, also used by
  |                         the React Native bridge and sceneview-compose)
  |
  +-- PlatformView -----> iOS AR: UIHostingController + ARSceneView
                           (RealityKit renderer)
```

Method channels bridge Dart commands (`loadModel`, `clearScene`, `setEnvironment`) to native implementations.

## Limitations

- Geometry and light nodes are not yet rendered on iOS (API exists for forward compatibility; Android renders them)
- `onTap` is delivered for `SceneView` (3D) on both Android and iOS (fixed in
  #3045 — see below). `ARSceneView` taps are Android-only
- `onModelLoaded` is not bridged; a model that fails to load is logged natively
  and not reported to Dart. The prefix to grep for differs by path, because the
  two paths report from different places: the 3D viewer logs
  `[SceneViewSwift] SceneViewerHostView failed to load model '<path>': <error>`,
  while AR logs `[flutter_sceneview] Cannot load AR model '<path>': <reason>`
  for an extension rejected by the AR bridge, and
  `[flutter_sceneview] Failed to load AR model '<path>': <error>` for anything else
- Only Android and iOS are supported; other platforms show a fallback message

### `onTap` on iOS — fixed (#3045)

This gap is closed. Two independent bugs, not one — both had to be fixed before a
tap reached Dart:

1. **Touch delivery.** The Flutter iOS embedding registers each platform view's
   `UIGestureRecognizer`s with a *blocking policy* that decides how Flutter's own
   gesture arena interacts with them. This plugin never set one, so it got
   Flutter's default, `.waitUntilTouchesEnded` — which, per Flutter's own header
   doc, lets a platform view's recognizers see the whole touch sequence but never
   *complete* recognition. Measured directly: with that default, not even a bare,
   untargeted `SpatialTapGesture()` added as a control ever invoked its handler,
   on any tap, while a `DragGesture` on the same view (continuous, driven by raw
   touch deltas rather than a recognizer-state transition) visibly orbited the
   camera throughout. Both `SceneViewFactory` and `ARSceneViewFactory` now
   register with `.eager` instead (`SceneViewPlugin.register(with:)`), which lets
   a platform view's own recognizers complete as soon as Flutter decides they
   should run.
2. **Entity resolution.** Fixing touch delivery was necessary but not
   sufficient: RealityKit's `targetedToAnyEntity()` — the modifier `SceneView`'s
   tap gesture used to resolve which entity was hit — still resolved nothing from
   inside a Flutter platform view, measured side by side with the same untargeted
   control, which fired at the correct location on every tap while the targeted
   gesture fired on none. `RealityViewCameraContent.entities(at:in:)` (a second,
   more direct RealityKit hit-test API) showed the identical symptom: zero hits,
   at a location with a non-zero entity count in scope. Both are screen-space
   picks that depend on something about how the rendered frame is read back, and
   that reads back empty specifically through Flutter's platform-view
   compositing. `SceneView`'s tap gesture on iOS/macOS now sidesteps screen-space
   picking entirely — it resolves the tapped entity with a manual screen-to-world
   raycast (`Scene.raycast`, a CPU geometry test against collision shapes) built
   from the camera SceneView already tracks for rendering, using the location the
   *untargeted* gesture reliably reports.

Verified on an iPhone 17 Pro Max simulator (iOS 26.3): tapping the Flutter
demo's Fox model shows "Tapped: khronos_fox"; it did not before either fix, and
a tap on empty space still reports nothing (no false positive).

**Known residual gap, not yet re-verified on-device**: the raycast above assumes
the camera SceneView's own gesture math drives (`.orbit` / `.pan` /
`.firstPerson` — the three modes this bridge's `cameraControlMode` prop can
request). A native SwiftUI caller using one of the three Apple-native modes
(`.none` / `.tilt` / `.dolly`, which delegate the camera to
`realityViewCameraControls(_:)` and have no Flutter/React Native equivalent)
was not re-verified after this change; see the comment above `tapGesture` in
`SceneView.swift` for the gate that closes it once there is room to build and
check.

## Contributing

See [CONTRIBUTING.md](https://github.com/sceneview/sceneview/blob/main/CONTRIBUTING.md).

## License

Apache-2.0 — see [LICENSE](LICENSE) for details.
