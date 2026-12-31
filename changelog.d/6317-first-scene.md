<!-- category: Added -->
- **Trace the first 3D screen on Android ([#6317](https://github.com/sceneview/sceneview/issues/6317)).** New `SceneView.*` sections in Android system traces show the cost of engine setup, loaders, lighting, surface creation and the first frame submission. The image can reach the display later.
<!-- category: Docs -->
- **`onFrame` reports a submitted frame ([#6317](https://github.com/sceneview/sceneview/issues/6317)).** The documentation said that the frame was already on screen. Filament can accept two frames before it finishes the first, so a `PixelCopy` or a screenshot taken from `onFrame` can still show the previous image.
