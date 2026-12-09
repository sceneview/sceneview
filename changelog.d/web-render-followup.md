<!-- category: Fixed -->
- A settled web scene repaints when an unregistered ancestor moves a visible node.
- The web helpers `modelViewer` and `modelViewerAutoRotate` resolve after the initial model loads. A failed load frees the viewer and rejects the promise, including when a 3MF model part exceeds 128 MiB uncompressed.
