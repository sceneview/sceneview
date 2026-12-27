<!-- category: Added -->
- **Draw your own shape in Compose ([#4489](https://github.com/sceneview/sceneview/issues/4489)).** In `SceneView` or `ARSceneView` on Android, use `GeometryNode(geometry = rememberGeometry(vertices, indices), materialInstance = paint)`. The node keeps its children and gesture edits as the mesh changes, and Compose releases the buffers when you finish using them.
