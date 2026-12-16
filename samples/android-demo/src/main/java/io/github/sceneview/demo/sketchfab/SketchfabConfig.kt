package io.github.sceneview.demo.sketchfab

import io.github.sceneview.demo.BuildConfig

/** Public proxy configuration. The Sketchfab token exists only in the Worker. */
object SketchfabConfig {
    // TODO: use https://sketchfab.sceneview.dev/v3/ after the custom domain is configured.
    const val SKETCHFAB_PROXY_BASE_URL = "https://sketchfab-proxy.mcp-tools-lab.workers.dev/v3/"
    const val BASE_URL: String = SKETCHFAB_PROXY_BASE_URL

    /** Explore and streamed demos require no client-side credentials. */
    const val isAvailable: Boolean = true

    /** Identifying UA; the Worker also sends its own UA and JSON Accept to Sketchfab. */
    val USER_AGENT: String = "SceneViewDemo/${BuildConfig.VERSION_NAME} (Android; +https://sceneview.dev)"

    /** Subdirectory under `Context.cacheDir` where downloaded GLB files live. */
    const val CACHE_DIR_NAME: String = "sketchfab"

    /** Maximum cache size on disk, in bytes (500 MB). */
    const val CACHE_MAX_BYTES: Long = 500L * 1024 * 1024

    /**
     * Subdirectory under `Context.cacheDir` for the OkHttp HTTP response cache
     * (JSON metadata only — search / feeds / model detail). Kept separate from
     * [CACHE_DIR_NAME] so the GLB binary LRU and the HTTP LRU don't interfere.
     */
    const val HTTP_CACHE_DIR_NAME: String = "sketchfab-http"

    /**
     * Maximum size of the OkHttp HTTP response cache, in bytes (10 MB). JSON
     * metadata responses are small; this is sized to comfortably hold many
     * feed/search pages so a "basic"-plan key hits the network — and its rate
     * limit — far less often (#2095).
     */
    const val HTTP_CACHE_MAX_BYTES: Long = 10L * 1024 * 1024
}
