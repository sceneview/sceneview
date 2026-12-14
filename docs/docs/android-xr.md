---
title: "Display a 3D model in an Android XR spatial app with Compose"
description: "Display a GLB on an Android XR headset with a Jetpack XR SceneCore GltfModelEntity in a Compose Subspace, and use SceneView {{ sceneview_version }} for the phone viewer."
---

# Display a 3D model in an Android XR spatial app with Compose

## Answer

For a stereoscopic headset model, add Jetpack XR SceneCore and Compose for XR to the app module.
Load the GLB with `GltfModel.create` and place its `GltfModelEntity` in a Compose `Subspace` using `SceneCoreEntity`.
For a companion phone AR screen, add `io.github.sceneview:arsceneview:{{ sceneview_version }}` and use `ARSceneView` (called `ARScene` in 2.x).
Embedding SceneView's Filament viewport in a headset `SpatialPanel` remains unvalidated.

```kotlin
// app/build.gradle.kts
dependencies {
    implementation("androidx.xr.scenecore:scenecore:1.0.0")
    implementation("androidx.xr.compose:compose:1.0.0-rc01")
}
```

## Display a GLB in a Subspace

Put a model authored at the desired size in meters at `app/src/main/assets/models/helmet.glb`. Call `HeadsetModel()` from your activity's Compose `setContent` in Full Space. The path passed to SceneCore is relative to the assets folder.

```kotlin
package com.example.xr

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.xr.compose.platform.LocalSession
import androidx.xr.compose.spatial.Subspace
import androidx.xr.compose.subspace.SceneCoreEntity
import androidx.xr.scenecore.GltfModel
import androidx.xr.scenecore.GltfModelEntity
import java.nio.file.Paths

@Composable
fun HeadsetModel() {
    Subspace {
        val session = LocalSession.current ?: return@Subspace
        key(session) {
            val model by produceState<GltfModel?>(initialValue = null) {
                val loaded = GltfModel.create(session, Paths.get("models/helmet.glb"))
                value = loaded
                awaitDispose { loaded.close() }
            }
            model?.let { loaded ->
                SceneCoreEntity(factory = { GltfModelEntity.create(session, loaded) })
            }
        }
    }
}
```

!!! warning "Status: preview, opt-in"
    SceneView ships hand and face tracking for Android XR in `io.github.sceneview.ar.xr`, built against
    `androidx.xr.arcore:arcore:1.1.0-alpha02` as a `compileOnly` dependency: add it to your app to use them.
    Unit tests cover the runtime check and skeleton/mesh math, and the Android demo includes an
    Android XR preview screen (hand and face modes with static reference geometry on phones). The spatial panel
    integration below is a strategy, not a shipped API, and has not been validated on the XR emulator or a
    headset yet. Jetpack SceneCore, ARCore for Jetpack XR and XR Runtime have stable releases, and Compose
    for XR has a release candidate; the SceneCore, Compose for XR and XR Runtime versions below are those releases.

## What is Android XR?

Android XR is Google's platform for XR headsets (like Samsung Galaxy XR) and AI glasses.
It extends the Android platform with spatial capabilities: 3D scene graphs, passthrough AR,
spatial audio, hand tracking, and immersive environments.

The developer toolkit is the **Jetpack XR SDK**. SceneView itself only uses ARCore for XR; the other
libraries are for your own XR app:

| Library | Purpose | Artifact |
|---|---|---|
| **Jetpack SceneCore** | 3D scene graph, entities, environments | `androidx.xr.scenecore:scenecore:1.0.0` |
| **Compose for XR** | Spatial Compose composables | `androidx.xr.compose:compose:1.0.0-rc01` |
| **ARCore for XR** | Planes, anchors, hand tracking | `androidx.xr.arcore:arcore:1.1.0-alpha02` (the version SceneView compiles against) |
| **XR Runtime** | Session management, capabilities | `androidx.xr.runtime:runtime:1.0.0` |

## How it relates to SceneView

SceneView uses **Filament** as its 3D renderer on Android. Android XR uses its own
scene graph (**SceneCore**) with entity types like `GltfModelEntity` and `PanelEntity`.

The integration strategy is **not** to replace SceneView's renderer, but to embed
SceneView's `SceneView {}` composable inside Android XR's spatial layout system. The goal is that:

- SceneView renders 3D content via Filament inside a `SpatialPanel`
- Android XR handles spatial positioning, passthrough, and device tracking
- SceneView's existing model loading, animation, and interaction APIs work unchanged
- ARCore for Jetpack XR provides spatial anchors and plane detection

None of this has been validated yet (see [Roadmap](#roadmap), Phase 1).

```text
Android XR host (Jetpack XR SDK)
  SpatialPanel
    SceneView: experimental Filament viewport preview
  SceneCore native entities: separate XR rendering path
  ARCore for Jetpack XR: host-owned tracking session
```

## Integration strategy

### Approach 1: SceneView inside SpatialPanel (experimental, not validated)

Embed the existing `SceneView {}` composable inside a `SpatialPanel`. The aim is full
SceneView capabilities (Filament rendering, model loading, physics, animation) positioned
in XR space; this has not been validated on the XR emulator or a headset.

For this experiment, add `io.github.sceneview:sceneview:{{ sceneview_version }}` alongside the two XR dependencies above.

```kotlin
package com.example.xr

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.xr.compose.spatial.Subspace
import androidx.xr.compose.subspace.SpatialPanel
import androidx.xr.compose.subspace.layout.SubspaceModifier
import androidx.xr.compose.subspace.layout.height
import androidx.xr.compose.subspace.layout.width
import io.github.sceneview.SceneView
import io.github.sceneview.createEnvironment
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun XRSceneViewPanel() {
    Subspace {
        // Place SceneView as a spatial panel in XR space
        SpatialPanel(
            modifier = SubspaceModifier
                .width(1200.dp)
                .height(800.dp)
        ) {
            // Standard SceneView — runs Filament inside the panel
            val engine = rememberEngine()
            val modelLoader = rememberModelLoader(engine)
            val environmentLoader = rememberEnvironmentLoader(engine)
            val modelInstance = rememberModelInstance(modelLoader, "models/helmet.glb")

            SceneView(
                modifier = Modifier.fillMaxSize(),
                engine = engine,
                modelLoader = modelLoader,
                environment = rememberEnvironment(environmentLoader) {
                    environmentLoader.createHDREnvironment("environments/studio.hdr")
                        ?: createEnvironment(environmentLoader)
                },
            ) {
                modelInstance?.let {
                    ModelNode(modelInstance = it)
                }
            }
        }
    }
}
```

### Approach 2: SceneView AR with XR passthrough

!!! warning "Experimental phone AR viewport"
    `ARSceneView` uses **phone ARCore** (`com.google.ar.core`). Rendering its camera feed
    in a `SpatialPanel` remains unvalidated on an Android XR headset. For headset hand
    and face tracking, SceneView ships opt-in Jetpack XR nodes, `XrHandNode` (hand
    tracking) and `XrFaceNode` (face tracking), documented in
    [`llms.txt`](https://sceneview.dev/llms.txt) under *Jetpack XR Extensions*.

This example requests XR passthrough and adds a panel containing the phone AR composable.
Inside a Compose for XR hierarchy the Jetpack XR `Session` is provided by `LocalSession`
(`null` when the app is not running on an XR device):

```kotlin
package com.example.xr

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.xr.compose.platform.LocalSession
import androidx.xr.compose.spatial.Subspace
import androidx.xr.compose.subspace.SpatialPanel
import androidx.xr.compose.subspace.layout.SubspaceModifier
import androidx.xr.compose.subspace.layout.height
import androidx.xr.compose.subspace.layout.width
import androidx.xr.scenecore.scene
import io.github.sceneview.ar.ARSceneView

@Composable
fun XRAugmentedView() {
    Subspace {
        val session = LocalSession.current ?: return@Subspace
        DisposableEffect(session) {
            val environment = session.scene.spatialEnvironment
            val previous = environment.preferredPassthroughOpacity
            environment.preferredPassthroughOpacity = 1f
            onDispose { environment.preferredPassthroughOpacity = previous }
        }
        SpatialPanel(
            modifier = SubspaceModifier
                .width(1400.dp)
                .height(900.dp)
        ) {
            ARSceneView(modifier = Modifier.fillMaxSize())
        }
    }
}
```

### Approach 3: Mixed — SceneView panels + SceneCore native entities

Like Approach 1, the SceneView panel here has not been validated on the XR emulator or a headset; the SceneCore entity uses the stable Jetpack SceneCore API.

Use SceneView for complex 3D viewports alongside SceneCore's native `GltfModelEntity`
for standalone objects in the XR scene graph. `GltfModel.create` is a `suspend` call, so load
the model first, then wrap it in an entity:

```kotlin
package com.example.xr

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.xr.compose.platform.LocalSession
import androidx.xr.compose.spatial.Subspace
import androidx.xr.compose.subspace.SceneCoreEntity
import androidx.xr.compose.subspace.SpatialPanel
import androidx.xr.compose.subspace.SpatialRow
import androidx.xr.compose.subspace.layout.SubspaceModifier
import androidx.xr.compose.subspace.layout.height
import androidx.xr.compose.subspace.layout.offset
import androidx.xr.compose.subspace.layout.width
import androidx.xr.scenecore.GltfModel
import androidx.xr.scenecore.GltfModelEntity
import io.github.sceneview.SceneView
import io.github.sceneview.rememberModelInstance
import java.nio.file.Paths

@Composable
fun MixedXRExperience() {
    Subspace {
        val session = LocalSession.current ?: return@Subspace
        SpatialRow {
            SpatialPanel(SubspaceModifier.width(800.dp).height(600.dp)) {
                SceneView(modifier = Modifier.fillMaxSize()) {
                    rememberModelInstance(modelLoader, "models/helmet.glb")?.let {
                        ModelNode(modelInstance = it)
                    }
                }
            }

            key(session) {
                val model by produceState<GltfModel?>(initialValue = null) {
                    val loaded = GltfModel.create(session, Paths.get("models/simple-object.glb"))
                    value = loaded
                    awaitDispose { loaded.close() }
                }
                model?.let { loaded ->
                    SceneCoreEntity(
                        factory = { GltfModelEntity.create(session, loaded) },
                        modifier = SubspaceModifier.offset(x = 100.dp),
                    )
                }
            }
        }
    }
}
```

## Key Jetpack XR concepts

### Session

Every XR app needs a `Session` — the entry point for spatial capabilities. Compose for XR
creates it for you (read it with `LocalSession.current`, or check
`LocalSpatialCapabilities.current.isSpatialUiEnabled`). Outside Compose, `Session.create` is a
`suspend` function that returns a `SessionCreateResult`:

```kotlin
package com.example.xr

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import androidx.xr.runtime.Session
import androidx.xr.runtime.SessionCreateApkRequired
import androidx.xr.runtime.SessionCreateSuccess
import androidx.xr.runtime.SessionCreateUnsupportedDevice
import androidx.xr.scenecore.SpatialCapability
import androidx.xr.scenecore.scene
import kotlinx.coroutines.launch

class XrActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            // Name the `context` argument: a bare Activity resolves to a deprecated overload
            when (val result = Session.create(context = this@XrActivity)) {
                is SessionCreateSuccess -> {
                    val session = result.session
                    // Check spatial capabilities
                    if (SpatialCapability.SPATIAL_UI in session.scene.spatialCapabilities) {
                        // Spatial panels are available in the current mode.
                    }
                }
                is SessionCreateApkRequired -> {
                    // result.requiredApk must be installed first
                }
                is SessionCreateUnsupportedDevice -> {
                    // Not an XR device — fall back to the regular phone UI
                }
                else -> {
                    // SessionCreateUnknownError, SessionCreateTimedOut
                }
            }
        }
    }
}
```

### Spatial composables

| Composable | Purpose |
|---|---|
| `Subspace` | Container for spatial content (required wrapper) |
| `SpatialPanel` | 2D Compose UI placed in 3D space |
| `SpatialRow` / `SpatialColumn` | Layout spatial panels in 3D |
| `Orbiter` | Floating controls anchored to panels |
| `SceneCoreEntity` | Place SceneCore entities (3D models) |
| `SpatialDialog` | Dialog elevated in z-depth |

### Entity system (SceneCore)

| Entity | Purpose |
|---|---|
| `GltfModelEntity` | Load and display glTF/GLB 3D models |
| `PanelEntity` | 2D panel in 3D space |
| `AnchorEntity` | Content anchored to real-world surfaces |
| `SpatialEnvironment` | Skybox, passthrough, environment geometry |

### Components (behaviors on entities)

| Component | Purpose |
|---|---|
| `MovableComponent` | Let users grab and move entities |
| `ResizableComponent` | Let users resize entities |
| `InteractableComponent` | Handle hand/controller input events |

## Required dependencies

```kotlin
// build.gradle.kts (app module)
dependencies {
    // SceneView 3D
    implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")
    // — or for AR —
    implementation("io.github.sceneview:arsceneview:{{ sceneview_version }}")

    // Jetpack XR SDK, for your own XR app (SceneView does not depend on SceneCore or Compose for XR)
    implementation("androidx.xr.scenecore:scenecore:1.0.0")
    implementation("androidx.xr.compose:compose:1.0.0-rc01")
    // Optional: spatial anchors, planes. It pulls XR Runtime 1.1.0-alpha03, which Gradle picks over 1.0.0.
    implementation("androidx.xr.arcore:arcore:1.1.0-alpha02")
}
```

```kotlin
// settings.gradle.kts — ensure Google's Maven repo
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}
```

### Android checklist

- Add the SceneCore and Compose for XR artifacts from the answer and enable Compose in the app module. SceneView is optional for the native headset example.
- Declare spatial API support and launch the activity in managed Full Space as shown below. Set the feature to required for a headset-only app. Displaying a packaged GLB uses no camera, location or hand-tracking permissions. [Android XR project setup](https://developer.android.com/develop/xr/jetpack-xr-sdk/build-immersive)
- Package `models/helmet.glb` in the app's assets for the native example. The experimental panel example also loads `environments/studio.hdr`, and the mixed example uses `models/simple-object.glb`.

```xml
<!-- Android XR Spatial APIs (Jetpack XR SDK). required="false" keeps the same APK installable on phones -->
<uses-feature android:name="android.software.xr.api.spatial" android:required="false" />

<application>
    <activity
        android:name=".MainActivity"
        android:enableOnBackInvokedCallback="true">
        <property android:name="android.window.PROPERTY_XR_ACTIVITY_START_MODE"
            android:value="XR_ACTIVITY_START_MODE_FULL_SPACE_MANAGED" />
    </activity>
</application>
```

## Roadmap

- [ ] **Phase 1**: Validate `SceneView {}` rendering inside `SpatialPanel` on XR emulator
- [ ] **Phase 2**: Bridge SceneView camera to XR head tracking for passthrough AR
- [ ] **Phase 3**: Expose `MovableComponent` / `ResizableComponent` on SceneView nodes
- [ ] **Phase 4**: Hand tracking integration with SceneView's gesture system
- [ ] **Phase 5**: Spatial audio integration
- [ ] **Phase 6**: Dedicated `XRScene {}` composable wrapping the setup boilerplate

## Resources

- [Jetpack XR SDK overview](https://developer.android.com/develop/xr/jetpack-xr-sdk)
- [Compose for XR UI guide](https://developer.android.com/develop/xr/jetpack-xr-sdk/develop-ui)
- [SceneCore entities guide](https://developer.android.com/develop/xr/jetpack-xr-sdk/work-with-entities)
- [XR SceneCore releases](https://developer.android.com/jetpack/androidx/releases/xr-scenecore)
- [Android XR developer home](https://developer.android.com/develop/xr)

For the phone UI, see the [Android quickstart](quickstart.md), [AR Compose codelab](codelabs/codelab-ar-compose.md), [tap-to-place recipe](recipes/tap-to-place-ar-compose.md), [plane detection](recipes/ar-plane-detection-compose.md) and [Geospatial anchors](recipes/arcore-geospatial-compose.md).

## SceneView or Jetpack XR SceneCore?

| What the app needs | Which API to use |
|---|---|
| A freestanding stereoscopic object on a headset | SceneCore loads the GLB and renders the entity for both eyes. Compose for XR positions it in the spatial layout. |
| A phone viewer or camera-based AR placement | SceneView provides the Filament glTF/PBR renderer, frame loop and lifecycle. `ARSceneView` also draws the phone camera background and applies ARCore anchor poses to model nodes. It adds Filament to the APK. |
| Existing SceneView content inside an XR panel | A `SpatialPanel` could host a flat Filament viewport. This strategy has yet to be validated on the XR emulator or hardware. |

SceneView {{ sceneview_version }} also ships opt-in XR hand and face tracking helpers. You can share model assets across the phone and headset implementations. [Android mobile and Jetpack XR bridge](recipes/android-mobile-jetpack-xr-bridge.md)
