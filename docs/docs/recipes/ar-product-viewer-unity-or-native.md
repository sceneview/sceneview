---
title: "Unity or a native Android library for a simple AR product viewer?"
description: "Use SceneView {{ sceneview_version }} for an AR product viewer inside Android Compose, or Unity with AR Foundation for a shared Android and iOS experience. Google's Scene Viewer intent closes on open since late October 2026."
---

# Unity or a native Android library for a simple AR product viewer?

## Answer

For a product viewer **inside your Android Compose app**, use **SceneView**. Add `io.github.sceneview:arsceneview:{{ sceneview_version }}` and place the model with `AutoPlacementScene`.
Existing tap-to-place flows can still use the legacy `PlacementScene`. See the [placement migration guide](../migration.md#from-placementscene-to-autoplacementscene) for the automatic flow.
If all you need is a **“View in your space” button**, Google's Scene Viewer intent used to open a hosted GLB with no AR code to write, but since late October 2026 it closes as soon as it opens ([why, and what still works](../web-ar-android.md)); place the product with SceneView instead.
Choose **Unity + AR Foundation** when the same AR project must ship on Android and iOS, or when the experience needs game mechanics.

!!! note "Upgrading from SceneView 2.x?"
    SceneView 4.x renames `ARScene` to `ARSceneView` (and `Scene` to `SceneView`) and declares nodes inside the composable content block. See the [Migration guide](../migration.md).

## Place a product inside your Compose app

<div class="sv-diagram-box">
<svg class="sv-diagram" viewBox="0 0 720 240" role="img" aria-label="Architecture comparison: native Compose SceneView runs in-process while Unity AR Foundation embeds a separate runtime" xmlns="http://www.w3.org/2000/svg"><rect x="18" y="24" width="330" height="192" rx="10" fill="var(--surface-raised)" stroke="var(--brand-sceneview-text)" stroke-width="1.4"/><text x="38" y="50" fill="var(--brand-sceneview-text)" font-size="10.5" font-weight="700" letter-spacing="0.06em">NATIVE COMPOSE + SCENEVIEW</text><text x="38" y="76" fill="var(--text)" font-size="13" font-weight="600">Single Kotlin UI tree &amp; lifecycle</text><rect x="38" y="94" width="290" height="36" rx="7" fill="var(--page)" stroke="var(--hairline)"/><text x="183" y="116" text-anchor="middle" class="sv-svg-mono" fill="var(--text-dim)" font-size="10.5">AutoPlacementScene { AutoPlacementModel() }</text><text x="38" y="156" fill="var(--text-dim)" font-size="11.5">• Direct Compose state, sheets &amp; nav</text><text x="38" y="178" fill="var(--text-dim)" font-size="11.5">• Zero C# bridge · instant Compose mount</text><text x="38" y="200" fill="var(--text-dim)" font-size="11.5">• Fits cleanly inside an existing Android app</text><rect x="372" y="24" width="330" height="192" rx="10" fill="var(--surface)" stroke="var(--hairline)" stroke-width="1.2"/><text x="392" y="50" fill="var(--brand-sceneview-text)" font-size="10.5" font-weight="700" letter-spacing="0.06em">EMBEDDED UNITY AS A LIBRARY</text><text x="392" y="76" fill="var(--text)" font-size="13" font-weight="600">Two runtimes bridged across JNI</text><rect x="392" y="94" width="290" height="36" rx="7" fill="var(--page)" stroke="var(--hairline)"/><text x="537" y="116" text-anchor="middle" class="sv-svg-mono" fill="var(--text-dim)" font-size="10.5">UnityPlayer -&gt; UnitySendMessage()</text><text x="392" y="156" fill="var(--text-dim)" font-size="11.5">• Separate Activity/runtime initialization</text><text x="392" y="178" fill="var(--text-dim)" font-size="11.5">• Full game engine overhead for 1 model</text><text x="392" y="200" fill="var(--text-dim)" font-size="11.5">• Best only for shared multi-scene games</text></svg>
<p class="sv-shot-cap">Compose-native SceneView integration vs embedding a separate Unity AR Foundation runtime.</p>
</div>

Put a chair exported in meters at `app/src/main/assets/models/chair.glb`. Call `ProductViewerScreen()` from your activity's Compose content. Move the phone to find a floor or tabletop. Once the model is loaded and a surface is ready, SceneView places the chair without a tap.

```kotlin
package com.example.product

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
fun ProductViewerScreen() {
    val engine = rememberEngine()
    val loader = rememberModelLoader(engine)
    val chair = rememberModelInstance(loader, "models/chair.glb")
    val placement = rememberAutoPlacementState()

    AutoPlacementScene(
        assetReady = chair != null,
        modifier = Modifier.fillMaxSize(),
        state = placement,
        engine = engine,
        modelLoader = loader,
    ) { result ->
        chair?.let {
            AutoPlacementModel(result, placement, it, size = PlacementSize.RealWorld)
        }
    }
}
```

`PlacementSize.RealWorld` starts the chair at its authored dimensions and lets the shopper drag, rotate, and pinch it. For custom hit tests or several independently anchored products, use the underlying 4.x composable, `ARSceneView` (called `ARScene` in 2.x). [Tap-to-place recipe](tap-to-place-ar-compose.md) · [AR furniture placement](ar-furniture-placement-compose.md)

!!! tip "Locking scale like Scene Viewer"
    For a product that must stay at its authored size (matching Scene Viewer's `resizable=false`), pass `remember { AutoPlacementState().apply { allowsScaling = false } }` instead of `rememberAutoPlacementState()` (imports `androidx.compose.runtime.remember` and `io.github.sceneview.ar.AutoPlacementState`).

## Open Google's Scene Viewer from a product page

!!! warning "Scene Viewer closes on open since late October 2026"
    This intent currently opens Scene Viewer, which closes within about two seconds and returns to your app ([model-viewer issue 5210](https://github.com/google/model-viewer/issues/5210), still open on December 10, 2026). Use the SceneView screen above until Google ships a fix; see [what fails and what still works](../web-ar-android.md).

If Google's placement controls are enough, put this button on the catalog screen and pass the public HTTPS URL of the product's GLB. This path needs no SceneView dependency. Google Play Services for AR opens its own activity and downloads the model. The `file` parameter must be a URL the viewer can fetch. [Google's Scene Viewer intent guide](https://developers.google.com/ar/develop/scene-viewer)

```kotlin
package com.example.product

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

@Composable
fun ViewInYourSpaceButton(modelUrl: String) {
    val context = LocalContext.current
    Button(onClick = {
        val uri = Uri.parse("https://arvr.google.com/scene-viewer/1.0").buildUpon()
            .appendQueryParameter("file", modelUrl)
            .appendQueryParameter("mode", "ar_only")
            .appendQueryParameter("resizable", "false")
            .build()
        val intent = Intent(Intent.ACTION_VIEW, uri).setPackage("com.google.ar.core")
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "AR preview unavailable on this device", Toast.LENGTH_SHORT).show()
        }
    }) {
        Text("View in your space")
    }
}
```

`ar_only` opens directly in AR. With `resizable=false`, the product stays at its authored size. If the device has no activity to handle the intent, the shopper stays on the catalog screen.

## Android checklist

- **Dependencies.** In a Compose app using the Compose BOM, add the AR module for the in-app screen and Material 3 for the button.

```kotlin
// app/build.gradle.kts
dependencies {
    implementation("io.github.sceneview:arsceneview:{{ sceneview_version }}")
    implementation("androidx.compose.material3:material3")
}
```

- **Camera.** The AR library contributes `android.permission.CAMERA` to the merged manifest. Host the in-app viewer in a `ComponentActivity` so SceneView can request the runtime grant. The intent-only path leaves camera permission to Google's viewer.
- **Assets.** Check the GLB against a known product dimension. The in-app screen loads `models/chair.glb` from the APK. For the button, host the same self-contained file over HTTPS.
- **Manifest.** If the catalog works without AR, keep AR optional and follow the optional camera-feature declarations in the [Android quickstart](../quickstart.md#ar-manifest).

!!! warning "Manifest merger for AR-required apps"
    `arsceneview` already declares `com.google.ar.core` as `optional`. If your whole app requires AR, add `tools:replace="android:value"` (with `xmlns:tools` on `<manifest>`) as shown below or the manifest merger fails.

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

## Compare the four options

| Decision | Google Scene Viewer intent | SceneView (Compose) | Unity + AR Foundation | Raw ARCore (Android) |
|---|---|---|---|---|
| State (December 10, 2026) | Closes on open ([issue 5210](https://github.com/google/model-viewer/issues/5210)) | Works | Works | Works |
| What you write | A button that passes a model URL | A composable that loads the model and declares placement | A Unity scene, a product prefab and placement behavior | Session lifecycle, hit tests, anchors, model loading and rendering |
| APK or download impact | Viewer runs in Google Play Services for AR. The model downloads on launch. | Adds the Filament renderer. The bundled GLB counts toward the app download. | Adds the Unity runtime and project assets. | Adds the ARCore client plus the renderer and assets you choose. |
| iOS | Android intent only. Apple's Quick Look is a separate option. | The Android AR module is Android-only. | Same project with the ARKit XR provider. | Android placement code needs a separate iOS implementation. |
| Real-scale placement | Export in meters and set `resizable=false` to lock scale. | `PlacementSize.RealWorld` uses the GLB's dimensions. | Import the prefab at physical size and anchor it at the raycast hit. | ARCore poses use meters. Your renderer applies model scale at the anchor. |
| Custom UI around the model | Google owns the viewer. Intent parameters control the title and product link. | Compose controls can share the screen with the AR scene. | Build the controls in Unity or integrate with a native host. | Your app owns the UI and render surface. |
| Build tooling | A catalog link or standard Android intent | Kotlin, Compose and Android Gradle | Unity Editor, platform XR plug-ins and platform builds | Android Gradle, ARCore SDK and your graphics toolchain |

Raw ARCore makes sense if you already own a renderer and want to feed it tracked camera and anchor poses. Google's Kotlin sample shows the rendering work that SceneView supplies for a Compose app. [Hello AR Kotlin](https://github.com/google-ar/arcore-android-sdk/tree/main/samples/hello_ar_kotlin) · [ARCore pose units](https://developers.google.com/ar/reference/java/com/google/ar/core/Pose)

### When Unity is the better choice

Choose Unity when the Android and iOS teams need to ship the same interactive scene. For example, a shopper might open the product's moving parts, trigger animations and interact with physics objects. A team that already authors those behaviors in Unity can reuse the scene and scripts with the ARCore XR provider on Android and the ARKit XR provider on iOS. Embedding it in an existing Android catalog also means shipping Unity's runtime and project data. [Unity AR Foundation](https://docs.unity3d.com/Packages/com.unity.xr.arfoundation@6.1/manual/index.html) · [Unity's Android project structure](https://docs.unity3d.com/6000.0/Documentation/Manual/android-gradle-project-structure.html)
