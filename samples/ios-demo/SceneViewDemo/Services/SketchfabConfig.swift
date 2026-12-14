import Foundation

/// Public proxy configuration. The Sketchfab token exists only in the Worker.
enum SketchfabConfig {
    // TODO: use https://sketchfab.sceneview.dev/v3/ after the custom domain is configured.
    static let SKETCHFAB_PROXY_BASE_URL = "https://sketchfab-proxy.mcp-tools-lab.workers.dev/v3/"
    static let baseURL = URL(string: SKETCHFAB_PROXY_BASE_URL)!

    /// Explore and streamed demos require no client-side credentials.
    static let isAvailable = true

    /// Maximum cache size on disk, in bytes (500 MB).
    static let maxCacheBytes: Int64 = 500 * 1024 * 1024

    /// Per-model streaming ceiling, in bytes (512 MB). A single model above this
    /// is either hostile or a mistake — refuse it before streaming rather than
    /// fill the disk. Mirrors the Android `NetworkModelDownloader.MAX_MODEL_BYTES`
    /// guard (#2645 / #2700).
    static let maxModelBytes: Int = 512 * 1024 * 1024

    /// Subdirectory under `Caches/` where downloaded GLB files live.
    static let cacheDirectoryName = "sketchfab"
}
