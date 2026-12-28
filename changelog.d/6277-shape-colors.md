<!-- category: Added -->
- **Use Compose colors for Android shapes and lights ([#6277](https://github.com/sceneview/sceneview/pull/6277)).** Write `SphereNode(color = Color.Red)` or `LightNode(color = Color.Red)` in 3D or AR. SceneView handles material updates, transparency and cleanup.
<!-- category: Changed -->
<!-- breaking -->
- **Shapes now default to light gray with shading wherever the mesh has normals.** Pass `materialInstance = null` for the previous flat gray. For a custom material that reads vertex colors, rename `ShapeNode(color = …, materialInstance = paint)` to `ShapeNode(vertexColor = …, materialInstance = paint)`. If you previously omitted the material, use `ShapeNode(polygonPath = points, vertexColor = data, materialInstance = null)`.
