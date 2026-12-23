<!-- category: Fixed -->
- A model with a part turned off the axes no longer measures too large (up to three times on real files). `ModelNode.boundingBox`, `scaleToUnits`, `centerOrigin`, the collision shape and AR placement now use the box of its vertices, so such a model shows a little larger at the same `scaleToUnits` ([#6010](https://github.com/sceneview/sceneview/issues/6010)).
