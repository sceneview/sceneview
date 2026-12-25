<!-- category: Fixed -->
- **Changing the lighting during AR.** `ARSceneView` now applies light estimates to the current environment and main light. Replacing an environment with `rememberEnvironment(key = …)` could leave the next frame reading a destroyed indirect light.
- **Shared scenes.** When `ARSceneView` leaves composition, it detaches its main light and asks the remaining views to redraw, even if the app keeps the light alive.
- **Failed AR session setup.** If configuration or `onSessionCreated` throws, SceneView closes the new ARCore session before retrying.
