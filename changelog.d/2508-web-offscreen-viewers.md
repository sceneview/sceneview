<!-- category: Fixed -->
- **Web viewers pause when scrolled out of view or collapsed.** The camera and animations resume where they left off, and video textures catch up. Snapshots and `onFrame` still work off-screen. Calling `canvas.captureStream()` after the viewer is ready keeps it drawing off-screen until disposal. Background tabs follow the browser's animation frame schedule.
- **Changing the lighting on the web releases the old textures.** `setEnvironment` leaves a pending skybox intact. Removing a light with `removeNode` switches it off immediately.
