<!-- category: Added -->
<!-- breaking -->
- **Play and scrub a camera path with `SceneView(cameraPath = player)`.** A paused seek wakes the view. Remove the player to restore camera gestures and automatic framing. If you passed every argument positionally, name the last one `content = …`.
