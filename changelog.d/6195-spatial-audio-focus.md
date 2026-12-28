<!-- category: Added -->
- **A spatial sound can take over from the user's music on Android ([#6195](https://github.com/sceneview/sceneview/issues/6195)).** Pass `handleAudioFocus = true` to `SpatialAudioNode` for a soundtrack or a voice: the user's music stops, a call pauses the sound, which plays again after it, and unplugged headphones pause it. By default a sound still plays over the music. **Migration:** if you pass `apply` by position, name it: `apply = { … }`.

<!-- category: Fixed -->
- **`validate_code` checks the parameters of every SceneView composable.** It said nothing of an invented name on the ones outside its short list, such as `SpatialAudioNode(handleFocus = true)`, and took parameters of `SceneView` and `ARSceneView` on the 2.x names `Scene` and `ARScene`, which do not have them. A parameter that only a deprecated overload takes, such as `caps` on `TubeNode`, is now a warning that shows the current form, not an error.
