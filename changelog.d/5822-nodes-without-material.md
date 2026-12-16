<!-- category: Fixed -->
- **Android nodes without a material ([#5822](https://github.com/sceneview/sceneview/issues/5822)).** A mesh or shape such as `CubeNode()` could crash Filament under soft shadows. Primitives without a material now use an opaque unlit grey that supports the shadow pass.
