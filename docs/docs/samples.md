---
title: Samples — SceneView
description: "Maintained Android, Android TV, web and Compose Multiplatform desktop samples. Retained SwiftUI, Flutter and React Native samples are end of life at 4.68.0."
---

# Samples

Android (Jetpack Compose), Android TV, web, and Compose Multiplatform desktop are maintained. Android is Stable; Android TV, web and desktop are Alpha.

One unified showcase app per platform. Clone the repo and run:

```bash
git clone https://github.com/sceneview/sceneview.git
```

---

## Platform Demos

### Android Demo

The Android demo contains **46 demos**. A phone lists 44: the Android XR demo is listed only on a headset, and ML Kit object labels opens from Point & Ask. The demos sit in two tabs:

| Tab | What it shows |
|---|---|
| **3D** | Model viewers, materials, lighting, animation and physics scenes. |
| **AR** | Place models in your room, measure, track images and explore camera-based demos. |

Search finds demos across the catalogue.

[![Get it on Google Play](/assets/brand/stores/google-play-badge-trimmed.png){ width="180" }](https://play.google.com/store/apps/details?id=io.github.sceneview.demo)

```bash
./gradlew :samples:android-demo:assembleDebug
```

!!! info "In-app feedback"
    The Android demo includes a **feedback button** that opens a lightweight
    "Send feedback" sheet for bug reports, feature requests and questions — a
    required description, an optional `PixelCopy` screenshot of the app, the
    app's own logcat tail, and device/app context. It needs **zero
    permissions** (no recording, no foreground service) and never uploads
    anything itself: the user sends the report through the Android share
    sheet, or opens a pre-filled GitHub issue in the browser. See the
    [Privacy Policy](https://sceneview.dev/privacy.html) for the full data flow.

### Web Demo

**`samples/web-demo/`** — Filament.js with experimental XR controls

Browser 3D viewer with:

- Filament.js WASM rendering (same engine as Android)
- Models tab: source-agnostic multi-source catalog — curated SceneView samples, Icosa Gallery and
  Poly Haven (keyless CC catalogs, rendered in-app).
- Experimental Enter AR / Enter VR controls (WebXR) on supported browsers and devices; the published `sceneview-web` npm package does not expose WebXR yet
- Orbit camera, auto-resize

A plain static site (HTML and JavaScript), not a Gradle module. Open it at
[sceneview.dev/web-demo](https://sceneview.dev/web-demo/); its source is in
[`samples/web-demo`](https://github.com/sceneview/sceneview/tree/main/samples/web-demo).

### Desktop Demo

**`samples/desktop-demo/`** — Compose Desktop (`SceneViewer`)

`sceneview-compose` `SceneViewer` on JVM. Filament via filament-kmp (offscreen →
Skia). **JDK 21+**.

- Loads `Duck.glb` through `ModelSource.Bytes`
- Drag to orbit, scroll to zoom

```bash
./gradlew :samples:desktop-demo:run
```

### Android TV Demo

**`samples/android-tv-demo/`** — Compose TV

D-pad controlled 3D viewer:

- Model cycling with directional buttons
- Auto-rotation
- Lean-back UI

```bash
./gradlew :samples:android-tv-demo:assembleDebug
```

## Code Recipes

Recipes for maintained Android, Android TV, web and desktop workflows:

| Recipe | File | Topics |
|---|---|---|
| Model Viewer | [Source recipe](https://github.com/sceneview/sceneview/blob/main/samples/recipes/model-viewer.md) | Load glTF, HDR environment, orbit camera |
| Ground Shadow Catcher | [Source recipe](https://github.com/sceneview/sceneview/blob/main/samples/recipes/ground-shadow-catcher.md) | Invisible contact-shadow floor, FL2+ flat-quad hardening |
| Contact Shadow | [Source recipe](https://github.com/sceneview/sceneview/blob/main/samples/recipes/contact-shadow.md) | Procedural grounding pool — works on walls (Floor / Wall / TableTop) |
| AR Tap-to-Place | [Source recipe](https://github.com/sceneview/sceneview/blob/main/samples/recipes/ar-tap-to-place.md) | Plane detection, anchor placement |
| Point & Ask | [Source recipe](https://github.com/sceneview/sceneview/blob/main/samples/recipes/point-and-ask.md) | AR frame capture, Gemini Nano on-device (ML Kit GenAI Prompt API), availability gating, answers anchored in world space |
| Physics | [Source recipe](https://github.com/sceneview/sceneview/blob/main/samples/recipes/physics.md) | Rigid body, gravity, collision, bounce |
| Procedural Geometry | [Source recipe](https://github.com/sceneview/sceneview/blob/main/samples/recipes/procedural-geometry.md) | Cubes, spheres, custom shapes |
| Text Labels | [Source recipe](https://github.com/sceneview/sceneview/blob/main/samples/recipes/text-labels.md) | 3D text, billboards, tap interaction |

---

!!! tip "Looking for Apple-specific samples?"
    See [End of life](/docs/end-of-life/) for retained SwiftUI sources and support policy.
