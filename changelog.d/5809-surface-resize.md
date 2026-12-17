<!-- category: Fixed -->
- **Android: fixed a stretched frame on rotation ([#5809](https://github.com/sceneview/sceneview/issues/5809)).** `SurfaceView` scenes now refresh the swap chain when the surface changes size so the first frame uses a buffer that matches the new viewport.
