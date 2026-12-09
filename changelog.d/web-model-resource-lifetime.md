<!-- category: Fixed -->
- **Web model destruction during resource loading.** Removed model nodes leave the scene immediately, while their native assets remain alive until resource loading stops. Failed loads and viewer teardown cancel decoding and release assets and texture providers exactly once.
