<!-- category: Changed -->
- **Android AR manual placement.** `PlacementScene` and `WallPlacementScene` now emit a deprecation warning with a migration path to `AutoPlacementScene`. The APIs remain available throughout 4.x. Builds with `allWarningsAsErrors` can add `@Suppress("DEPRECATION")` at legacy call sites during migration.
- **Android AR placement guidance.** The docs, SceneView skill and MCP lead with automatic placement at the asset's real size, screen-wide gestures, the 600 ms estimated-floor fallback and `state.recenter()`. Dragging past detected plane edges is described as the opt-in `state.allowsOffPolygonFloorDrag`.

<!-- category: Fixed -->
- **MCP scene generation.** AR prompts that mention a floor, ground or plane now use the real surface without adding an opaque 5 × 5 m plane. Use “airplane” or “jet” to request an aircraft in AR.
