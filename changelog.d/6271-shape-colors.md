<!-- category: Added -->
- **Color shapes directly in Android 3D and AR.** Write `SphereNode(color = Color.Red)` and add `metallic`, `roughness` or `reflectance` for the finish. SceneView updates the material as the color changes, handles transparency and releases it with the node. Existing `materialInstance` calls keep working.
