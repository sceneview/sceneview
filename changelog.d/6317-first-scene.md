<!-- category: Performance -->
- **Android skips an unused material provider when opening a 3D screen ([#6317](https://github.com/sceneview/sceneview/issues/6317)).** `MaterialLoader` creates its gltfio provider only on first access, on the main thread. Models use their own provider. New `SceneView.*` sections in Android system traces show where the first frame spends time.
