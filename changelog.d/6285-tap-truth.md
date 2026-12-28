<!-- category: Fixed -->
- **Changing the orbit radius during a drag no longer throws the camera off course.** When `rememberCameraManipulator` rebuilds the default orbit on the same camera, a drag or pinch starts again where the fingers are. A fling stops with the old orbit.
- **Leaving the screen cancels pending `onPartTap` callbacks.** Pausing a 3D or AR scene also cancels a tap that Android has already confirmed while SceneView is still reading the mesh.
