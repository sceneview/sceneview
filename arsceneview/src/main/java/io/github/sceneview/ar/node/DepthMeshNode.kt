package io.github.sceneview.ar.node

import android.os.SystemClock
import androidx.annotation.MainThread
import com.google.android.filament.Engine
import com.google.android.filament.IndexBuffer
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
import com.google.android.filament.RenderableManager.PrimitiveType
import com.google.android.filament.VertexBuffer
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.ArMeshUploads
import io.github.sceneview.ar.arcore.DEFAULT_DEPTH_EDGE_THRESHOLD_METERS
import io.github.sceneview.ar.arcore.DEFAULT_DEPTH_MESH_STRIDE
import io.github.sceneview.ar.arcore.DepthMeshGeometry
import io.github.sceneview.ar.arcore.acquireRequestedDepthImage
import io.github.sceneview.ar.arcore.buildDepthMeshGeometry
import io.github.sceneview.ar.arcore.transform
import io.github.sceneview.isValid
import io.github.sceneview.math.Transform
import io.github.sceneview.node.MeshNode
import java.nio.ByteOrder

/**
 * A renderable Filament mesh built from the live ARCore environment depth image, with
 * edge-discontinuity culling so triangles never stretch across depth jumps.
 *
 * `DepthMeshNode` is the SceneView equivalent of Google's
 * [arcore-depth-lab](https://github.com/googlesamples/arcore-depth-lab) `ScreenSpaceDepthMesh`. It
 * reifies the depth image as actual geometry inside the Filament scene so virtual objects can
 * **cast shadows onto the real world**, the mesh can carry a scan / pulse / x-ray material,
 * and the same vertex/index buffers can be re-used as a static collider for a depth-driven
 * physics rig (see [#1713](https://github.com/sceneview/sceneview/issues/1713)).
 *
 * The mesh is anchored in ARCore **camera space**: its world transform is updated each frame to
 * follow the camera pose, so the (camera-space) vertices appear at the right place in the world.
 *
 * Requires the [Session] to be configured with a depth mode — either [Config.DepthMode.AUTOMATIC]
 * or [Config.DepthMode.RAW_DEPTH_ONLY]. The mesh stays empty until both depth is available *and*
 * the camera is in [TrackingState.TRACKING].
 *
 * Threading: depth sampling + Filament buffer uploads run on the AR frame thread (the rendering
 * thread). Do not poke the node from a background coroutine.
 *
 * ### Cost
 *
 * Rebuilding the mesh involves a full pass over the depth image, an unprojection per sample, and
 * a full upload to Filament. This is **expensive**: by default the rebuild rate is rate-limited
 * to one rebuild every [refreshIntervalMs] (200 ms = 5 Hz). Tune up or down depending on whether
 * you want a "live" depth surface or a coarser, cheaper one.
 *
 * ### Mesh density
 *
 * Each [stride] depth samples become one vertex of a triangulated grid. Higher [stride] = fewer
 * vertices = faster rebuild = lower visual fidelity. The default ([DEFAULT_DEPTH_MESH_STRIDE]) is
 * tuned for the 160×90 ARCore depth image.
 *
 * @param engine                The Filament [Engine].
 * @param refreshIntervalMs     Minimum interval, in milliseconds, between two mesh rebuilds. The
 *                              actual rebuild is gated by ARCore frame delivery, so the effective
 *                              rate cannot exceed ARCore's frame rate (~30 Hz).
 * @param stride                Pixel stride between samples used as vertices. Default
 *                              [DEFAULT_DEPTH_MESH_STRIDE]. Use 1 for full-resolution depth (slow);
 *                              use a larger value to coarsen the mesh.
 * @param edgeThresholdMeters   Maximum Z-distance between two neighbouring depth samples before the
 *                              spanning triangle is culled. Default
 *                              [DEFAULT_DEPTH_EDGE_THRESHOLD_METERS] = 10 cm.
 * @param materialInstance      Optional caller-owned material. Defaults to [MeshNode]'s shared opaque
 *                              unlit grey. Supply a transparent shadow receiver to show only shadows.
 * @param builder               Hook into the underlying [RenderableManager.Builder] for cast/receive
 *                              shadow flags, layer mask, etc.
 * @param onMeshRebuilt         Invoked, on the AR frame thread, every time the mesh is rebuilt.
 *                              Receives the freshly-computed [DepthMeshSnapshot] — vertex positions
 *                              and triangle indices in **camera space**. Use this to feed a physics
 *                              collider (#1713), a debug overlay, or any other downstream consumer.
 */
open class DepthMeshNode(
    engine: Engine,
    var refreshIntervalMs: Long = DEFAULT_REFRESH_INTERVAL_MS,
    var stride: Int = DEFAULT_DEPTH_MESH_STRIDE,
    var edgeThresholdMeters: Float = DEFAULT_DEPTH_EDGE_THRESHOLD_METERS,
    materialInstance: MaterialInstance? = null,
    builder: RenderableManager.Builder.() -> Unit = {},
    onMeshRebuilt: ((DepthMeshSnapshot) -> Unit)? = null,
) : MeshNode(
    engine = engine,
    primitiveType = PrimitiveType.TRIANGLES,
    vertexBuffer = createPositionBuffer(engine, INITIAL_VERTEX_CAPACITY),
    indexBuffer = createIndexBuffer(engine, INITIAL_INDEX_CAPACITY),
    // No vertex yet, and Filament aborts the process on an empty box.
    boundingBox = computeAabb(FloatArray(0)),
    // MeshNode binds primitive 0 before build(). setGeometryAt keeps that binding on every upload.
    materialInstance = materialInstance,
    builder = builder,
) {
    /**
     * Most recently built depth mesh, or `null` until the first successful rebuild.
     *
     * Vertices are in **ARCore camera space** at the time of the rebuild. Use
     * [DepthMeshSnapshot.worldTransform] to get world-space positions even while rendering
     * an earlier mesh.
     *
     * Threading: read and write on the render / AR-frame thread only (#1811). Reading from a
     * background coroutine is **unsupported** — the field may be torn or stale.
     */
    @get:MainThread
    var latestSnapshot: DepthMeshSnapshot? = null
        @MainThread protected set

    /**
     * Tracks the elapsed time since boot of the last successful rebuild so [refreshIntervalMs] can gate
     * the next one. Render-thread only (#1811).
     *
     * Initialised to `0L` — **not** `Long.MIN_VALUE`. With `Long.MIN_VALUE` the expression
     * `now - lastRebuildTimestampMs` overflows in two's complement to a large **negative** value
     * on every frame, so the `< refreshIntervalMs` guard fires forever and [latestSnapshot] is
     * never populated. Skip the interval check for the first rebuild (#2186).
     */
    private var lastRebuildTimestampMs: Long = 0L

    private val buffers = GrowableMeshBuffers(this, PrimitiveType.TRIANGLES)

    private val meshUploads = ArMeshUploads<Pair<DepthMeshGeometry, Transform?>>(
        label = "DepthMeshNode",
        maxStreams = 2,
        targetAlive = { !isDestroyed && engine.isValid },
        onDeferredUpload = { requestRender() },
        upload = { (geometry, transform), upload ->
            buffers.upload(geometry.positions, geometry.indices.size, upload) {
                it.put(geometry.indices)
            }
            if (transform != null) worldTransform = transform
        },
    )

    /**
     * Returns the current vertex buffer (live, may change across rebuilds when capacity grows).
     *
     * Exposed for downstream consumers (the #1713 physics collider) that need a stable handle to
     * the latest geometry. Read-only — never call [com.google.android.filament.Engine.destroyVertexBuffer]
     * on this; [destroy] handles the lifecycle.
     *
     * Threading: render-thread only (#1811). Filament buffer handles are scene-graph state and
     * must not be inspected from a background coroutine.
     */
    @get:MainThread
    val currentVertexBuffer: VertexBuffer get() = buffers.vertexBuffer

    /**
     * Returns the current index buffer (live, may change across rebuilds when capacity grows).
     *
     * Threading: render-thread only (#1811).
     */
    @get:MainThread
    val currentIndexBuffer: IndexBuffer get() = buffers.indexBuffer

    /**
     * Per-rebuild callback. Setter is render-thread only (#1811) — swapping the callback from a
     * background coroutine could race with the next invoke under the [update] call site.
     */
    @set:MainThread
    var onMeshRebuilt: ((DepthMeshSnapshot) -> Unit)? = onMeshRebuilt

    /**
     * The [io.github.sceneview.ar.physics.DepthCollider] built on this mesh, told of each rebuild
     * before [onMeshRebuilt].
     *
     * Its own slot: [onMeshRebuilt] is the app's, and `rememberDepthMesh` writes its parameter
     * into it after every composition. A collider that lived there was removed by the first one.
     */
    @set:MainThread
    internal var colliderListener: ((DepthMeshSnapshot) -> Unit)? = null

    /** Makes [snapshot] the latest one and tells the collider, then the app. */
    @MainThread
    internal fun publish(snapshot: DepthMeshSnapshot) {
        latestSnapshot = snapshot
        colliderListener?.invoke(snapshot)
        onMeshRebuilt?.invoke(snapshot)
    }

    /**
     * Pulls the latest depth image off [frame], rebuilds the mesh if [refreshIntervalMs] has
     * elapsed, and uploads the new geometry to Filament.
     *
     * Called by the AR scene each frame for every [DepthMeshNode] child — same protocol as
     * [PoseNode.update].
     *
     * No-ops when the camera is not tracking, when depth is off, not supported or not yet
     * computed, or when the refresh interval has not yet elapsed.
     *
     * Threading: must be called on the render / AR-frame thread (#1811). Calling it from a
     * background coroutine is **unsupported** — Filament JNI calls require the main / render
     * thread, and the depth-image acquire path is not re-entrant.
     */
    @MainThread
    open fun update(session: Session, frame: Frame) {
        val camera = frame.camera
        if (camera.trackingState != TrackingState.TRACKING) return

        val now = nowMs()
        if (lastRebuildTimestampMs != 0L && now - lastRebuildTimestampMs < refreshIntervalMs) return

        val depthImage = frame.acquireRequestedDepthImage(session) ?: return

        try {
            val depthWidth = depthImage.width
            val depthHeight = depthImage.height
            val plane = depthImage.planes[0]
            val rowStrideShorts = plane.rowStride / 2
            // ARCore packs DEPTH16 little-endian on every supported device — matches nativeOrder.
            val buffer = plane.buffer.order(ByteOrder.nativeOrder()).asShortBuffer()

            // ARCore reports intrinsics for the full-resolution CPU image; scale them to the
            // (smaller) depth image resolution.
            val intrinsics = camera.imageIntrinsics
            // Defensive guard (#1812): degenerate intrinsics (zero width/height or zero focal
            // length) would propagate through to `Inf` scales + an entirely poisoned snapshot.
            // ARCore is supposed to populate these for any tracking camera, but we surface a
            // clear error rather than silently corrupting [latestSnapshot] and every downstream
            // consumer (collider, hit-test, overlay).
            val intrinsicWidth = intrinsics.imageDimensions[0]
            val intrinsicHeight = intrinsics.imageDimensions[1]
            val rawFx = intrinsics.focalLength[0]
            val rawFy = intrinsics.focalLength[1]
            require(intrinsicWidth > 0 && intrinsicHeight > 0 && rawFx != 0f && rawFy != 0f) {
                "Invalid ARCore camera intrinsics for DepthMeshNode: width=$intrinsicWidth," +
                    " height=$intrinsicHeight, focal=($rawFx, $rawFy)." +
                    " ARCore must populate non-zero camera intrinsics while tracking."
            }
            val scaleX = depthWidth / intrinsicWidth.toFloat()
            val scaleY = depthHeight / intrinsicHeight.toFloat()
            val fx = rawFx * scaleX
            val fy = rawFy * scaleY
            val cx = intrinsics.principalPoint[0] * scaleX
            val cy = intrinsics.principalPoint[1] * scaleY

            val geometry = buildDepthMeshGeometry(
                depthBuffer = buffer,
                depthWidth = depthWidth,
                depthHeight = depthHeight,
                rowStrideShorts = rowStrideShorts,
                fx = fx,
                fy = fy,
                cx = cx,
                cy = cy,
                stride = stride.coerceAtLeast(1),
                edgeThresholdMeters = edgeThresholdMeters,
            )

            // These camera-space vertices and their pose must reach the renderable together.
            val transform = camera.pose.transform
            meshUploads.submit(geometry to transform)
            lastRebuildTimestampMs = now

            val snapshot = DepthMeshSnapshot(
                positions = geometry.positions,
                indices = geometry.indices,
                width = geometry.width,
                height = geometry.height,
                worldTransform = transform,
                timestampMs = System.currentTimeMillis(),
            )
            publish(snapshot)
        } finally {
            depthImage.close()
        }
    }

    /** Submit geometry without changing the node's pose. */
    @MainThread
    internal fun uploadGeometry(geometry: DepthMeshGeometry) {
        meshUploads.submit(geometry to null)
    }

    override fun destroy() {
        // Once only (#4259): a second call would free handles, material instances and an
        // entity id that may already belong to another node.
        if (isDestroyed) return
        meshUploads.discardPending()
        // Destroy the renderable BEFORE the buffers — otherwise Filament's bookkeeping yelps
        // about a renderable still referencing a freed VertexBuffer (#1123 same pattern).
        super.destroy()
        buffers.destroy()
    }

    /** Hook for tests — monotonic time since boot. */
    protected open fun nowMs(): Long = SystemClock.elapsedRealtime()

    companion object {
        /** Default rebuild rate, in milliseconds — 5 Hz, well below ARCore's ~30 Hz delivery. */
        const val DEFAULT_REFRESH_INTERVAL_MS: Long = 200L

        /** Initial capacity of the vertex buffer — chosen to fit a stride-4 mesh from a 160×90 depth image. */
        internal const val INITIAL_VERTEX_CAPACITY: Int = 1024

        /** Initial capacity of the index buffer — 6 indices per quad for the same stride-4 grid. */
        internal const val INITIAL_INDEX_CAPACITY: Int = 6 * 1024
    }
}

/**
 * Immutable per-rebuild snapshot of a [DepthMeshNode]'s geometry — exposed via
 * [DepthMeshNode.onMeshRebuilt] and [DepthMeshNode.latestSnapshot] so downstream consumers
 * (e.g. the #1713 depth-driven physics collider, debug overlays, point-cloud exporters) can read
 * the mesh data without poking the Filament internals.
 *
 * @property positions       Flat-packed vertex positions `[x0,y0,z0, x1,y1,z1, ...]` in **ARCore
 *                           camera space** at rebuild time. Multiply by [worldTransform] to get
 *                           world-space coordinates.
 * @property indices         Triangle indices (3 ints per triangle).
 * @property width           Grid width in vertices.
 * @property height          Grid height in vertices.
 * @property worldTransform  Camera pose at rebuild time, as a 4×4 column-major transform. Apply
 *                           to a camera-space [positions] vertex to get the world-space position.
 * @property timestampMs     Wall-clock timestamp (`System.currentTimeMillis`) at rebuild time.
 */
data class DepthMeshSnapshot(
    val positions: FloatArray,
    val indices: IntArray,
    val width: Int,
    val height: Int,
    val worldTransform: Transform,
    val timestampMs: Long,
) {
    val vertexCount: Int get() = positions.size / 3
    val triangleCount: Int get() = indices.size / 3

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DepthMeshSnapshot) return false
        return width == other.width &&
            height == other.height &&
            timestampMs == other.timestampMs &&
            worldTransform == other.worldTransform &&
            positions.contentEquals(other.positions) &&
            indices.contentEquals(other.indices)
    }

    override fun hashCode(): Int {
        var result = positions.contentHashCode()
        result = 31 * result + indices.contentHashCode()
        result = 31 * result + width
        result = 31 * result + height
        result = 31 * result + worldTransform.hashCode()
        result = 31 * result + timestampMs.hashCode()
        return result
    }
}
