<!-- category: Added -->
- **Put a Compose button in 3D or AR with `ViewNode { Button(onClick = onClick) { Text("Use gold") } }`.** In 4.87 the scene opens one shared window on demand. The panel inherits your theme, faces the camera unless you set `rotation`, ignores scene lighting and measures 250 dp per meter. The deprecated `ViewNode(windowManager = …)` overload keeps the previous behavior.
