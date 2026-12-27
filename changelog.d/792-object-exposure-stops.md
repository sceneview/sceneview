<!-- category: Added -->
- **Adjust the exposure of lit objects in AR.** Pass `objectExposure = 1f` to `ARSceneView` or `AutoPlacementScene` to double exposure, `-1f` to halve it or `0f` to reset it. The camera image stays the same. The deprecated `cameraExposure` overload keeps its original scale. [Add a slider](https://sceneview.dev/docs/recipes/camera-exposure/).
