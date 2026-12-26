<!-- category: Fixed -->
<!-- breaking -->
- **An unreadable model no longer crashes an Android `LaunchedEffect` ([#6150](https://github.com/sceneview/sceneview/pull/6150)).** If you caught a read exception to show a fallback, check `loadModel` and `loadModelInstance` for `null`, or `loadInstancedModel` for an empty list. The list is also empty if Filament rejects the bytes. Use `awaitModelInstance` for the exception. `SceneViewer` reports asset failures through `onError` and thumbnails keep the read error in `Failed.reason`.
