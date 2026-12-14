---
title: SceneView vs. Unity, Sceneform, Raw ARCore
description: "Side-by-side comparison of SceneView with Google Sceneform, the raw ARCore SDK and Unity for 3D and AR on Android: code, lifecycle and feature parity."
---

# SceneView vs. the alternatives

An honest comparison for developers evaluating 3D and AR options.

---

## The landscape

| Library | Approach | Status |
|---|---|---|
| **SceneView** | Jetpack Compose composables, Filament + ARCore | Active, releases without a fixed schedule |
| **Google Sceneform** | View-based, Filament renderer, ARCore | Abandoned (archived 2020) |
| **Raw ARCore SDK** | Low-level session/frame API, bring your own renderer | Active but no UI layer |
| **Unity** | Full game engine embedded via `UnityPlayerActivity` | Active, heavy |
| **Rajawali** | OpenGL ES wrapper, imperative scene graph | Inactive (last commit January 2023) |

---

## Side-by-side: tap to place a model in AR

=== "SceneView"

    This tap-to-place example uses the legacy `PlacementScene`. For automatic placement,
    see the [placement migration guide](migration.md#sceneview-479x-to-4800-android-from-placementscene-to-autoplacementscene).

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
| Active maintenance | **Yes** | Abandoned | Google | Yes |

---

## Common objections

!!! question "We already use Unity for 3D"
    Unity is right for 3D-first games. But for adding 3D to an existing Compose app — a product
    viewer, an AR feature, data visualization — Unity's embedded runtime, separate C# pipeline,
    and no Compose integration make it overkill. SceneView is a Gradle dependency and works
    inside your existing Compose screens.

!!! question "Can't we just use ARCore directly?"
    ARCore gives you tracking data (planes, anchors, poses) but no rendering. You'd need your
    own OpenGL/Vulkan renderer — months of work for a team with graphics expertise. SceneView
    gives you ARCore + Filament rendering, wrapped in Compose composables.

!!! question "Sceneform worked fine for us"
    Google archived Sceneform in 2020. Only its open-source 1.16 release reads glTF: 1.15 and
    earlier read `.sfb`, and 1.17.1 is identical to 1.15. No Compose support.
    No new ARCore features (geospatial, streetscape, depth).
    [Sceneform Maintained](https://github.com/sceneview/sceneform-android) supports 16 KB page
    sizes since its November 2026 release, but it keeps the View-based API.
    See the [Migration guide](migration.md) for a step-by-step walkthrough.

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
