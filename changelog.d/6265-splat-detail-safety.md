<!-- category: Fixed -->
- **Android keeps the current scan when changing detail would exhaust the heap.** Textures an app reads from `SplatNode` stay valid until the node is destroyed.
- **Stationary scans let on-demand scenes rest.** A frame rate cap no longer costs scan detail, and hiding a parent hides every batch of splats.
