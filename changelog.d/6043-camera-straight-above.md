<!-- category: Fixed -->
- **A camera placed exactly above or below its target now shows the scene from the start ([#6043](https://github.com/sceneview/sceneview/pull/6043)).** With `rememberCameraManipulator` or `DefaultCameraManipulator`, its transform was `NaN` until the first drag. World `+X` is now on the right of the image.
