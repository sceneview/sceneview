<!-- category: Fixed -->
- **Docs and `validate_code` say what `isOpaque = false` does ([#6267](https://github.com/sceneview/sceneview/pull/6267)).** On the default surface it shows the app behind the scene, and the model covers the buttons and labels drawn in front of it. Add `surfaceType = SurfaceType.TextureSurface` when there are any. Both used to say that the default surface stays black.
