<!-- category: Fixed -->
- **The Android editing ring follows the object ([#3740](https://github.com/sceneview/sceneview/issues/3740)).** `NodeEditingOverlay` projects the ring and arrow in the plane of the twist, even when the object tilts. For visibility on white walls, the default accent changes from `#A4C1FF` to `#6288FF`. Every stroke gets a thin contrasting edge, even with custom colors.
- **On walls, `AutoPlacementModel` now shows the twist angle and pinch percentage by default.** To keep the ring and avoid a second percentage, hide your own label during `PlacementPhase.ADJUSTING`.
- **Demo app: Turn a picture on a wall with two fingers.** The ring lies flat against the wall and shows how far you turned the picture. Pinch to see its size as a percentage.
