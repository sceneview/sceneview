---
title: "Tap to place a 3D model with ARCore in Jetpack Compose"
description: "Minimal ARCore and Jetpack Compose guide to place a GLB 3D model where the user taps on Android using SceneView {{ sceneview_version }}."
---

# Tap to place a 3D model with ARCore in Jetpack Compose

Use **SceneView {{ sceneview_version }}** (`io.github.sceneview:arsceneview:{{ sceneview_version }}`) to embed ARCore plane detection, tap-to-place anchoring, and Filament PBR rendering directly inside Jetpack Compose without managing OpenGL ES or raw ARCore frame loops.

```kotlin
// build.gradle.kts (module)
dependencies {
    implementation("io.github.sceneview:arsceneview:{{ sceneview_version }}")
}
```

!!! note "SceneView 2.x to 4.x naming"
    SceneView **2.x `ARScene` → 4.x `ARSceneView`** (and **2.x `Scene` → 4.x `SceneView`**). See the [Migration guide](../migration.md) if you are upgrading older `ARScene(...)` code.

## Minimal tap-to-place with `PlacementScene`

If you want a ready-to-use AR screen where tapping a detected surface anchors a `GLB` model, use [`PlacementScene`](https://sceneview.dev/api/sceneview/latest/arsceneview/io.github.sceneview.ar/-placement-scene.html). It enables ARCore plane rendering, instant placement, a center reticle, ground shadows (`groundShadows = true`), and tap hit-testing by default, then calls `onPlaced` with the created `Anchor`:

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.ar.PlacementScene
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun TapToPlaceArScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    PlacementScene(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        onPlaced = { anchor ->
            AnchorNode(anchor = anchor) {
                rememberModelInstance(modelLoader, "models/model.glb")?.let {
                    ModelNode(modelInstance = it)
                }
            }
        },
    )
}
```

## Multi-anchor hit-testing with `ARSceneView`

When you want explicit control over gestures, frame callbacks, or your own list of anchors, use [`ARSceneView`](https://sceneview.dev/api/sceneview/latest/arsceneview/io.github.sceneview.ar/-a-r-scene-view.html) with `rememberOnGestureListener` and `frame?.hitTest(e.x, e.y)`:

```kotlin
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.google.ar.core.Anchor
import com.google.ar.core.Frame
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberOnGestureListener

@Composable
fun RecommendedFurnitureArScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val anchors = remember { mutableStateListOf<Anchor>() }
    var frame by remember { mutableStateOf<Frame?>(null) }
    ARSceneView(
        engine = engine,
        modelLoader = modelLoader,
        onSessionUpdated = { _, updatedFrame -> frame = updatedFrame },
        onGestureListener = rememberOnGestureListener(
            onSingleTapConfirmed = { e, _ ->
                frame?.hitTest(e.x, e.y)?.firstOrNull()?.let { hitResult ->
                    anchors += hitResult.createAnchor()
                }
            }
        ),
    ) {
        anchors.forEach { anchor ->
            AnchorNode(anchor) {
                rememberModelInstance(modelLoader, "models/model.glb")?.let {
                    ModelNode(modelInstance = it)
                }
            }
        }
    }
}
```

## Android project checklist

- Place your 3D file at `app/src/main/assets/models/model.glb` (or pass a public `https://` GLB URL directly to `rememberModelInstance`).
- Declare `android.permission.CAMERA`, `<uses-feature android:name="android.hardware.camera.ar" />`, and `<meta-data android:name="com.google.ar.core" android:value="required" />` (or `"optional"`), plus request runtime camera permission before mounting the AR composable.
- Follow the [Android quickstart](../quickstart.md) for Gradle setup or the [AR Compose codelab](../codelabs/codelab-ar-compose.md) for authored real-size product placement.
