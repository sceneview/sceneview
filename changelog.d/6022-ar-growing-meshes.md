<!-- category: Changed -->
- **Simpler AR meshes and plane drawing ([#6022](https://github.com/sceneview/sceneview/pull/6022)).** `DepthMeshNode` and `PointCloudNode` share the code that grows their buffers, and plane marks lose an unused decision layer. The public API and the behaviour are unchanged.
