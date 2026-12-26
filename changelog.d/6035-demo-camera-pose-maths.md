<!-- category: Changed -->
- **One camera pose type and shared AR polygon maths in the Android sample ([#6035](https://github.com/sceneview/sceneview/pull/6035)).** The sample's orbit cameras use the SDK's `CameraShot` instead of a copy of it, and the normal, centroid, quad and pose maths of its AR helpers are written once. No behaviour change.
