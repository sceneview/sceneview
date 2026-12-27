<!-- category: Fixed -->
- **A stalled depth stream no longer leaves AR models hidden on Android ([#5992](https://github.com/sceneview/sceneview/issues/5992)).** SceneView clears the mask after more than 300 ms of camera time without a new depth image. The next image restores occlusion immediately, even if it arrives late.
