<!-- category: Fixed -->
- `ShadowReceiverPlane`, and `groundShadows = true` in `AutoPlacementScene` and `PlacementScene`: where ARCore tracks one floor as several overlapping planes, the shadow is drawn once instead of once per plane, so it no longer turns into darker patches with hard edges ([#6001](https://github.com/sceneview/sceneview/issues/6001)).
