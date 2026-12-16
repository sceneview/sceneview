<!-- category: Fixed -->
- **Web viewer releases primitive geometry when the scene is cleared or a model is loaded ([#5645](https://github.com/sceneview/sceneview/issues/5645)).** Rebuilding the scene frees the GPU resources used by the previous boxes, spheres and cylinders.
  Handles returned by `createBox()`, `createSphere()` and `createCylinder()` are no longer valid after `clearScene()` or `loadModel()`: using one now throws instead of doing nothing. Create the primitives again.
