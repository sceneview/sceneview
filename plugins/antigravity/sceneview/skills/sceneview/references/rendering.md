# Rendering on Android

Use the “Packages” table in `SKILL.md` for the SceneView imports and
`androidx.compose.ui.graphics.Color` for Compose colors.

## Lights and materials

Pass intensity, color and direction directly to `LightNode`. Use `apply = { … }` for
extras on the Filament builder.

```kotlin
// inside SceneView { }
LightNode(
    type = LightManager.Type.SPOT,
    intensity = 30_000f,   // lumens; lux for DIRECTIONAL and SUN
    direction = Direction(y = -1f),
    position = Position(y = 2f),
    color = Color(0xFFFFF9E7), // Compose Color from 4.88
    apply = { falloff(6f); spotLightCone(0.3f, 0.6f) },   // only Filament-builder extras go here
)
```

`type` is `com.google.android.filament.LightManager.Type` (DIRECTIONAL,
POINT, FOCUSED_SPOT, SPOT, SUN). From 4.88, `LightNode(color = Color.Red)` is directional.

**Color shapes directly from 4.88.** Start with `SphereNode(color = Color.Red)`.
Use `metallic` and `roughness` for the finish. SceneView handles animation,
transparency and cleanup. For a custom material pass `materialInstance` instead
([complete screen](references/recipes.md#shapes-and-colors)).

## Animation and parameters read once

Changing a parameter after the node reads it can compile and have no effect.
Each listing in `llms.txt` identifies these parameters under “Read once by”.

- `ModelNode` reads `scaleToUnits`, `centerOrigin` and `autoAnimate` at creation.
  To resize a model live, scale a parent with
  `Node(scale = Scale(factor)) { ModelNode(modelInstance = it, scaleToUnits = 1f) }`.
- `animationLoop` is read when `animationName` changes. Pass `autoAnimate = false, animationName = clip`
  from Compose state to stop the previous clip and play another. Passing `null` holds the pose.
  From 4.88, change `animationSpeed` on a named clip to pause (`0f`), resume (`1f`), or reverse (`-1f`).
  Outside composition, `node.playAnimation(…)` adds to the clips already playing.
  Call `node.playingAnimations.clear()` first to replace them.
- `ARSceneView` reads `sessionConfiguration` and `sessionCameraConfig` when creating the session.
  For changes requiring a new session or node, rebuild with `key(value) { … }`.

## Performance

**Slow drags on Android 4.89+.** Opt in with `@OptIn(ExperimentalSceneViewApi::class)` and
pass `renderQuality = RenderQuality.Adaptive` to `SceneView`. A slow gesture can lower
resolution for the next one. Release restores full resolution. For several 3D scenes use
`CompositionLocalProvider(LocalRenderQuality provides RenderQuality.Adaptive) { … }`.
Explicit presets win. Leave `Default` for full resolution throughout. AR ignores the provider.

On Android 4.88, opt in with `@OptIn(ExperimentalSceneViewApi::class)` for both features below.

- In lists, `ModelThumbnail("models/chair.glb", contentDescription = "Chair")` measures itself
  and shares one renderer and cache. Use `loading` and `error` for custom placeholders.
- Add `DebugOverlay()` inside `SceneView` or `ARSceneView` with no import. It counts content nodes
  and their descendants and sleeps when presentations stop. No callback to wire.

**Rendering cadence.** Since 4.38.0, `SceneView` defaults to `frameRatePolicy = FrameRatePolicy.OnDemand()`.
`isRendering` is gone. `FrameRatePolicy.Continuous()` draws every vsync and `maxFps` caps either mode.
SceneView tracks visible changes, so avoid manual dirty flags. A recomposition that changes no
node draws nothing. After direct Filament writes (`MaterialInstance.setParameter`, lights via
`LightManager`, `Skybox`, `IndirectLight`, bones or morphs), request a frame with `node.requestRender()`
or use `rememberRenderInvalidator()`. `ARSceneView` takes no frame rate policy.
See [Rendering cadence](references/migration.md#rendering-cadence-4380).

**Hot paths.** Avoid getters that allocate or decompose matrices in `onFrame` or any 30–60 Hz loop.
Write `node.transform = …` once. Separate writes to `position`, `quaternion` and `scale`
recompose the matrix and cause drift ([#2187](https://github.com/sceneview/sceneview/issues/2187)).
For per-frame uniform uploads, replace `Mat4.toColumnsFloatArray()` with `Mat4.copyColumnsInto(scratch)`.
If you already have the components, use `slerp(startPosition, startQuaternion, startScale, …)`.
`node.worldPosition` and `worldQuaternion` are cached and safe to read each frame.
Load via `rememberModelInstance` or `rememberNode` for caching on the main thread.
See [Hot Paths & Allocation-Free APIs](https://github.com/sceneview/sceneview/blob/main/docs/docs/performance.md)
and [#2263](https://github.com/sceneview/sceneview/issues/2263).
