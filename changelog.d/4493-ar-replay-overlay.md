<!-- category: Tests -->
- **AR replay ([#4493](https://github.com/sceneview/sceneview/issues/4493)).** The CI emulator checks ten translucent overlays in one AR Image session. It reports PixelCopy timeouts, the first valid copy after resume and the longest gap between copies. Black frames, insufficient samples and resume gaps of 500 ms or more fail the check.
