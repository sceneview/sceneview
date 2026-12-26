<!--
  GENERATED FILE — DO NOT EDIT.
  Source of truth: /llms.txt  (SceneView 4.83.1)
  Regenerate:      node tools/generate-gpt-knowledge.js
  Drift is caught in CI (ci.yml -> repo-hygiene). Edit llms.txt instead.
  See issue #2724.
-->

# SceneView — Best Practices & Troubleshooting

> Threading, performance, error handling, debugging, recording, and media.
> Auto-generated from `llms.txt` (SceneView 4.83.1). This is a slice of the machine-readable API reference — the same content an AI reads to generate SceneView code.

## Render Quality

```kotlin
enum class RenderQuality { Cinematic, Default, Performance, @ExperimentalSceneViewApi Adaptive }

// Android 4.84. ARSceneView and deprecated overloads ignore this default.
@ExperimentalSceneViewApi
val LocalRenderQuality: ProvidableCompositionLocal<RenderQuality>   // RenderQuality.Default
```

| Preset | Shadows | SSAO | Bloom | AA | HDR buffer | Use case |
|---|---|---|---|---|---|---|
| `Cinematic` | soft, contact-hardening (PCSS) | HIGH, HIGH upsampling | 0.15 | MSAA 4x + FXAA | HIGH | hero shots on flagship GPUs |
| `Default` | soft (DPCF), front key light | MEDIUM, bilateral upsampling | 0.10 | FXAA | MEDIUM | the standard SceneView product shot |
| `Adaptive` | DPCF, then PCF if needed | MEDIUM, then off if needed | 0.10 | FXAA | MEDIUM | experimental, reduce detail during motion on slower phones |
| `Performance` | off | OFF | OFF | FXAA | LOW + dynamic resolution | low-end devices, many-model scenes, battery-sensitive flows |

In AR (`createARView` / `rememberARView`), every preset keeps SSAO and bloom off over the camera
feed (#657) and keeps the luminance-scaled Filmic tone mapper (#1434, #5435); the rest of the preset applies.

```kotlin
import io.github.sceneview.applyRenderQuality

SceneView(renderQuality = RenderQuality.Cinematic) { /* your nodes */ }

// AR: renderQuality is NULLABLE (#2524). Omit it (null) to keep the camera-feed-tuned defaults;
// pass a preset to opt in (e.g. Performance for battery-sensitive overlays):
ARSceneView(renderQuality = RenderQuality.Performance) { /* your nodes */ }

// The imperative form, on an AR view of yours. ARSceneView writes no preset while renderQuality
// is null; a SceneView always applies its own (Default if you pass none).
val arView = rememberARView(engine)
LaunchedEffect(arView) { arView.applyRenderQuality(RenderQuality.Performance) }
ARSceneView(engine = engine, view = arView) { /* your nodes */ }
```

**Android 4.84, experimental.** Pass `renderQuality = RenderQuality.Adaptive` to one `SceneView`
or provide it as the default below. Each scene starts at `Default` and uses GPU timings across
short gestures to choose detail before each drag. Slow frames can lower resolution and simplify
shading. Adaptive rolls back ineffective changes and raises quality as the load drops.
On-demand scenes restore full detail at rest. `Continuous` counts as motion. On battery, pair
Adaptive with `maxFps` to limit the frame rate. Use `Default` for captures or manual switches.
`ARSceneView` and direct `applyRenderQuality` calls skip frame measurements and adaptation.

```kotlin
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.FrameRatePolicy
import io.github.sceneview.LocalRenderQuality
import io.github.sceneview.RenderQuality
import io.github.sceneview.SceneView

@OptIn(ExperimentalSceneViewApi::class)
@Composable
fun ProductViewer() {
    CompositionLocalProvider(LocalRenderQuality provides RenderQuality.Adaptive) {
        SceneView(frameRatePolicy = FrameRatePolicy.OnDemand(maxFps = 30)) { /* Your nodes */ }
    }
}
```

For comparisons, provide `io.github.sceneview.LocalAdaptiveSavings` with
`io.github.sceneview.AdaptiveSavings(resolutionScale = 0.5f, hardShadows = true, noAmbientOcclusion = true)`
to hold those settings during motion (`@ExperimentalSceneViewApi`). In debug builds,
`adb logcat -s SceneView` shows timing availability and which changes the view accepted.

**The preset overwrites options set when the view is created.** `SceneView` applies `renderQuality`
when the scene starts and each time it changes, so a `bloomOptions.strength` written in
`rememberView(engine) { … }` is lost. Write your own bloom, SSAO, MSAA, FXAA, dynamic resolution or
shadow settings in a `LaunchedEffect(view, …)` placed **after** the `SceneView` call, then call
`requestRender()`: see "Post-processing effects". `isPostProcessingEnabled`, `colorGrading`,
`depthOfFieldOptions` and `vignetteOptions` are not part of a preset.

The extension `View.applyRenderQuality(RenderQuality)` configures shadowing and the shadow type (PCF / DPCF / PCSS), `ambientOcclusionOptions`, `bloomOptions`, `dynamicResolutionOptions`, `antiAliasing`, and `multiSampleAntiAliasingOptions` in one call — useful when you manage the `View` yourself. `Default` leaves the shadow type and the SSAO quality/upsampling as they are. `createView` and `createARView` set DPCF and MEDIUM once, so your own `view.setShadowType(...)` survives the default preset. On a reused 3D view, `Adaptive` clears the shadow, SSAO and scaler overrides left by `Cinematic` or `Performance` if you have kept their values.

---

## Threading Rules

- Filament JNI calls must run on the **main thread**.
- `rememberModelInstance` is safe — reads bytes on IO, creates Filament objects on Main.
- `modelLoader.createModel*` and `modelLoader.createModelInstance*` (synchronous) — **main thread only**.
- `materialLoader.createColorInstance(...)` — **main thread only**. Safe inside `remember { }` in SceneScope.
- `environmentLoader.createHDREnvironment(...)` — **main thread only**.
- In a coroutine, handle a failed read (missing asset, offline device) by checking `modelLoader.loadModelInstance(url)` or `loadModel(url)` for `null` and `loadInstancedModel(url, count)` for an empty list (since 4.84.0). Use `awaitModelInstance(url)` for the main file's `IOException`. For callbacks, use `loadModelInstanceAsync`.
- Inside `SceneView { }` composable scope, you are on the main thread — safe for all Filament calls.
- `EngineWarmUp.start()` — any thread. The `Engine` itself is still created on the main thread: Filament's job system adopts the creating thread, and `Engine.destroy()` must run on it.
- `modelLoader.materialProvider` / `modelLoader.assetLoader` — the first read creates gltfio's material provider (a JNI call): **main thread only**, it throws elsewhere.

---

## Performance

- **Frame budget**: 16.6ms at 60fps. Target 12ms for headroom.
- **APK size**: depends on the ABIs you ship; measure it with Android Studio's APK Analyzer.
- **Triangle budget**: <100K per model, <200K total scene (mid-tier devices).
- **Textures**: use KTX2 with Basis Universal, max 2048x2048 on mobile. **WebP glTF textures (`EXT_texture_webp`) work on Android**: Filament's Android prebuilt has no `image/webp` decoder, so `ModelLoader` re-encodes WebP textures to PNG (via Android's own decoder) before handing them to Filament, embedded or in separate `.webp` files beside a `.gltf` — one decode + PNG encode per texture at load time, and no cost at all for a model without WebP. **The web build does the same** — `sceneview-web`'s `loadModel` re-encodes embedded WebP to PNG in the browser before `createAsset` (#3085), with the caveat that partial-alpha texels round-trip with rounding error (canvas 2D stores premultiplied color). Still unsupported on the web, and logged as an actionable `SceneView` error: WebP stored as separate `.webp` files beside a `.gltf`. Prefer PNG/JPEG/KTX2 when you control the asset (#2305, #3085).
- **Draw calls**: aim for <100 per frame. Merge static geometry in Blender before export.
- **Lists and grids of models**: show images from `rememberModelThumbnail` and open one live `SceneView` on tap. Every live scene has its own surface, its own model and its own rendering.
- **Lights**: 1 directional + IBL covers most cases. Max 2-3 additional point/spot lights.
- **Post-processing**: SSAO costs the most, bloom less; measure on your target devices with Android GPU Inspector. Disable SSAO on low-end devices.
- **Compose**: use `remember` for Position/Rotation/Scale — no allocations in composition body.
- **Engine (Android)**: default `rememberEngine()` calls already share one engine per process,
  retained between screens. Hoist loaders or other resources only when they should also be shared.
- **Startup**: call `EngineWarmUp.start()` (any thread) a little before a 3D screen — or in `Application.onCreate()` when the first screen is 3D — and the first `rememberEngine()` / `rememberModelLoader()` no longer load Filament's native libraries, create the shared EGL context or build gltfio's Basis Universal transcoder tables inside their composition: the warm-up does all three on a background thread, and `rememberEngine()` only builds the `Engine`, which Filament ties to the main thread. **Opt-in** — nothing starts it on its own. Without code, list `io.github.sceneview.EngineWarmUpInitializer` under `androidx.startup.InitializationProvider` in the app manifest. A prepared context no engine takes within 5 s is released. Started at app startup it competes with the app's own startup (Pixel 10 Pro XL: 3D first frame 194 → 151 ms, time to first frame 134 → 149 ms), so when the 3D screen is not the first one, start it after the first frame instead. `rememberModelLoader(engine)` is cheap too: gltfio's material provider is built by the loader's first model. Keep model creation out of a screen's first frame with `rememberModelInstance` or the `suspend` `loadModelInstance` / `loadInstancedModel` instead of `createModel*` / `createInstancedModel` in `remember { }`.
- **AR**: disable `planeRenderer` after object placement to reduce overdraw.
- **Rerun bridge**: adds per-frame work when active. Gate with `BuildConfig.DEBUG`.
- **Hot paths**: never call a decomposing/allocating getter inside `onFrame`/`onSessionUpdated`. Set whole `node.transform = …` once (don't write `position`/`quaternion`/`scale` one at a time → recompose + drift); use `mat4.copyColumnsInto(scratch)` not `toColumnsFloatArray()`; use the TRS-tuple `slerp(...)` overload; `worldPosition`/`worldQuaternion` are cached so per-frame reads are fine. AR: don't read `pose.transform` per frame (allocates) — use `pose.toTransform(scratch)` or a node setter. See docs/docs/performance.md § Hot Paths & Allocation-Free APIs (audit #2263).
- See full guide: docs/docs/performance.md

---

## Error Handling

| Problem | Cause | Fix |
|---------|-------|-----|
| Model not showing | `rememberModelInstance` returns null | Always null-check: `model?.let { ModelNode(...) }` |
| Model stays `null` / `onResult(null)` | Load failed: missing file or `.bin`, bad URL, unparsable payload | Read logcat tags `ModelLoader` and `rememberModelInstance`; the loader stays usable after a failure and after `clear()` |
| Black screen | No environment / no light | Add `mainLightNode` and `environment` |
| Crash on background thread | Filament JNI on wrong thread | Use `rememberModelInstance` or `Dispatchers.Main` |
| AR not starting | Missing CAMERA permission or ARCore | Handle `onSessionFailure`, check `ArCoreApk.checkAvailability()` |
| Model too big/small | Model units mismatch | Use `scaleToUnits` parameter |
| AR camera colors drift | Grading mismatches the camera materials | Use `rememberARView(engine)` or enable `.luminanceScaling(true)` on your custom Filmic grading (#1434, #5435) |
| Crash on empty bounding box | Filament 1.70+ enforcement | SceneView auto-sanitizes; update to latest version |
| Directional shadow gone after updating SceneView | Filament 1.77: an unset directional light is half a sky wide and blurs its shadow away (fixed for `LightNode`, see its shadow softness), or a raw `setShadowOptions` stored wrong values (#10565) | Update SceneView, and change shadow options only with `updateShadowOptions { … }` on the `LightNode` |
| Material crash on dispose | Entity still in scene | SceneView handles cleanup order automatically |

### `ARSessionFailure` — typed AR error taxonomy (#1759)

`onSessionFailed: (Exception) -> Unit` lumps all 25 ARCore exception subclasses into a single `Exception`. Apps that want to retry vs fallback vs "install ARCore" vs "open Settings" need exhaustive `when` matching — string-matching on exception messages is fragile. Wire `onSessionFailure: (ARSessionFailure) -> Unit` instead (it fires alongside `onSessionFailed`, so legacy callers keep working).

Nonfatal exceptions inside the frame loop of a **running** session are only logged (`SceneView` tag, "ARCore session update failed"); the loop keeps running so a session that recovers draws again. **A `FatalException` from the native session update is different (#4501):** SceneView stops updating that session, releases SDK-owned anchors and cached frames/planes before closing it, publishes `ARCoreAvailability.SessionFailed`, and invokes `onSessionFailed` / `onSessionFailure` once for that failed session. The built-in retry action creates a new session.

**Session objects do not survive that retry.** SDK-owned anchored nodes stop tracking until given a fresh anchor; their later disposal does not call the closed session. Retained `AugmentedFaceNode`s stop updating when invalidated; create new face nodes with faces detected by the replacement session. Drop app-held `Frame`, `Anchor`, `Trackable`, and hit-result references in the failure callback (or check `ARSession.isClosed` before every call on a held one). Keep a `Session` captured in `onSessionCreated`: a non-fatal failure (camera busy on resume) retries on that same session and `onSessionCreated` does not fire again, so check `ARSession.isClosed` before using it instead of nulling it, clear placement state, and create new anchors from the new session. `rememberDetectedPlanes`, `rememberEarthState` and `rememberCameraGeospatialPose` stop reading a closed session on their own and publish their empty value (`emptyList()` / `null`). Never query, detach or reuse an old native object during or after its session's close. World-space placement is not transferred to the replacement session. Plane discovery and other nodes that acquire their trackables from each new frame resume from the new session.

A throw from your own `onSessionUpdated` / `onTrackingFailureChanged` is logged under that callback's name ("onSessionUpdated threw"), not as an ARCore failure, and does not skip the other callback. The same tag carries one `AR tracking: state=… reason=…` line per tracking transition — a camera that sits in `PAUSED` with reason `NONE` included, the stall `onTrackingFailureChanged` never reports — and repeats it every ten seconds for as long as the camera is not tracking, with the time that state has lasted (`AR tracking: state=PAUSED reason=NONE for=20s`), so a bug report's logcat shows where tracking stood and whether it was ever reached.

Use an **exhaustive `when` with NO `else` branch** — that is the whole point of the sealed hierarchy. The compiler then forces you to revisit this site the day SceneView adds a new subtype (#1759). An `else ->` fallback silently defeats that contract.

```kotlin
// App-side handlers referenced below — swap in your own UX / reporting:
private fun showInstallArCoreCta() = Unit
private fun showRetryCta() = Unit
private fun showUpdateArCoreCta() = Unit
private fun disableArEntryPoints() = Unit
private fun requestLocationPermission() = Unit
private fun showCameraBusyCta() = Unit
private fun showCloudQuotaErrorCta() = Unit
private fun recreateSession() = Unit
private fun showCloudKeySetupHelp() = Unit
private fun showMoveDeviceCta() = Unit
private fun showBetterReferenceImageCta() = Unit
private fun showRecordingErrorCta() = Unit
private fun showPlaybackErrorCta() = Unit
private fun retryNextFrame() = Unit
private fun reportToCrashlytics(cause: Exception) = Unit

@Composable
fun ArScreenWithFailureHandling() = ARSceneView(
    onSessionFailure = { failure ->
        when (failure) {
            // Install / availability
            is ARSessionFailure.ArCoreNotInstalled       -> showInstallArCoreCta()
            is ARSessionFailure.UserDeclinedInstall      -> showRetryCta()
            is ARSessionFailure.ApkTooOld                -> showUpdateArCoreCta()
            is ARSessionFailure.SdkTooOld                -> reportToCrashlytics(failure.cause)
            is ARSessionFailure.DeviceNotCompatible      -> disableArEntryPoints()
            // Permissions
            is ARSessionFailure.FineLocationMissing      -> requestLocationPermission()
            is ARSessionFailure.GooglePlayServicesLocationLibraryNotLinked ->
                reportToCrashlytics(failure.cause)
            // Camera
            is ARSessionFailure.CameraNotAvailable       -> showCameraBusyCta()
            is ARSessionFailure.TextureNotSet            -> reportToCrashlytics(failure.cause)
            is ARSessionFailure.MissingGlContext         -> reportToCrashlytics(failure.cause)
            // Quota / runtime
            is ARSessionFailure.ResourceExhausted        -> showCloudQuotaErrorCta()
            is ARSessionFailure.DeadlineExceeded         -> showRetryCta()
            is ARSessionFailure.Fatal                    -> recreateSession()
            // Cloud Anchor
            is ARSessionFailure.CloudAnchorsNotConfigured -> showCloudKeySetupHelp()
            is ARSessionFailure.AnchorNotSupportedForHosting -> showMoveDeviceCta()
            // Augmented image
            is ARSessionFailure.ImageInsufficientQuality -> showBetterReferenceImageCta()
            // Recording / playback
            is ARSessionFailure.RecordingFailed          -> showRecordingErrorCta()
            is ARSessionFailure.PlaybackFailed           -> showPlaybackErrorCta()
            is ARSessionFailure.DataInvalidFormat        -> showPlaybackErrorCta()
            is ARSessionFailure.DataUnsupportedVersion   -> showPlaybackErrorCta()
            is ARSessionFailure.MetadataNotFound         -> showPlaybackErrorCta()
            // Session / config
            is ARSessionFailure.SessionUnsupported       -> disableArEntryPoints()
            is ARSessionFailure.SessionPaused            -> reportToCrashlytics(failure.cause)
            is ARSessionFailure.SessionNotPaused         -> reportToCrashlytics(failure.cause)
            is ARSessionFailure.NotTracking              -> showMoveDeviceCta()
            is ARSessionFailure.NotYetAvailable          -> retryNextFrame()
            is ARSessionFailure.UnsupportedConfiguration -> reportToCrashlytics(failure.cause)
            // Catch-all (forward compat — new ARCore exceptions land here until SceneView
            // adds a typed subclass, at which point the compiler flags every `when` site)
            is ARSessionFailure.Other                    -> reportToCrashlytics(failure.cause)
        }
    }
) { /* … */ }
```

**A session that delivers camera frames but never tracks, with no reason** (`TrackingState.PAUSED`, `TrackingFailureReason.NONE`, for good) is usually a phone whose gyroscope has stopped delivering samples: ARCore reports nothing, and only restarting the phone brings the sensor back. `probeARMotionSensors(context)` listens to the gyroscope and the accelerometer for one second and returns the two event counts; `ARMotionSensorSample.health` is `DELIVERING`, `SILENT` (accelerometer delivers, gyroscope does not — tell the person to restart their phone) or `UNKNOWN` (no verdict — the sensor service refused a listener, or delivered nothing at all — say nothing, and measure again later if the session still has not tracked). SceneView draws nothing for it and no failure callback fires; call it some ten seconds into a session that has never tracked, in the foreground only, never while tracking works:

```kotlin
/** `neverTracked`: camera frames arriving, never TRACKING, no TrackingFailureReason. */
@Composable
fun rememberRestartPhoneAdvice(neverTracked: Boolean): Boolean {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var restartPhone by remember { mutableStateOf(false) }
    LaunchedEffect(neverTracked, lifecycle) {
        if (!neverTracked) return@LaunchedEffect
        // Foreground only: a paused session is not a stalled one. The wait starts over on return.
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (restartPhone) return@repeatOnLifecycle
            delay(10_000)
            val sample = probeARMotionSensors(context) ?: return@repeatOnLifecycle   // null: no gyroscope
            restartPhone = sample.health == ARMotionSensorHealth.SILENT
        }
    }
    return restartPhone
}
```

Apps with many AR screens can observe their frames with `io.github.sceneview.ar.replay.LocalARSessionProbe`: provide an `ARSessionProbe` whose `onSessionFrame(session, frame, nodes)` reads `frame.camera.trackingState` and `frame.camera.trackingFailureReason`. This also observes frames from `AutoPlacementScene`. Leave `playbackDataset` null for live diagnostics; when wrapping an enclosing observer, forward its dataset and frames so replay QA still works. Keep the startup watch scoped to the screen's lifecycle, cancel it on tracking or navigation, and skip recorded sessions and front-camera face tracking. This is Android-specific: [ARKit documents `ARError.sensorFailed` and `sensorUnavailable`](https://developer.apple.com/documentation/arkit/arerror) for missing sensor input; no equivalent iOS probe has been added without a reproduction.

For apps that route many subtypes to the same action, extract a tiny helper that returns a coarse category and `when` on that — still exhaustive, no `else ->`:

```kotlin
private enum class ArFailureAction { Install, Retry, Permission, Settings, Report }

private fun ARSessionFailure.action(): ArFailureAction = when (this) {
    is ARSessionFailure.ArCoreNotInstalled, is ARSessionFailure.ApkTooOld -> ArFailureAction.Install
    is ARSessionFailure.UserDeclinedInstall, is ARSessionFailure.DeadlineExceeded,
    is ARSessionFailure.NotTracking, is ARSessionFailure.NotYetAvailable -> ArFailureAction.Retry
    is ARSessionFailure.FineLocationMissing -> ArFailureAction.Permission
    is ARSessionFailure.CameraNotAvailable -> ArFailureAction.Settings
    is ARSessionFailure.SdkTooOld, is ARSessionFailure.DeviceNotCompatible,
    is ARSessionFailure.GooglePlayServicesLocationLibraryNotLinked,
    is ARSessionFailure.TextureNotSet, is ARSessionFailure.MissingGlContext,
    is ARSessionFailure.ResourceExhausted, is ARSessionFailure.Fatal,
    is ARSessionFailure.CloudAnchorsNotConfigured, is ARSessionFailure.AnchorNotSupportedForHosting,
    is ARSessionFailure.ImageInsufficientQuality,
    is ARSessionFailure.RecordingFailed, is ARSessionFailure.PlaybackFailed,
    is ARSessionFailure.DataInvalidFormat, is ARSessionFailure.DataUnsupportedVersion,
    is ARSessionFailure.MetadataNotFound,
    is ARSessionFailure.SessionUnsupported, is ARSessionFailure.SessionPaused,
    is ARSessionFailure.SessionNotPaused, is ARSessionFailure.UnsupportedConfiguration,
    is ARSessionFailure.Other -> ArFailureAction.Report
}
```

Avoid `else -> …` in the `when (failure)` site: it silently catches future SceneView subtypes and you lose the compile-time alarm that justifies the sealed hierarchy in the first place.

Subtypes are organized into Install/availability, Permissions, Camera, Quota/runtime, Cloud Anchor, Augmented image, Recording/playback, Session/config, and an `Other` catch-all for forward compatibility with future ARCore exception classes. Every subtype preserves the original `Exception` on `.cause`, so apps that need the raw stack trace can still get at it.

### ARConfigDowngrade — observe silently-downgraded session capabilities (#2096)

Several `Config` knobs are support-gated inside `ARSceneView`'s session pipeline: an unsupported
request (e.g. `depthMode = AUTOMATIC` on a device without motion-stereo depth, or a
`sessionCameraConfig` selector returning a config not in `getSupportedCameraConfigs()`) is quietly
replaced with a safe fallback instead of crashing the session. Wire `onConfigDowngraded` to *know*
when that happened — hide a UI affordance, warn the user, or report to analytics.

```kotlin
public sealed class ARConfigDowngrade {
    // Requested DepthMode unsupported — effective is always DISABLED.
    data class DepthMode(val requested: Config.DepthMode, val effective: Config.DepthMode) : ARConfigDowngrade()
    // sessionCameraConfig selector not honored — ARCore kept its stock config.
    data class CameraConfig(val requested: com.google.ar.core.CameraConfig,
                            val effective: com.google.ar.core.CameraConfig) : ARConfigDowngrade()
}
```

```kotlin
import android.util.Log

var occlusionAvailable by remember { mutableStateOf(true) }

ARSceneView(
    depthMode = Config.DepthMode.AUTOMATIC,
    onConfigDowngraded = { downgrade ->
        when (downgrade) {
            is ARConfigDowngrade.DepthMode -> occlusionAvailable = false  // no depth on this device
            is ARConfigDowngrade.CameraConfig ->
                Log.w("AR", "The camera runs at ${downgrade.effective.imageSize}")
        }
    },
) { /* your nodes */ }
```

**Per-node error states** that already ship:
- `CloudAnchorNode.onHosted: (cloudAnchorId: String?, state: CloudAnchorState) -> Unit` — receives the specific `CloudAnchorState` (`ERROR_NOT_AUTHORIZED`, `ERROR_RESOURCE_EXHAUSTED`, `ERROR_HOSTING_SERVICE_UNAVAILABLE`, …) instead of a binary `isError`. Pair with the resolve overload's same signature.
- `AugmentedImageNode.trackingMethod: TrackingMethod` + `onTrackingMethodChanged: ((TrackingMethod) -> Unit)?` — observes `FULL_TRACKING` vs `LAST_KNOWN_POSE` transitions for image tracking robustness.
- `Config.addAugmentedImage` throws `ImageInsufficientQualityException` — caught by SceneView and routed through `ARSessionFailure.ImageInsufficientQuality` to your `onSessionFailure` callback.

---

## AR Debug — Rerun.io integration

Stream an ARCore or ARKit session to the [Rerun](https://rerun.io) viewer for scrub-and-replay debugging. Camera pose, detected planes, point cloud, anchors, and hit results appear on a 3D timeline you can scrub frame-by-frame.

**When to use:** debugging flaky plane detection, tracking drift, anchor instability, or comparing two AR sessions side by side. **Dev-time only** — gate with `BuildConfig.DEBUG` in release builds.

### Two modes

- **Live (default)** — sidecar spawns the Rerun viewer, you debug interactively.
- **Save & share** — sidecar writes a `.rrd` file. Drop it onto https://sceneview.dev/rerun/ to view in-place, or host it at an https address that allows cross-origin requests (CORS) and open `https://sceneview.dev/rerun/?url=<encoded>` to share with remote teammates — step 4 of *Save & share flow* below says which hosts do. Lets you attach a fully-replayable session to a bug report.

The Android demo's 3D Scan screen (`ar-rerun`) also draws the session **on the phone, with no computer**: a second `SceneView` on the same `Engine` (`SurfaceType.TextureSurface`, `isOpaque = true`, a custom `CameraGestureDetector.CameraManipulator`) shows the camera trail, the live frustum, the feature-point map, the planes and the anchors from a free orbit camera, with a timeline to scrub the session. It is demo code, not SDK API — `samples/android-demo/.../demos/ArDebugView.kt` is the pattern to copy for a second 3D view over an `ARSceneView`.

Its export sheet also writes a recorded session to a `.rrd` with no sidecar and no Rerun SDK (`RerunRrdWriter`, pure Kotlin, Rerun 0.38.1 format). On Android the file opens on a default layout, written as a Rerun blueprint next to the recording: the room in 3D beside the camera's photos (2 : 1), the side panels collapsed, the time panel open. It is a *default* blueprint, so a layout the viewer's user saved for the app still wins, and "Reset to default blueprint" brings this one back. The iOS demo's writer does not write the layout yet.

### Architecture

```
┌──────────────┐   TCP JSON-lines  ┌──────────────────┐  rerun-sdk    ┌──────────────────┐
│  RerunBridge │ ─────────────────▶│ Python sidecar   │ ─── live ────▶│ Rerun viewer     │
│ (Kt or Swift)│   one obj/line \n │ (rerun-bridge.py)│ ─── save ────▶│ .rrd file        │
└──────────────┘   control ack ◀── └──────────────────┘   on demand   └──────────────────┘
                                                                              │
                                                                       upload to R2/etc
                                                                              │
                                                              https://sceneview.dev/rerun/
```

Same wire format on Android and iOS. A single sidecar handles both platforms.

### Save & share flow

1. Run sidecar in save mode: `python rerun-bridge.py --save`
2. End the session: the sidecar writes the `.rrd` when the app disconnects, as the demo's 3D Scan does when you leave its camera. To write one while still streaming, call `requestSaveAndShare` from your app. The bridge sends a `{"type":"control","cmd":"save_now"}` line; the sidecar flushes a `.rrd` and replies with `{"type":"control","ack":"saved","path":"…","events":N}`.
3. Open https://sceneview.dev/rerun/ — when no session is loaded the page shows a drop-zone (drag the `.rrd` onto it to render in-place) and a QR code that opens the 3D Scan demo (`ar-rerun`) on a phone for users who don't have one to start from.
4. To share with a remote teammate, host the `.rrd` at a public https address and send them `https://sceneview.dev/rerun/?url=<encoded-public-url>`. The page downloads the file from the visitor's browser, so the link has to end in `.rrd` and its host has to allow cross-origin requests (CORS). A file in a public GitHub repository does, through its `raw.githubusercontent.com` link, and so does GitHub Pages; a GitHub release asset does not: GitHub sends no CORS header for it (checked 2026-10-13). A Cloudflare R2 or S3 bucket does once it has a CORS rule that allows `https://sceneview.dev`. When the page cannot read the file, it says so on screen, with the likely causes.

The Kotlin API surface for step 2:

```kotlin
bridge.requestSaveAndShare { result: RerunBridge.ShareResult ->
    if (result.success) {
        // result.path = "/home/dev/.sceneview/recordings/2026-05-06_23-30-12.rrd"
        // result.viewerUrl = null // local save; no public recording address is known
        // result.events = 1234
    } else {
        // result.reason explains why (e.g. "sidecar started in live mode; relaunch with --save")
    }
}
```

`callback` fires on the bridge's I/O thread — marshal to your UI thread before touching state.

### Android — `rememberRerunBridge`

```kotlin
import io.github.sceneview.ar.rerun.rememberRerunBridge

@Composable
fun ARDebugScreen() {
    val bridge = rememberRerunBridge(
        host = "127.0.0.1",          // paired with `adb reverse tcp:9876 tcp:9876`
        port = 9876,
        rateHz = 10,                  // throttle; 0 = unlimited
        enabled = BuildConfig.DEBUG   // no-op in release builds
    )

    ARSceneView(
        modifier = Modifier.fillMaxSize(),
        onSessionUpdated = { session, frame ->
            bridge.logFrame(session, frame)
        }
    )
}
```

`logFrame` logs camera pose + planes + point cloud in one call, honors `rateHz`. Finer-grained methods are available if you want to emit events selectively: `logCameraPose(Pose, Long)`, `logPlanes(Collection<Plane>, Long)`, `logPointCloud(PointCloud, Long)`, `logAnchors(Collection<Anchor>, Long)`, `logHitResult(HitResult, Long)`.

**Tier-S "wow" events** (call from your own code, not auto-emitted by `logFrame`):

```kotlin
// Polyline through the camera positions you accumulated — a flat buffer, 3 floats per position.
bridge.logCameraTrail(positions = floatArrayOf(0f, 0f, 0f, 0.1f, 0f, -0.2f), timestampNanos = frame.timestamp)

// Any number over time — graphs in the Rerun timeline panel.
bridge.logScalar(value = if (frame.camera.isTracking) 1f else 0f, entity = "world/camera/tracking",
                 timestampNanos = frame.timestamp)
```

The Python sidecar maps `camera_trail` to `rr.LineStrips3D` and `scalar` to `rr.Scalars`. Same surface in Swift: `bridge.logCameraTrail(positions:timestampNanos:)` and `bridge.logScalar(_:entity:timestampNanos:)`.

**Threading:** the bridge owns a private `Dispatchers.IO` + `SupervisorJob` scope and a `Channel.CONFLATED` outbox. Every `log*` call is non-blocking — the newest event overwrites any pending one (drop-on-backpressure). Filament's render thread is never blocked.

**Connection lifetime:** the outbox belongs to the connection, not to the bridge — `connect()` installs a fresh one. So **events logged while disconnected are dropped, never buffered or replayed** on the next `connect()`; only what you log after `connect()` returns reaches the viewer. Log from your frame callback and let the connection state decide, rather than logging early and expecting a later `connect()` to flush a backlog. Same contract on iOS (`NWConnection` drops while disconnected).

### iOS — `RerunBridge` + new `ARSceneView.onFrame`

```swift
import SwiftUI
import SceneViewSwift
import ARKit

struct ARDebugView: View {
    @StateObject private var bridge = RerunBridge(
        host: "192.168.1.42",  // your Mac's LAN IP
        port: RerunBridge.defaultPort,
        rateHz: 10
    )

    var body: some View {
        ARSceneView()
            .onFrame { frame, _ in
                bridge.logFrame(frame)
            }
            .onAppear { bridge.connect() }
            .onDisappear { bridge.disconnect() }
    }
}
```

`RerunBridge` is an `ObservableObject` with `@Published eventCount` you can bind to a SwiftUI status overlay. Uses `Network.framework` `NWConnection` on a dedicated utility queue — no blocking on the ARKit delegate.

### Python sidecar (dev machine)

```bash
pip install "rerun-sdk>=0.23" numpy                 # tested with 0.38
python samples/android-demo/tools/rerun-bridge.py
# The Rerun viewer opens on its own, serving on :9877 (--viewer-port);
# the app keeps :9876 for the sidecar.

# On the device:
adb reverse tcp:9876 tcp:9876                       # Android, USB-tethered
# or connect iPhone and Mac to the same LAN and point bridge at Mac's IP

# No device: replay the session bundled with the demo app
python samples/android-demo/tools/rerun-bridge.py \
    --replay samples/android-demo/src/main/assets/rerun/sample-session.jsonl
```

The sidecar maps each JSON event to the matching Rerun archetype:
- `camera_pose` → `rr.Transform3D`
- `plane` → `rr.LineStrips3D` (closed world-space polygon)
- `point_cloud` → `rr.Points3D`
- `anchor` → `rr.Transform3D`
- `hit_result` → `rr.Points3D` (single highlighted point)

From the same stream, with no app change, it also logs a scan-health dashboard under `metrics/scan/` (feature points per frame, surfaces and anchors seen so far, camera speed in m/s) and the path the phone walked as `world/trail`. Live and saved recordings carry a default layout: the AR world on the left, the three graphs on the right.

The sidecar needs rerun-sdk 0.23 or newer. Older versions of this script called `rr.set_time_nanos`, which 0.23 removed, so every event was dropped; and the spawned viewer took :9876, so live mode stopped at startup with "Address already in use".

### Wire format (JSON-lines over TCP)

```json
{"t":123456789,"type":"camera_pose","entity":"world/camera","translation":[x,y,z],"quaternion":[x,y,z,w]}
{"t":123456789,"type":"plane","entity":"world/planes/<id>","kind":"horizontal_upward","polygon":[[x,y,z],...]}
{"t":123456789,"type":"point_cloud","entity":"world/points","positions":[[x,y,z],...],"confidences":[f,...]}
{"t":123456789,"type":"anchor","entity":"world/anchors/<id>","translation":[x,y,z],"quaternion":[x,y,z,w]}
{"t":123456789,"type":"hit_result","entity":"world/hits/<id>","translation":[x,y,z],"distance":f}
```

Non-finite floats (NaN/Infinity) are clamped to `0` so every line stays parseable. Byte-identical output from Kotlin and Swift — enforced by 24 golden-string tests (12 per platform).

### Generating the boilerplate with AI

The [`rerun-3d-mcp`](https://www.npmjs.com/package/rerun-3d-mcp) MCP server generates the integration code for you. Install once:

```bash
npx rerun-3d-mcp
```

Then ask your AI assistant:

> Generate an Android AR scene that logs camera pose, planes, and point cloud to Rerun at 10 Hz, and give me the matching Python sidecar.

The MCP exposes 5 tools: `setup_rerun_project`, `generate_ar_logger`, `generate_python_sidecar`, `embed_web_viewer`, `explain_concept`.

### Limits

- **Dev-time only.** Gate with `BuildConfig.DEBUG` / `#if DEBUG`. The bridge is safe to leave wired in release (`setEnabled(false)` short-circuits the hot path), but the socket attempt alone wastes battery.
- **No Rerun on visionOS yet.** `RerunBridge` is iOS-only because it reads from `ARFrame`, which isn't part of the visionOS API surface.
- **10 Hz default.** Higher rates are possible but the sidecar becomes a bottleneck beyond ~30 Hz on a typical laptop.

---

## AR Recording & Playback — debug without a phone

ARCore captures the **entire** AR session (camera frames, IMU, planes, depth, anchors, light estimation) into an MP4. SceneView wraps this with [`ARRecorder`](https://github.com/sceneview/sceneview/blob/main/arsceneview/src/main/java/io/github/sceneview/ar/recording/ARRecorder.kt) for recording and a `playbackDataset` parameter on `ARSceneView` for replay. The replayed session re-runs as if you were there: hit-tests return the same results, planes appear at the same moment, anchors track at the same poses.

### Why this matters

- **Iterate at the desk.** Record an outdoor session once; replay it any time without holding a phone in front of the laptop.
- **Reproduce bugs deterministically.** Share the MP4 with a teammate — they replay your exact session, including the lighting, motion, and surfaces you saw.
- **CI tests.** Bundle a recording as a test fixture; assert that `onSessionUpdated` reports the expected planes/anchors.
- **Pair with Rerun.** Record → replay with the [Rerun bridge](#ar-debug--rerunio-integration) attached → inspect every frame in 3D.

### Record a session

```kotlin
import io.github.sceneview.ar.recording.rememberARRecorder
import io.github.sceneview.ar.ARSceneView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date

@Composable
fun ARRecord() {
    val recorder = rememberARRecorder()
    val context = LocalContext.current
    val outputDir = remember { context.getExternalFilesDir("ar-recordings")!! }

    Box(Modifier.fillMaxSize()) {
        ARSceneView(
            modifier = Modifier.fillMaxSize(),
            // Stateless side-channel — pass the session per frame, exactly like
            // RerunBridge.logFrame. The recorder publishes the latest reference
            // through an AtomicReference (cheap), and the same Session instance
            // survives Activity pause/resume.
            onSessionUpdated = { session, _ -> recorder.recordFrame(session) }
        )

        // After the scene, or the scene covers it.
        Column(Modifier.safeDrawingPadding()) {
            Button(onClick = {
                val name = "ar-${SimpleDateFormat("yyyyMMdd-HHmmss").format(Date())}.mp4"
                recorder.start(File(outputDir, name))
            }) { Text("Record") }
            Button(onClick = { recorder.stop() }) { Text("Stop") }
            Text("State: ${recorder.state}")
        }
    }
}
```

`ARRecorder.state`, `recorder.errorMessage`, and `recorder.recordingFile` are all `MutableState`-backed under the hood — read them from a `@Composable` and Compose recomposes / `LaunchedEffect` re-keys when they change. The composable auto-stops on dispose. After `stop()`, `recorder.recordingFile` keeps pointing at the last MP4 so the caller can list / share / replay it.

`ARRecorder.start(file, recordingRotation = null, recordingResolution = null)` — ARCore writes the **CPU image stream** into the MP4, whose stock default is the device's *lowest*-resolution config (often 640×480 on Pixels). `ARSceneView`'s `sessionCameraConfig` now defaults to `highestResolutionCameraConfig`, so every recording captures at the full back-camera resolution without opt-in. To force a specific size, pass `recorder.start(file, recordingResolution = android.util.Size(1920, 1080))` — the recorder applies the closest supported 30 FPS `CameraConfig` of the camera in use, back or front, before recording starts. The recorder pauses a running session for camera-config changes and restores the prior config on stop or detach, including disposal after native auto-stop. That pause and resume call your `onSessionPaused` and `onSessionResumed`, and a `start()` made from there returns `false` without an error: the call that changes the camera goes on. Close acquired camera images before starting or stopping: ARCore keeps the camera off while one is open, and `ARSceneView` switches it on again once it is closed. Detach your anchors as well: ARCore warns that a camera-config change can leave tracking paused for good on some devices when anchors are in place. Recording errors remain visible until the next successful start or `clearError()`.

### When the app is paused while recording

ARCore ends the file when its session pauses (Home, a phone call, the screen turned off), and does not go on when the session resumes. The state stays `RECORDING` until you call `stop()`, which returns the file, so a Stop button that saves what `stop()` returns needs nothing more. ARCore does not report a failure to close that file: check `file.length() > 0` before you offer it. To save the take as the user leaves instead, stop from `onSessionPaused`:

```kotlin
ARSceneView(
    onSessionUpdated = { session, _ -> recorder.recordFrame(session) },
    onSessionPaused = {
        if (recorder.state == ARRecorder.State.RECORDING) {
            recorder.stop()?.let { take -> println("Saved ${take.name}") }
        }
    }
)
```

### Auto-stop after N seconds

Drive `stop()` from a `LaunchedEffect` keyed on `recorder.state` so you don't block the UI thread:

```kotlin
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay

LaunchedEffect(recorder.state) {
    if (recorder.state == ARRecorder.State.RECORDING) {
        delay(30_000L)
        recorder.stop()
    }
}
// after the LaunchedEffect fires, the file is at recorder.recordingFile
```

### Replay a session

```kotlin
@Composable
fun ARReplay(file: File) {
    // playbackDataset MUST be set before the session resumes — switching at runtime
    // requires a full ARSceneView remount, hence the key().
    key(file) {
        ARSceneView(
            modifier = Modifier.fillMaxSize(),
            playbackDataset = file
        )
    }
}
```

ARCore replays at the original capture rate. The session looks **identical** to live: planes appear, anchors lock, depth occlusion works, gestures still hit-test correctly. The playback param is a plain `java.io.File` — no FileProvider, no scoped-storage gymnastics.

### Export to public Downloads

`ARRecorder.exportToDownloads()` copies a recorded `.mp4` from app-private storage into the user's public **Downloads/SceneView/** folder so it can be picked up by the system file manager, transferred to a desk machine, or attached to a bug report.

```kotlin
import io.github.sceneview.ar.recording.ARRecorder

// On Android Q+ uses MediaStore so no WRITE_EXTERNAL_STORAGE permission is required.
// On Android < Q falls back to a direct File copy into /sdcard/Download/SceneView/.
val uri: Uri? = ARRecorder.exportToDownloads(
    context,
    recording = file,                    // the .mp4 returned by ARRecorder.stop()
    displayName = "ar-session.mp4",      // optional, defaults to recording.name
    subdirectory = "SceneView",          // optional, defaults to "SceneView"
)
```

Returns a content `Uri` on success, or `null` if the copy fails. Throws `FileNotFoundException` if the source file does not exist. Pair with `record-once / play-many` workflows where the same recording is replayed across multiple devices for repeated regression checks.

### Limits

- **Camera permission still required for playback.** ARCore opens the camera even when replaying a dataset; users see no live preview but the permission gate fires regardless. Run your normal permission flow.
- **Emulator: playback works, recording does not.** ARCore Recording requires a real camera + IMU. Use `getExternalFilesDir("ar-recordings")` to store recordings made on a device, then replay them anywhere.
- **Same device class.** Playback works best on the device that recorded it, or a similar one. Heavily different sensor sets (e.g. phone → tablet) may degrade tracking.
- **MP4 file size.** A few tens of MB per minute depending on resolution. Store under `getExternalFilesDir("ar-recordings")` (no permission required, app-private).
- **Switching live ↔ playback** requires a full `ARSceneView` recreation — wrap in `key(playbackDataset) { ARSceneView(...) }` so Compose discards and rebuilds the session. Mutating the param after first composition is silently ignored (the value is snapshotted at session creation).
- **Recording while in playback mode is rejected.** `ARRecorder.start()` returns `false` and surfaces an error message if the session is currently bound to a playback dataset.
- **A recording does not continue in another `Session`.** When the `Session` instance changes while recording (the user navigates away and back, or `key(...)` rebuilds the ARSceneView), the file ends with the old session. The state stays `RECORDING` until `stop()`, which returns that file. ARCore keeps the same `Session` instance across a plain Activity pause and resume, but the pause ends the file too (see above).

### Recording/playback completeness (#1770)

Beyond `start` / `stop`, ARCore exposes four more state signals SceneView wires through
(`ARRecorder` and `rememberARPlaybackStatus` are in `io.github.sceneview.ar.recording`):

```kotlin
// 1. The playback status as Compose state: NONE / OK / FINISHED / IO_ERROR. FINISHED is the only
//    public end-of-replay signal: use it to loop, to rewind, or to move to the next dataset.
var arSession by remember { mutableStateOf<Session?>(null) }
var lap by remember { mutableIntStateOf(0) }
val playback by rememberARPlaybackStatus(arSession)
LaunchedEffect(playback) {
    if (playback == PlaybackStatus.FINISHED) lap++   // a new session replays from the start
}
key(lap) { ARSceneView(playbackDataset = file, onSessionCreated = { arSession = it }) }
```

```kotlin
// 2. State.IO_ERROR: the disk filled up, the storage was detached or the permission revoked while
//    recording. It is distinct from State.ERROR, so you can offer "free up space and retry".
//    stop() returns the file with what was written until then, or null if it could not be closed.
when (recorder.state) {
    ARRecorder.State.IDLE -> Unit
    ARRecorder.State.RECORDING -> Text("Recording")
    ARRecorder.State.IO_ERROR -> Text("Storage full — free up space and retry")
    ARRecorder.State.ERROR -> Text("Recording failed: ${recorder.errorMessage}")
}
```

```kotlin
// 3. Custom data tracks: ML detections, ground truth boxes or any side-channel data in the MP4.
//    Wraps RecordingConfig.addTrack + Frame.recordTrackData.
val trackId = remember { UUID.nameUUIDFromBytes("detections".toByteArray()) }   // the replay reads it by id
val detections = remember(recorder) { recorder.addTrack(trackId, "application/text") }   // BEFORE start()

ARSceneView(
    onSessionUpdated = { session, frame ->
        recorder.recordFrame(session)
        // Writes nothing, and returns false, unless ARCore is recording.
        recorder.recordTrack(detections, frame, ByteBuffer.wrap("""[{"label":"chair"}]""".toByteArray()))
    },
)
Button(onClick = { recorder.start(file) }) { Text("Record") }

// On replay, in the scene that has `playbackDataset = file`:
fun detectionsOf(frame: Frame): List<String> = frame.getUpdatedTrackData(trackId).map { packet ->
    Charsets.UTF_8.decode(packet.data).toString()
}
```

```kotlin
// 4. A scoped-storage Uri (Android 10+): replay an MP4 picked with the Storage Access Framework
//    without copying it first. Read when the session is created, hence the key().
//    Pass this or `playbackDataset`, not both: that throws IllegalArgumentException.
var picked by remember { mutableStateOf<Uri?>(null) }
key(picked) { ARSceneView(playbackDatasetUri = picked) }
```

See [`ARRecorder.kt`](https://github.com/sceneview/sceneview/blob/main/arsceneview/src/main/java/io/github/sceneview/ar/recording/ARRecorder.kt).

### AR Record interpretation — quantify a replayed session (#1441)

Replay alone re-renders the camera feed; it does not tell you *whether the session
tracked well*. `ARRecordInterpreter` is the analysis half: feed it every replayed frame
and it folds the camera pose + plane trackables into an `ARRecordInterpretation` — a
quantified, CI-assertable tracking-quality report. This is the deterministic, desk-side
counterpart to on-device QA: record a hard tracking stress-case once, then replay +
interpret it on every CI run and assert the metrics never regress.

```kotlin
import io.github.sceneview.ar.recording.rememberARPlaybackStatus
import io.github.sceneview.ar.recording.rememberARRecordInterpreter

val interpreter = rememberARRecordInterpreter()
var arSession by remember { mutableStateOf<Session?>(null) }
val playback by rememberARPlaybackStatus(arSession)

ARSceneView(
    playbackDataset = file,   // the recording to judge
    onSessionCreated = { arSession = it },
    onSessionUpdated = { session, frame -> interpreter.ingest(session, frame) },
)

if (playback == PlaybackStatus.FINISHED) {
    val report = interpreter.interpretation
    Text("Tracked ${(report.trackedFrameRatio * 100).toInt()}% of ${report.frameCount} frames")
}
// Also in the report:
// trackedFrameCount, durationSeconds
// trajectoryLengthMeters   — total camera path length over tracked frames
// trajectoryExtentMeters   — diagonal of the bounding box of the path
// failureReasonFrameCounts — Map<TrackingFailureReason, Int> of lost frames
// horizontalPlaneCount / verticalPlaneCount / planeCount / planeAreaMeters2
```

- `ingest(session, frame)` is the stateless side-channel shape used by `ARRecorder.recordFrame`
  and `RerunBridge.logFrame` — call it from `onSessionUpdated`. It does no Filament JNI work,
  no extra ARCore acquire calls, and no allocation beyond the immutable snapshot.
- A lost frame breaks the trajectory so a relocalization teleport is **not** counted as travel.
- Planes are de-subsumed and counted once across frames; `planeAreaMeters2` uses each plane's
  largest observed extent so a growing plane is not double-counted.
- Call `interpreter.reset()` to interpret another dataset with the same instance.
- The pure folding core (`ARRecordInterpreterCore`, ARCore-free) is JVM-unit-tested directly.

See [`ARRecordInterpreter.kt`](https://github.com/sceneview/sceneview/blob/main/arsceneview/src/main/java/io/github/sceneview/ar/recording/ARRecordInterpreter.kt).

### iOS — `ARRecorder` (record-only via ReplayKit, v4.3.0+)

iOS gets the record half via `ReplayKit.RPScreenRecorder`. There is no replay half because ARKit has no deterministic playback API (see the parity table of [cheatsheet-ios.md](https://github.com/sceneview/sceneview/blob/v4.68.0/docs/docs/cheatsheet-ios.md), #1036). The MP4 plays back in the Photos app or any QuickTime player; it cannot be fed back into `ARSession`.

```swift
import SwiftUI
import SceneViewSwift

struct MyARScreen: View {
    @StateObject private var recorder = ARRecorder()

    var body: some View {
        ZStack {
            ARSceneView(planeDetection: .horizontal)
            VStack {
                Spacer()
                Button(recorder.isRecording ? "Stop" : "Record") {
                    Task {
                        if recorder.isRecording {
                            let url = try await recorder.stopRecording()
                            // url is a .mov under <caches>/ARRecorder/, which the OS may
                            // reclaim: pass it to ShareLink / PHPhotoLibrary to keep it.
                        } else {
                            try await recorder.startRecording()
                        }
                    }
                }
            }
        }
    }
}
```

`@MainActor`-isolated API: `startRecording() async throws`, `stopRecording(outputURL: URL?) async throws -> URL`. State is `@Published` so SwiftUI views observing the `@StateObject` recompose on `.idle / .recording / .error(message)` transitions. `isRecording` mirrors `RPScreenRecorder.shared().isRecording`.

**iOS limits (different from Android):**

- **Screen capture only.** `RPScreenRecorder` records pixels, not session state. No IMU / depth / anchors are persisted in the MP4 — the clip is a video, not a dataset.
- **No deterministic replay.** ARKit's `ARSession` cannot consume the recorded MP4 as input. If you need replay-driven testing on iOS, use the Rerun integration (`RerunBridge` — section above) to log frames + scrub-and-replay in the Rerun viewer.
- **Simulator support is limited.** `RPScreenRecorder.shared().isAvailable` returns false on Xcode simulator < 17.4 for the non-microphone code paths. Test on a real iPhone or iPad.
- **App-foreground constraint.** Recording is bound to the recording app. Backgrounding the app or letting the OS show a recording-blocking system view (e.g. a system alert) will end the recording.
- **No permission needed at start time** — the user gets a one-time consent sheet on `startRecording()` the first time the app uses the API; subsequent calls go straight through. If the user dismisses the sheet, the call throws `ARRecorderError.disabled`, not `.permissionDenied` (ReplayKit's `userDeclined` is -5801, which 4.68.0 maps to `.disabled`): handle both the same way.
- **Auto-stop at ~15 min** — Apple's docs note that long recordings may auto-stop around the 15-minute mark on some iOS versions to bound memory pressure. There is no API to extend this cap; restart the recording if needed.

- **No `recordingRotation` parameter** — Android takes a `recordingRotation: Int` so the MP4 plays back upright when recorded in landscape. `RPScreenRecorder` always captures at the current screen orientation, so no per-call rotation knob is needed — the resulting clip already orients correctly for the way the user held the device.
- **Output filename is `.mov`** (QuickTime container), not `.mp4`. Most players (Photos, QuickTime, VLC, browsers) accept both transparently.

To record the scene alone (no SwiftUI chrome, AR camera feed included) or take a full-resolution photo, use `SceneRecorder` (section "SceneRecorder on iOS").

**Save to Photos (v4.3.1+)** — `let localID = try await ARRecorder.saveToPhotoLibrary(url)` wraps `PHPhotoLibrary.shared().performChanges` so the recorded `.mov` lands in the user's Photos library, and returns the saved asset's `PHAsset.localIdentifier` (`String?`) so callers can deep-link to or later resolve the recording — parity with Android's `ARRecorder.exportToDownloads()` `Uri?` return. The host app's `Info.plist` MUST declare `NSPhotoLibraryAddUsageDescription` or iOS crashes the app on the first call. Throws `ARRecorderError.photoLibraryDenied` on user denial, `.photoLibrarySaveFailed` on `performChanges` error.

---

## AR Image Stabilization (EIS)

ARCore 1.37+ exposes **Electronic Image Stabilization** as a single `Config` flag. When enabled, ARCore smooths the camera background image so handheld micro-shake doesn't translate into perceived judder. The virtual content stays anchored at the same world pose either way — only the camera image is stabilized. Useful for handheld AR, panoramic captures, and any video-style recording where jitter is distracting.

```kotlin
ARSceneView(
    sessionConfiguration = { session, config ->
        if (session.isImageStabilizationModeSupported(Config.ImageStabilizationMode.EIS)) {
            config.imageStabilizationMode = Config.ImageStabilizationMode.EIS
        }
        // ... your other config flags
    }
)
```

- **Not all devices support EIS.** Always gate with `session.isImageStabilizationModeSupported(Config.ImageStabilizationMode.EIS)` — calling `setImageStabilizationMode(EIS)` on an unsupported device throws.
- **Back-camera only.** EIS is not supported with `Session.Feature.FRONT_CAMERA`. The `isImageStabilizationModeSupported` check returns `false` for front-camera sessions, so the gate above already covers selfie configurations — but be aware that toggling EIS in a front-camera demo will be a no-op.
- **Toggling at runtime works** via `session.configure {}`, but the camera background can briefly stutter while the stabilization buffers re-prime. If you expose an in-app toggle, prefer remounting via `key(eisEnabled) { ARSceneView(...) }` for a clean swap.
- **Interactive demo** at [`samples/android-demo/src/main/java/io/github/sceneview/demo/demos/ARImageStabilizationDemo.kt`](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/src/main/java/io/github/sceneview/demo/demos/ARImageStabilizationDemo.kt).

---

## Haptic Feedback

`io.github.sceneview.haptic.SceneViewHaptic` (Android) and
`SceneViewSwift.SceneViewHaptic` (iOS) wrap the platform vibration APIs
behind a **semantic** preset table so cross-platform code paths stay
symmetric. Seven presets cover the common gesture / AR confirmation
vocabulary (`light`, `medium`, `heavy`, `success`, `warning`, `error`,
`selection`) plus a `continuous(intensity, durationMs)` /
`pattern(events)` escape hatch for richer feedback. The Web library
exposes the same surface via `sceneview.haptic.*`, mapped to
`navigator.vibrate(...)`.

On top of the presets, eight **semantic AR events** (`ARHapticEvent`) cover
automatic placement — placed, selected, 100 % snap, scale limit, invalid move,
tracking lost, recovered, help needed — and play automatically once the app
opts in with `ARHapticFeedback(state)` / `.arHapticFeedback(controller)`.
Gesture-level modifiers (`Modifier.tapHaptic(...)`) are not shipped (#1901).

**Android respects the *Touch feedback* setting.** Every preset and event
first tries `View.performHapticFeedback` (when the facade has a `View`, as
`rememberHapticFeedback()` does), then a primitive composition when the
vibrator supports it, then a predefined effect. Vibrations carry
`VibrationAttributes.USAGE_TOUCH` (API 33+) or `AudioAttributes`
`USAGE_ASSISTANCE_SONIFICATION` (below), and below API 33 the setting is read
directly: with *Touch feedback* off, **nothing vibrates**.

### Android (Jetpack Compose)

```kotlin
import io.github.sceneview.haptic.rememberHapticFeedback

@Composable
fun PlaceAnchorButton(onPlace: () -> Unit) {
    val haptic = rememberHapticFeedback()
    Button(onClick = {
        haptic.medium()    // confirm the placement
        onPlace()
    }) {
        Text("Place")
    }
}

@Composable
fun ARAnchorStatus(isStable: Boolean) {
    val haptic = rememberHapticFeedback()
    LaunchedEffect(isStable) {
        if (isStable) haptic.success() else haptic.warning()
    }
}
```

**Permission policy.** The `sceneview` library **declares**
`android.permission.VIBRATE` (a normal permission, granted at install), so it
is merged into every consumer app. To drop it, remove it in your manifest:

```xml
<uses-permission android:name="android.permission.VIBRATE"
    tools:node="remove" />
```

Without the permission (or without a vibrator), the `View` tiers still play;
the vibrator tiers become silent no-ops with one `Log.d("SceneViewHaptic", …)`
line on the first call. The API never throws.

### iOS (SwiftUI)

```swift
import SwiftUI
import SceneViewSwift

struct PlaceAnchorButton: View {
    @StateObject private var haptic = SceneViewHaptic()

    var body: some View {
        Button("Place") {
            haptic.medium()
        }
    }
}

// or via the shared singleton:
SceneViewHaptic.shared.success()
```

iOS uses `UIImpactFeedbackGenerator` / `UISelectionFeedbackGenerator` /
`UINotificationFeedbackGenerator` for the presets, and `CHHapticEngine`
for `continuous(intensity:durationMs:)` / `pattern(_:)`. The Core Haptics
escape hatches gracefully fall back to the preset generators on
devices without Core Haptics support — they never throw.

`continuous` takes a millisecond `Int` on every platform —
`continuous(intensity:durationMs:)` on iOS, `continuous(intensity, durationMs)`
on Android and Web — so cross-platform callers pass the same value:

```swift
haptic.continuous(intensity: 0.8, durationMs: 200)
```

### Web (plain JS)

```js
sceneview.haptic.light();
sceneview.haptic.success();
sceneview.haptic.continuous(1.0, 200);  // intensity ignored on Web
sceneview.haptic.pattern([10, 50, 20]);
```

Maps to `window.navigator.vibrate(...)`. `continuous(intensity, durationMs)`
maps to `navigator.vibrate(durationMs)` — the Web Vibration API exposes
durations only, so `intensity` is accepted for cross-platform parity but
ignored at runtime. Desktop browsers / Safari iOS that don't expose
`navigator.vibrate` are silently no-ops.

### Semantic AR events

```kotlin
import io.github.sceneview.ar.*

val engine = rememberEngine()
val modelLoader = rememberModelLoader(engine)
val model = rememberModelInstance(modelLoader, "models/khronos_toy_car.glb")
val placement = rememberAutoPlacementState()
ARHapticFeedback(placement) // opt in: one line, next to AutoPlacementScene
AutoPlacementScene(
    assetReady = model != null,
    state = placement,
    engine = engine,
    modelLoader = modelLoader,
) { result ->
    model?.let { AutoPlacementModel(result, placement, it) }
}
```

```swift
AutoPlacementScene(controller: controller)
    .arHapticFeedback(controller)      // prepares the generators ahead of each event
```

Each event plays at most once per 400 ms. `TRACKING_LOST` plays only after
tracking was established (never at session start). Play one yourself with
`haptic.play(ARHapticEvent.Placed)` (Swift: `haptic.play(.placed)`).

| Event | Android (first tier that applies) | iOS |
|---|---|---|
| `Placed` | `CONFIRM` (30) · `THUD`+`TICK` (31) · `EFFECT_HEAVY_CLICK` | `UIImpactFeedbackGenerator(.soft)` 0.8 |
| `Selected` | `CONTEXT_CLICK` · `TICK` 0.5 · `EFFECT_TICK` | `UISelectionFeedbackGenerator` |
| `ScaleSnapped` | `SEGMENT_TICK` (34) · `CLICK` 0.7 · `EFFECT_CLICK` · `CLOCK_TICK` | `UIImpactFeedbackGenerator(.rigid)` 0.7 |
| `LimitReached` | `LOW_TICK` 0.7 (31) · `EFFECT_TICK` · `CLOCK_TICK` | `.rigid` 0.5 |
| `InvalidMove` | `REJECT` (30) · `LOW_TICK` 0.5 (31) · `EFFECT_TICK` · `CLOCK_TICK` | `.rigid` 0.5 |
| `TrackingLost` | `QUICK_FALL`+`LOW_TICK` (31) · `EFFECT_DOUBLE_CLICK` · `REJECT` | `.warning` notification |
| `Recovered` | `CONFIRM` (30) · `QUICK_RISE`+`CLICK` · `EFFECT_DOUBLE_CLICK` | `.success` notification |
| `HelpNeeded` | `CLICK`+`CLICK` · `EFFECT_DOUBLE_CLICK` · `REJECT` | `.warning` notification |

iOS mutes every haptic while the app captures audio (an `ARSession` with
`providesAudioData = true`, or a microphone recording) and when *System
Haptics* is off. Haptics complement the UI — never the only signal.

### Preset mapping table

| Preset | Android: `View` constant → vibrator (API 29+) | iOS | Web |
|---|---|---|---|
| `light()` | `CONTEXT_CLICK` → `TICK` 0.7 / `EFFECT_TICK` | `UIImpactFeedbackGenerator(.light)` | `vibrate(10)` |
| `medium()` | `VIRTUAL_KEY` → `CLICK` 0.7 / `EFFECT_CLICK` | `UIImpactFeedbackGenerator(.medium)` | `vibrate(20)` |
| `heavy()` | `LONG_PRESS` → `CLICK` 1.0 / `EFFECT_HEAVY_CLICK` | `UIImpactFeedbackGenerator(.heavy)` | `vibrate(40)` |
| `success()` | `CONFIRM` (30) → `CLICK`×2 / `EFFECT_DOUBLE_CLICK` | `UINotificationFeedbackGenerator.success` | `vibrate([10,50,20])` |
| `warning()` | `REJECT` (30) → `LOW_TICK`×2 / `EFFECT_DOUBLE_CLICK` | `UINotificationFeedbackGenerator.warning` | `vibrate([30,30,30])` |
| `error()` | `REJECT` (30) → `LOW_TICK`×3 / `EFFECT_DOUBLE_CLICK` | `UINotificationFeedbackGenerator.error` | `vibrate([50,30,50])` |
| `selection()` | `SEGMENT_FREQUENT_TICK` (34) / `CLOCK_TICK` → `TICK` 0.5 / `EFFECT_TICK` | `UISelectionFeedbackGenerator.selectionChanged` | `vibrate(5)` |

`medium()` is stronger than `light()` on every tier. Android API 24..28
without a `View` fall back to short one-shots (`light`/`selection` → 10 ms,
`medium` → 20 ms, `heavy` → 40 ms) and the waveforms `[0,30,80,30]`
(success), `[0,30,30,30]` (warning), `[0,50,30,50,30,50]` (error). The
table is pinned in `HapticRecipesTest` and `SceneViewHapticTest`.

---

## Spatial Audio

`SpatialAudioNode` attaches positional 3D audio to the scene graph: a sound source that sits at a world position, pans between the listener's ears, and attenuates with distance. Distance attenuation is configurable with an inverse (physically-realistic) or linear falloff curve. Available on Android, iOS, and Web with platform-native audio back-ends — this is **phase 1** of [#1900](https://github.com/sceneview/sceneview/issues/1900). In phase 1 the caller drives the listener pose from the render loop; automatic camera-tracked listening is phase 2.

### Android (Jetpack Compose)

```kotlin
@Composable fun SceneScope.SpatialAudioNode(
    source: AudioSource,
    position: Position = Position(x = 0f),
    falloff: AudioFalloff = AudioFalloff.Inverse(refDistance = 1f, maxDistance = 100f),
    loop: Boolean = false,
    autoPlay: Boolean = true,
    volume: Float = 1f,
    pitch: Float = 1f,
    apply: AudioController.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)

@Composable fun SceneScope.AudioListener(source: AudioListenerSource = AudioListenerSource.Camera)
```
Read once by `SpatialAudioNode`: `autoPlay`.

```kotlin
SceneView(
    cameraNode = cameraNode,
    onFrame = {
        // Phase 1: drive the listener from the camera each frame. The basis is
        // (position, forward, up) — the engine derives the right vector internally.
        val pose = cameraNode.worldTransform
        setSpatialAudioListenerPose(
            position = cameraNode.worldPosition,
            forward = Position(-pose.z.x, -pose.z.y, -pose.z.z),
            up = Position(pose.y.x, pose.y.y, pose.y.z),
        )
    },
) {
    AudioListener()                                       // declares phase-1 intent
    rememberAudioSource("audio/bell.wav")?.let { source ->
        SpatialAudioNode(
            source = source,
            position = Position(z = -2f),
            falloff = AudioFalloff.Inverse(refDistance = 1f, maxDistance = 20f),
            loop = true,
        )
    }
}
```

- Load assets with `rememberAudioSource("audio/file.wav")` — returns `null` while loading, like `rememberModelInstance`. WAV / MP3 / OGG / FLAC are supported. An `AudioSource` is a lightweight, shareable handle: each `SpatialAudioNode` builds its own `MediaPlayer` from it, so two nodes never cross-talk.
- **Phase 1 listener is caller-driven.** `AudioListener()` documents the intent but `SceneScope` does not expose the camera, so you must call `setSpatialAudioListenerPose(position, forward, up)` from a `SceneView` `onFrame` callback as shown above. Automatic camera tracking is phase 2. `AudioListenerSource.Anchor` is reserved for phase 2 and falls back to the camera in phase 1.
- `setSpatialAudioListenerPose` takes the `(position, forward, up)` basis on every platform (Android / Web).
- `AudioFalloff` has three variants: `Inverse(refDistance, maxDistance, rolloffFactor)`, `Linear(refDistance, maxDistance)`, and `None`.
- The composable's `apply` lambda exposes an `AudioController` (`play()` / `pause()` / `stop()` / `seekTo()`). It runs at every recomposition: only keep the controller there (`apply = { controller = this }`), and call it from a click or an effect.
- The node reads its `position` *parameter* on recomposition — pass an animated position as Compose state (e.g. from a `withFrameNanos` loop). A parent node moved imperatively does not move the sound.

### iOS (SwiftUI)

```swift
// `spatial(named:loop:)` loads the resource with shouldLoop set for you —
// the loop flag is honoured for real (RealityKit fixes looping at load time).
let node = try await SpatialAudioNode.spatial(
    named: "bell.wav",
    falloff: .inverse(refDistance: 0.5, maxDistance: 6),
    loop: true
)
content.add(node.entity)        // attach to the scene, or to a moving entity
```

- Backed by RealityKit's spatial-audio renderer — the active camera IS the listener, so distance attenuation and panning apply automatically once the entity is added to a scene.
- Prefer `SpatialAudioNode.spatial(named:loop:)` when you need looping. The `spatial(source:)` overload takes a pre-loaded `AudioResource` and cannot change its loop configuration — load it with `AudioFileResource.Configuration(shouldLoop: true)` yourself.
- `node.play()` / `pause()` / `stop()` control playback; `play()` after `pause()` resumes from the paused position. `setFalloff(_:)` and `updateGain(forDistance:)` push curve changes.
- Apply `.audioListener(.camera)` on the view for parity with Android's `AudioListener`.

### Web

Not in the published `sceneview-web` package: use the browser's Web Audio API.

### Platform back-ends

| Platform | Back-end | Listener (phase 1) |
|---|---|---|
| Android | Phase 1: per-node `MediaPlayer` + manual L/R pan (works on API 24+, no asset preprocessing). Phase 2: `AudioTrack` + `android.media.Spatializer` HRTF on API 33+ devices. | Caller-driven via `setSpatialAudioListenerPose` from `onFrame` |
| iOS / macOS / visionOS | RealityKit spatial audio (`SpatialAudioComponent` + `Entity.playAudio`) | Active camera (RealityKit default) |

**Phases.** Phase 1 (this release) ships positional playback with inverse / linear falloff. The listener is **caller-driven** in phase 1 — call `setSpatialAudioListenerPose` from your render loop. Automatic camera-tracked listening and anchor-attached listeners are phase 2. Occlusion and reverb zones are phase 3. See [#1900](https://github.com/sceneview/sceneview/issues/1900).

**Interactive demos** — Android [`SpatialAudioDemo.kt`](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/src/main/java/io/github/sceneview/demo/demos/SpatialAudioDemo.kt), iOS [`SpatialAudioDemo.swift`](https://github.com/sceneview/sceneview/blob/main/samples/ios-demo/SceneViewDemo/Views/Demos/SpatialAudioDemo.swift), and the **Spatial Audio** tab of the Web demo.

---
