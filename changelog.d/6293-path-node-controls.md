<!-- category: Fixed -->
- **You can hide a model while its replacement loads on Android ([#6293](https://github.com/sceneview/sceneview/pull/6293)).** `ModelNode(path)` and `SplatNode(path)` keep following app changes to position, rotation and scale even if the new file fails to load. Rotating a model preserves the size you set with a pinch.
