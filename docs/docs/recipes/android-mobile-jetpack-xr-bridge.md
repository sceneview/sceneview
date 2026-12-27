---
title: Share scene content between Android mobile and Jetpack XR
description: Reuse SceneScope model content in mobile 3D, ARCore placement and an experimental Jetpack XR hand-position preview with SceneView {{ sceneview_version }}.
---

# Share scene content between Android mobile and Jetpack XR

Share the **scene content**, then provide a separate host for each tracking
runtime. Mobile ARCore (`com.google.ar.core`) and ARCore for Jetpack XR
(`androidx.xr.arcore`) have different sessions and trackables. A phone AR scene
does not become a headset renderer by placing it in an XR layout.

| Host | Content reuse | Tracking |
|---|---|---|
| Mobile `SceneView` | Calls the shared `SceneScope` function | Orbit camera |
| Legacy mobile `PlacementScene` | Calls it inside `AnchorNode` | Phone ARCore |
| XR inspection preview in `SceneView` | Calls it at a mapped hand position | Host-owned Jetpack XR session |

The bridge below is an **experimental Filament viewport preview**. It does not
implement stereoscopic rendering, headset camera alignment or native SceneCore
entities. It has not been tested on a headset.

## Shared content and mobile hosts

<div class="sv-diagram-box">
<svg class="sv-diagram" viewBox="0 0 720 250" role="img" aria-label="Shared SceneScope composable rendered inside mobile SceneView, PlacementScene, and experimental Jetpack XR preview" xmlns="http://www.w3.org/2000/svg"><rect x="20" y="52" width="212" height="146" rx="10" fill="var(--surface-raised)" stroke="var(--brand-sceneview-text)" stroke-width="1.4"/><text x="126" y="78" text-anchor="middle" fill="var(--brand-sceneview-text)" font-size="10.5" font-weight="700" letter-spacing="0.06em">SHARED SCENESCOPE</text><text x="126" y="108" text-anchor="middle" class="sv-svg-mono" fill="var(--text-dim)" font-size="10.5">InspectionContent()</text><text x="126" y="132" text-anchor="middle" fill="var(--text-dim)" font-size="11.5">ModelNode + scaleToUnits</text><text x="126" y="152" text-anchor="middle" fill="var(--text-dim)" font-size="11.5">reused across runtimes</text><text x="126" y="178" text-anchor="middle" fill="var(--text-dim)" font-size="11.5">Single Kotlin UI tree</text><path d="M232 100C270 100 282 72 322 72" stroke="var(--brand-sceneview-text)" stroke-width="1.6" fill="none"/><polygon points="322,72 315.8,75.2 315.8,68.8" fill="var(--brand-sceneview-text)"/><path d="M232 150C270 150 282 178 322 178" stroke="var(--brand-sceneview-text)" stroke-width="1.6" fill="none"/><polygon points="322,178 315.8,181.2 315.8,174.8" fill="var(--brand-sceneview-text)"/><rect x="328" y="24" width="372" height="90" rx="10" fill="var(--surface)" stroke="var(--hairline)" stroke-width="1.2"/><text x="348" y="50" fill="var(--brand-sceneview-text)" font-size="10.5" font-weight="700" letter-spacing="0.06em">MOBILE 3D &amp; ARCORE</text><text x="348" y="74" fill="var(--text)" font-size="13" font-weight="600">SceneView / PlacementScene</text><text x="348" y="96" class="sv-svg-mono" fill="var(--text-dim)" font-size="10.5">SceneView { InspectionContent(modelPath) }</text><rect x="328" y="134" width="372" height="90" rx="10" fill="var(--surface)" stroke="var(--hairline)" stroke-width="1.2"/><text x="348" y="160" fill="var(--brand-sceneview-text)" font-size="10.5" font-weight="700" letter-spacing="0.06em">JETPACK XR PREVIEW</text><text x="348" y="184" fill="var(--text)" font-size="13" font-weight="600">Experimental viewport mapped to XR hand</text><text x="348" y="206" class="sv-svg-mono" fill="var(--text-dim)" font-size="10.5">SceneView { Anchor + InspectionContent }</text></svg>
<p class="sv-shot-cap">Shared SceneScope content driving mobile 3D/AR hosts and the experimental Jetpack XR hand-position viewport.</p>
</div>

Use `implementation("io.github.sceneview:arsceneview:{{ sceneview_version }}")`, which includes
3D. Follow the [Android setup](../quickstart.md) for the toolchain and AR
manifest. Put a GLB at `app/src/main/assets/models/model.glb`. The AR host below uses the
legacy `PlacementScene` for tap-to-place. See the [placement migration guide](../migration.md#from-placementscene-to-autoplacementscene)
for automatic placement.

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneScope
import io.github.sceneview.SceneView
import io.github.sceneview.ar.PlacementScene
import io.github.sceneview.math.Position
import io.github.sceneview.rememberModelInstance

@Composable
fun SceneScope.InspectionContent(modelPath: String, at: Position = Position(0f)) {
    rememberModelInstance(modelLoader, modelPath)?.let { instance ->
        ModelNode(
            modelInstance = instance,
            scaleToUnits = 0.25f,
            position = at,
            autoAnimate = true,
        )
    }
}

@Composable
fun MobileModelInspection(modelPath: String = "models/model.glb") {
    SceneView(modifier = Modifier.fillMaxSize()) {
        InspectionContent(modelPath)
    }
}

@Suppress("DEPRECATION")
@Composable
fun MobileArInspection(modelPath: String = "models/model.glb") {
    PlacementScene(
        modifier = Modifier.fillMaxSize(),
        coaching = true,
        onPlaced = { anchor ->
            AnchorNode(anchor = anchor) {
                InspectionContent(modelPath)
            }
        },
    )
}
```

`NodeScope` and `ARSceneScope` inherit `SceneScope`, so the same extension can
run at the root or under an anchor. Each call owns its own model instance; do
not attach one instance to multiple nodes. This is a 25 cm inspection model.
For authored dimensions and grounding, use the [real-size placement recipe](/docs/codelabs/codelab-ar-compose/#real-size-product-placement).

## Optional Jetpack XR adapter

`arsceneview/build.gradle` declares the XR artifact as `compileOnly`. Phone-only
apps do not receive it transitively. In the **XR app module or XR build variant**,
add the version SceneView is built against:

```kotlin
implementation("androidx.xr.arcore:arcore:1.1.0-alpha03")
```

Keep the following file in that XR module/variant. Its host supplies a `Hand`
from a successfully created, resumed Jetpack XR session, obtains the required
tracking permissions and stops composing the preview when tracking is unavailable.
Session creation and device capability checks remain the host's responsibility.

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.xr.arcore.Hand
import io.github.sceneview.SceneView
import io.github.sceneview.ar.xr.XrHandJoint
import io.github.sceneview.ar.xr.XrPreviewApi
import io.github.sceneview.ar.xr.readHandJoints
import io.github.sceneview.math.Position

@OptIn(XrPreviewApi::class)
@Composable
fun XrHandInspectionPreview(
    hand: Hand,
    modelPath: String,
    toScenePosition: (Position) -> Position,
) {
    // Collect to invalidate composition when the upstream hand snapshot changes.
    val snapshot = hand.state.collectAsState().value
    val palm = remember(hand, snapshot) { readHandJoints(hand)[XrHandJoint.PALM] }
    SceneView(
        modifier = Modifier.fillMaxSize(),
        autoCenterContent = false,
        autoFitContent = false,
    ) {
        palm?.let { InspectionContent(modelPath, at = toScenePosition(it)) }
    }
}
```

Use the same package as the shared file, or import `InspectionContent` from
your app's package. `readHandJoints` copies joint positions into SceneView's
`Position` type. `toScenePosition` is an **app-supplied coordinate mapping** from
XR tracking space into the viewport's scene space; it is not an SDK function.
The example follows palm position only, without hand orientation. Missing joint
data hides the model. The XR host must also handle tracking loss explicitly.

For a phone entry point that never references XR types, the classpath gate is:

```kotlin
import android.content.Context
import io.github.sceneview.ar.xr.XrFeatures

fun hasXrRuntimeClasses(context: Context): Boolean = XrFeatures.isAvailable(context)
```

A `true` result proves the XR classes are loadable, **not** that the device
supports XR or a session is active. Choose the mobile host on phones; enter the
XR adapter only after the XR host has established a valid session. Keeping
`Hand` signatures in the XR module avoids loading optional types in a phone-only
APK.

SceneView also provides `SceneScope.XrHandNode` for joint-node geometry, but its
root is not automatically a palm anchor. Its wrapper updates on recomposition;
the host must drive those updates. The explicit position adapter above avoids
assuming that nesting a model under the hand root attaches it to the palm.

Sources: [XrFeatures.kt](https://github.com/sceneview/sceneview/blob/main/arsceneview/src/main/java/io/github/sceneview/ar/xr/XrFeatures.kt),
[XrHandNode.kt](https://github.com/sceneview/sceneview/blob/main/arsceneview/src/main/java/io/github/sceneview/ar/xr/XrHandNode.kt)
and [XrHandSkeleton.kt](https://github.com/sceneview/sceneview/blob/main/arsceneview/src/main/java/io/github/sceneview/ar/xr/XrHandSkeleton.kt).
