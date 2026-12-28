<!-- category: Changed -->
<!-- breaking -->
- **Spatial audio follows the camera and pauses with the screen in 3D and AR.** Pass `pauseOnStop = false` to manage playback yourself. Name a positional `apply` argument. `AudioListener(AudioListenerSource.Anchor(node))` now follows the node.
