<!-- category: Added -->
- **Android model thumbnails.** `ModelThumbnail("models/chair.glb", contentDescription = "Chair")` sizes itself and shares an offscreen renderer and cache across cells. Override `loading` and `error` to match your app.

<!-- category: Changed -->
<!-- breaking -->
- **Android frame stats.** Replace `rememberDebugStats()`, its `onFrame` wiring and the sibling `DebugOverlay(stats)` with `DebugOverlay()` inside `SceneView` or `ARSceneView`. It counts content nodes, including descendants, and sleeps when the scene goes idle. Use `DebugOverlay { stats -> … }` for a custom display.
