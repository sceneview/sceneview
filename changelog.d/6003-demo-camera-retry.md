<!-- category: Fixed -->
- **AR placement — `AutoPlacementState` waits for a new camera frame after a session failure, and a late first frame ends `CAMERA_ERROR`.** A retry that resumes the same session no longer counts frames from before the failure, and a camera slower than the app's start-up deadline recovers by itself. The placed object keeps its anchor.
- **Android demo — Every automatic placement scene, including the recorded room and wall placement, shows “Try again” on the scene when the camera does not start.**
