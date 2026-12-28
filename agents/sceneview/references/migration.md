# Migrating to SceneView 4.x

The full migration guide lives at
[`docs/docs/migration.md`](https://github.com/sceneview/sceneview/blob/main/docs/docs/migration.md)
in the repo — read that for the per-API rename map and version-by-version
breakers. This local pointer file just calls out the patterns AI agents most
often need to rewrite.

An existing app on 2.0.1 to 2.2.1 that only needs 16 KB pages for Google Play does
not have to migrate: changing the version to 2.3.5 is free and
[keeps the 2.x API](https://sceneview.dev/docs/upgrading-from-2-3/#from-20-21-or-22).

## Entrypoint rename (3.x → 4.x)

| Old | New |
| --- | --- |
| `Scene { … }` | `SceneView { … }` |
| `ARScene { … }` | `ARSceneView { … }` |

Artifacts unchanged: `io.github.sceneview:sceneview:4.85.0` for 3D-only,
`io.github.sceneview:arsceneview:4.85.0` for AR.

## Model loading

From 4.88, rename your own `fun SceneScope.ModelNode(path: String, …)` and its calls if you want to keep it. Kotlin picks the new member first for matching calls.

| Old (3.x) | New (4.x) |
| --- | --- |
| `modelLoader.createModel("model.glb")` (sync, blocks) | `rememberModelInstance(modelLoader, "model.glb")` (Composable, **nullable while loading**) |
| `modelLoader.createModelInstance("models/model.glb")` | `rememberModelInstance(modelLoader, "models/model.glb")` |

**Always handle the null:** the first recomposition pass returns `null`.

```kotlin
// inside SceneView { }
val helmet = rememberModelInstance(modelLoader, "models/helmet.glb")
helmet?.let { ModelNode(modelInstance = it, scaleToUnits = 0.3f) }
```

## Node hierarchy

| Old | New |
| --- | --- |
| Imperative `scene.addChild(node)` | Children are declared inside the parent's trailing lambda |
| `rememberNodes()` / `rememberChildNodes()` | `rememberNodes` is deprecated and compiles with a warning (2.x compatibility only, with `Scene(childNodes = …)` / `ARScene(childNodes = …)`); `rememberChildNodes` is removed. Write the 4.x form: declare the nodes in the `SceneView { }` / `ARSceneView { }` block |
| Manual collision wiring | `rememberCollisionSystem(view)` — already the default `collisionSystem` parameter of `SceneView` / `ARSceneView`; use `collisionSystem.hitTest(...)` |

## AR

| Old | New |
| --- | --- |
| `arSession.config = Config().apply { … }` | Pass `sessionConfiguration = { session, config -> … }` to `ARSceneView` |
| `ArFragment` | Removed — use the `ARSceneView` composable |
| `node.addAnchor(anchor)` | `AnchorNode(anchor = …) { … }` |

## Light configuration

`LightNode` now accepts the common properties as top-level parameters
(`type`, `intensity`, `direction`, `position`, `color`). Filament-builder
extras (e.g. `falloff`, `spotLightCone`) go inside the `apply = { … }`
lambda.

```kotlin
// inside SceneView { }; LightManager is com.google.android.filament.LightManager
LightNode(
    type = LightManager.Type.POINT,
    intensity = 30_000f,
    position = Position(1f, 1f, 1f),
    color = colorOf(1f, 0.95f, 0.8f),
    apply = { falloff(6f) },
)
```

## Rendering cadence (4.38.0)

`SceneView(isRendering:)` / `Scene(isRendering:)` are **removed**, with no
deprecated overload — the compile error is the migration notice.

| Old | New |
| --- | --- |
| `isRendering = true` | `frameRatePolicy = FrameRatePolicy.Continuous()` |
| `isRendering = false` + hand-rolled `isDirty` / `dirtyToken` / `LaunchedEffect { delay(200) }` | nothing — delete it, `FrameRatePolicy.OnDemand()` is the default |

`OnDemand` draws only when the picture changes and parks otherwise; the library
tracks the change itself, so do not rewrite the old boolean as a flag you
compute. A cap is an argument of either mode (`OnDemand(maxFps = 30)`), never a
third case, and must be `null` or strictly positive.

Two things it cannot see: a **recomposition is not a change** (invalidation
comes from what changed, not from the composable running again), and a write
made straight into Filament — a `MaterialInstance` parameter, a light through
`LightManager`, a `Skybox` / `IndirectLight` on the Filament `Scene`, bone or
morph writes through `RenderableManager`. After one of those, call
`node.requestRender()` or `rememberRenderInvalidator()` +
`SceneView(renderInvalidator = …)`, on the main thread.

**`ARSceneView` takes no `frameRatePolicy`** — do not add one: a live camera
feed is never idle, so its loop never parks.

## Video player (4.54.0)

`rememberMediaPlayer(context, assetFileLocation, isLooping, autoStart): MediaPlayer?`
is **removed**, with no deprecated overload. It prepared the video on the main
thread during composition and returned `null` for every failure.

| Old | New |
| --- | --- |
| `rememberMediaPlayer(context, assetFileLocation = "videos/promo.mp4")` | `rememberMediaPlayer("videos/promo.mp4")` — no `context`; an `https://`, `file://` or `content://` location works too |
| `autoStart = true` | `autoPlay = true` — reactive, like `isLooping`: `true` plays, `false` pauses |
| returns `MediaPlayer?` | returns `MediaPlayerState`: `Preparing`, `Ready(player)` or `Failed(cause)` |
| `player?.let { VideoNode(player = it) }` | `if (video is MediaPlayerState.Ready) VideoNode(player = video.player)` |
| a failure was silent | `MediaPlayerState.Failed.cause`, or `VideoNode(videoPath = …, onError = { cause -> … })`; logged once under `MediaPlayerState` |

The first composition never has a player: anything that touched it right after
the call (`seekTo`, `videoWidth`) moves under the `Ready` branch. Never call the
blocking `MediaPlayer.prepare()` or `MediaPlayer.create(…)` inside
`remember { }`; a player of your own is prepared with `prepareAsync()`. Both
APIs are `@ExperimentalSceneViewApi`.

## Common compile errors and fixes

1. `Argument type mismatch: actual type is 'ModelInstance?'` — wrap with
   `?.let { … }` (`rememberModelInstance` is `null` while loading).
2. `Unresolved label` on `return@onSessionUpdated` — the label is the function
   that receives the lambda: `return@ARSceneView`.
3. `Unresolved reference: rememberARSession` — no such helper exists; pass
   `sessionConfiguration = { session, config -> … }` directly to
   `ARSceneView`.
4. `Unresolved reference: AnchorNode.image / .face / .plane` — these factory
   functions are iOS-only via SceneViewSwift. On Android use
   `AugmentedImageNode`, `AugmentedFaceNode`, or
   `hit.createAnchorOrNull()?.let { … }` from a plane hit-test, then `AnchorNode(anchor = it)`.

The compiler does not catch this one: `Position`, `Rotation`, `Scale`, `Size`
and `Direction` are all `Float3`. Name the arguments, so that a rotation never
lands in `position`.

## Apple parity — end of life at 4.68.0

**End of life:** SceneViewSwift, Flutter and React Native: **4.68.0 (November 2026)** is the last release. No new releases. See [DEPRECATION.md](https://github.com/sceneview/sceneview/blob/main/DEPRECATION.md).

`SceneViewSwift` mirrors the entrypoints (`SceneView { }`, `ARSceneView { }`)
but uses SwiftUI's `@NodeBuilder` result-builder and modifier-style
configuration. **Don't translate a Kotlin snippet character-by-character to
Swift** — the result-builder + modifiers are syntactically different. See
[`cheatsheet-ios.md` at the last release](https://github.com/sceneview/sceneview/blob/v4.68.0/docs/docs/cheatsheet-ios.md)
for the per-API mapping.
