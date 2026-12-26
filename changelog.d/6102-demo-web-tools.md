<!-- category: Fixed -->
- **The demo app tells TalkBack which model is selected and where to find an offscreen butterfly ([#6102](https://github.com/sceneview/sceneview/issues/6102)).** Resetting an unmeasured model now refers to its preview size.
- **The demo app opens the shared space without asking for camera access.** Pieces stay inside the floor. A photo alone no longer creates an empty 3D scan, and DXF plans use the same decimal separator throughout their labels and explain ± only when it appears.
- **The website viewer lights the model from the same direction as Android and Kotlin/JS.**
- **Select Wall in the Android placement demo and open “Get the code” for the wall recipe.** The same example in the docs and MCP keeps the photo's proportions inside the frame.
- **The MCP server checks arguments to `ShadowGround` and `AutoPlacementNode`.** It accepts child lights and imperative `LightNode` builders. `view_3d_model` reports non-HTTPS URLs before opening the viewer.
- **The cold-start script reports launch times without waiting for retired log messages.** Local and CI installs of Maestro now use the requested version, and the telemetry deployment guide applies the migration to the remote database.
