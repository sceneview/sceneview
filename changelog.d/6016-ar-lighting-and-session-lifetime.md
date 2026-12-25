<!-- category: Fixed -->
- **Changing the lighting during AR.** `ARSceneView` applies estimates to the current environment and main light. Replacing an environment with `rememberEnvironment(key = …)` could leave the next frame reading a destroyed indirect light.
- **Reusing an AR light.** Switching a main light off and back on, or alternating between two lights, no longer compounds the previous color and intensity estimate.
- **Shared lights.** A main or fill light leaves a shared scene when its last user leaves, even when both slots or multiple views use the same `LightNode`.
- **On-demand rendering.** Adding or removing a light in `SceneView` or `ARSceneView` refreshes every view of the scene, so idle views no longer show stale lighting.
- **Shared environments.** Closing one view restores the remaining view's indirect light and skybox, including when both views use the same environment.
- **Failed AR session setup.** If configuration or `onSessionCreated` throws, SceneView closes the rejected ARCore session.
- **Retrying AR.** If the rejected session takes unusually long to close, the waiting session resumes automatically once the camera is free.
- **Runtime image tracking.** Adding or clearing images after a session closes no longer tries to reconfigure that session.
