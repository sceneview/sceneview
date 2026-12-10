<!-- category: Fixed -->
- **`ShapeNode` with both a polygon and Delaunay points draws the Delaunay triangles on their own vertices ([#5682](https://github.com/sceneview/sceneview/pull/5682)).** Their indices were not shifted past the polygon's vertices, so they reused the polygon's points instead.
