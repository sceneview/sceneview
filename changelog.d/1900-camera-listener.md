<!-- category: Changed -->
<!-- breaking -->
- **Spatial audio follows the camera and pauses with the screen in 3D and AR.** Use `AudioListener(position = Position())` to listen from the origin while turning with the camera. Pass `pauseOnStop = false` to manage background playback yourself.
