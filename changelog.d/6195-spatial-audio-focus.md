<!-- category: Added -->
- **A spatial sound can take over from the user's music on Android ([#6195](https://github.com/sceneview/sceneview/issues/6195)).** Pass `handleAudioFocus = true` to `SpatialAudioNode` for a soundtrack or a voice: the user's music stops, a call pauses the sound, which plays again after it, and unplugged headphones pause it. By default a sound still plays over the music.
