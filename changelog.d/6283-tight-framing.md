<!-- category: Fixed -->
- **Android frames static models more closely ([#6283](https://github.com/sceneview/sceneview/pull/6283)).** Studio, `autoFitContent` and `ModelThumbnail` use the shape of each mesh when available, even with `scaleToUnits`. A fixed camera still leaves room for the model to turn. Thumbnails fit the angle they show. The default `SceneView` camera stays where it was.
