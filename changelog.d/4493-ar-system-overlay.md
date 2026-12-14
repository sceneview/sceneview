<!-- category: Fixed -->
- **Android AR keeps the last camera view visible through system overlays ([#4493](https://github.com/sceneview/sceneview/issues/4493)).** SceneView waits for pending camera draws before pausing ARCore, then holds the image until a fresh frame is ready on resume.
