<!-- category: Fixed -->
- **Android AR keeps the last camera view visible through system overlays ([#4493](https://github.com/sceneview/sceneview/issues/4493)).** SceneView lets pending camera draws finish without blocking the host’s pause callback. A quick return cancels the pending ARCore pause and keeps the camera running.
