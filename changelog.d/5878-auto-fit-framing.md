<!-- category: Fixed -->
- **Android camera auto-fit now frames the full model.** Since 4.10.0, `SceneView(autoFitContent = true)` could frame content far too wide, off-centre or cropped. Auto-fit and `CameraNode.fitToBounds` now use the correct lens units, and auto-fit measures each mesh in world space and refits on resize only when the visible aspect ratio changes.
