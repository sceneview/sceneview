---
description: "Animate a time-of-day sun with DynamicSkyNode and add height fog with FogNode in SceneView."
---

# Advanced guide: Dynamic sky and fog

**Time:** ~15 minutes

**Level:** Intermediate

**What you'll build:** A scene with a time-of-day sun cycle and atmospheric fog

---

## Overview

Since 3.2.0, SceneView provides two atmospheric composables:

- **`DynamicSkyNode`** — drives a sun light based on time-of-day (sunrise, noon, sunset, night)
- **`FogNode`** — applies volumetric fog to the scene

Both are `SceneScope` extension composables in `io.github.sceneview.node` (`import io.github.sceneview.node.DynamicSkyNode`, `import io.github.sceneview.node.FogNode`). Both are declarative: just change a parameter and the scene reacts.

---

## Step 1 — Add a dynamic sun

```kotlin
@Composable
fun SkyScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    // Animate time from 6 (sunrise) to 18 (sunset) over 30 seconds and reverse
    val infiniteTransition = rememberInfiniteTransition(label = "DayCycle")
    val timeOfDay by infiniteTransition.animateFloat(
        initialValue = 6f,   // sunrise
        targetValue = 18f,   // sunset
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 30_000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "time"
    )

    SceneView(
        engine = engine,
        modelLoader = modelLoader,
        mainLightNode = null,
        fillLightNode = null
    ) {
        DynamicSkyNode(
            timeOfDay = timeOfDay,   // 0–24 hour float
            turbidity = 2f,          // atmospheric haze [1–10]
            sunIntensity = 110_000f  // max illuminance at noon (lux)
        )

        // Place your model here — it will be lit by the sun
        rememberModelInstance(modelLoader, "models/scene.glb")?.let {
            ModelNode(modelInstance = it)
        }
    }
}
```

### Sun color model

| Time | Appearance |
|---|---|
| `<= 6` (night) | Night tint `(0.02, 0.02, 0.06)`, zero direct sun intensity |
| Just after `6` (sunrise) | Warm orange-red |
| `12` (noon) | Bright white `(1.0, 0.98, 0.95)` |
| Just before `18` (sunset) | Warm orange-red |
| `>= 18` (night) | Night tint `(0.02, 0.02, 0.06)`, zero direct sun intensity |

---

## Step 2 — Add atmospheric fog

```kotlin
val view = rememberView(engine)
var fogEnabled by remember { mutableStateOf(true) }
var fogDensity by remember { mutableFloatStateOf(0.05f) }

SceneView(
    engine = engine,
    modelLoader = modelLoader,
    view = view,
    mainLightNode = null,
    fillLightNode = null
) {
    DynamicSkyNode(timeOfDay = timeOfDay)

    FogNode(
        view = view,
        enabled = fogEnabled,
        density = fogDensity,     // [0.0–1.0], higher = thicker
        height = 1.0f,            // exponential height falloff rate (View.FogOptions.heightFalloff)
        color = Color(0xFFCCDDFF) // androidx.compose.ui.graphics.Color, light blue-gray
    )

    // Your scene content
}
```

### Fog parameters

| Parameter | Effect |
|---|---|
| `density` | Volumetric fog thickness `[0.0, 1.0]`. Try `0.02` for light haze, `0.15` for dense fog |
| `height` | Exponential height falloff rate (`View.FogOptions.heightFalloff`) — higher values thin the fog faster above `y = 0` |
| `color` | Fog color. Match your sky tint for realism |
| `enabled` | Toggle fog on/off reactively |

---

## Step 3 — Combine sky + fog for atmosphere

The real power is combining both. As the sun sets, increase fog density for a moody twilight:

```kotlin
// Light haze all day, thickening over the two hours before sunset (16 → 18): 0.02 → 0.12
val fogDensity = 0.02f + (timeOfDay - 16f).coerceIn(0f, 2f) * 0.05f

SceneView(
    engine = engine,
    modelLoader = modelLoader,
    view = view,
    mainLightNode = null,
    fillLightNode = null
) {
    DynamicSkyNode(timeOfDay = timeOfDay, turbidity = 3f)
    FogNode(view = view, density = fogDensity, color = Color(0xFFEED8AA))
}
```

---

## What's next

- See the `lighting` demo ([`LightingDemo.kt`](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/src/main/java/io/github/sceneview/demo/demos/LightingDemo.kt), Sun rig) in `samples/android-demo` for a full interactive implementation with a time slider
- Combine with `ReflectionProbeNode` for indoor/outdoor transitions
