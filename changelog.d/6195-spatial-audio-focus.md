<!-- category: Fixed -->
- **Spatial sounds on Android pause for calls and stay paused when headphones disconnect ([#6195](https://github.com/sceneview/sceneview/issues/6195)).** All scenes share one audio focus request. Navigation prompts can lower the volume, and only interrupted sounds resume after a call. Use `SpatialAudioNode(source, mixWithOthers = true)` for ambience over the user's music.
