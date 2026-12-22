<!-- category: Fixed -->
- **`Frame.depthImage()`, `rawDepthImage()` and `rawDepthConfidenceImage()` return `null` while the camera does not track yet.** ARCore throws `NotTrackingException` there, so an app that read depth on every frame, as the guide shows, could stop on its first ones. They already returned `null` when ARCore had no depth for the frame.
