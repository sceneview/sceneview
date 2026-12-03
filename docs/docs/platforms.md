---
title: Supported Platforms — SceneView 3D & AR SDK
description: "Maintained: Android (Compose), web, and Compose Multiplatform desktop. SwiftUI, Flutter and React Native are end of life at 4.68.0; documentation remains available."
---

# Supported Platforms

Android (Jetpack Compose), web, and Compose Multiplatform desktop are maintained. Android is Stable; web and desktop are Alpha.

**End of life:** SceneView for SwiftUI (`SceneViewSwift`), Flutter (`flutter_sceneview`) and React Native (`@sceneview-sdk/react-native`). **4.68.0 (November 2026)** is the last release. No new releases. Published versions stay installable. See [end-of-life policy](https://github.com/sceneview/sceneview/blob/main/DEPRECATION.md).

SceneView uses **native renderers per platform** for the best performance and tooling on each target. Shared logic (math, collision, geometry, animations) lives in `sceneview-core` via Kotlin Multiplatform.

---

## Platform Overview

| Platform | Renderer | Framework | Module | Status |
|---|---|---|---|---|
| **Android** | Filament | Jetpack Compose | `sceneview` / `arsceneview` | Stable |
| **Web** | Filament.js (WASM) | Kotlin/JS | `sceneview-web` | Alpha |
| **Desktop** | Filament via `SceneViewer` (filament-kmp) | Compose Desktop | `samples/desktop-demo` | Alpha (JDK 21+) |
| **Android TV** | Filament | Compose TV | `sceneview` | Alpha |
| **Compose Multiplatform** | Filament | Compose Multiplatform | `sceneview-compose` | Alpha (Android and Desktop viewer) |
| **iOS** | RealityKit | SwiftUI | `SceneViewSwift` | End of life — [4.68.0 is the last release](https://github.com/sceneview/sceneview/blob/main/DEPRECATION.md) |
| **macOS** | RealityKit | SwiftUI | `SceneViewSwift` | End of life — [4.68.0 is the last release](https://github.com/sceneview/sceneview/blob/main/DEPRECATION.md) |
| **visionOS** | RealityKit | SwiftUI | `SceneViewSwift` | End of life — [4.68.0 is the last release](https://github.com/sceneview/sceneview/blob/main/DEPRECATION.md) |
| **Flutter** | Filament / RealityKit | PlatformView | `flutter/sceneview_flutter` | End of life — [4.68.0 is the last release](https://github.com/sceneview/sceneview/blob/main/DEPRECATION.md) |
| **React Native** | Filament / RealityKit | Fabric | `react-native/react-native-sceneview` | End of life — [4.68.0 is the last release](https://github.com/sceneview/sceneview/blob/main/DEPRECATION.md) |

!!! note "Compose Multiplatform is a façade, not a platform"
    `sceneview-compose` gives you one `SceneViewer` composable from `commonMain` and
    delegates to the renderers above. It covers the **viewer subset** only — a model, an
    orbit camera, a light, an environment, tap hit-testing. **No AR**, no custom
    materials, no post-processing: those stay platform-native by design. Android and
    Desktop render through Filament; the end-of-life iOS host renders through RealityKit once the app
    registers the one-time host factory, and draws a visible "not available yet" notice
    until it does. See [Compose Multiplatform](compose-multiplatform.md).

---

## Android

The primary platform. SceneView wraps Google Filament (PBR rendering) and ARCore (augmented reality) in Jetpack Compose composables.

- **3D**: `SceneView { }` composable with composable node types
- **AR**: `ARSceneView { }` with plane detection, image tracking, face mesh, cloud anchors, geospatial
- **Min SDK**: 24 (Android 7.0)
- **Install**: `implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")`

[:octicons-arrow-right-24: Android Quickstart](quickstart.md)

---

See [End of life](end-of-life.md) for Apple, Flutter and React Native.

## Web

SceneView Web uses **Filament.js** -- the same Filament rendering engine as Android, compiled to WebAssembly for browsers (WebGL2).

- **Rendering**: Same PBR quality as Android
- **WebXR**: the Kotlin/JS package provides AR/VR session APIs. The web demo offers experimental Enter AR / Enter VR controls on supported browsers and devices; embedded orbit viewers do not expose session controls.
- **Format**: glTF 2.0 / GLB (same as Android)
- **Install**: `npm install sceneview-web`

[:octicons-arrow-right-24: Web Quickstart](quickstart-web.md)

---

## Desktop (Compose Desktop)

The Compose Multiplatform desktop viewer renders with **Filament**, through the
community [filament-kmp](https://github.com/Erkko68/filament-kmp) JNI bindings: an
offscreen render, pipelined `readPixels`, then a Skia image in the Compose tree.

- **3D**: `SceneViewer(…)` — the same viewer subset as the other Compose Multiplatform
  targets (glTF model, orbit camera, light, environment, tap hit-testing). **No AR.**
- **Framework**: Compose Desktop
- **Requirements**: JDK 21+, no JVM flag (filament-kmp's JNI binding needs 17; the
  `kotlin-math` dependency ships JDK 21 bytecode)
- **Install**: `implementation("io.github.sceneview:sceneview-compose:{{ sceneview_version }}")`
- **Sample**: `samples/desktop-demo/` — run it with `./gradlew :samples:desktop-demo:run`

[:octicons-arrow-right-24: Compose Multiplatform](compose-multiplatform.md) ·
[Desktop setup and sample](compose-multiplatform.md)

---

## Android TV

SceneView works on Android TV using the same Filament renderer as mobile. The `SceneView { }` composable renders identically -- only the input handling differs (D-pad instead of touch).

- **Input**: D-pad controls (orbit, zoom, model cycling)
- **UI**: Lean-back 10-foot interface
- **Install**: Same `sceneview` dependency as mobile

[:octicons-arrow-right-24: TV Quickstart](quickstart-tv.md)

---

See [End of life](end-of-life.md) for Apple, Flutter and React Native.

## Architecture

```text
sceneview-core (Kotlin Multiplatform)
  math · collision · geometry · animations
  ├─ Android: Filament → Jetpack Compose / Compose TV
  ├─ Web: Filament.js → browser canvas
  └─ Desktop: Filament → Compose Multiplatform viewer
```

**Key decision:** KMP shares **logic** (math, collision, geometry, animations), not **rendering**. Each platform uses its native renderer for the best performance, tooling, and platform integration.

[:octicons-arrow-right-24: Full Architecture Guide](architecture.md)
