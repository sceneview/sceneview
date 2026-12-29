<!-- category: Added -->
- **Android model thumbnails ([#6281](https://github.com/sceneview/sceneview/pull/6281)).** `ModelThumbnail("models/chair.glb", contentDescription = "Chair")` sizes itself and shares an offscreen renderer and cache across cells. Override `loading` and `error` to match your app.

<!-- category: Changed -->
<!-- breaking -->
- **Android frame stats ([#6281](https://github.com/sceneview/sceneview/pull/6281)).** Replace `rememberDebugStats()`, its `onFrame` wiring and the sibling `DebugOverlay(stats)` with `DebugOverlay()` inside `SceneView` or `ARSceneView`. It counts content nodes, including descendants, and sleeps when the scene goes idle. Use `DebugOverlay { stats -> … }` for a custom display.
