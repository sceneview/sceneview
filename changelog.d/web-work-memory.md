<!-- category: Fixed -->
- Web 3MF loading checks the model part's size before decoding and enforces a 128 MiB output limit during inflation.
- Static Kotlin/JS node scenes stop submitting GPU frames after settling and repaint when a node moves or is destroyed. Call `requestRender()` after changing Filament state directly.
- Web Gaussian splats sort on a worker and reuse their sort and upload buffers. Each completed sort updates the display during camera motion, and the next sort uses the latest camera position.
