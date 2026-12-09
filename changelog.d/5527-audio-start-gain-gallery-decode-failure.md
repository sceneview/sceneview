<!-- category: Fixed -->
- **Spatial audio starts at its spatial gain on Android ([#5527](https://github.com/sceneview/sceneview/pull/5527)).** A `SpatialAudioNode` started before its clip was prepared stayed silent until the listener pose changed: preparing forced its volume to zero after the engine had set it.
- **Demo app: a gallery model that cannot be decoded shows the error card ([#5527](https://github.com/sceneview/sceneview/pull/5527)).** The viewer kept its spinner for good; it now offers Retry, and an unreadable file leaves the cache so the retry downloads it again.
