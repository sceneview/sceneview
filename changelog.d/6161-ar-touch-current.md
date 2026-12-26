<!-- category: Fixed -->
- **`ARSceneView` calls the `onTouchEvent` you pass now, not the first one ([#6161](https://github.com/sceneview/sceneview/pull/6161)).** A new `onTouchEvent` lambda or a new `collisionSystem` passed at a recomposition was ignored for as long as the surface lived: taps went to the first callback. `SceneView` got the same fix in #6133.
