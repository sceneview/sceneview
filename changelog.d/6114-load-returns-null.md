<!-- category: Changed -->
<!-- breaking -->
- **An offline `loadModelInstance(url)` in `LaunchedEffect` no longer crashes the app ([#6114](https://github.com/sceneview/sceneview/pull/6114)).** On Android, if you caught `IOException` to load a fallback, check `loadModel` and `loadModelInstance` for `null`, or `loadInstancedModel` for an empty list. Use `awaitModelInstance` to get the exception. Android `SceneViewer` now uses it for bundled assets and passes the exception to `onError`.
