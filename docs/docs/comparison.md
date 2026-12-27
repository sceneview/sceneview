---
title: SceneView vs. Unity, model-viewer, Filament, WebView & Sceneform
description: "Compare SceneView against Unity, Google model-viewer, Android WebView, Google Filament directly, raw ARCore, and archived Sceneform — including Compose ergonomics, AR capabilities, library footprint, and team governance."
---

# SceneView vs. the alternatives

SceneView gives Android teams **Jetpack Compose + Google Filament PBR + ARCore** in one native Gradle dependency — without shipping a Unity runtime or embedding a Chromium `WebView`.

<div class="sv-chip-row">
  <span class="sv-chip">Apache-2.0</span>
  <span class="sv-chip">Zero telemetry</span>
  <span class="sv-chip">Direct Filament</span>
  <span class="sv-chip">16 KB ready</span>
</div>

<div class="sv-doc-hero" markdown="1">
<div class="sv-doc-hero__media" markdown="1">

![SheenChair rendered on Android with Filament PBR fabric sheen in dark studio](assets/images/guides/studio-pbr-dark.webp){ .sv-theme-dark width="640" height="512" }
![SheenChair rendered on Android with Filament PBR fabric sheen in light studio](assets/images/guides/studio-pbr-light.webp){ .sv-theme-light width="640" height="512" }

<p class="sv-shot-cap">Native Google Filament PBR rendering (sheen fabric, clearcoat, shadow grounding) inside Compose — no game-engine boot overhead or WebView process.</p>

<div class="sv-action-row">
  <a class="md-button md-button--primary" href="#feature-matrix">Feature matrix</a>
  <a class="md-button" href="#convincing-your-team-production-proof-zero-lock-in">Team proof</a>
</div>

</div>
<div class="sv-doc-hero__panel" markdown="1">

<div class="sv-stat-card" markdown="1">
<span class="sv-stat-card__kicker">vs. Unity as a Library</span>
<p class="sv-stat-card__title">Skip 90 MB unloaded RAM overhead</p>
<p>Unity reports 90 MB runtime RAM overhead on Android while unloaded, 1 runtime instance, and full-screen-only hosting. SceneView runs inside Compose screens as a Gradle dependency.</p>
</div>

<div class="sv-stat-card" markdown="1">
<span class="sv-stat-card__kicker">vs. model-viewer &amp; WebView</span>
<p class="sv-stat-card__title">Native in-app AR without Chrome/Scene Viewer</p>
<p>Android <code>WebView</code> has no WebXR for AR, and Google's Scene Viewer intent <a href="../web-ar-android/">closes on open since Oct 2026</a>. Keep 3D &amp; AR native.</p>
</div>

<div class="sv-stat-card" markdown="1">
<span class="sv-stat-card__kicker">vs. Raw Filament &amp; ARCore</span>
<p class="sv-stat-card__title">1 composable vs. 700–4,677 upstream sample lines</p>
<p>Skip manual GL surface &amp; frame boilerplate while keeping Filament's <code>Engine</code>, <code>View</code>, and <code>MaterialInstance</code> open.</p>
</div>

</div>
</div>

---

## Which option fits your team?

| If your team needs… | Best choice | Why |
|---|---|---|
| **3D or AR product view inside an Android app** (Compose or `ComposeView`) | **SceneView** | Native Filament PBR, Compose state/gestures, `.glb`/`.3mf`/`.stl` loading, and in-app `AutoPlacementScene` AR. |
| **3D viewer on a marketing website** (Chrome & Safari mobile browsers) | **`<model-viewer>`** | Standard web component on Three.js. Route Android mobile web AR to WebXR (`ar-modes="webxr quick-look"`), not `scene-viewer` ([details](web-ar-android.md)). |
| **Shared 3D engine & game mechanics on Android + iOS** | **Unity (AR Foundation)** | Worth the 90 MB runtime RAM cost and C# toolchain when one gameplay codebase ships across both platforms. |
| **Custom multi-platform C++ render pipeline you already maintain** | **Raw Google Filament** | Direct C++/JNI control over every pass when no Compose layer is wanted ([when to host `ModelViewer` directly](filament-jetpack-compose.md)). |
| **Urgent 16 KB compliance on a legacy Sceneform XML app** | **[Sceneform Maintained](sceneform-replacement.md)** (short-term) | Free drop-in upgrade before Feb 1, 2027, keeping View code as-is before moving screens to SceneView. |

---

## By the numbers (as of December 2026)

Snapshot taken on December 14, 2026.

| Library | Dated measurements |
|---|---|
| **Google Sceneform** | Archived. [Last push July 28, 2020. GitHub reports 564 open issues.](https://api.github.com/repos/google-ar/sceneform-android-sdk) Latest GitHub release [v1.16.0 on March 19, 2020](https://github.com/google-ar/sceneform-android-sdk/releases/tag/v1.16.0). |
| **Google Filament** | [700 lines in `sample-gltf-viewer`’s `MainActivity.kt`](https://github.com/google/filament/blob/e0f90eb519105fa148c750c0f771fce2404043ed/android/samples/sample-gltf-viewer/src/main/java/com/google/android/filament/gltf/MainActivity.kt). |
| **Raw ARCore SDK** | [4,677 lines across 26 Kotlin and Java files in `hello_ar_kotlin`](https://github.com/google-ar/arcore-android-sdk/tree/a56a896df693ff71080fb7e27469cdc0569da613/samples/hello_ar_kotlin), including the sample’s OpenGL ES rendering code. |
| **Unity as a Library** | Unity reports [90 MB of runtime RAM overhead on Android and 110 MB on iOS while unloaded, with a limit of one runtime instance](https://github.com/Unity-Technologies/uaal-example/blob/e185c592300e5b8c79ba1b123767bad210612087/README.md#L18-L25). |
| **Rajawali** | Latest GitHub release [1.2.1970 on February 2, 2021][rajawali-release]. [Last push April 13, 2023. GitHub reports 190 open issues.](https://api.github.com/repos/Rajawali/Rajawali) |
| **SceneView examples** | [12 lines for the README’s 3D viewer](https://github.com/sceneview/sceneview/blob/f189fdb4dd3ecf32f38fec1e75c82b2c2cbd268c/README.md#L10-L21) and [17 lines for the snapshot’s tap-to-place composable](https://github.com/sceneview/sceneview/blob/f189fdb4dd3ecf32f38fec1e75c82b2c2cbd268c/docs/docs/comparison.md#L33-L49). |
| **SceneView 4.79.0 AAR downloads** | [`sceneview`, 4,341,689 bytes][sceneview-aar] and [`arsceneview`, 1,851,561 bytes][arsceneview-aar]. Sizes are Maven Central’s `Content-Length` for each AAR, excluding transitive dependencies. |

Line counts include blank lines and comments within the linked code. Both AARs also pull in Google Filament (`filament-android`, `gltfio-android`, `filament-utils-android`) as transitive dependencies. The upstream counts cover an
activity file and a sample directory, respectively. The SceneView counts cover the displayed
Kotlin snippets and exclude Gradle setup. Open issue counts use GitHub’s repository API, which
includes open pull requests in that field.

[rajawali-release]: https://github.com/Rajawali/Rajawali/releases/tag/1.2.1970
[sceneview-aar]: https://repo.maven.apache.org/maven2/io/github/sceneview/sceneview/4.79.0/sceneview-4.79.0.aar
[arsceneview-aar]: https://repo.maven.apache.org/maven2/io/github/sceneview/arsceneview/4.79.0/arsceneview-4.79.0.aar

---

## Side-by-side: place a 3D product in AR

=== "SceneView"

    ```kotlin
    // build.gradle.kts: implementation("io.github.sceneview:arsceneview:{{ sceneview_version }}")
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
    fun PlaceProductScreen() {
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

    1 Compose file · no XML layout · camera permission + ARCore check + instant floor fallback + drag/rotate/pinch gestures built in · standard `.glb` assets. For upgrading existing `PlacementScene` flows, see the [placement migration guide](migration.md#from-placementscene-to-autoplacementscene).

=== "`<model-viewer>` / WebView"

    ```html
    <!-- Inside a WebView: 3D works via WebGL/Three.js, but Android WebView has NO WebXR -->
    <model-viewer
      src="chair.glb"
      alt="Armchair"
      ar
      ar-modes="webxr quick-look"
      camera-controls>
    </model-viewer>
    ```

    - Runs inside an Android `WebView` renderer process and needs custom URL/asset wiring for local `.glb` bundles.
    - No WebXR inside Android `WebView`; routing to Google Scene Viewer closes immediately on Android ([issue 5210](https://github.com/google/model-viewer/issues/5210), [details](web-ar-android.md)).

=== "Filament (`ModelViewer`)"

    <!-- notest illustrates raw Filament ModelViewer setup without Compose state -->
    ```kotlin
    // Google Filament itself ships Views, not Jetpack Compose.
    // Minimal viewer alone requires 700 lines (sample-gltf-viewer/MainActivity.kt):
    val surfaceView = SurfaceView(context)
    val modelViewer = ModelViewer(surfaceView)
    // Manually load IBL .ktx + glTF buffer, drive Choreographer frame callbacks,
    // connect ARCore Session/Frame on GL thread, and pause/destroy on every lifecycle step.
    ```

    Same underlying Google Filament renderer that SceneView runs — without Compose state, lifecycle wiring, WebP texture decoding, or ARCore anchoring.

=== "Unity as a Library"

    <!-- notest Unity C# bridge outside Android Gradle compilation -->
    ```kotlin
    // Requires exporting Unity project as :unityLibrary + matching NDK/IL2CPP ABIs
    implementation(project(":unityLibrary"))

    class UnityViewerActivity : UnityPlayerActivity() {
        // 3D scene, lighting, and AR Foundation run in C# inside the Unity runtime
    }
    ```

    Separate Unity Editor build pipeline · 90 MB Android unloaded RAM overhead · 1 runtime instance · full-screen rendering only.

=== "Sceneform (archived)"

    ```kotlin
    // XML layout required
    // <fragment android:name="com.google.ar.sceneform.ux.ArFragment" />

    class ModelViewerActivity : AppCompatActivity() {
        private lateinit var arFragment: ArFragment

        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            setContentView(R.layout.activity_model_viewer)
            arFragment = supportFragmentManager
                .findFragmentById(R.id.arFragment) as ArFragment

            arFragment.setOnTapArPlaneListener { hitResult, _, _ ->
                val anchor = hitResult.createAnchor()
                ModelRenderable.builder()
                    .setSource(this, Uri.parse("helmet.sfb"))
                    .build()
                    .thenAccept { renderable ->
                        val anchorNode = AnchorNode(anchor)
                        anchorNode.setParent(arFragment.arSceneView.scene)
                        val modelNode = TransformableNode(
                            arFragment.transformationSystem)
                        modelNode.renderable = renderable
                        modelNode.setParent(anchorNode)
                    }
            }
        }
    }
    ```

    Activity + XML layout · imperative node tree built in callbacks · `.sfb` assets (1.15 and earlier, and 1.17.1; only the open-source 1.16 reads glTF)

=== "Raw ARCore"

    ```kotlin
    // You get a Session, Frame, and Camera. That's it.
    // Bring your own renderer (OpenGL ES or Vulkan).
    // Manage GL surface, shader compilation, mesh uploading,
    // lighting, shadows, and frame timing yourself.
    ```

    **No renderer included:** `hello_ar_kotlin` takes 4,677 lines across 26 files just to render one object over the camera feed.

---

## Feature matrix

<table class="stacked-table">
  <thead>
    <tr>
      <th>Capability</th>
      <th>SceneView</th>
      <th><code>&lt;model-viewer&gt;</code> / WebView</th>
      <th>Direct Filament</th>
      <th>Unity as a Library</th>
      <th>Sceneform</th>
    </tr>
  </thead>
  <tbody>
    <tr>
      <td data-label="Capability">UI integration</td>
      <td data-label="SceneView"><strong>Native Jetpack Compose</strong> (+ <code>ComposeView</code>)</td>
      <td data-label="model-viewer / WebView">HTML inside Chromium <code>WebView</code></td>
      <td data-label="Direct Filament">Imperative <code>AndroidView</code></td>
      <td data-label="Unity">Full-screen C# player Activity</td>
      <td data-label="Sceneform">XML <code>Fragment</code> (Views)</td>
    </tr>
    <tr>
      <td data-label="Capability">In-app Android AR</td>
      <td data-label="SceneView"><strong>ARCore built in</strong> (<code>AutoPlacementScene</code>)</td>
      <td data-label="model-viewer / WebView">No WebXR in WebView; Scene Viewer closes</td>
      <td data-label="Direct Filament">Separate ARCore SDK + DIY camera/pose wiring</td>
      <td data-label="Unity">AR Foundation (Android + iOS)</td>
      <td data-label="Sceneform">2020 ARCore APIs (no Geospatial/Depth API)</td>
    </tr>
    <tr>
      <td data-label="Capability">AAR &amp; native footprint</td>
      <td data-label="SceneView">Snapshot AARs (<code>sceneview</code> 4.34 MB + <code>arsceneview</code> 1.85 MB excl. deps), plus Google Filament just as when used directly</td>
      <td data-label="model-viewer / WebView"><code>WebView</code> runtime process + Three.js bundle</td>
      <td data-label="Direct Filament">Filament AARs (same engine binaries SceneView bundles) + your loader/UI code</td>
      <td data-label="Unity">Exported <code>:unityLibrary</code>; 90 MB Android unloaded RAM (1 instance)</td>
      <td data-label="Sceneform">Archived 1.16 AARs + Filament 1.7 (or 16 KB Sceneform Maintained fork)</td>
    </tr>
    <tr>
      <td data-label="Capability">Rendering engine</td>
      <td data-label="SceneView"><strong>Google Filament</strong> (open <code>Engine</code>/<code>View</code>/<code>MaterialInstance</code>)</td>
      <td data-label="model-viewer / WebView">Three.js / WebGL</td>
      <td data-label="Direct Filament"><strong>Google Filament</strong> (raw C++/JNI)</td>
      <td data-label="Unity">Unity URP / HDRP</td>
      <td data-label="Sceneform">Filament 1.7 (frozen 2020)</td>
    </tr>
    <tr>
      <td data-label="Capability">Formats supported</td>
      <td data-label="SceneView"><strong>glTF, GLB, STL, 3MF, OBJ, PLY, Splats</strong></td>
      <td data-label="model-viewer / WebView">glTF, GLB (+ USDZ iOS Quick Look)</td>
      <td data-label="Direct Filament">glTF, GLB (<code>gltfio</code>)</td>
      <td data-label="Unity">AssetBundles, FBX, glTF plugins</td>
      <td data-label="Sceneform">glTF in 1.16 (open source); .sfb in 1.15 and 1.17.1</td>
    </tr>
    <tr>
      <td data-label="Capability">Effects &amp; Compose UI in 3D</td>
      <td data-label="SceneView"><strong>Bloom, DOF, SSAO, dynamic sky, Compose <code>ViewNode</code></strong></td>
      <td data-label="model-viewer / WebView">PBR + IBL lighting, HTML hotspots</td>
      <td data-label="Direct Filament">Full Filament post-processing (manual Compose bridge)</td>
      <td data-label="Unity">Full Unity post-processing stack</td>
      <td data-label="Sceneform">Filament 1.7 PBR, shadows, <code>.mat</code> materials, <code>ViewRenderable</code>; no Bloom/DOF/SSAO or Compose</td>
    </tr>
    <tr>
      <td data-label="Capability">Maintenance &amp; license</td>
      <td data-label="SceneView"><strong>Active · Apache-2.0 · 16 KB ready</strong></td>
      <td data-label="model-viewer / WebView">Apache-2.0 (Google)</td>
      <td data-label="Direct Filament">Apache-2.0 (Google)</td>
      <td data-label="Unity">Commercial tiers / license terms</td>
      <td data-label="Sceneform">Archived (<a href="../sceneform-replacement/">free 16 KB upgrade</a>)</td>
    </tr>
  </tbody>
</table>

---

## Convincing your team: production proof & zero lock-in

When an architecture lead reviews SceneView alongside Unity or a WebView, four questions decide the PR:

<div class="sv-split" markdown="1">
<div class="sv-card-grid sv-card-grid--1" markdown="1">

<div class="sv-stat-card" markdown="1">
<span class="sv-stat-card__kicker">1 · Already on Google Play</span>
<p class="sv-stat-card__title">Ships in high-scale consumer Android apps</p>
<p>Used in production Google Play apps including Volkswagen, Audi, Porsche, CUPRA, Philips Hue, Medal, IKEA, and Will It Fit. See <a href="/production.html">Production apps</a>.</p>
</div>

<div class="sv-stat-card" markdown="1">
<span class="sv-stat-card__kicker">2 · Apache-2.0 &amp; zero SDK telemetry</span>
<p class="sv-stat-card__title">Safe for proprietary codebases</p>
<p>Commercial and closed-source apps use SceneView without royalties, seat licenses, or background analytics. All Android native libraries pass Google Play's Feb 2027 <a href="/16kb/">16 KB page-size check</a>.</p>
</div>

<div class="sv-stat-card" markdown="1">
<span class="sv-stat-card__kicker">3 · Zero renderer lock-in</span>
<p class="sv-stat-card__title">Escape hatch straight down to Filament</p>
<p>SceneView never hides Filament objects: call <code>rememberEngine()</code>, <code>rememberView(engine)</code>, or mutate any <code>MaterialInstance</code> inside Compose — read <a href="../filament-jetpack-compose/">Filament in Jetpack Compose</a>.</p>
</div>

</div>
<div class="sv-shot-box sv-shot-box--portrait" markdown="1">

![Will It Fit Android production app rendering a 3-seat sofa with live AR dimensions](assets/images/guides/production-will-it-fit.webp){ width="420" height="840" loading="lazy" }

<p class="sv-shot-cap"><em>Will It Fit?</em> on Google Play: Compose sheets, live measurements, and Filament lighting inside ARCore — no Unity player or WebView seam.</p>

</div>
</div>

---

## Common objections

!!! question "Should we just open a `WebView` with `<model-viewer>`?"
    On a **mobile website** in Chrome or Safari, `<model-viewer>` is great. Inside an **Android app**, embedding `<model-viewer>` in a `WebView` runs a separate Chromium renderer process, requires custom URL handling for local `.glb` bundles, has no WebXR for in-app AR, and Google's external Scene Viewer intent closes immediately on Android ([issue 5210](https://github.com/google/model-viewer/issues/5210)). Native SceneView keeps both 3D and AR inside your Compose navigation.

!!! question "We already use Unity for 3D"
    Unity as a Library embeds an exported Unity project in an existing Android app (90 MB runtime RAM overhead while unloaded, 1 runtime instance, full-screen rendering). SceneView integrates as a Gradle dependency that you use inside your existing Compose screens.

!!! question "Why not write directly against Google Filament or ARCore?"
    SceneView runs on Google Filament and ARCore under the hood. Writing directly against Filament's `ModelViewer` (700 lines in `sample-gltf-viewer`) or ARCore's OpenGL sample (4,677 lines in `hello_ar_kotlin`) puts surface lifecycle, glTF loading, camera math, and Compose bridging on your team — with SceneView, you start from one composable and still keep access to `Engine`, `View`, and `MaterialInstance`.

!!! question "Sceneform worked fine for us"
    Google archived Sceneform in 2020. Only its open-source 1.16 release reads glTF: 1.15 and
    earlier read `.sfb`, and 1.17.1 is identical to 1.15. No Compose support.
    No new ARCore features (geospatial, streetscape, depth).
    [Sceneform Maintained](https://github.com/sceneview/sceneform-android) **1.24.1** offers a
    free 16 KB page-size upgrade for both `com.gorisse.thomas.sceneform` and Google's
    `com.google.ar.sceneform` 1.15–1.17.1 (see the
    [upgrade list](https://github.com/sceneview/sceneform-android#upgrade-from-googles-sceneform-comgooglearsceneform-115-to-1171);
    packages keep their names, `.sfb` models convert to `.glb`, and AGP 8.5.1+ and `minSdk` 24
    are required), while keeping the maintenance-only View-based API.
    Test your APK locally with the [16 KB readiness checker](/16kb/), or see the
    [Sceneform replacement guide](sceneform-replacement.md) and [Migration guide](migration.md)
    when you are ready for Jetpack Compose and SceneView.

---

## Migration from Sceneform

| Sceneform | SceneView |
|---|---|
| `ArFragment` | `AutoPlacementScene` places a model at authored size, with a 600 ms estimated-floor fallback. Use `ARSceneView { }` for custom AR |
| `ModelRenderable.builder()` | `rememberModelInstance(modelLoader, path)` |
| `AnchorNode(anchor).setParent(scene)` | `AnchorNode(anchor = a) { ... }` |
| `TransformableNode` | `ModelNode(…, isEditable = true)` |
| `.sfb` model format (1.15 and earlier, 1.17.1) | `.glb` / `.gltf` (standard glTF) |
| `onResume` / `onPause` / `onDestroy` | Automatic (Compose lifecycle) |
| `node.setParent(null); node.destroy()` | Remove from composition |

[:octicons-arrow-right-24: Sceneform replacement guide](sceneform-replacement.md) · [Production apps](/production.html) · [For teams](/teams.html)
