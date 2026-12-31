<!-- category: Fixed -->
- **Android scans keep adapting under memory pressure.** SceneView tries a smaller first picture, then adds detail as the scene keeps rendering and memory comes back. A frame rate cap allows gradual growth, and a busy GPU can still reduce detail. A frame that comes late while the GPU keeps up costs no splats. `shownSplats` hides its splats even when the whole scan no longer fits.
- **Stationary scans let on-demand scenes rest.** Hiding a parent hides every batch of splats.

<!-- category: Removed -->
<!-- breaking -->
- **Android `SplatNode` no longer exposes `positionScaleTexture`, `colorOpacityTexture`, `rotationScaleTexture` or `orderTexture`.** For a custom material, pass textures you create from `splatCloud` with `SplatBuffers` to `MaterialLoader.createSplatInstance`.
