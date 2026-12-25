<!-- category: Fixed -->
- **Android model bounds ([#6011](https://github.com/sceneview/sceneview/pull/6011)).** Measurements now follow primitive indices, signed normalized positions and the joint influences Filament draws. Synchronous loads limit vertex work and fall back to conservative bounds for large meshes. The start pose falls back to the rest pose when Filament rejects a clip.
