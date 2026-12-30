<!-- category: Fixed -->
- **Android scans keep adapting under memory pressure.** SceneView tries a smaller first picture and retries even with a still camera. A frame rate cap allows gradual growth, and a busy GPU can still reduce detail.
- **Stationary scans let on-demand scenes rest.** Hiding a parent hides every batch of splats.

<!-- category: Removed -->
<!-- breaking -->
- **Android `SplatNode` no longer exposes `positionScaleTexture`, `colorOpacityTexture`, `rotationScaleTexture` or `orderTexture`.** For a custom material, pass textures you create from `splatCloud` with `SplatBuffers` to `MaterialLoader.createSplatInstance`.
