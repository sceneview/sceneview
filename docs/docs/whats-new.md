---
title: "What's New in SceneView"
description: "What the latest SceneView release brings to 3D and AR on Android: color one part of a model, your screen behind it, .splat scans, 360° photo lighting."
---

# What's new in SceneView

SceneView shows 3D models and AR in a Jetpack Compose app. This page says what the latest release brings,
one sentence per thing. To install it, change one number:
`io.github.sceneview:sceneview:{{ sceneview_version }}`, or
`io.github.sceneview:arsceneview:{{ sceneview_version }}` for AR.

## SceneView 4.84

**New**

- **Let people color a model part by part.** `ModelNode(onPartTap = { hit -> hit.part.setColor(Color.Red) })` finds the part under the finger, the seat and not the whole chair, and changes only that one; `hit.part.reset()` undoes it. [Build a product configurator](https://sceneview.dev/docs/product-configurator/)
- **Put a model in your screen, not in a black rectangle.** `SceneView(stage = SceneStage.Studio)` shows your background behind the model, lays a soft shadow under it and frames it from three-quarters above. Without it, a scene looks the same as before. [See it in the quickstart](https://sceneview.dev/docs/quickstart/#stage)
- **Open a `.splat` scan.** `rememberSplatCloud("splats/scan.splat")` shows a photographed place or object in 3D and in AR, as it already did with `.ply` and `.spz` files; the web viewer opens them too. [Show a scan](https://sceneview.dev/docs/gaussian-splats/)
- **Light a scene with a 360° photo.** `rememberEnvironment(environmentLoader, "street.jpg")` makes one ordinary panorama the background, the reflections and the sun of the scene, with shadows that fall the right way. [Light with a photo](https://sceneview.dev/docs/recipes/environment-lighting/)

**Better**

- **AR on a phone without ARCore.** The scene offers to install Google Play Services for AR the first time it opens, and tells your app when the phone cannot run AR, so that it can show the model in 3D. [Handle every phone](https://sceneview.dev/docs/recipes/ar-without-arcore/)
- **A model that cannot be read no longer closes the app.** Loaded in your own coroutine, a missing file or a dead link threw an exception; `loadModelInstance` now gives `null`, and `rememberModelLoadState` says why.
- **An object dragged in AR stays on the floor, the table or the wall,** instead of stopping in mid-air in front of a piece of furniture.
- **Things that roll slow down and stop,** and a push sets them off again.
- **A picture or a video in a scene follows its new size,** without being built again.
- **On the web, a viewer scrolled out of the page stops drawing,** and picks up when it comes back.
- **An AI assistant finds the API reference inside the library:** `llms.txt` ships in the AAR and the sources jar, for that very version, and never in your app.

Coming from 4.83? [What to check in your app](https://sceneview.dev/docs/migration/#sceneview-483x-484-android): two changes can stop a build, and a few change a behavior.

### Color one part of a model

```kotlin
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.node.ModelPart
import io.github.sceneview.rememberModelInstance

@Composable
fun ColorOnePart() {
    var part by remember { mutableStateOf<ModelPart?>(null) }

    Column {
        SceneView(modifier = Modifier.weight(1f), stage = SceneStage.Studio) {
            rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/SheenChair.glb")?.let {
                ModelNode(modelInstance = it, scaleToUnits = 1f, onPartTap = { hit -> part = hit.part })
            }
        }
        Button(onClick = { part?.setColor(Color.Blue) }) { Text("Blue") }
        Button(onClick = { part?.reset() }) { Text("Undo") }
    }
}
```

### Open a `.splat` scan

```kotlin
import androidx.compose.runtime.Composable
import io.github.sceneview.SceneView
import io.github.sceneview.rememberSplatCloud

@Composable
fun ScanScreen() {
    // src/main/assets/splats/scan.splat, a file path, or a file://, content:// or https:// address.
    val scan = rememberSplatCloud("splats/scan.splat")
    SceneView {
        scan?.let { SplatNode(splatCloud = it) }
    }
}
```

### Light a scene with a 360° photo

```kotlin
import androidx.compose.runtime.Composable
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.SceneView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@OptIn(ExperimentalSceneViewApi::class)
@Composable
fun CarInTheStreet() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    SceneView(
        engine = engine,
        modelLoader = modelLoader,
        environmentLoader = environmentLoader,
        // An equirectangular photo, twice as wide as high, in src/main/assets/environments/.
        environment = rememberEnvironment(environmentLoader, "environments/street.jpg"),
    ) {
        ShadowGround()
        rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/ToyCar.glb")?.let {
            ModelNode(modelInstance = it, scaleToUnits = 1f)
        }
    }
}
```

## Every change

- [Changelog](changelog.md): every version and every change, with its pull request.
- [Migration guide](migration.md): what to check when you change versions.
- [SceneView on GitHub](https://github.com/sceneview/sceneview/releases): the releases, and the Android demo as an APK.
