<!-- category: Fixed -->
- **iOS demo: Rerun replay frames the point cloud ([#4117](https://github.com/sceneview/sceneview/issues/4117)).** Replay framing now includes the visible point map, with Android's robust bounds rejecting stray outliers, so a scan whose points reach past the camera trail is no longer cut off. Hidden layers do not enlarge the frame.
