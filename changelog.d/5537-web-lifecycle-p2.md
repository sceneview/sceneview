<!-- category: Fixed -->
- **Web node destruction:** destroying a parent releases every descendant, including splat resources. Geometry nodes remove their meshes immediately and release their own assets once resource loading stops, preserving other nodes.
- **Web model loading:** `loadModel()` and `addModelNode()` reject their JavaScript promises on HTTP, parse or resource failures and on cancellation, replacement or viewer disposal.
- **Web planes:** plane geometry uses the configured X/Z dimensions and upward-facing normals and winding, matching its picking bounds without changing native geometry generators.
