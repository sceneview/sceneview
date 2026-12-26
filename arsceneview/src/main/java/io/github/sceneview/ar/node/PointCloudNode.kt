package io.github.sceneview.ar.node

import android.os.SystemClock
import androidx.annotation.MainThread
import com.google.android.filament.Engine
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
import com.google.android.filament.RenderableManager.PrimitiveType
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.ArMeshUpload
import io.github.sceneview.ar.ArMeshUploads
import io.github.sceneview.ar.arcore.buildPointCloudPositions
import io.github.sceneview.isValid
import io.github.sceneview.node.MeshNode

/**
 * A renderable, in-scene point cloud built from ARCore's live tracking feature points.
 *
 * `PointCloudNode` is the SceneView equivalent of AR Foundation's `ARPointCloudManager`: it
 * consumes [Frame.acquirePointCloud] every frame and renders the surviving feature points as a
 * Filament [PrimitiveType.POINTS] primitive. The rendering logic was previously available only as
 * debug telemetry through `RerunBridge.logPointCloud` — this node makes it a first-class scene
 * object usable for debug overlays, "scanning" visual feedback, procedural-art demos, and
 * surfacing tracking quality to the user.
 *
 * The points returned by ARCore are already in **world space**, so the node keeps the identity
 * transform — it does not follow the camera. Each point also carries a `[0, 1]` confidence value;
 * points below [confidenceThreshold] are filtered out before upload.
 *
 * Threading: [update] pulls the point cloud and uploads the Filament buffers on the AR frame /
 * render thread. Do not poke the node from a background coroutine — Filament JNI calls require the
 * main / render thread.
 *
 * ### Point size
 *
 * [MeshNode]'s shared opaque unlit grey draws [PrimitiveType.POINTS] as one-pixel dots.
 * Pass a [materialInstance] from `MaterialLoader.createUnlitColorInstance(...)` to change the
 * colour. Variable point sizes require a custom material that writes `gl_PointSize`.
 *
 * ### Refresh rate
 *
 * By default the cloud is rebuilt on **every** tracked frame (`refreshIntervalMs = 0`), preserving
 * the original behavior. Each rebuild allocates a `FloatArray` of surviving positions plus two
 * direct `ByteBuffer`s for the Filament upload (Filament copies asynchronously, so the upload
 * buffers cannot be safely pooled). On a device tracking hundreds of points
 * at 30–60 Hz that churn is measurable. Set [refreshIntervalMs] to a non-zero value (e.g. `200` =
 * 5 Hz, matching [DepthMeshNode]) to rate-limit the rebuild and cut that per-frame allocation. The
 * point cloud is debug/scanning telemetry, so a lower refresh rate is usually imperceptible.
 *
 * @param engine               The Filament [Engine].
 * @param confidenceThreshold  Minimum ARCore confidence in `[0, 1]` for a feature point to be
 *                             rendered. `0` keeps every point; raise it to drop noisy,
 *                             low-confidence points. Default [DEFAULT_CONFIDENCE_THRESHOLD].
 * @param refreshIntervalMs    Minimum interval, in milliseconds, between two cloud rebuilds.
 *                             `0` (the default) rebuilds every tracked frame — the original,
 *                             byte-for-byte behavior. A positive value rate-limits the rebuild
 *                             (and its per-frame allocation) the same way [DepthMeshNode] does; the
 *                             effective rate is still capped by ARCore's frame delivery (~30 Hz).
 * @param materialInstance     Optional caller-owned material applied to the cloud.
 * @param builder              Hook into the underlying [RenderableManager.Builder] for layer
 *                             mask, priority, etc.
 * @param onPointCloudUpdated  Invoked, on the AR frame thread, every time the cloud is rebuilt.
 *                             Receives the number of points that cleared [confidenceThreshold] —
 *                             use it to show a "tracking quality" indicator.
 */
open class PointCloudNode(
    engine: Engine,
    var confidenceThreshold: Float = DEFAULT_CONFIDENCE_THRESHOLD,
    var refreshIntervalMs: Long = DEFAULT_REFRESH_INTERVAL_MS,
    materialInstance: MaterialInstance? = null,
    builder: RenderableManager.Builder.() -> Unit = {},
    onPointCloudUpdated: ((pointCount: Int) -> Unit)? = null,
) : MeshNode(
    engine = engine,
    primitiveType = PrimitiveType.POINTS,
    vertexBuffer = createPositionBuffer(engine, INITIAL_POINT_CAPACITY),
    indexBuffer = createIndexBuffer(engine, INITIAL_POINT_CAPACITY),
    // No vertex yet, and Filament aborts the process on an empty box.
    boundingBox = computeAabb(FloatArray(0)),
    materialInstance = materialInstance,
    builder = builder,
) {
    /**
     * Number of points in the most recent successful [update]. `0` until the first point cloud
     * is acquired. Rendering can briefly lag behind this count. Render-thread only.
     */
    @get:MainThread
    var pointCount: Int = 0
        @MainThread protected set

    /**
     * Per-update callback. Setter is render-thread only — swapping the callback from a background
     * coroutine could race with the next invoke under the [update] call site.
     */
    @set:MainThread
    var onPointCloudUpdated: ((pointCount: Int) -> Unit)? = onPointCloudUpdated

    /**
     * Wall-clock time of the last successful rebuild so [refreshIntervalMs] can gate the next one.
     * Render-thread only.
     *
     * Initialised to `0L` — **not** `Long.MIN_VALUE`: with `Long.MIN_VALUE`, `now - last` overflows
     * to a large negative value so the `< refreshIntervalMs` guard would fire forever and the cloud
     * would never populate (the #2186 trap proven by [DepthMeshNode]). `0L` means "never rebuilt",
     * and with the default `refreshIntervalMs = 0` the guard never trips at all.
     */
    private var lastRebuildTimestampMs: Long = 0L

    private val buffers = GrowableMeshBuffers(this, PrimitiveType.POINTS)

    private val meshUploads = ArMeshUploads<FloatArray>(
        label = "PointCloudNode",
        maxStreams = 2,
        targetAlive = { !isDestroyed && engine.isValid },
        onDeferredUpload = { requestRender() },
        upload = ::uploadPoints,
    )

    /**
     * Pulls the latest feature point cloud off [frame], filters it by [confidenceThreshold], and
     * uploads the surviving points to Filament.
     *
     * Called by the AR scene each frame for every [PointCloudNode] child — same protocol as
     * [DepthMeshNode.update]. No-ops when the camera is not tracking or when the point cloud
     * cannot be acquired (depth API not ready, etc.).
     *
     * Threading: must be called on the render / AR-frame thread. Filament JNI calls require the
     * main / render thread.
     */
    @MainThread
    open fun update(session: Session, frame: Frame) {
        if (frame.camera.trackingState != TrackingState.TRACKING) return

        // Rate-limit gate (AR8 / #2263). With the default refreshIntervalMs = 0 this never trips,
        // so the cloud rebuilds every tracked frame exactly as before. A positive interval skips
        // the acquire + buildPointCloudPositions FloatArray + 2× direct-ByteBuffer upload on
        // frames inside the window — the per-frame allocation the hot-path audit flagged.
        val now = nowMs()
        if (pointCloudRebuildThrottled(now, lastRebuildTimestampMs, refreshIntervalMs)) return

        val positions = runCatching {
            frame.acquirePointCloud().use { cloud ->
                buildPointCloudPositions(cloud.points, confidenceThreshold)
            }
        }.getOrNull() ?: return

        meshUploads.submit(positions)
        lastRebuildTimestampMs = now
        pointCount = positions.size / 3
        onPointCloudUpdated?.invoke(pointCount)
    }

    /** Hook for tests — monotonic time since boot. Mirrors [DepthMeshNode.nowMs]. */
    protected open fun nowMs(): Long = SystemClock.elapsedRealtime()

    private fun uploadPoints(positions: FloatArray, upload: ArMeshUpload) {
        val count = positions.size / 3
        // POINTS still need an index buffer — a trivial 0,1,2,...,n-1 sequence.
        buffers.upload(positions, count, upload) { indices -> repeat(count) { indices.put(it) } }
    }

    override fun destroy() {
        // Once only (#4259): a second call would free handles, material instances and an
        // entity id that may already belong to another node.
        if (isDestroyed) return
        meshUploads.discardPending()
        // Destroy the renderable BEFORE the buffers so Filament's bookkeeping does not yelp about
        // a renderable still referencing a freed VertexBuffer (DepthMeshNode #1123 pattern).
        super.destroy()
        buffers.destroy()
    }

    companion object {
        /**
         * Default confidence cut-off. `0.2` drops the noisiest motion-stereo points on non-LiDAR
         * Pixels while keeping enough of the cloud to be visually useful.
         */
        const val DEFAULT_CONFIDENCE_THRESHOLD: Float = 0.2f

        /**
         * Default rebuild interval, in milliseconds. `0` = rebuild every tracked frame, preserving
         * the original per-frame behavior. Opt into a non-zero value (e.g. `200` = 5 Hz, the
         * [DepthMeshNode] default) to rate-limit the rebuild and its per-frame allocation.
         */
        const val DEFAULT_REFRESH_INTERVAL_MS: Long = 0L

        /** Initial buffer capacity (in points). ARCore typically tracks a few hundred points. */
        internal const val INITIAL_POINT_CAPACITY: Int = 256
    }
}

/**
 * Pure rate-limit decision for [PointCloudNode.update] (AR8 / #2263).
 *
 * Returns `true` when this frame's rebuild should be **skipped** because the configured
 * [refreshIntervalMs] window has not yet elapsed since [lastRebuildTimestampMs].
 *
 * A [refreshIntervalMs] of `0` (the default) is the "rebuild every frame" sentinel and is never
 * throttled — preserving the original byte-for-byte per-frame behaviour. Extracted as an
 * `internal` top-level function so the gate — including the `0` sentinel and the `lastRebuild = 0L`
 * first-frame case — can be pinned by a JVM unit test without ARCore / Filament, mirroring the
 * [DepthMeshNode] throttle and the #2186 overflow guard.
 *
 * @param now                   Elapsed time since boot (ms).
 * @param lastRebuildTimestampMs Time of the last successful rebuild (ms); `0L` = never rebuilt.
 * @param refreshIntervalMs     Minimum interval between rebuilds; `0` = never throttle.
 * @return `true` to skip this frame's rebuild, `false` to rebuild.
 */
internal fun pointCloudRebuildThrottled(
    now: Long,
    lastRebuildTimestampMs: Long,
    refreshIntervalMs: Long,
): Boolean = lastRebuildTimestampMs != 0L && refreshIntervalMs > 0L &&
    now - lastRebuildTimestampMs < refreshIntervalMs
