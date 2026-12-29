---
title: "Tap to place a 3D model with ARCore in Jetpack Compose"
description: "Use ARSceneView and onTap in SceneView {{ sceneview_version }} to hit-test a tap against a detected ARCore plane and display a GLB at the resulting anchor in Jetpack Compose."
---

# Tap to place a 3D model with ARCore in Jetpack Compose

## Answer

Add `implementation("io.github.sceneview:arsceneview:{{ sceneview_version }}")` and use `ARSceneView` with `onTap` (4.88+).
Tap a tracked plane to place a model. Each tap creates a separate anchor. For a single model that appears without a tap, use [`AutoPlacementScene`](ar-tap-to-place.md).
Do not use `arsceneview:2.2.1` or older: it pulls Filament 1.52, and Google Play blocks app updates that ship it from 1 February 2027 (16 KB memory pages).

!!! note "Upgrading from SceneView 2.x?"
    SceneView 4.x renames `ARScene` to `ARSceneView` (and `Scene` to `SceneView`) and declares child nodes inside the composable content block. See the [Migration guide](../migration.md).

## Multi-anchor hit-testing with `ARSceneView`

Keep one anchor and one model instance per placement. Each `ModelNode(path)` uses the scene loader and shares the cached download.
Removing an item makes its `AnchorNode` leave composition and detach the anchor.

```kotlin
package com.example.placement

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import com.google.ar.core.Anchor
import com.google.ar.core.Config
import io.github.sceneview.ar.ARSceneView

@Composable
fun RecommendedFurnitureArScreen() {
    val anchors = remember { mutableStateListOf<Anchor>() }
    ARSceneView(
        planeFindingMode = Config.PlaneFindingMode.HORIZONTAL,
        onSessionFailure = { anchors.clear() },
        onTap = { hit -> hit.createAnchorOrNull()?.let { anchors.add(it) } },
    ) {
        anchors.forEach { anchor ->
            key(anchor) {
                AnchorNode(anchor) {
                    ModelNode("models/model.glb")
                }
            }
        }
    }
}
```

`onTap` runs after a confirmed single tap. A drag, long press, double tap or a touch consumed
by a button places nothing. A visible, touchable node blocks the plane behind it. Hide a model
or its parent with `isVisible = false` to place another object there. On empty space, SceneView
tests the current frame at the original pixel. Only a tracked plane within five meters
and inside its polygon qualifies. Depth points and feature points are skipped. On a miss, loss
of tracking or anchor failure, `hit.createAnchorOrNull()` returns null.

Use `onPlaneTap = { hit, plane -> … }` to receive only valid plane hits. Import
`io.github.sceneview.ar.arcore.createAnchorOrNull` for the ARCore hit. If both callbacks
are enabled, they share one hit test. Create the anchor in just one of them.
Turning on placement after the finger lands takes effect on the next tap.

Detection covers walls too by default, and an object anchored on a wall lies along it: hence
`planeFindingMode`. To accept both and sort them, leave it out and read the plane, with
`import com.google.ar.core.Plane` and a `hint` text of your own:

```diff
-        onTap = { hit -> hit.createAnchorOrNull()?.let { anchors.add(it) } },
+        onTap = { hit ->
+            when (hit.plane?.type) {
+                Plane.Type.HORIZONTAL_UPWARD_FACING -> hit.createAnchorOrNull()?.let { anchors.add(it) }
+                Plane.Type.VERTICAL -> hint = "Tap the floor or a table"
+                else -> if (hit.node == null) hint = "Move the phone until dots appear, then tap them"
+            }
+        },
```

Before 4.88, use `rememberOnGestureListener(onSingleTapConfirmed = …)` with
`placementHit(frame, event.x, event.y, instantPlacement = false)` on a tap beside a node.

## Existing apps using `PlacementScene`

![A white ring lying on a wood floor covered with dots, in an AR camera view](../assets/images/recipes/ar-reticle.webp){ .guide-portrait width=640 height=672 loading=lazy }

The center reticle belongs to the deprecated `PlacementScene`. It hides within 15 cm of
a visible anchor and returns when aimed elsewhere. To let people choose the exact spot,
use the tap handler above. To place one model automatically, follow the
[placement migration guide](../migration.md#from-placementscene-to-autoplacementscene).

## Android project checklist

```kotlin
// app/build.gradle.kts
dependencies {
    implementation("io.github.sceneview:arsceneview:{{ sceneview_version }}")
}
```

- Place your 3D file at `app/src/main/assets/models/model.glb` (or pass a public `https://` GLB URL directly to `ModelNode`).
- Declare `android.permission.CAMERA` and `<uses-feature android:name="android.hardware.camera.ar" />`, and request the camera permission at runtime before mounting the AR composable.
- For an AR-required app, set `<meta-data android:name="com.google.ar.core" android:value="required" tools:replace="android:value" />`. `arsceneview` already declares it `optional`, so without `tools:replace` (and `xmlns:tools` on `<manifest>`) the manifest merger fails. Keep `optional` for AR-optional apps. ([AR required setup](../quickstart.md#ar-manifest))
- For an AR-optional app, also set `android:required="false"` on the camera AR feature and provide a fallback on unsupported devices.

See the [Android quickstart](../quickstart.md), [AR Compose codelab](../codelabs/codelab-ar-compose.md), [plane detection](ar-plane-detection-compose.md) and [Geospatial anchors](arcore-geospatial-compose.md).

## SceneView or raw ARCore?

| What the app needs | Which API to use |
|---|---|
| Compose AR screen with glTF/PBR rendering | `ARSceneView` owns the camera background, frame loop, hit tests, session lifecycle, anchor node poses, and Filament glTF PBR rendering. SceneView adds Filament to the APK. |
| Existing OpenGL or Vulkan renderer | Raw ARCore lets you reuse your own rendering surface, glTF loader, and PBR renderer. Starting from scratch means hosting a `GLSurfaceView` or `SurfaceView`, drawing the camera background, updating the session each frame, converting the anchor pose to a model matrix, and handling pause and resume. |

Reference implementation: [Google's Hello AR Kotlin sample](https://github.com/google-ar/arcore-android-sdk/tree/main/samples/hello_ar_kotlin).
