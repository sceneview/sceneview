---
title: Sceneform replacement — move from Sceneform to SceneView
description: "Google archived Sceneform in 2020. Migrate screen by screen without rewriting your Views using ComposeView, convert .sfb models to .glb, map every Sceneform class, or apply the free 16 KB Sceneform Maintained fix first."
---

# Sceneform replacement: SceneView

**Google archived Sceneform in 2020 and ships no replacement renderer for ARCore.** SceneView keeps ARCore + [Google Filament](https://github.com/google/filament) behind Jetpack Compose and `.glb` models, and runs inside any XML `Fragment` via `ComposeView` so you migrate screen by screen without rewriting your app.

<div class="sv-doc-hero" markdown="1">
<div class="sv-doc-hero__media sv-shot-box--portrait" markdown="1">

![Armchair placed on a tiled floor in Android AR with SceneView](assets/images/guides/chair-ar-floor.webp){ width="600" height="820" }

<p class="sv-shot-cap">On Android with <code>AutoPlacementScene</code>: plane search, real size, shadow, and gestures.</p>

<div class="sv-action-row">
  <a class="md-button md-button--primary" href="#still-on-android-views">Use ComposeView</a>
  <a class="md-button" href="/16kb/">Check 16 KB</a>
</div>

</div>
<div class="sv-doc-hero__panel" markdown="1">

<div class="sv-stat-card" markdown="1">
<span class="sv-stat-card__kicker">Option A · Keep Views for now</span>
<p class="sv-stat-card__title">Free 16 KB Sceneform Maintained update</p>
<p>Pass Play Store's Feb 1, 2027 16 KB rule without rewriting screens. <a href="#safe-16kb-bridge">2-line upgrade</a>.</p>
</div>

<div class="sv-stat-card" markdown="1">
<span class="sv-stat-card__kicker">Option B · Zero-rewrite AR migration</span>
<p class="sv-stat-card__title">Mount <code>AutoPlacementScene</code> in <code>ComposeView</code></p>
<p>Swap only <code>ArFragment</code> in one XML layout while keeping Views and navigation.</p>
</div>

<p class="sv-offer-line">Maintainer-led option: <a href="https://opencollective.com/sceneview/contribute/migration-audit-2-x-to-4-x-108798">$500 diagnostic</a> (10 business days · <a href="/migration-diagnostic-sample.html">sample</a>) &amp; <a href="https://opencollective.com/sceneview/contribute/migration-pr-after-the-diagnostic-108802">$1,900 migration PR</a> · <a href="/teams.html">For teams</a>.</p>

</div>
</div>

SceneView is open source (Apache 2.0) and [ships in apps on Google Play](/production.html) such as the Volkswagen, Audi, Porsche and CUPRA apps, Philips Hue, Medal and IKEA. [Sceneform Maintained](https://github.com/sceneview/sceneform-android) is SceneView's predecessor.

---

## Safe migration order (nothing breaks mid-PR)

Follow these four steps sequentially on one screen before touching a second:

1. **Audit your current APK or AAB for 16 KB readiness** with the local zero-upload [16 KB readiness checker](/16kb/) so you know which native `.so` libraries need updates.
2. **Convert legacy `.sfb` binaries to standard `.glb`** — export from your source CAD/Blender assets or run `tools/sfb2glb.py` ([Sceneform Maintained](https://github.com/sceneview/sceneform-android)) and drop files into `app/src/main/assets/models/chair.glb`. Check every model locally in the [browser viewer](/view.html).
3. **Add `arsceneview` in Gradle** — keeps Kotlin, AGP, and existing app dependencies isolated while pulling modern Filament PBR and ARCore.
4. **Replace `ArFragment` one screen at a time** — host `AutoPlacementScene` inside `ComposeView` in your existing XML layout (`#still-on-android-views`), leaving adjacent View buttons and ViewModels untouched.

## Dependency

```kotlin
// app/build.gradle.kts
dependencies {
    implementation("io.github.sceneview:arsceneview:{{ sceneview_version }}")   // AR (includes the 3D module)
    // implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")  // 3D only, no camera
}
```

Use `compileSdk = 37`, `minSdk` 24 or higher and Kotlin 2.3+. Target JVM 21 for Filament's inline math.
From 4.80.0, JVM 11 also works without those calls.
The [quickstart requirements](quickstart.md#requirements) give the full Gradle block.

---

## Side-by-side: replace `ArFragment` without rewriting your app

Compare hosting SceneView AR inside an existing XML layout via `ComposeView` against full Jetpack Compose and your current Sceneform code.

=== "Existing XML / Fragment (`ComposeView` AR)" { #still-on-android-views }

    Replace **only** `<fragment android:name="com.google.ar.sceneform.ux.ArFragment" />` in your existing XML layout — keep every surrounding toolbar, ViewModel, and Fragment intact:

    ```xml
    <!-- res/layout/fragment_ar.xml -->
    <androidx.compose.ui.platform.ComposeView
        android:id="@+id/ar_canvas"
        android:layout_width="match_parent"
        android:layout_height="match_parent" />
    ```

    Bind `ComposeView` (`findViewById(R.id.ar_canvas)`) in your existing `Fragment` or `Activity`:

    ```kotlin
    import androidx.compose.foundation.layout.fillMaxSize
    import androidx.compose.runtime.Composable
    import androidx.compose.ui.Modifier
    import androidx.compose.ui.platform.ComposeView
    import io.github.sceneview.ar.AutoPlacementModel
    import io.github.sceneview.ar.AutoPlacementScene
    import io.github.sceneview.ar.PlacementSize
    import io.github.sceneview.ar.rememberAutoPlacementState
    import io.github.sceneview.rememberEngine
    import io.github.sceneview.rememberModelInstance
    import io.github.sceneview.rememberModelLoader

    fun bindArPlacement(arCanvas: ComposeView) {
        arCanvas.setContent { LegacyFragmentArContent() }
    }

    @Composable
    fun LegacyFragmentArContent() {
        val engine = rememberEngine()
        val modelLoader = rememberModelLoader(engine)
        val instance = rememberModelInstance(modelLoader, "models/chair.glb")
        val state = rememberAutoPlacementState()

        AutoPlacementScene(
            assetReady = instance != null,
            modifier = Modifier.fillMaxSize(),
            state = state,
            engine = engine,
            modelLoader = modelLoader,
        ) { placement ->
            instance?.let { AutoPlacementModel(placement, state, it, size = PlacementSize.RealWorld) }
        }
    }
    ```

=== "Full Jetpack Compose (`AutoPlacementScene`)" { #minimal-ar-model-placement-screen }

    When your screen is already Compose, call `ARPlacementScreen()` directly:

    ```kotlin
    import androidx.compose.foundation.layout.fillMaxSize
    import androidx.compose.runtime.Composable
    import androidx.compose.ui.Modifier
    import io.github.sceneview.ar.AutoPlacementModel
    import io.github.sceneview.ar.AutoPlacementScene
    import io.github.sceneview.ar.PlacementSize
    import io.github.sceneview.ar.rememberAutoPlacementState
    import io.github.sceneview.rememberEngine
    import io.github.sceneview.rememberModelInstance
    import io.github.sceneview.rememberModelLoader

    @Composable
    fun ARPlacementScreen() {
        val engine = rememberEngine()
        val modelLoader = rememberModelLoader(engine)
        val instance = rememberModelInstance(modelLoader, "models/chair.glb")
        val state = rememberAutoPlacementState()

        AutoPlacementScene(
            assetReady = instance != null,
            modifier = Modifier.fillMaxSize(),
            state = state,
            engine = engine,
            modelLoader = modelLoader,
        ) { placement ->
            instance?.let { AutoPlacementModel(placement, state, it, size = PlacementSize.RealWorld) }
        }
    }
    ```

=== "Legacy Sceneform (`ArFragment` before)"

    <!-- notest legacy Google Sceneform reference replaced by AutoPlacementScene -->
    ```kotlin
    // Old Activity + <fragment android:name="com.google.ar.sceneform.ux.ArFragment" />
    arFragment.setOnTapArPlaneListener { hitResult, _, _ ->
        val anchor = hitResult.createAnchor()
        ModelRenderable.builder()
            .setSource(context, Uri.parse("chair.sfb"))
            .build()
            .thenAccept { renderable ->
                val anchorNode = AnchorNode(anchor)
                anchorNode.setParent(arFragment.arSceneView.scene)
                val node = TransformableNode(arFragment.transformationSystem)
                node.renderable = renderable
                node.setParent(anchorNode)
                node.select()
            }
    }
    ```

    Requires manual `onResume`/`onPause`/`onDestroy` lifecycle plumbing, XML fragment management, and `.sfb` conversion.

### Placement behavior, fallback timing, and `CAMERA` permission

Put `models/chair.glb` in `src/main/assets/`. `AutoPlacementScene` places the chair
automatically at its authored size. Gestures work anywhere on screen.
On detected planes, drags stay inside the plane polygons by default. If your app knows
the object is on the floor, set `state.allowsOffPolygonFloorDrag = true` to let it slide
past the edges at the same height, up to 5 m from the camera. A soft contact shadow follows it.

After 600 ms of tracked search without a usable surface, the scene tries ARCore Instant
Placement on an estimated floor. The model can ease onto a plane or a refined world anchor.
After five seconds of eligible tracking time without a match, it keeps its estimated height.
Set `state.estimatedFallbackMillis = null` to wait for a detected surface. Call
`state.recenter()` to queue a move in front of the camera on a tracked or estimated floor.

`arsceneview` already declares the `CAMERA` permission and ARCore as optional; the
[AR manifest](quickstart.md#ar-manifest) section shows what an AR Required app adds.

---

## Urgent: free 16 KB compliance upgrade (Feb 1, 2027) { #safe-16kb-bridge }

!!! warning "Google Play 16 KB deadline — February 1, 2027 (both Sceneform upgrades are free)"
    From **February 1, 2027**, Google Play blocks updates of apps targeting Android 15+ that do not
    support 16 KB memory pages ([Android guide](https://developer.android.com/guide/practices/page-sizes)).
    **Still on Sceneform? Both upgrades are free.** On `com.gorisse.thomas.sceneform`, change the version to **1.24.1**.
    On Google's `com.google.ar.sceneform` (1.15–1.17.1), use **1.24.1** and follow the [upgrade list](https://github.com/sceneview/sceneform-android#upgrade-from-googles-sceneform-comgooglearsceneform-115-to-1171):
    the packages keep their names, `.sfb` models must be converted to `.glb` (`tools/sfb2glb.py`), and `minSdk` 24 is required.
    In both cases, use Android Gradle Plugin 8.5.1 or newer, and check your other native libraries locally with the free [Android 16 KB readiness checker](/16kb/) (zero upload).
    Move to **SceneView 4.x** above when you want Jetpack Compose, modern Filament PBR, and active AR features.

---

## Sceneform → SceneView mapping

<table class="stacked-table">
  <thead>
    <tr>
      <th>Sceneform</th>
      <th>SceneView</th>
    </tr>
  </thead>
  <tbody>
    <tr>
      <td data-label="Sceneform"><code>ArFragment</code> / <code>ArSceneView</code></td>
      <td data-label="SceneView"><code>AutoPlacementScene</code> for model placement, or <code>ARSceneView { }</code> for custom AR</td>
    </tr>
    <tr>
      <td data-label="Sceneform"><code>SceneView</code> (non-AR)</td>
      <td data-label="SceneView"><code>SceneView { }</code> composable (mount via <code>ComposeView</code> in XML)</td>
    </tr>
    <tr>
      <td data-label="Sceneform"><code>ModelRenderable.builder().setSource(…).build()</code></td>
      <td data-label="SceneView"><code>rememberModelInstance(modelLoader, "models/x.glb")</code> — <code>null</code> while loading (or <code>rememberModelLoadState</code> for UI states)</td>
    </tr>
    <tr>
      <td data-label="Sceneform"><code>ViewRenderable</code> (Android UI card in 3D/AR)</td>
      <td data-label="SceneView"><code>ViewNode(windowManager = rememberViewNodeManager())</code> with <code>viewNodeWindowManager</code> (<a href="../nodes/#viewnode">Nodes reference</a>), or flat Compose overlay</td>
    </tr>
    <tr>
      <td data-label="Sceneform"><code>.sfb</code> / <code>.sfa</code> assets</td>
      <td data-label="SceneView">Standard glTF: <code>.glb</code> or <code>.gltf</code></td>
    </tr>
    <tr>
      <td data-label="Sceneform"><code>AnchorNode(anchor).setParent(scene)</code></td>
      <td data-label="SceneView"><code>AnchorNode(anchor = anchor) { … }</code> inside the scene block</td>
    </tr>
    <tr>
      <td data-label="Sceneform"><code>TransformableNode</code></td>
      <td data-label="SceneView"><code>ModelNode(…, isEditable = true)</code> enables pinch and twist. For plane drag, set <code>apply = { isEditable = true }</code> on its <code>AnchorNode</code></td>
    </tr>
    <tr>
      <td data-label="Sceneform"><code>setOnTapArPlaneListener</code></td>
      <td data-label="SceneView"><code>AutoPlacementScene</code> places automatically; for custom taps use <code>ARSceneView(onGestureListener = rememberOnGestureListener(onSingleTapConfirmed = …))</code> with <code>frame.hitTest(event)</code></td>
    </tr>
    <tr>
      <td data-label="Sceneform"><code>node.setParent(null)</code> / <code>destroy()</code></td>
      <td data-label="SceneView">Remove the composable node from composition (<code>if</code> / list item)</td>
    </tr>
    <tr>
      <td data-label="Sceneform"><code>onResume</code> / <code>onPause</code> / <code>onDestroy</code></td>
      <td data-label="SceneView">Automatic — Compose lifecycle handles session &amp; Filament cleanup</td>
    </tr>
  </tbody>
</table>

---

## Code written for SceneView 2.x

SceneView 2.x had a different Compose API. 2.x code may still compile, with deprecation warnings, but always write the 4.x form:

| SceneView 2.x | SceneView 4.x |
|---|---|
| `Scene(childNodes = …)` | `SceneView { … }` — nodes are composables in the block |
| `ARScene(childNodes = …)` | `ARSceneView { … }` |
| `rememberNodes { add(ModelNode(…)) }` | declare `ModelNode(…)` inside the block |
| `ModelNode(modelInstance = modelLoader.createModelInstance(…))` | `rememberModelInstance(modelLoader, path)?.let { ModelNode(modelInstance = it) }` |

[Upgrading from 2.3.x](upgrading-from-2-3.md) walks through every change.

---

## Also on the web & see also

SceneView Web renders the same `.glb` model in the browser with Filament.js (no WebXR yet: the published package and the web demo have no AR or VR mode): [Web quickstart](quickstart-web.md). The SwiftUI package for Apple platforms is [end of life](end-of-life.md).

- [Android quickstart](quickstart.md) — show a 3D or AR chair in Compose or XML Views
- [SceneView or ARCore for Jetpack XR](ar-android-phone-sceneview-or-jetpack-xr.md) — what each Google XR library does on a phone
- [SceneView vs. the alternatives](comparison.md) — Unity, `<model-viewer>`, Filament, WebView & Sceneform
- [Choosing a 3D and AR library](3d-ar-library.md) — the short answer per platform
