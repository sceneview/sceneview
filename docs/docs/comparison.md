---
title: SceneView vs. Sceneform, Filament, ARCore, Unity, and Rajawali
description: "Compare Android 3D and AR options by repository activity, sample size, runtime memory, and library download size."
---

# SceneView vs. the alternatives

SceneView provides a Jetpack Compose API for Android. It uses Filament for
rendering and ARCore for tracking.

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
| **SceneView examples** | [12 lines for the README’s 3D viewer](https://github.com/sceneview/sceneview/blob/f189fdb4dd3ecf32f38fec1e75c82b2c2cbd268c/README.md#L10-L21) and [17 lines for the tap-to-place composable shown below](https://github.com/sceneview/sceneview/blob/f189fdb4dd3ecf32f38fec1e75c82b2c2cbd268c/docs/docs/comparison.md#L33-L49). |
| **SceneView 4.79.0 AAR downloads** | [`sceneview`, 4,341,689 bytes][sceneview-aar] and [`arsceneview`, 1,851,561 bytes][arsceneview-aar]. Sizes are Maven Central’s `Content-Length` for each AAR, excluding transitive dependencies. |

Line counts include blank lines and comments within the linked code. The upstream counts cover an
activity file and a sample directory, respectively. The SceneView counts cover the displayed
Kotlin snippets and exclude Gradle setup. Open issue counts use GitHub’s repository API, which
includes open pull requests in that field.

[rajawali-release]: https://github.com/Rajawali/Rajawali/releases/tag/1.2.1970
[sceneview-aar]: https://repo.maven.apache.org/maven2/io/github/sceneview/sceneview/4.79.0/sceneview-4.79.0.aar
[arsceneview-aar]: https://repo.maven.apache.org/maven2/io/github/sceneview/arsceneview/4.79.0/arsceneview-4.79.0.aar

---

## Side-by-side: tap to place a model in AR

=== "SceneView"

    This tap-to-place example uses the legacy `PlacementScene`. For automatic placement,
    see the [placement migration guide](migration.md#from-placementscene-to-autoplacementscene).

    ```kotlin
    // build.gradle
    implementation("io.github.sceneview:arsceneview:{{ sceneview_version }}")

    // One composable
    @Suppress("DEPRECATION")
    @Composable
    fun TapToPlaceScreen() {
        val engine = rememberEngine()
        val modelLoader = rememberModelLoader(engine)
        PlacementScene(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            modelLoader = modelLoader,
            onPlaced = { anchor ->
                AnchorNode(anchor = anchor) {
                    rememberModelInstance(modelLoader, "models/helmet.glb")?.let {
                        ModelNode(modelInstance = it, scaleToUnits = 0.3f)
                    }
                }
            },
        )
    }
    ```

    1 file · no XML layout · the screen asks for the camera permission and checks that ARCore is installed · standard `.glb` models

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

    **No renderer included:** GL surface, shaders, mesh upload and lighting are yours to write

=== "Unity"

    ```kotlin
    // Unity export as Android library
    implementation(project(":unityLibrary"))

    class UnityViewerActivity : UnityPlayerActivity() {
        // All logic in C# inside Unity
    }
    ```

    Unity runtime embedded in the app · No Compose integration · Separate build pipeline

---

## Feature matrix

| Feature | SceneView | Sceneform | Raw ARCore | Unity |
|---|---|---|---|---|
| Jetpack Compose | **Native** | No | No | No |
| Declarative nodes | **Yes** | No (imperative) | No API | No (C#) |
| Auto lifecycle | **Yes** | Manual | Manual | Unity-managed |
| PBR rendering | **Filament** | Filament 1.7 (2020) | DIY | Unity renderer |
| glTF/GLB | **Yes** | glTF in 1.16 (open source); .sfb in 1.15 and 1.17.1 | DIY | Yes |
| Physics | **Built-in** | No | No | Built-in |
| Post-processing | **Bloom, DOF, SSAO** | No | DIY | Yes |
| Dynamic sky | **Yes** | No | No | Yes (HDRP) |
| AR planes | **Yes** | Yes | Yes | Yes |
| AR image tracking | **Yes** | Yes | Yes | Yes |
| AR face tracking | **Yes** | Yes | Yes | Yes |
| Cloud anchors | **Yes** | Yes | Yes | Yes |
| Geospatial API | **Yes** | No | Yes | Yes |
| ViewNode (Compose in 3D) | **Yes** | No | No | No |
| AI tooling (MCP) | **Yes** | No | No | No |
| Active maintenance | **Yes** | Archived | Google | Yes |

---

## Common objections

!!! question "We already use Unity for 3D"
    Unity as a Library embeds an exported Unity project in an existing Android app. SceneView
    integrates as a Gradle dependency that you use inside your existing Compose screens.

!!! question "Can't we just use ARCore directly?"
    ARCore provides tracking data such as planes, anchors, and poses. Its Android sample
    uses an OpenGL ES renderer. SceneView integrates ARCore tracking with Filament rendering
    in Compose composables.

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
    when you are ready for Jetpack Compose and SceneView 4.x.

!!! question "Is it production-ready?"
    Yes. SceneView is built on Filament (Google's production rendering engine) and ARCore
    (Google's production AR platform). Used in production apps on Google Play. The API is
    stable and versioned with migration guides for breaking changes.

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

[:octicons-arrow-right-24: Sceneform replacement guide](sceneform-replacement.md) · [Full migration guide](migration.md)
