<!-- category: Fixed -->
- **Drag a small AR object even when your finger slips off it ([#6102](https://github.com/sceneview/sceneview/issues/6102)).** In `ARSceneView`, the first finger picks the object for a drag, twist or pinch. Crossing another model leaves it alone. Both Android scenes now process moves in order when Android delivers several at once.
