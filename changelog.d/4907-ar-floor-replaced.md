<!-- category: Fixed -->
- **On Android, `AutoPlacementModel` can recover a lost anchor even when ARCore stops tracking the original plane.** The new plane must cover the last tracked spot. Apps that draw with their own `AnchorNode` still handle stopped anchors themselves.
