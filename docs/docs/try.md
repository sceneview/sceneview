---
description: "Try SceneView: open the web demo in your browser, or install the Android demo app with one command, from the APK or from Android Studio."
---

# Try SceneView

Open the web demo in your browser, or install the Android demo app on your device.

---

## In the browser — nothing to install

The web demo runs SceneView Web (Filament.js, WebGL2) in any recent browser: a 3D model
viewer, bundled models, Icosa Gallery and Poly Haven catalogs, procedural geometry, a physics scene and HDR environments. Experimental Enter AR / Enter VR controls appear when supported by the browser and device.

<a href="https://sceneview.dev/web-demo/" class="md-button md-button--primary">Open the web demo</a>

---

## Option 1 — One command (recommended)

Clone the repo and run:

```bash
git clone --filter=blob:none https://github.com/sceneview/sceneview.git
cd sceneview
./tools/try-demo.sh
```

That's it. The script builds the demo app and installs it on your connected Android device.

!!! tip "Requirements"
    - Android device with **USB debugging** enabled
    - **JDK 21+** installed (the demo and the libraries it builds compile to Java 21)
    - **adb** on your PATH (comes with Android Studio)

The script targets the full `:samples:android-demo` showcase. Run
`./tools/try-demo.sh --help` for its download option.

---

## Option 2 — Download the APK

<div class="try-download-grid">

<div class="try-download-card">
<h3>Android Demo</h3>
<p>Full showcase: interactive 3D and AR demos, animations, physics, post-processing.</p>
<a href="https://github.com/sceneview/sceneview/releases/latest/download/sceneview-android-demo.apk" class="md-button md-button--primary">
Download APK
</a>
<p class="try-download-note">Signed with the SceneView key — installs on any device, no Play Store needed. If the Play Store version is installed, uninstall it first: the two are signed with different keys.</p>
</div>

<div class="try-download-card">
<h3>All Platform Demos</h3>
<p>APKs for Android, Android TV. The web demo runs in the browser.</p>
<a href="https://github.com/sceneview/sceneview/releases/latest" class="md-button">
Browse all APKs
</a>
</div>

</div>

### Install from terminal

```bash
# Download, install and launch in one line.
curl -fSL -o /tmp/sceneview-android-demo.apk \
  https://github.com/sceneview/sceneview/releases/latest/download/sceneview-android-demo.apk \
  && adb install -r /tmp/sceneview-android-demo.apk \
  && adb shell am start -n io.github.sceneview.demo/.MainActivity
```

Or use the script's download mode (no build required):

```bash
./tools/try-demo.sh --download
```

---

## Option 3 — Android Studio

1. Open the project in Android Studio
2. Select the **`samples:android-demo`** run configuration
3. Click **Run**

---

## What's in the demo

The Android demo contains **46 demos**. A phone lists 44: the Android XR demo is listed only on a headset, and ML Kit object labels opens from Point & Ask. The demos sit in two tabs:

| Tab | What it shows |
|---|---|
| **3D** | Model viewers, materials, lighting, animation and physics scenes. |
| **AR** | Place models in your room, measure, track images and explore camera-based demos. |

Search finds demos across the catalog.

[![Get it on Google Play](/assets/brand/stores/google-play-badge-trimmed.png){ width="180" }](https://play.google.com/store/apps/details?id=io.github.sceneview.demo)

See [Samples](samples.md) for source builds and other platforms.
