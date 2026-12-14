---
title: Android TV Quickstart (Alpha)
description: "Render a glTF model on Android TV with SceneView: setup, the TV manifest, D-pad camera controls and what differs from mobile."
---

# Android TV Quickstart (Alpha)

SceneView works on Android TV using the same Filament renderer as mobile. The `SceneView { }` composable renders identically — only the input handling differs (D-pad instead of touch).

## Setup

Add SceneView to your TV app module:

```kotlin
// build.gradle.kts
dependencies {
    implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")
}
```

## Manifest

```xml
<uses-feature android:name="android.software.leanback" android:required="true" />
<uses-feature android:name="android.hardware.touchscreen" android:required="false" />

<activity android:name=".TvActivity">
    <intent-filter>
        <action android:name="android.intent.action.MAIN" />
        <category android:name="android.intent.category.LEANBACK_LAUNCHER" />
    </intent-filter>
</activity>
```

## D-pad Controls

A TV has no touch screen, so the camera follows the D-pad instead of gestures. The screen
below is a whole file: it compiles as is and puts `models/toy_car.glb` (in `src/main/assets/`)
on a turntable that ◀ ▶ orbit and ▲ ▼ zoom. The `Box` must be focusable and take focus,
otherwise the D-pad keys never reach `onKeyEvent`.

```kotlin
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun TvModelViewer() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val model = rememberModelInstance(modelLoader, "models/toy_car.glb")
    val cameraNode = rememberCameraNode(engine)
    var yaw by remember { mutableFloatStateOf(0f) }       // degrees around the model
    var distance by remember { mutableFloatStateOf(3f) }  // meters from the model
    val focus = remember { FocusRequester() }

    LaunchedEffect(yaw, distance) {
        val rad = Math.toRadians(yaw.toDouble())
        cameraNode.position = Position(
            x = (distance * sin(rad)).toFloat(),
            y = 0.5f,
            z = (distance * cos(rad)).toFloat()
        )
        cameraNode.lookAt(Position(0f, 0f, 0f))
    }
    LaunchedEffect(Unit) { focus.requestFocus() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .focusRequester(focus)
            .focusable()
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (event.key) {
                    Key.DirectionLeft -> { yaw -= 15f; true }
                    Key.DirectionRight -> { yaw += 15f; true }
                    Key.DirectionUp -> { distance = (distance - 0.3f).coerceAtLeast(0.5f); true }
                    Key.DirectionDown -> { distance = (distance + 0.3f).coerceAtMost(10f); true }
                    else -> false
                }
            }
    ) {
        SceneView(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            modelLoader = modelLoader,
            cameraNode = cameraNode,
            cameraManipulator = null  // the D-pad drives the camera, not touch gestures
        ) {
            model?.let { ModelNode(modelInstance = it, scaleToUnits = 1.0f) }
        }
    }
}
```

## Key Differences from Mobile

| Aspect | Mobile | TV |
|---|---|---|
| Input | Touch (pinch, rotate, tap) | D-pad (arrows, select, play/pause) |
| Screen | Portrait/landscape | Landscape only (16:9) |
| Distance | Arm's length | 3+ meters ("10-foot UI") |
| Focus | Touch targets | D-pad focus management |

## Sample

See [`samples/android-tv-demo/`](https://github.com/sceneview/sceneview/tree/main/samples/android-tv-demo) for a complete Android TV sample with D-pad orbit/zoom controls and model cycling.
