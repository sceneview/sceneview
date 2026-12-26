/**
 * platform-setup.ts
 *
 * Setup guides for every supported SceneView platform.
 * Consolidates Android, iOS, Web, Flutter, React Native, Desktop, and TV.
 */

import { androidStarterProject } from "./android-starter.js";
import { ANDROID_TOOLCHAIN, ANDROID_TOOLCHAIN_SHORT } from "./android-toolchain.js";
import { SURFACE_HINT } from "./api-surface.js";
import {
  IOS_NODE_TYPE_COUNT,
  LATEST_FLUTTER_PUB_RELEASE,
  LATEST_SCENEVIEW_RELEASE,
} from "./generated/version.js";
import { withKotlinImports } from "./kotlin-imports.js";
import { SAMPLES } from "./samples.js";
import { WEB_SETUP } from "./web-setup.js";

export type Platform = "android" | "ios" | "web" | "flutter" | "react-native" | "desktop" | "tv";
export type SetupType = "3d" | "ar";

export const PLATFORM_IDS: Platform[] = [
  "android",
  "ios",
  "web",
  "flutter",
  "react-native",
  "desktop",
  "tv",
];

interface PlatformSetup {
  name: string;
  renderer: string;
  status: string;
  guide3d: string;
  guideAr: string | null;
}

const ANDROID_3D = `## SceneView Android — 3D Setup

${SURFACE_HINT}

${androidStarterProject(false)}

### 2. Toolchain

${ANDROID_TOOLCHAIN}

### 3. Basic 3D Scene

\`\`\`kotlin
@Composable
fun My3DScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    // Orbit camera, key light and environment are built in.
    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader
    ) {
        // null while the file loads, or if it is missing
        rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/SheenChair.glb")?.let { instance ->
            ModelNode(
                modelInstance = instance,
                scaleToUnits = 1.0f
            )
        }
    }
}
\`\`\`

### 4. Asset Location

Place 3D assets in \`src/main/assets/\`:
\`\`\`
app/src/main/assets/
  models/         # GLB/glTF files
  environments/   # HDR environment maps
  materials/      # Custom .filamat materials
\`\`\`

### 5. No Manifest Changes Required

3D-only scenes need no special permissions or manifest entries.`;

const AR_MANIFEST = `The \`arsceneview\` manifest already declares \`android.permission.CAMERA\` and sets
\`com.google.ar.core\` to \`optional\`, so AR runs with nothing to add. Google Play still needs to know
which devices can install the app.

An app that also works without AR (AR Optional) adds these under \`<manifest>\`:

\`\`\`xml
<uses-feature android:name="android.hardware.camera" android:required="false" />
<uses-feature android:name="android.hardware.camera.ar" android:required="false" />
\`\`\`

An app that is useless without AR (AR Required) sets \`android.hardware.camera.ar\` to \`android:required="true"\`,
declares \`xmlns:tools="http://schemas.android.com/tools"\` on \`<manifest>\` and overrides
the metadata inside \`<application>\`:

\`\`\`xml
<meta-data android:name="com.google.ar.core" android:value="required" tools:replace="android:value" />
\`\`\``;

/** The AR facts that hold for a new app and for one that exists. */
const AR_SCREEN = `### Camera Permission at Runtime

For an AR Optional app, check availability before opening the AR screen. In a composable, use
\`awaitAvailability\` (\`import io.github.sceneview.ar.arcore.awaitAvailability\`) with
\`ArCoreApk.getInstance().awaitAvailability(context).isSupported\` in a LaunchedEffect. Keep the 3D screen available on unsupported devices.
SceneView's default handler requests camera access and checks ARCore installation in a
\`ComponentActivity\`. Without one, handle both before showing the scene.

### Place a Model Automatically

\`arsceneview\` provides \`AutoPlacementScene\` and \`AutoPlacementModel\`. They place a loaded
GLB at its authored size by default (\`scaleToUnits = null\`); assets over 10 m on their longest side initially fit into 1 m.
With no usable surface after 600 ms of tracked search, the horizontal flow tries an estimated floor
(\`state.estimatedFallbackMillis = null\` waits for a detected surface). \`state.recenter()\` returns
true when it queues a move in front of the camera. Read \`result.planeOrNull\` on the placement
result (\`placement.planeOrNull\` in the code). Even a settled placement can lack a plane.
Use \`state.allowsOffPolygonFloorDrag = true\` to extend dragging on known floors.
From SceneView 4.83.0 a soft contact shadow is on by default; on 4.81 and 4.82, set
\`state.showsContactShadow = true\`.
Use \`surface = PlacementSurface.WALL\` for walls. \`ARHapticFeedback(state)\` signals
\`ARHapticEvent.InvalidMove\` when recentering fails.
The internal ModelNode uses the default \`autoAnimate = true\`: every embedded clip starts
when the model node is created. For one selected clip or playback controls, use a custom
ARSceneView with AnchorNode and ModelNode(autoAnimate = false, animationName = "Walk").`;

const AR_SESSION = `### Session Configuration Options

In a custom \`ARSceneView\`, visible marks request supported depth when you omit both
\`depthMode\` and \`sessionConfiguration\`, and keep it until the session closes. Set
\`planeDepthOcclusion = false\` from the start to opt out.
The implicit request only hides marks. For model occlusion, set
\`depthMode = Config.DepthMode.AUTOMATIC\` and \`sceneUnderstanding = SceneUnderstanding(occlusion = true)\`.

The \`Config\` parameters follow state, except a depth mode that already runs: ARCore keeps it until
the session resumes from a pause of at least a second, or closes. Meanwhile \`DISABLED\` only stops
SceneView from using depth, and \`AUTOMATIC\` after \`RAW_DEPTH_ONLY\` still gives raw depth. To switch at
once, start a new session: \`key(depthMode) { ARSceneView(depthMode = depthMode) { … } }\`.
\`sessionConfiguration\` and \`sessionCameraConfig\` are read once, when the session is created.

| Option | Values | Default |
|--------|--------|---------|
| \`depthMode\` | \`DISABLED\`, \`AUTOMATIC\`, \`RAW_DEPTH_ONLY\` | \`null\` (adaptive for marks, \`DISABLED\` with a callback) |
| \`lightEstimationMode\` | \`DISABLED\`, \`AMBIENT_INTENSITY\`, \`ENVIRONMENTAL_HDR\` | \`ENVIRONMENTAL_HDR\` |
| \`planeFindingMode\` | \`DISABLED\`, \`HORIZONTAL\`, \`VERTICAL\`, \`HORIZONTAL_AND_VERTICAL\` | \`HORIZONTAL_AND_VERTICAL\` |
| \`instantPlacementMode\` | \`DISABLED\`, \`LOCAL_Y_UP\` | \`DISABLED\` |
| \`cloudAnchorMode\` | \`DISABLED\`, \`ENABLED\` | \`DISABLED\` |

Use AutoPlacementScene's sessionConfiguration and onSessionUpdated for ARCore access;
sceneContent declares nodes independent of placement. For a custom cursor use HitResultNode
with the pixel coordinates of the desired screen point. For image tracking, register your
reference image via Config.addAugmentedImage and use the ar-augmented-image sample.
See get_node_reference and get_api_surface for their signatures.

### Optional cloud features

Local placement and image tracking need no ARCore API key or location permission.
Geospatial and Streetscape need fine location permission before session configuration.
Cloud Anchors and Geospatial need ARCore backend authorization. Configure these only
when using them: https://developers.google.com/ar/develop/authorization?platform=android.`;

/** From an empty folder: `get_setup` and `get_platform_setup`. */
const ANDROID_AR = `## SceneView Android — AR Setup

${SURFACE_HINT}

To add AR to an app you already have, \`get_ar_setup\` is shorter.

${androidStarterProject(true)}

\`ARPlacement\` above is the whole AR screen. It is \`get_sample("ar-model-viewer")\`.

### Toolchain

${ANDROID_TOOLCHAIN_SHORT}

### AndroidManifest.xml

The complete project above is AR Optional. ${AR_MANIFEST}

${AR_SCREEN}

${AR_SESSION}`;

/** For an app that exists: `get_ar_setup`. */
export const ANDROID_AR_EXISTING_APP = `# Add AR to an Android app (Jetpack Compose)

${SURFACE_HINT}

For a new app, \`get_setup\` with \`type: "ar"\` returns the complete project instead.

### Dependency

\`\`\`kotlin
implementation("io.github.sceneview:arsceneview:${LATEST_SCENEVIEW_RELEASE}")
\`\`\`

It brings \`sceneview\`: declare no other SceneView artifact. ${ANDROID_TOOLCHAIN_SHORT}

### AndroidManifest.xml

${AR_MANIFEST}

${AR_SCREEN}

This is the whole screen, the same as \`get_sample("ar-model-viewer")\`:

\`\`\`kotlin
${SAMPLES["ar-model-viewer"].code}
\`\`\`

${AR_SESSION}`;

export const APPLE_GLTF_ROW =
  '| glTF/GLB | SceneViewSwift 4.65.0+ imports glTF 2.0 with `try await ModelNode.load("models/fox.glb")`. If a file requires Draco or meshopt, re-export it with uncompressed geometry. |';

const IOS_3D = `## SceneViewSwift — iOS/macOS/visionOS 3D Setup

> **End of life:** SceneViewSwift 4.68.0 (November 2026) is the last release. No new releases; published versions stay installable. Do not start new code on it. See https://github.com/sceneview/sceneview/blob/main/DEPRECATION.md

### 1. SPM Dependency

In Xcode: **File > Add Package Dependencies** > paste:
\`\`\`
https://github.com/sceneview/sceneview
\`\`\`
Set version rule to **"Exact Version 4.68.0"**.

Or in Package.swift:
\`\`\`swift
// swift-tools-version: 5.10
import PackageDescription

let package = Package(
    name: "MyApp",
    platforms: [.iOS("18.0"), .macOS("15.0"), .visionOS("2.0")],
    dependencies: [
        .package(url: "https://github.com/sceneview/sceneview", exact: "4.68.0")
    ],
    targets: [
        .executableTarget(
            name: "MyApp",
            dependencies: [
                .product(name: "SceneViewSwift", package: "sceneview")
            ]
        )
    ]
)
\`\`\`

### 2. Minimum Platform Versions

| Platform | Minimum |
|----------|---------|
| iOS      | 18.0    |
| macOS    | 15.0    |
| visionOS | 2.0     |

### 3. Basic SwiftUI Integration

\`\`\`swift
import SwiftUI
import SceneViewSwift
import RealityKit

struct ContentView: View {
    @State private var model: ModelNode?

    var body: some View {
        SceneView { root in
            if let model {
                root.addChild(model.entity)
            }
        }
        .contentID(model != nil)  // the closure above runs once: run it again when the model is there
        .cameraControls(.orbit)
        .task {
            do {
                model = try await ModelNode.load("models/car.usdz")
                model?.scaleToUnits(1.0)
            } catch {
                print("Failed to load model: \\(error)")
            }
        }
    }
}
\`\`\`

### 4. Model Formats

| Format | Support |
|--------|---------|
| USDZ   | Native — recommended for iOS |
| .reality | Native — RealityKit format |
${APPLE_GLTF_ROW}

### 5. Available Node Types

SceneViewSwift provides ${IOS_NODE_TYPE_COUNT} node types:

| Node | Purpose |
|------|---------|
| \`ModelNode\` | Load 3D models including glTF/GLB, USDZ and .reality |
| \`GeometryNode\` | Procedural shapes (cube, sphere, cylinder, cone, plane) |
| \`LightNode\` | Directional, point, and spot lights |
| \`TextNode\` | Extruded 3D text labels |
| \`BillboardNode\` | Camera-facing nodes (labels, health bars, icons) |
| \`VideoNode\` | Video playback on a 3D plane |
| \`ImageNode\` | Image display on a 3D plane |
| \`ContactShadowNode\` | Soft contact shadow decal that grounds an object on a floor, table or wall |
| \`LineNode\` | Line segments between 3D points |
| \`PathNode\` | Connected line paths through multiple points |
| \`TubeNode\` | Solid tube swept along a polyline (one continuous mesh) |
| \`MeshNode\` | Custom mesh geometry with vertex data |
| \`ShapeNode\` | 2D polygon shapes, flat or extruded |
| \`ViewNode\` | Placeholder plane for embedding a SwiftUI view (content not rendered yet) |
| \`SpatialAudioNode\` | Positional 3D audio source |
| \`PhysicsNode\` | Rigid-body physics (dynamic, static, kinematic) |
| \`DynamicSkyNode\` | Time-of-day sun simulation |
| \`FogNode\` | Deprecated: one translucent sphere, not fog. Do not use it |
| \`ReflectionProbeNode\` | Local environment reflection captures |
| \`CameraNode\` | A camera entity to read a transform from. It does not move the view: use \`.cameraOrbit(…)\` or \`.cameraControls(_:)\` |
| \`AnchorNode\` | AR world / plane anchor for placing content |
| \`AugmentedImageNode\` | AR image detection and tracking (iOS only) |`;

const IOS_AR = `## SceneViewSwift — iOS AR Setup

> **End of life:** SceneViewSwift 4.68.0 (November 2026) is the last release. No new releases; published versions stay installable. Do not start new code on it. See https://github.com/sceneview/sceneview/blob/main/DEPRECATION.md

### 1. SPM Dependency

\`\`\`swift
.package(url: "https://github.com/sceneview/sceneview", exact: "4.68.0")
\`\`\`

### 2. Info.plist — Camera Permission (Required)

\`\`\`xml
<key>NSCameraUsageDescription</key>
<string>This app uses the camera for augmented reality.</string>
\`\`\`

### 3. Minimum Platform

AR requires **iOS 18.0+**. Not available on macOS or visionOS via \`ARSceneView\`.

### 4. Basic AR Integration

\`\`\`swift
import SwiftUI
import SceneViewSwift
import RealityKit

struct ARContentView: View {
    @State private var model: ModelNode?

    var body: some View {
        ARSceneView(
            planeDetection: .horizontal,
            showCoachingOverlay: true,
            onTapOnPlane: { position, arView in
                guard let model else { return }
                let anchor = AnchorNode.world(position: position)
                let clone = model.entity.clone(recursive: true)
                clone.scale = .init(repeating: 0.3)
                anchor.add(clone)
                arView.scene.addAnchor(anchor.entity)
            }
        )
        .edgesIgnoringSafeArea(.all)
        .task {
            model = try? await ModelNode.load("models/robot.usdz")
        }
    }
}
\`\`\`

### 5. AR Configuration

| Parameter | Options | Default |
|-----------|---------|---------|
| \`planeDetection\` | \`.none\`, \`.horizontal\`, \`.vertical\`, \`.both\` | \`.horizontal\` |
| \`showPlaneOverlay\` | \`true\` / \`false\` | \`true\` |
| \`showCoachingOverlay\` | \`true\` / \`false\` | \`true\` |
| \`imageTrackingDatabase\` | \`Set<ARReferenceImage>?\` | \`nil\` |
| \`onTapOnPlane\` | \`((SIMD3<Float>, ARView) -> Void)?\` | \`nil\` |
| \`onImageDetected\` | \`((String, AnchorNode, ARView) -> Void)?\` | \`nil\` |

### 6. Image Tracking

\`\`\`swift
let images = AugmentedImageNode.createImageDatabase([
    AugmentedImageNode.ReferenceImage(
        name: "poster",
        cgImage: UIImage(named: "poster_reference")!.cgImage!,
        physicalWidth: 0.3  // meters
    )
])

ARSceneView(
    imageTrackingDatabase: images,
    onImageDetected: { name, anchor, arView in
        let cube = GeometryNode.cube(size: 0.1, color: .blue)
        anchor.add(cube.entity)
        arView.scene.addAnchor(anchor.entity)
    }
)
\`\`\`

### 7. View Modifiers

- \`.onSessionStarted { arView in ... }\` — called once when the AR session starts`;

const FLUTTER_3D = `## SceneView Flutter — 3D Setup

SceneView Flutter uses **PlatformView** to embed native SceneView (Android: Filament, iOS: RealityKit).

### 1. Dependencies

> **Note:** the plugin is published on pub.dev as \`flutter_sceneview\`
> (the pub.dev names \`sceneview\` and \`sceneview_flutter\` are unrelated
> third-party uploads — do not use them).

\`\`\`yaml
# pubspec.yaml
dependencies:
  flutter_sceneview: ^${LATEST_FLUTTER_PUB_RELEASE}
\`\`\`

### 2. Android Setup

Add to \`android/app/build.gradle\`:
\`\`\`groovy
android {
    defaultConfig {
        minSdkVersion 24
    }
    compileOptions {
        sourceCompatibility JavaVersion.VERSION_17
        targetCompatibility JavaVersion.VERSION_17
    }
}
\`\`\`

### 3. iOS Setup

Both lines in \`ios/Podfile\` are required — skipping the second one fails the
build with \`Unable to find a specification for 'SceneViewSwift'\`:

\`\`\`ruby
platform :ios, '18.0'

target 'Runner' do
  use_frameworks!
  pod 'SceneViewSwift',
      :podspec => 'https://raw.githubusercontent.com/sceneview/sceneview/main/SceneViewSwift.podspec'
  flutter_install_all_ios_pods File.dirname(File.realpath(__FILE__))
end
\`\`\`

Adding \`SceneViewSwift\` as a **Swift package** in Xcode does not work: the bridge
is itself a pod and compiles inside the generated \`Pods.xcodeproj\`, which cannot
see a package added to \`Runner.xcodeproj\`. \`:podspec\` reads from the mutable
\`main\` branch because no released tag carries the root podspec yet; the sources
it pulls are tag-pinned via \`s.source\`, and this becomes a tagged coordinate once
a release includes it.

### 4. Basic 3D Scene

\`\`\`dart
import 'package:flutter/widgets.dart';
import 'package:flutter_sceneview/flutter_sceneview.dart';

class My3DScreen extends StatefulWidget {
  const My3DScreen({super.key});

  @override
  State<My3DScreen> createState() => _My3DScreenState();
}

class _My3DScreenState extends State<My3DScreen> {
  final controller = SceneViewController();

  @override
  Widget build(BuildContext context) {
    return SceneView(
      controller: controller,
      onViewCreated: () {
        controller.loadModel(const ModelNode(modelPath: 'models/chair.glb'));
      },
    );
  }

  @override
  void dispose() {
    controller.dispose();
    super.dispose();
  }
}
\`\`\`

Use \`loadModel\` in \`onViewCreated\` because the iOS bridge ignores \`initialModels\`.
Include the model and any external resources in the iOS app bundle, or use
an HTTPS URL for a self-contained file.

### 5. Platform Differences

| Feature | Android | iOS |
|---------|---------|-----|
| Renderer | Filament | RealityKit |
| 3D model formats | GLB/glTF | GLB/glTF (SceneViewSwift 4.65.0+), USD/.reality |
| Environment | HDR | Built-in IBL |`;

const FLUTTER_AR = `## SceneView Flutter — AR Setup

### 1. Dependencies

\`\`\`yaml
# pubspec.yaml — published on pub.dev (the names sceneview / sceneview_flutter are unrelated third-party uploads)
dependencies:
  flutter_sceneview: ^${LATEST_FLUTTER_PUB_RELEASE}
\`\`\`

### 2. Android Manifest

\`\`\`xml
<uses-permission android:name="android.permission.CAMERA" />
<uses-feature android:name="android.hardware.camera.ar" android:required="true" />
<application>
    <!-- arsceneview declares "optional": overriding it needs xmlns:tools="http://schemas.android.com/tools" on <manifest> -->
    <meta-data android:name="com.google.ar.core" android:value="required" tools:replace="android:value" />
</application>
\`\`\`

### 3. iOS Setup

Both lines in \`ios/Podfile\` are required — skipping the second one fails the
build with \`Unable to find a specification for 'SceneViewSwift'\`:

\`\`\`ruby
platform :ios, '18.0'

target 'Runner' do
  use_frameworks!
  pod 'SceneViewSwift',
      :podspec => 'https://raw.githubusercontent.com/sceneview/sceneview/main/SceneViewSwift.podspec'
  flutter_install_all_ios_pods File.dirname(File.realpath(__FILE__))
end
\`\`\`

Adding \`SceneViewSwift\` as a **Swift package** in Xcode does not work: the bridge
is itself a pod and compiles inside the generated \`Pods.xcodeproj\`, which cannot
see a package added to \`Runner.xcodeproj\`. \`:podspec\` reads from the mutable
\`main\` branch because no released tag carries the root podspec yet; the sources
it pulls are tag-pinned via \`s.source\`, and this becomes a tagged coordinate once
a release includes it.

### 4. iOS Info.plist

\`\`\`xml
<key>NSCameraUsageDescription</key>
<string>This app uses the camera for augmented reality.</string>
\`\`\`

### 5. Basic AR Scene

On iOS, use USD or \`.reality\` for AR. The Flutter AR bridge rejects \`.glb\` and
\`.gltf\` before loading. For these extensions, \`placeModel\` throws a
\`PlatformException\` with code \`UNSUPPORTED_FORMAT\` and AR \`loadModel\` logs the rejection.

\`\`\`dart
import 'package:flutter_sceneview/flutter_sceneview.dart';

class MyARScreen extends StatelessWidget {
  @override
  Widget build(BuildContext context) {
    return ARSceneView(
      planeDetection: true,
      onPlaneDetected: (planeType) => print('plane: $planeType'),
      // Android only: SceneViewSwift's ARSceneView exposes no entity
      // hit-test hook, so on iOS this never fires (#2051).
      onTap: (nodeName) => print('tapped: $nodeName'),
    );
  }
}
\`\`\``;

const REACT_NATIVE_3D = `## SceneView React Native — 3D Setup

SceneView React Native uses **Fabric/Turbo** to bridge to native SceneView.

### 1. Install

\`\`\`bash
npm install @sceneview-sdk/react-native
# iOS: edit ios/Podfile as in step 3 FIRST — a stock Podfile makes this
# \`pod install\` fail with "Unable to find a specification for 'SceneViewSwift'"
cd ios && pod install
\`\`\`

### 2. Android Setup

In \`android/app/build.gradle\`:
\`\`\`groovy
android {
    defaultConfig {
        minSdkVersion 24
    }
}
\`\`\`

### 3. iOS Setup

In \`ios/Podfile\` — both lines, before \`pod install\`. \`SceneViewSwift\` is not on
the CocoaPods trunk, so the module's \`s.dependency\` on it cannot resolve without
an explicit coordinate (use \`:path => '<repo-root>'\` from a checkout), and a
stock React Native Podfile's 13.4 target is below its iOS 18.0 floor. A Swift
package added in Xcode does not work here: this module compiles inside
\`Pods.xcodeproj\`, which cannot see the host project's packages.
\`\`\`ruby
platform :ios, '18.0'
pod 'SceneViewSwift',
    :podspec => 'https://raw.githubusercontent.com/sceneview/sceneview/main/SceneViewSwift.podspec'
\`\`\`

### 4. Basic 3D Scene

\`\`\`tsx
import { SceneView } from '@sceneview-sdk/react-native';

export default function My3DScreen() {
  return (
    <SceneView
      style={{ flex: 1 }}
      modelNodes={[{ src: 'models/chair.glb', position: [0, 0, -1], scale: 1.0 }]}
      cameraControlMode="orbit"
      // Fires on Android and iOS — the iOS half is measured (#3086). Only the
      // Flutter bridge's 3D onTap is still dead on iOS (#3045).
      onTap={(e) => console.log(e.nativeEvent.nodeName)}
    />
  );
}
\`\`\`

### 5. Platform Differences

| Feature | Android | iOS |
|---------|---------|-----|
| Renderer | Filament | RealityKit |
| 3D model formats | GLB/glTF | Bundled GLB/glTF (SceneViewSwift 4.65.0+), USD/.reality |
| Bridge | Fabric component | Fabric component |`;

const REACT_NATIVE_AR = `## SceneView React Native — AR Setup

### 1. Install

Both \`ios/Podfile\` lines are required before \`pod install\`: \`SceneViewSwift\` is
not on the CocoaPods trunk, so the module's \`s.dependency\` on it cannot resolve
without an explicit coordinate, and a stock React Native Podfile's 13.4
deployment target is below its iOS 18.0 floor. A Swift package added in Xcode
does not replace that line — this module compiles inside \`Pods.xcodeproj\`,
which cannot see the host project's packages.

\`\`\`ruby
platform :ios, '18.0'
pod 'SceneViewSwift',
    :podspec => 'https://raw.githubusercontent.com/sceneview/sceneview/main/SceneViewSwift.podspec'
\`\`\`

\`\`\`bash
npm install @sceneview-sdk/react-native
cd ios && pod install
\`\`\`

### 2. Android Permissions

Add to \`AndroidManifest.xml\`:
\`\`\`xml
<uses-permission android:name="android.permission.CAMERA" />
<uses-feature android:name="android.hardware.camera.ar" android:required="true" />
<application>
    <!-- arsceneview declares "optional": overriding it needs xmlns:tools="http://schemas.android.com/tools" on <manifest> -->
    <meta-data android:name="com.google.ar.core" android:value="required" tools:replace="android:value" />
</application>
\`\`\`

### 3. iOS Permissions

Add to \`Info.plist\`:
\`\`\`xml
<key>NSCameraUsageDescription</key>
<string>This app uses the camera for augmented reality.</string>
\`\`\`

### 4. Basic AR Scene

\`\`\`tsx
import { ARSceneView } from '@sceneview-sdk/react-native';

export default function MyARScreen() {
  return (
    <ARSceneView
      style={{ flex: 1 }}
      modelNodes={[{ src: 'models/robot.glb', scale: 0.5 }]}
      planeDetection={true}
      // Declared so the API surface is stable, but NOT bridged natively yet:
      // setting it true changes nothing today (#909). Left explicitly false so
      // nobody ships an app that silently expects LiDAR occlusion.
      depthOcclusion={false}
      onPlaneDetected={(e) => console.log(e.nativeEvent.type)}
      // Android only: SceneViewSwift's ARSceneView exposes no entity
      // hit-test hook, so on iOS this never fires (#2051).
      onTap={(e) => console.log(e.nativeEvent.nodeName)}
    />
  );
}
\`\`\``;

const DESKTOP_3D = `## SceneView Desktop — Setup

SceneView on desktop is the Compose Multiplatform viewer \`io.github.sceneview:sceneview-compose\`: one \`SceneViewer\` composable, rendered by Filament on desktop as on Android. It needs JDK 21+.

### 1. Gradle Dependencies

\`\`\`kotlin
// build.gradle.kts
plugins {
    kotlin("jvm")
    kotlin("plugin.compose")
    id("org.jetbrains.compose")
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation("io.github.sceneview:sceneview-compose:${LATEST_SCENEVIEW_RELEASE}")
}
\`\`\`

### 2. Basic Desktop Scene

\`\`\`kotlin notest Compose Desktop classes
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import io.github.sceneview.compose.ModelSource
import io.github.sceneview.compose.SceneViewer

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "SceneView Desktop"
    ) {
        SceneViewer(
            // A classpath resource, e.g. src/main/resources/models/moto_helmet.glb
            model = ModelSource.Asset("models/moto_helmet.glb"),
            modifier = Modifier.fillMaxSize(),
        )
    }
}
\`\`\`

### 3. Limitations

- The viewer subset only, as on every \`sceneview-compose\` platform: one model, an orbit camera, a light and an environment, tap hit-testing
- No AR support (desktop has no camera/sensor API)`;

const TV_3D = `## SceneView Android TV — Setup

SceneView on Android TV uses the same Filament renderer as mobile Android, with D-pad navigation support.

### 1. Gradle Dependencies

\`\`\`kotlin
dependencies {
    implementation("io.github.sceneview:sceneview:${LATEST_SCENEVIEW_RELEASE}")
}
\`\`\`

### 2. Manifest

\`\`\`xml
<uses-feature android:name="android.software.leanback" android:required="true" />
<uses-feature android:name="android.hardware.touchscreen" android:required="false" />
\`\`\`

### 3. Basic TV Scene with D-pad Controls

\`\`\`kotlin
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import io.github.sceneview.SceneView
import io.github.sceneview.math.Rotation
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun TVModelViewer() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    var angle by remember { mutableFloatStateOf(0f) }

    // D-pad rotation control
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .focusRequester(focusRequester)
            .focusable()
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (event.key) {
                    Key.DirectionLeft -> { angle -= 15f; true }
                    Key.DirectionRight -> { angle += 15f; true }
                    else -> false
                }
            }
    ) {
        SceneView(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            modelLoader = modelLoader
        ) {
            rememberModelInstance(modelLoader, "models/car.glb")?.let { instance ->
                ModelNode(
                    modelInstance = instance,
                    scaleToUnits = 2.0f,
                    rotation = Rotation(y = angle)
                )
            }
        }
    }
}
\`\`\`

### 4. TV-Specific Considerations

- **No touch** — use D-pad for rotation, Select for actions
- **10-foot UI** — larger models, simpler scenes, bolder text
- **No AR** — Android TV has no camera/sensors for AR
- **Performance** — TV SoCs are weaker than phones; limit to <50K triangles`;

const SETUPS: Record<Platform, PlatformSetup> = {
  android: {
    name: "Android (Jetpack Compose)",
    renderer: "Filament (OpenGL ES / Vulkan)",
    status: `Stable (v${LATEST_SCENEVIEW_RELEASE})`,
    guide3d: ANDROID_3D,
    guideAr: ANDROID_AR,
  },
  ios: {
    name: "iOS / macOS / visionOS (SwiftUI)",
    renderer: "RealityKit (Metal)",
    status: "End of life at 4.68.0",
    guide3d: IOS_3D,
    guideAr: IOS_AR,
  },
  web: {
    name: "Web (JavaScript + Filament.js)",
    renderer: "Filament.js (WebGL2 / WASM)",
    status: "Alpha",
    guide3d: WEB_SETUP,
    guideAr: null,
  },
  flutter: {
    name: "Flutter (PlatformView bridge)",
    renderer: "Filament (Android) / RealityKit (iOS)",
    status: "End of life at 4.68.0",
    guide3d: FLUTTER_3D,
    guideAr: FLUTTER_AR,
  },
  "react-native": {
    name: "React Native (Fabric bridge)",
    renderer: "Filament (Android) / RealityKit (iOS)",
    status: "End of life at 4.68.0",
    guide3d: REACT_NATIVE_3D,
    guideAr: REACT_NATIVE_AR,
  },
  desktop: {
    name: "Desktop (Compose Desktop)",
    renderer: "Filament (sceneview-compose)",
    status: "Alpha",
    guide3d: DESKTOP_3D,
    guideAr: null,
  },
  tv: {
    name: "Android TV",
    renderer: "Filament (OpenGL ES)",
    status: "Alpha",
    guide3d: TV_3D,
    guideAr: null,
  },
};

export function getPlatformSetup(platform: Platform, type: SetupType): string {
  const setup = SETUPS[platform];
  if (!setup) {
    return `Unknown platform "${platform}". Available: ${PLATFORM_IDS.join(", ")}`;
  }

  if (type === "ar" && !setup.guideAr) {
    return `# ${setup.name}\n\n**Status:** ${setup.status}\n**Renderer:** ${setup.renderer}\n\n> AR is not supported on ${setup.name}. Only 3D scenes are available on this platform.\n\nUse \`get_platform_setup\` with \`type: "3d"\` for 3D setup instructions.`;
  }

  const guide = type === "ar" ? setup.guideAr! : setup.guide3d;
  return withKotlinImports(
    `# ${setup.name}\n\n**Status:** ${setup.status} | **Renderer:** ${setup.renderer}\n\n${guide}`
  );
}

export function listPlatforms(): string {
  const header = `## SceneView — Supported Platforms\n\n| Platform | Renderer | Status | 3D | AR |\n|----------|----------|--------|-----|-----|\n`;
  const rows = PLATFORM_IDS.map((id) => {
    const s = SETUPS[id];
    return `| ${s.name} | ${s.renderer} | ${s.status} | Yes | ${s.guideAr ? "Yes" : "No"} |`;
  }).join("\n");
  return (
    header +
    rows +
    "\n\nUse `get_platform_setup` with a specific platform for full setup instructions."
  );
}
