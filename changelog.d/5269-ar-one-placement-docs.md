<!-- category: Changed -->
- **Android AR manual placement.** `PlacementScene` and `WallPlacementScene` now emit a deprecation warning with a migration path to `AutoPlacementScene`. Existing calls and binary signatures remain compatible.
- **Android AR placement guidance.** The docs, SceneView skill and MCP lead with automatic placement at the asset's real size, screen-wide gestures, the 600 ms estimated-floor fallback and `state.recenter()`. Dragging past detected plane edges is described as the opt-in `state.allowsOffPolygonFloorDrag`.
