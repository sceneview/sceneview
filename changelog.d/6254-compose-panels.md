<!-- category: Added -->
- **Put a Compose button in 3D or AR with `ViewNode { Button(onClick = onClick) { Text("Use gold") } }`.** In 4.87 the scene opens one shared window on demand. The panel inherits your theme, faces the camera unless you set `rotation` and ignores scene lighting. At scale 1, `SceneView` uses 250 dp per meter and `ARSceneView` uses 600 dp per meter, including under anchors. At the AR root, a panel without `position` appears one meter in front of the camera and stays there until a new AR session starts. An explicit `pxPerUnits` still takes precedence. The deprecated `ViewNode(windowManager = …)` keeps its previous defaults.

<!-- category: Fixed -->
- **Button presses in a `ViewNode` now show up in 3D and AR.** The panel refreshes through the ripple on press, release and cancellation, then stops drawing when idle.
