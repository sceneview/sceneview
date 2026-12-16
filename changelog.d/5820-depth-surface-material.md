<!-- category: Fixed -->
- **Android AR depth surface ([#5820](https://github.com/sceneview/sceneview/issues/5820)).** Showing a depth mesh without a custom material could crash Filament when soft shadows were enabled. The mesh now uses an unlit grey material that supports the shadow pass.
