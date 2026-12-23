<!-- category: Added -->
- `Model.startPoseBoundingBox`: the size of an animated model as it starts to play, for files whose rest pose is never shown ([#6010](https://github.com/sceneview/sceneview/issues/6010)).

<!-- category: Fixed -->
- A model with a part turned off the axes, or with normalised positions, no longer measures too large. `ModelNode.boundingBox`, `scaleToUnits`, `centerOrigin`, the collision shape and AR placement now use the box of its vertices, so such a model shows larger at the same `scaleToUnits` ([#6010](https://github.com/sceneview/sceneview/issues/6010)).
