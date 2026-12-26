---
title: "Codelab: AR with Jetpack Compose"
description: "Build an ARCore app with SceneView and Jetpack Compose: plane detection, an anchored model, depth occlusion and a status overlay."
---

# Codelab: AR with Jetpack Compose

**Time:** ~20 minutes

**Prerequisites:** Complete the [3D codelab](codelab-3d-compose.md) first, or have basic SceneView knowledge.

**What you'll build:** An AR scene that detects horizontal planes and places a 3D model anchored to the physical world.

---

## Step 1 — Setup

### Add the AR dependency

```kotlin
dependencies {
    implementation("io.github.sceneview:arsceneview:{{ sceneview_version }}")
}
```

### AndroidManifest permissions

`arsceneview` already declares the `CAMERA` permission and marks ARCore as optional. An app
that also works without AR only declares the camera features as optional:
`<uses-feature android:name="android.hardware.camera.ar" android:required="false" />` and
`<uses-feature android:name="android.hardware.camera" android:required="false" />`.
This codelab builds an AR Required app: it overrides the library's value with
`tools:replace`, without which the manifest merger fails.

```xml
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:tools="http://schemas.android.com/tools">

    <uses-feature android:name="android.hardware.camera.ar" android:required="true" />

    <application>
        <meta-data
            android:name="com.google.ar.core"
            android:value="required"
            tools:replace="android:value" />
    </application>
</manifest>
```

### Runtime camera permission

Request the camera permission before showing the AR scene. The platform API is enough, no
extra library: `activity-compose` (already pulled in by Compose) provides the launcher.

```kotlin
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

@Composable
fun CameraPermissionGate(content: @Composable () -> Unit) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted = it }

    LaunchedEffect(Unit) {
        if (!granted) launcher.launch(Manifest.permission.CAMERA)
    }

    if (granted) content()
}
```

Call it as `CameraPermissionGate { ARViewerScreen() }`.

---

## Step 2 — The key idea

AR state in SceneView is just Compose state.

You don't manage the AR session lifecycle. You don't add/remove nodes imperatively. You update a `mutableStateOf<Anchor?>` and let Compose react.

```kotlin
var anchor by remember { mutableStateOf<Anchor?>(null) }
// anchor is null → no node in the scene
// anchor is non-null → AnchorNode is in the scene
```

When `anchor` becomes non-null, `AnchorNode` enters the composition. When it's cleared, `AnchorNode` leaves and is destroyed. Same Compose rules you already know.

---

## Step 3 — The empty ARSceneView

```kotlin
@Composable
fun ARViewerScreen() {
    ARSceneView(modifier = Modifier.fillMaxSize())
}
```

Run on a physical device. You'll see the camera feed — that's `ARCameraStream` rendering the device camera as the scene background, enabled by default.

Walk around slowly so ARCore can initialize.

---

## Step 4 — Plane detection

Enable plane rendering and react to detected planes:

```kotlin
var anchor by remember { mutableStateOf<Anchor?>(null) }

ARSceneView(
    modifier = Modifier.fillMaxSize(),
    planeRenderer = true,    // enabled by default; draws surface dots/marks on detected planes
    onSessionUpdated = { _, frame ->
        // Create an anchor on the first detected horizontal plane
        if (anchor == null) {
            anchor = frame.getUpdatedPlanes()
                .firstOrNull { it.type == Plane.Type.HORIZONTAL_UPWARD_FACING }
                ?.let { it.createAnchorOrNull(it.centerPose) }
        }
    }
)
```

Run the app. Point the camera at a flat surface (floor, table). Plane markers appear when ARCore detects the plane (`planeRenderer` is `true` by default).

`anchor` is still null — we haven't put anything in the scene yet.

---

## Step 5 — Place a model

Add the AR content block with a model on the anchor:

```kotlin
val engine = rememberEngine()
val modelLoader = rememberModelLoader(engine)

val modelInstance = rememberModelInstance(modelLoader, "models/toy_car.glb")

var anchor by remember { mutableStateOf<Anchor?>(null) }

ARSceneView(
    modifier = Modifier.fillMaxSize(),
    engine = engine,
    modelLoader = modelLoader,
    cameraNode = rememberARCameraNode(engine),
    planeRenderer = true,
    onSessionUpdated = { _, frame ->
        if (anchor == null) {
            anchor = frame.getUpdatedPlanes()
                .firstOrNull { it.type == Plane.Type.HORIZONTAL_UPWARD_FACING }
                ?.let { it.createAnchorOrNull(it.centerPose) }
        }
    }
) {
    anchor?.let { a ->
        AnchorNode(anchor = a) {
            modelInstance?.let { instance ->
                ModelNode(
                    modelInstance = instance,
                    scaleToUnits = 0.3f   // 30cm cube
                )
            }
        }
    }
}
```

Run on device. When a horizontal plane is detected, the model appears on it — physically placed in your room.

### Real-size product placement

For products authored in meters, preserve their dimensions: omit `scaleToUnits`
and set `centerOrigin = Position(0f, -1f, 0f)` on `ModelNode` to ground the bottom
of the model at the anchor. Verify the source model's units before placing it.
The 30 cm model above is an inspection example rather than a real-size product.
To place several products at their catalog dimensions, rotate them on the floor and remove them individually, see [AR furniture placement in Compose](../recipes/ar-furniture-placement-compose.md).

---

## Step 6 — Configure the AR session

Enable depth occlusion and configure the AR session (`ENVIRONMENTAL_HDR` light estimation is already the default in `ARSceneView`):

```kotlin
val materialLoader = rememberMaterialLoader(engine)

ARSceneView(
    // ...
    materialLoader = materialLoader,
    cameraStream = rememberARCameraStream(materialLoader).apply {
        // Required for virtual objects to occlude behind real ones
        isDepthOcclusionEnabled = true
    },
    sessionConfiguration = { session, config ->
        // Depth — provides per-pixel depth for occlusion
        config.depthMode =
            if (session.isDepthModeSupported(Config.DepthMode.AUTOMATIC))
                Config.DepthMode.AUTOMATIC
            else Config.DepthMode.DISABLED

        // Light estimation — matches virtual lighting to the real room (default)
        config.lightEstimationMode = Config.LightEstimationMode.ENVIRONMENTAL_HDR
    }
)
```

Keep the explicit `config.depthMode` above. A session callback starts with depth disabled unless you pass a typed `depthMode`. The camera stream also needs `isDepthOcclusionEnabled = true`, which you can set with `sceneUnderstanding = SceneUnderstanding(occlusion = true)`. With no callback or typed mode, visible plane marks can request depth on supported devices. That implicit depth hides marks behind real objects and can add `DepthPoint` hits to `frame.hitTest()`. It leaves the model visible.

With `ENVIRONMENTAL_HDR`, `ARSceneView` updates the scene's `IndirectLight` every frame using ARCore's light estimation. The model lights match the room.

---

## Step 7 — Make it interactive

Add `isEditable = true` to `ModelNode` for free pinch-to-scale and two-finger twist-to-rotate:

```kotlin
ModelNode(
    modelInstance = instance,
    scaleToUnits = 0.3f,
    isEditable = true   // pinch-to-scale + two-finger rotate, zero extra code
)
```

Or handle gestures manually for full control:

```kotlin
ARSceneView(
    // ...
    onGestureListener = rememberOnGestureListener(
        onSingleTapConfirmed = { event, _ ->
            // Tap to clear the anchor; the next plane update re-anchors the model at the plane center
            // The AnchorNode leaves the scene and detaches its anchor
            anchor = null
        }
    )
)
```

The state now goes from one anchor to another, so wrap the node of Step 5 in a `key`: `key(a) { AnchorNode(anchor = a) { … } }`. Before 4.83.1, the model disappears without it. From 4.83.1 you can leave it out: the model then moves to the new anchor as it is.

---

## Step 8 — Add status UI

Show what ARCore is doing with a simple overlay:

```kotlin
Box(modifier = Modifier.fillMaxSize()) {
    ARSceneView(modifier = Modifier.fillMaxSize(), /* ... */) { /* ... */ }

    AnimatedVisibility(
        visible = anchor == null,
        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 32.dp)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f),
            shape = MaterialTheme.shapes.medium
        ) {
            Text(
                text = "Point at a flat surface",
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}
```

---

## Step 9 — Complete code

The whole screen as one file, imports included. It compiles as is against `arsceneview`
{{ sceneview_version }}; put the model at `src/main/assets/models/toy_car.glb`.

```kotlin
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.ar.core.Anchor
import com.google.ar.core.Config
import com.google.ar.core.Plane
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.arcore.createAnchorOrNull
import io.github.sceneview.ar.arcore.getUpdatedPlanes
import io.github.sceneview.ar.rememberARCameraNode
import io.github.sceneview.ar.scene.SceneUnderstanding
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberOnGestureListener

@Composable
fun ARViewerScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    val modelInstance = rememberModelInstance(modelLoader, "models/toy_car.glb")

    var anchor by remember { mutableStateOf<Anchor?>(null) }

    Box(modifier = Modifier.fillMaxSize()) {
        ARSceneView(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            modelLoader = modelLoader,
            cameraNode = rememberARCameraNode(engine),
            planeRenderer = true,
            sceneUnderstanding = SceneUnderstanding(occlusion = true),
            sessionConfiguration = { session, config ->
                config.depthMode =
                    if (session.isDepthModeSupported(Config.DepthMode.AUTOMATIC))
                        Config.DepthMode.AUTOMATIC else Config.DepthMode.DISABLED
                config.lightEstimationMode = Config.LightEstimationMode.ENVIRONMENTAL_HDR
            },
            onSessionUpdated = { _, frame ->
                if (anchor == null) {
                    anchor = frame.getUpdatedPlanes()
                        .firstOrNull { it.type == Plane.Type.HORIZONTAL_UPWARD_FACING }
                        ?.let { it.createAnchorOrNull(it.centerPose) }
                }
            },
            onGestureListener = rememberOnGestureListener(
                onSingleTapConfirmed = { _, _ ->
                    anchor = null
                }
            )
        ) {
            anchor?.let { a ->
                key(a) {
                    AnchorNode(anchor = a) {
                        modelInstance?.let { instance ->
                            ModelNode(
                                modelInstance = instance,
                                scaleToUnits = 0.3f,
                                isEditable = true
                            )
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = anchor == null,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 32.dp)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f),
                shape = MaterialTheme.shapes.medium
            ) {
                Text(
                    text = "Point at a flat surface",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}
```

---

## Step 10 — What's next?

- **Image tracking** → `AugmentedImageNode` — overlay content on printed images or magazine covers
- **Cloud anchors** → `CloudAnchorNode` — share AR experiences between devices
- **Face effects** → `AugmentedFaceNode` with front camera
- **Hit result cursor** → `HitResultNode(xPx, yPx)` follows real-time hit tests at the given view coordinates (supply child content, or use `PlacementReticle(xPx, yPx)` for a built-in reticle)
- **Explore samples** → See the [samples page](../samples.md) for the Android 3D/AR demo catalog and code recipes
