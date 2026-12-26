<!-- category: Added -->
- **`validate_code` finds two bugs that compile and only show on a device ([#5991](https://github.com/sceneview/sceneview/pull/5991)).** `api/change-without-render`: a material, a clip or a pose changed by hand in a `SceneView` at rest, with nothing to ask for a frame. `ar/anchor-replaced`: a second tap that replaces an anchor and loses the model. Both read the SceneView version of the snippet, and stay silent when they are not sure.

<!-- category: Fixed -->
- **`sceneview-mcp` answers follow their own rules ([#5991](https://github.com/sceneview/sceneview/pull/5991)).** The AR guides wrap `AnchorNode` in `key(anchor)`, the material guide shows how to recolor a model while it is on screen, `debug_issue` recognizes "my GLB is not loading", `validate_code` no longer flags an `apply` that keeps the node for a later change, and `search_android_docs` leaves out the download log of the `android` CLI.
