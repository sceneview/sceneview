<!-- category: Fixed -->
- **A flicked AR object stops at the table edge ([#4837](https://github.com/sceneview/sceneview/issues/4837)).** In `AutoPlacementScene` and on editable AR nodes, you can drag an object from the floor onto a table. Once you let go, it slides at table height and stops at the detected edge, even when ARCore sees the floor behind it.
