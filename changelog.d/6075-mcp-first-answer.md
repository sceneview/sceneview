<!-- category: Added -->
- **`validate_code` finds six more mistakes of AI answers ([#6075](https://github.com/sceneview/sceneview/pull/6075)).** An enum entry that does not exist (`SurfaceType.TextureView`), a class given without its parentheses (`FrameRatePolicy.Continuous`), the `Quaternion` of the collision package, an sRGB color given to a linear material factor, a nullable `const val`, and the import of `Modifier.weight`.
- **New MCP sample `ar-wall-placement` ([#6075](https://github.com/sceneview/sceneview/pull/6075)).** It hangs a framed picture on a real wall, and a drag slides it along the wall.

<!-- category: Fixed -->
- **`sceneview-mcp` finds what an assistant asks for, however it writes it ([#6075](https://github.com/sceneview/sceneview/pull/6075)).** `get_api_surface` takes several names, full paths and members, returns a class with its members, and gives the import that compiles for `Quaternion`, `Anchor` or `Frame`. Without filters it is an index that fits in an answer. `get_sample` finds a sample without its exact id, and `debug_issue` understands "the model is not visible".
