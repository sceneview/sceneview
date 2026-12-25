<!-- category: Changed -->
- **`SceneView` parameters documented once, simpler engine teardown and camera moves ([#6039](https://github.com/sceneview/sceneview/pull/6039)).** Each `SceneView` parameter had two descriptions; there is now one. The code that destroys the engine and plays camera moves no longer keeps the same state twice. The public API and the behaviour are unchanged.
