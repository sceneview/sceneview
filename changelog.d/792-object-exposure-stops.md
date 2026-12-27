<!-- category: Added -->
- **Brighter or darker objects in AR, with one number ([#792](https://github.com/sceneview/sceneview/issues/792)).** Pass `objectExposure = 1f` to `ARSceneView` or `AutoPlacementScene` to double the exposure of the lit objects, `-1f` to halve it, `0f` to change nothing. The camera image stays the same. [Add a slider](https://sceneview.dev/docs/recipes/camera-exposure/).

<!-- category: Changed -->
- **`ARSceneView(cameraExposure = …)` is deprecated.** It still compiles and keeps its absolute scale, which draws lit objects white. Remove it: its value has no meaning in stops ([migration](https://sceneview.dev/docs/migration/)).
