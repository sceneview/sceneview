<!-- category: Fixed -->
- A settled web scene repaints when an unregistered ancestor moves a visible node.
- The web helpers `modelViewer` and `modelViewerAutoRotate` resolve after the initial model loads. If loading fails, even when a 3MF model part exceeds 128 MiB uncompressed, the promise rejects with the original error. Call `error.viewer.loadModel(url)` to retry or `error.viewer.dispose()` to release the viewer.
