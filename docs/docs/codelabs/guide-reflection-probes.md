---
description: "Override image-based lighting per zone with ReflectionProbeNode for metallic and glossy materials in SceneView."
---

# Advanced guide: Reflection probes

**Time:** ~15 minutes

**Level:** Intermediate

**What you'll build:** A scene with zone-based environment reflections on metallic objects

---

## Overview

`ReflectionProbeNode` lets you override the scene's image-based lighting (IBL) for specific
zones. This is essential for realistic metallic or glossy materials — a chrome sphere should
reflect the environment around it, not a generic sky.

---

## Step 1 — Global reflection probe

The simplest use: replace the scene's default IBL with a specific environment.

```kotlin
@Composable
fun ReflectionScreen() {
    val engine = rememberEngine()
    val scene = rememberScene(engine)
    val modelLoader = rememberModelLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)

    val environment = rememberEnvironment(environmentLoader) {
        environmentLoader.createHDREnvironment("environments/studio.hdr")
            ?: createEnvironment(environmentLoader)
    }

    val cameraNode = rememberCameraNode(engine) {
        position = Position(z = 3f)
    }

    SceneView(
        engine = engine,
        scene = scene,
        modelLoader = modelLoader,
        cameraNode = cameraNode,
        environment = environment
    ) {
        // Global probe — always active (radius = 0)
        ReflectionProbeNode(
            filamentScene = scene,
            environment = environment,
            cameraPosition = cameraNode.worldPosition
        )

        rememberModelInstance(modelLoader, "models/metallic_sphere.glb")?.let {
            ModelNode(modelInstance = it)
        }
    }
}
```

---

## Step 2 — Local zone probes

Use `radius` to create zones with different reflections — e.g., indoor vs outdoor. Reuse the engine, loaders and camera from Step 1. Sample the camera at 10 Hz on the main dispatcher; do not write Compose state from `onFrame`. Import `kotlinx.coroutines.delay` and `kotlinx.coroutines.isActive`:

```kotlin
val outdoorEnv = rememberEnvironment(environmentLoader) {
    environmentLoader.createHDREnvironment("environments/sky.hdr")
        ?: createEnvironment(environmentLoader)
}
val indoorEnv = rememberEnvironment(environmentLoader) {
    environmentLoader.createHDREnvironment("environments/office.hdr")
        ?: createEnvironment(environmentLoader)
}

var cameraPosition by remember { mutableStateOf(cameraNode.worldPosition) }
LaunchedEffect(cameraNode) {
    while (isActive) {
        cameraPosition = cameraNode.worldPosition
        delay(100)
    }
}

SceneView(
    engine = engine,
    scene = scene,
    modelLoader = modelLoader,
    cameraNode = cameraNode,
    environment = outdoorEnv
) {
    // Outdoor — global fallback
    ReflectionProbeNode(
        filamentScene = scene,
        environment = outdoorEnv,
        cameraPosition = cameraPosition
    )

    // Indoor zone — active within 3m of (0, 1, -5)
    ReflectionProbeNode(
        filamentScene = scene,
        environment = indoorEnv,
        position = Position(x = 0f, y = 1f, z = -5f),
        radius = 3f,
        priority = 1,  // wins over global when camera is inside
        cameraPosition = cameraPosition
    )
}
```

### How zone priority works

When the camera is inside multiple probe zones, the one with the highest `priority` wins.
If priorities are equal, the probe added most recently wins.

---

## Step 3 — Toggle probes reactively

Since probes are composables, toggling is just an `if` statement:

```kotlin
var probeEnabled by remember { mutableStateOf(true) }

SceneView(engine = engine, scene = scene, ...) {
    if (probeEnabled) {
        ReflectionProbeNode(
            filamentScene = scene,
            environment = environment,
            cameraPosition = cameraPosition
        )
    }
}
```

---

## Parameters reference

| Parameter | Effect |
|---|---|
| `filamentScene` | The Filament Scene whose indirect light is overridden |
| `environment` | Environment containing the IndirectLight to apply |
| `position` | Center of the reflection zone in world space |
| `radius` | Zone radius in meters. `0f` (or `<= 0f`) = always active (global) |
| `priority` | Higher value wins when zones overlap |
| `cameraPosition` | Camera world position; sample at a bounded interval for moving local zones |

---

## What's next

- See the `lighting` demo ([`LightingDemo.kt`](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/src/main/java/io/github/sceneview/demo/demos/LightingDemo.kt), Reflections toggle) in `samples/android-demo` for reflection probes in action
- Combine with `FogNode` and `DynamicSkyNode` for complete atmospheric scenes
