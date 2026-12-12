<!-- category: Fixed -->
- **Strict Android glTF loads report unsupported required material extensions ([#5619](https://github.com/sceneview/sceneview/issues/5619)).** `awaitModelInstance` now throws `UnsupportedGltfExtensionException` when a model requires `KHR_materials_dispersion`, `KHR_materials_specular` or `KHR_materials_volume`.
