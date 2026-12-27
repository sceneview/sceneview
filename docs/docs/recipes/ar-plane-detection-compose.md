---
title: "Detect and visualize ARCore planes in Jetpack Compose"
description: "Use ARSceneView in SceneView {{ sceneview_version }} to detect horizontal or vertical ARCore planes, show their surface markings, or draw your own PlaneNode markers."
---

# Detect and visualize ARCore planes in Jetpack Compose

## Answer

Add `implementation("io.github.sceneview:arsceneview:{{ sceneview_version }}")` and use `ARSceneView`.
Set `planeFindingMode` to choose which surfaces ARCore tracks and `planeRenderer` to show or hide them.
In SceneView 4.x, `ARSceneView` replaces the 2.x `ARScene` composable.

## Show detected surfaces

<div class="sv-split">
<figure class="sv-shot-box">
<img src="/docs/assets/images/recipes/ar-planes-room.webp" width="800" height="640" loading="lazy" decoding="async" alt="ARCore room scan showing floor plane dots and dashed wall contours">
<figcaption class="sv-shot-cap"><code>HORIZONTAL_AND_VERTICAL</code> marks both floor surfaces (dots) and walls (dashed contours).</figcaption>
</figure>
<figure class="sv-shot-box">
<img src="/docs/assets/images/recipes/ar-surfaces-grid.webp" width="800" height="640" loading="lazy" decoding="async" alt="Detected wood floor dot grid with center hit-test ring in AR">
<figcaption class="sv-shot-cap">Default ARCore dot pattern tracking a horizontal wood floor with center hit ring.</figcaption>
</figure>
</div>

```kotlin
package com.example.planes

import androidx.compose.runtime.Composable
import com.google.ar.core.Config
import io.github.sceneview.ar.ARSceneView

@Composable
fun PlaneDetectionScreen(
    mode: Config.PlaneFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL,
    showSurfaces: Boolean = true,
) {
    ARSceneView(planeFindingMode = mode, planeRenderer = showSurfaces)
}
```

!!! tip "Choosing a plane mode"
    - `HORIZONTAL`: floors, tables, and ceilings (dots on upward-facing surfaces, hollow rings on ceilings).
    - `VERTICAL`: walls (blue dashes).
    - `HORIZONTAL_AND_VERTICAL`: both horizontal and vertical surfaces.
    - `planeRenderer = false`: hides the built-in surface marks while plane detection and hit testing continue.
    - `Config.PlaneFindingMode.DISABLED`: stops finding planes.

With no `depthMode` or `sessionConfiguration`, showing marks requests automatic depth
on supported devices, and hiding them leaves it on until the session closes. Set
`planeDepthOcclusion = false` to keep depth off from the start. Implicit depth can add
`DepthPoint` hits but never occludes models.
For cast shadows, add one `ShadowReceiverPlane` per tracked plane independently of
the marks. See [plane marks, depth and shadows](../migration.md#plane-marks-depth-and-shadows-5605).

## Read plane updates and draw a custom marker per plane

!!! note "Updated planes per frame"
    `frame.getUpdatedTrackables(Plane::class.java)` returns only the planes that changed **this frame**. Keep previously tracked planes until ARCore pauses or stops them, or merges them into another plane (`subsumedBy`). For a snapshot of all known planes, use `session.getAllTrackables(Plane::class.java)`. SceneView also offers `rememberDetectedPlanes(session, onAdded, onUpdated, onRemoved)`, a Compose `State<List<Plane>>` that tracks the add, update, and remove diff for you; pass the session from `onSessionCreated`.

`ARSceneView` exposes a visibility switch for its built-in style. To choose your own shape or material, hide that overlay and attach a child to each `PlaneNode`. This example draws a cyan sphere at each plane's center, with larger markers on walls. The node follows the center pose as ARCore refines it.

```kotlin
package com.example.planes

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import com.google.ar.core.Plane
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.ARSceneView

@Composable
fun PlaneMarkersScreen() {
    val planes = remember { mutableStateMapOf<Plane, Plane.Type>() }
    ARSceneView(
        planeRenderer = false,
        onSessionFailure = { planes.clear() },
        onSessionUpdated = { _, frame ->
            for (plane in frame.getUpdatedTrackables(Plane::class.java)) {
                if (plane.trackingState == TrackingState.TRACKING && plane.subsumedBy == null) {
                    planes[plane] = plane.type
                } else {
                    planes.remove(plane)
                }
            }
        },
    ) {
        val cyan = remember(materialLoader) { materialLoader.createColorInstance(Color.Cyan) }
        for ((plane, type) in planes) {
            key(plane) {
                PlaneNode(plane = plane) {
                    val radius = if (type == Plane.Type.VERTICAL) 0.05f else 0.025f
                    SphereNode(radius = radius, materialInstance = cyan)
                }
            }
        }
    }
}
```

For a filled footprint, read `plane.polygon` while processing the frame. Its vertices are local X/Z pairs in meters. Copy them if your mesh builder needs them after the frame. A `PlaneNode` supplies the pose for your geometry.

## Android checklist

- On an ARCore-supported device, install Google Play Services for AR and grant `android.permission.CAMERA` at runtime.
- For an AR-required app, declare the `android.hardware.camera.ar` feature and application metadata `com.google.ar.core` with value `required`. `arsceneview` already declares it `optional`, so add `tools:replace="android:value"` on that `<meta-data>` (with `xmlns:tools` on `<manifest>`), or the manifest merger fails ([AR required setup](../quickstart.md#ar-manifest)). Use `android:required="false"` and metadata value `optional` when the app also works without AR.
- Both examples use built-in geometry and materials. You can run them with an empty app assets folder.

See the [Android quickstart](../quickstart.md), [AR Compose codelab](../codelabs/codelab-ar-compose.md), [tap-to-place recipe](tap-to-place-ar-compose.md) and [Geospatial anchors](arcore-geospatial-compose.md).

## SceneView or raw ARCore?

ARCore produces the plane types, poses, and polygons in both stacks.

| What the app needs | Which API to use |
|---|---|
| Compose AR overlay or 3D markers on planes | `ARSceneView` and `PlaneNode` add Filament to the APK and handle the camera background, frame loop, lifecycle, plane meshes, and glTF/PBR rendering for attached models. |
| Existing OpenGL/Vulkan renderer or geometry-only consumption | Raw ARCore avoids Filament overhead. Drawing planes yourself requires hosting a rendering surface, updating the session each frame, converting each center pose to a model matrix, drawing the polygons over the camera feed, and pausing/resuming the surface and session. |

Reference implementation: [Hello AR Kotlin](https://github.com/google-ar/arcore-android-sdk/tree/main/samples/hello_ar_kotlin).
