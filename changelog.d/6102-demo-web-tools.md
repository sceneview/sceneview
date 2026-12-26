<!-- category: Fixed -->
- **The demo app tells TalkBack which model is selected and where to find an offscreen butterfly ([#6102](https://github.com/sceneview/sceneview/issues/6102)).** Resetting an unmeasured model now refers to its preview size.
- **The demo app opens Collaborative without camera access.** If you deny the camera in Cloud Anchors, you can still switch back. Tap near the edge of the floor and the piece moves inward just enough to fit.
- **The demo app no longer saves an empty 3D scan from a photo alone.** DXF plans use the same decimal separator throughout their labels and explain ± only when it appears.
- **Select Wall in the Android placement demo and open “Get the code” for the wall recipe.** The same example in the docs and MCP keeps the photo's proportions inside the frame.
- **The MCP server checks arguments to `ShadowGround` and both `AutoPlacementNode` overloads.** `view_3d_model` rejects non-HTTPS URLs before opening the viewer and shortens long addresses in error messages.
- **The cold-start script reports launch times without waiting for retired log messages.** Local and CI installers now use Maestro 2.11.0. The telemetry deployment guide applies the migration to the remote database.
