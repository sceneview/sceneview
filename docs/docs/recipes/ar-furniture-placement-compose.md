---
title: "Build an AR furniture placement app on Android with Jetpack Compose"
description: "Place a GLB at real size with SceneView {{ sceneview_version }}, then build a Compose catalog with floor dragging, rotation, contact shadows and individually removable pieces."
---

# Build an AR furniture placement app on Android with Jetpack Compose

## Answer

Use **SceneView**: add `implementation("io.github.sceneview:arsceneview:{{ sceneview_version }}")` and `AutoPlacementScene` places a piece of furniture at its real size, inside your own Compose screen.
A GLB authored in meters appears at real size when you omit `scaleToUnits`.
Use `ARSceneView` for a Compose catalog where users can choose, arrange and remove several pieces in the same room.
Google's Scene Viewer needs no AR code, but it has been [closing as soon as it opens](../web-ar-android.md) since late October 2026.

!!! note "Upgrading from SceneView 2.x?"
    SceneView 4.x renames `ARScene` to `ARSceneView` (and `Scene` to `SceneView`) and declares child nodes inside the composable content block. See the [Migration guide](../migration.md).

## Place a chair at real size

<div class="sv-split">
<figure class="sv-shot-box">
<img src="/docs/assets/images/guides/chair-ar-floor.webp" width="600" height="800" loading="lazy" decoding="async" alt="SheenChair anchored at real-world scale on a tiled indoor floor">
<figcaption class="sv-shot-cap">Catalog-scale placement on a tiled floor using <code>PlacementSize.RealWorld</code>.</figcaption>
</figure>
<figure class="sv-shot-box">
<img src="/docs/assets/images/recipes/ar-furniture-resize.webp" width="520" height="409" loading="lazy" decoding="async" alt="SheenChair in AR showing selection ring and live 96 percent to 132 percent pinch scale indicator">
<figcaption class="sv-shot-cap">Optional drag, twist, and pinch handles with live percentage scaling (<code>allowsScaling = true</code>).</figcaption>
</figure>
</div>

Point the phone toward the floor. Once the chair is loaded and the camera is tracking, `AutoPlacementScene` places it on a usable surface or starts with an estimated floor after 600 ms. `AutoPlacementModel` aligns the bottom of the chair with the surface. Disable resizing to keep the chair at catalog size while users drag or rotate it.

```kotlin
package com.example.furniture

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import io.github.sceneview.ar.AutoPlacementModel
import io.github.sceneview.ar.AutoPlacementScene
import io.github.sceneview.ar.AutoPlacementState
import io.github.sceneview.ar.PlacementSize
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun PlaceChair() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val chair = rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/SheenChair.glb")
    val state = remember { AutoPlacementState().apply { allowsScaling = false } }

    AutoPlacementScene(
        assetReady = chair != null,
        modifier = Modifier.fillMaxSize(),
        state = state,
        engine = engine,
        modelLoader = modelLoader,
    ) { placement ->
        chair?.let { AutoPlacementModel(placement, state, it, size = PlacementSize.RealWorld) }
    }
}
```

### Check the model against the catalog dimensions

!!! tip "Keep real-world scale"
    A 2.1 m sofa should span 2.1 scene units along its long axis. Setting `scaleToUnits = 1f` fits its longest dimension inside a one-meter cube. Leave `scaleToUnits` out and keep parent nodes at unit scale.

- **GLB or glTF.** Export in meters. If a 210 cm sofa measures 210 m after loading, convert centimeters to meters in the authoring tool and re-export. A correctly exported sofa already measures 2.1 m.
- **Unitless meshes.** For an OBJ authored in centimeters, use `rememberModelInstance(modelLoader, "models/sofa.obj", unit = ModelUnit.Centimeters)` with `import io.github.sceneview.core.model.ModelUnit`. The override applies to STL, OBJ and mesh PLY. The loader assumes millimeters for these formats by default, honors a 3MF file's declared unit and always reads glTF in meters.
- **Bounding box.** On the loaded `ModelNode`, `extents` gives the full rest-pose dimensions of its local `boundingBox`. Read `worldSize.x`, `worldSize.y` and `worldSize.z` for width, height and depth in meters including parent scale. For a sofa rotated in the room, `worldBoundingBox` gives the world-axis-aligned box around it. [Real-size product placement](../codelabs/codelab-ar-compose.md#real-size-product-placement)

### Contact shadows

Since 4.83.0, `AutoPlacementScene` draws a soft contact shadow under the chair by default. It captures the
static model's lowest opaque and masked surfaces once, giving the feet dark patches and the raised seat a paler pool.
The fade extends up to 12 cm across the real floor as the chair is resized, with a shorter
fade for small models. For a model whose file holds an animation, a skin or a morph target, or when the footprint cannot be captured, a soft rounded rectangle
grounds the chair. It follows the chair beyond a detected floor's edge if you also set
`allowsOffPolygonFloorDrag = true`.
Only enable that extension for floors. A low table can look like the floor until ARCore sees
the room's floor.

In earlier 4.x versions, that shadow is off unless you set `showsContactShadow = true` on the state,
and `groundShadows`, below, is on.

Pass `groundShadows = true` to add the shadow cast by the room's estimated light. The scene
then keeps one invisible `ShadowReceiverPlane` per tracked plane after placement. That shadow
stops where the detected floor stops.

!!! info "Custom ARSceneView shadows"
    In a plain `ARSceneView`, declare one `ShadowReceiverPlane(plane = plane)` per tracked plane. The marks can stay visible because they receive no shadows. Shadows need a shadow-casting directional light, which `ARSceneView` drives with ARCore's `ENVIRONMENTAL_HDR` light estimation by default.

## Choose, move and remove catalog pieces

Select **Chair** or **Sofa**, then tap a tracked floor or tabletop. The screen owns the picker state and copies the selected product into each new placement. Changing the picker affects the next tap. Each placed piece has its own anchor, model instance and removal button.

```kotlin
package com.example.furniture

import android.view.MotionEvent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.google.ar.core.Anchor
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.HitResult
import com.google.ar.core.Plane
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.arcore.createAnchorOrNull
import io.github.sceneview.ar.arcore.firstByTypeOrNull
import io.github.sceneview.math.Position
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberOnGestureListener

private enum class Product(val asset: String) {
    Chair("models/chair.glb"),
    Sofa("models/sofa.glb"),
}

private data class PlacedPiece(val product: Product, val initialAnchor: Anchor)

private fun Frame.upwardPlaneHit(event: MotionEvent): HitResult? {
    if (camera.trackingState != TrackingState.TRACKING) return null
    return hitTest(event).firstByTypeOrNull(planeTypes = setOf(Plane.Type.HORIZONTAL_UPWARD_FACING))
}

@Composable
fun FurnitureCatalog() {
    var selected by remember { mutableStateOf(Product.Chair) }
    val pieces = remember { mutableStateListOf<PlacedPiece>() }
    // Written on every camera frame: a plain array, not Compose state.
    val latestFrame = remember { arrayOfNulls<Frame>(1) }

    Column(Modifier.fillMaxSize()) {
        Row {
            Product.entries.forEach { product ->
                FilterChip(
                    selected = selected == product,
                    onClick = { selected = product },
                    label = { Text(product.name) },
                )
            }
        }
        LazyRow {
            itemsIndexed(pieces) { index, piece ->
                TextButton(onClick = { pieces.remove(piece) }) {
                    Text("Remove ${piece.product.name} ${index + 1}")
                }
            }
        }

        ARSceneView(
            modifier = Modifier.fillMaxSize(),
            planeFindingMode = Config.PlaneFindingMode.HORIZONTAL,
            onSessionCreated = {
                latestFrame[0] = null
                pieces.clear()
            },
            onSessionUpdated = { _, frame -> latestFrame[0] = frame },
            onSessionPaused = { latestFrame[0] = null },
            onSessionFailure = {
                latestFrame[0] = null
                pieces.clear()
            },
            onGestureListener = rememberOnGestureListener(
                onSingleTapConfirmed = { event, node ->
                    if (node == null) {
                        latestFrame[0]?.upwardPlaneHit(event)?.createAnchorOrNull()?.let { anchor ->
                            pieces.add(PlacedPiece(selected, anchor))
                        }
                    }
                },
            ),
        ) {
            pieces.forEach { piece ->
                key(piece.initialAnchor) {
                    AnchorNode(
                        anchor = piece.initialAnchor,
                        apply = {
                            isEditable = true
                            isScaleEditable = false
                            moveHitTest = { frame, event -> frame.upwardPlaneHit(event) }
                        },
                    ) {
                        rememberModelInstance(modelLoader, piece.product.asset)?.let { instance ->
                            ModelNode(
                                modelInstance = instance,
                                centerOrigin = Position(0f, -1f, 0f),
                                isEditable = true,
                                apply = {
                                    isRotationEditable = true
                                    isScaleEditable = false
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
```

- **Drag with one finger.** The model leaves `isPositionEditable` at its default of `false`, so the drag reaches its editable `AnchorNode`. The anchor's `moveHitTest` accepts only hits inside a tracked upward-facing plane. When the drag ends, the node re-anchors on the last valid plane, or at its world pose if a plane anchor is unavailable.
- **Twist with two fingers.** The model's built-in rotation gesture turns around its local Y axis. On an upward-facing plane, an upright model turns around the room's vertical axis. While you drag, the anchor takes the pose of each plane hit, so its heading can change, and the piece keeps that heading after release because the node re-anchors at its current pose. The model keeps its own twist relative to the anchor.
- **Keep the size fixed.** Both editable nodes set `isScaleEditable = false`. A pinch can otherwise reach an editable parent. `editableScaleRange` limits the range when resizing is enabled.
- **Remove one piece.** Removing its entry takes that keyed `AnchorNode` out of composition and detaches the anchor it currently owns, including a replacement from a drag. The other pieces keep their anchors.

## Android checklist

In a Compose app using the Compose BOM, add SceneView and Material 3 for the catalog controls.

```kotlin
// app/build.gradle.kts
dependencies {
    implementation("io.github.sceneview:arsceneview:{{ sceneview_version }}")
    implementation("androidx.compose.material3:material3")
}
```

- Put `chair.glb` and `sofa.glb` in `app/src/main/assets/models/`. Check their dimensions against the product specifications before testing AR.
- Declare `android.permission.CAMERA` in the manifest and grant it at runtime. Test on an ARCore-supported device with Google Play Services for AR.
- For an optional AR preview, set `android:required="false"` on `android.hardware.camera.ar`, use metadata value `optional`, and keep the catalog available on unsupported devices. [Android AR setup](https://developers.google.com/ar/develop/java/enable-arcore)

!!! warning "Manifest merger for AR-required apps"
    For an AR-required app, declare the `android.hardware.camera.ar` feature and set application metadata `com.google.ar.core` to `required`. Because `arsceneview` already declares it `optional`, add `tools:replace="android:value"` on that `<meta-data>` (with `xmlns:tools` on `<manifest>`), or the manifest merger fails ([AR required setup](../quickstart.md#ar-manifest)).

For project setup, basic hit testing and plane visualization, see the [Android quickstart](../quickstart.md), [tap-to-place recipe](tap-to-place-ar-compose.md) and [plane detection recipe](ar-plane-detection-compose.md).

## Android apps built with SceneView

- **[Will It Fit on Google Play](https://play.google.com/store/apps/details?id=com.gorisse.thomas.willitfit)** shows a simple model of an object at the size you enter, to check whether it fits.
- **[3D AR Viewer on Google Play](https://play.google.com/store/apps/details?id=com.gorisse.thomas.arcamera)** opens GLB, glTF and other 3D files and places them in AR.

## Which approach is easiest?

| What you need | Which approach fits |
|---|---|
| A native Android catalog where people arrange several pieces | **SceneView (Kotlin + Compose).** Keep the picker and removal controls in Compose. ARCore tracks surfaces and anchors, and Filament renders glTF models with physically based materials. [SceneView's tap-to-place recipe](tap-to-place-ar-compose.md) |
| A “View in your room” button for one product | **Scene Viewer intent, once Google fixes it.** Since late October 2026 it closes as soon as it opens ([what fails and what still works](../web-ar-android.md)); until then, use SceneView for this case too. Pass one hosted model URL per launch. Google supplies the viewer and all the AR code. Its interface supports a product preview, with no custom in-scene UI or multi-item arrangement. [Google's Scene Viewer intent parameters](https://developers.google.com/ar/develop/scene-viewer) |
| One editor-authored AR scene for iOS and Android | **Unity + AR Foundation.** Use the Unity Editor with the ARKit and ARCore provider plug-ins. This adds a separate authoring toolchain to an Android project and ships the Unity runtime in the APK. [AR Foundation](https://docs.unity3d.com/Packages/com.unity.xr.arfoundation@6.1/manual/index.html) · [Unity's Android project structure](https://docs.unity3d.com/6000.0/Documentation/Manual/android-gradle-project-structure.html) |
| The same tracking code on phones and Android XR headsets, with your own renderer | **ARCore for Jetpack XR.** On a phone it tracks and draws nothing, in developer preview. [What each library does on a phone](../ar-android-phone-sceneview-or-jetpack-xr.md) |
| Control of the renderer, or an existing renderer to reuse | **Raw ARCore.** ARCore supplies tracking, hit tests and anchors. You write or integrate the renderer that draws the camera background and the furniture at each anchor pose. [Google's Hello AR Kotlin sample](https://github.com/google-ar/arcore-android-sdk/tree/main/samples/hello_ar_kotlin) |
