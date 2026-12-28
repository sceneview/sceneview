<!-- category: Added -->
- **Android models and scans by path.** From 4.88, use `SceneView { ModelNode("models/chair.glb") }` for 3D, `AutoPlacementScene("models/chair.glb")` for AR or `SplatNode("scan.spz")` for a scan. Pass an asset path, file or URL. The last successful load stays visible during a switch. Use `onState` to show progress or handle a failure.
