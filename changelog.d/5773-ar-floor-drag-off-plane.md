<!-- category: Added -->
- **AR: apps can opt into dragging a floor placement beyond the detected plane.** Set `AutoPlacementState.allowsOffPolygonFloorDrag = true` to keep sliding at the object's height up to 5 m away. By default, floor drags stay inside detected polygons within 3 m. The flag leaves initial placement and wall dragging unchanged.
- **AR: `AutoPlacementScene` accepts session hooks and viewport controls.** Use `cameraStream`, `surfaceType`, `isOpaque`, `sessionConfiguration`, `onSessionCreated`, `onSessionResumed`, `onSessionPaused`, `onSessionUpdated`, `onSessionFailure` and `lifecycle` as in `ARSceneView`. The `sceneContent` slot can show nodes such as a resolved cloud anchor before placement.

<!-- category: Changed -->
- **AR: `AutoPlacementScene` gestures work anywhere on screen by default.** Drag with one finger, twist or pinch with two, and double-tap to toggle between 100% and the last resized scale. A tap on empty space still deselects.
- **Android demo: AR Placement turns on floor dragging beyond the detected area.** If the only surface detected is a low table, the object can slide past its edge at table height. Choose Floor or Wall before opening the camera. The old `ar-pose`, `placement-scene`, `?tab=free-pose` and `?tab=one-call` links open the Floor chooser.
