package io.github.sceneview.ar.node

import androidx.annotation.MainThread
import com.google.android.filament.Box
import com.google.android.filament.Engine
import com.google.android.filament.IndexBuffer
import com.google.android.filament.Material
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
import com.google.android.filament.RenderableManager.PrimitiveType
import com.google.android.filament.VertexBuffer
import com.google.android.filament.VertexBuffer.AttributeType
import com.google.android.filament.VertexBuffer.VertexAttribute
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.arcore.DEFAULT_DEPTH_EDGE_THRESHOLD_METERS
import io.github.sceneview.ar.arcore.DEFAULT_DEPTH_MESH_STRIDE
import io.github.sceneview.ar.arcore.DepthMeshGeometry
import io.github.sceneview.ar.arcore.buildDepthMeshGeometry
import io.github.sceneview.ar.arcore.transform
import io.github.sceneview.math.Transform
import io.github.sceneview.node.MeshNode
import io.github.sceneview.safeDestroyIndexBuffer
import io.github.sceneview.safeDestroyMaterial
import io.github.sceneview.safeDestroyVertexBuffer
import io.github.sceneview.utils.readBuffer
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max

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
 * @param materialInstance      Optional caller-owned material. Defaults to an opaque unlit grey
 *                              surface. Supply a transparent shadow receiver to show only shadows.
 * @param builder               Hook into the underlying [RenderableManager.Builder] for cast/receive
 *                              shadow flags, layer mask, etc.
 * @param onMeshRebuilt         Invoked, on the AR frame thread, every time the mesh is rebuilt.
 *                              Receives the freshly-computed [DepthMeshSnapshot] — vertex positions
 *                              and triangle indices in **camera space**. Use this to feed a physics
 *                              collider (#1713), a debug overlay, or any other downstream consumer.
 */
open class DepthMeshNode private constructor(
    engine: Engine,
    var refreshIntervalMs: Long,
    var stride: Int,
    var edgeThresholdMeters: Float,
    materialInstance: MaterialInstance?,
    builder: RenderableManager.Builder.() -> Unit,
    onMeshRebuilt: ((DepthMeshSnapshot) -> Unit)?,
    private val fallbackMaterial: Material?,
) : MeshNode(
    engine = engine,
    primitiveType = PrimitiveType.TRIANGLES,
    vertexBuffer = createInitialVertexBuffer(engine),
    indexBuffer = createInitialIndexBuffer(engine),
    // Degenerate but non-empty AABB so Filament's precondition (#1783) passes before the first
    // valid depth frame populates the real bounds. A zero-sized box at the origin trips the
    // "AABB can't be empty, unless culling is disabled and the object is not a shadow caster/
    // receiver" check and SIGABRTs the process. A 1 mm half-extent is small enough to be a no-op
    // visually + for culling, large enough to satisfy Filament's `halfExtent > 0` precondition.
    // See [computeAabb] which clamps the initial zero-positions case to the same value.
    boundingBox = Box(0f, 0f, 0f, DEGENERATE_AABB_HALF_EXTENT_M, DEGENERATE_AABB_HALF_EXTENT_M, DEGENERATE_AABB_HALF_EXTENT_M),
    // MeshNode binds primitive 0 before build(). setGeometryAt keeps that binding on every upload.
    materialInstance = materialInstance ?: checkNotNull(fallbackMaterial).defaultInstance,
    builder = builder,
) {
    constructor(
        engine: Engine,
        refreshIntervalMs: Long = DEFAULT_REFRESH_INTERVAL_MS,
        stride: Int = DEFAULT_DEPTH_MESH_STRIDE,
        edgeThresholdMeters: Float = DEFAULT_DEPTH_EDGE_THRESHOLD_METERS,
        materialInstance: MaterialInstance? = null,
        builder: RenderableManager.Builder.() -> Unit = {},
        onMeshRebuilt: ((DepthMeshSnapshot) -> Unit)? = null,
    ) : this(
        engine, refreshIntervalMs, stride, edgeThresholdMeters, materialInstance, builder,
        onMeshRebuilt, if (materialInstance == null) createFallbackMaterial(engine) else null,
    )

    /**
     * Most recently built depth mesh, or `null` until the first successful rebuild.
     *
     * Vertices are in **ARCore camera space** at the time of the rebuild. Combine with the node's
     * current [worldTransform] to get world-space positions — or read [DepthMeshSnapshot.worldTransform]
     * which captures the camera pose at rebuild time.
     *
     * Threading: read and write on the render / AR-frame thread only (#1811). Reading from a
     * background coroutine is **unsupported** — the field may be torn or stale.
     */
    @get:MainThread
    var latestSnapshot: DepthMeshSnapshot? = null
        @MainThread protected set

    /**
     * Tracks the wall-clock time of the last successful rebuild so [refreshIntervalMs] can gate
     * the next one. Render-thread only (#1811).
     *
     * Initialised to `0L` — **not** `Long.MIN_VALUE`. With `Long.MIN_VALUE` the expression
     * `now - lastRebuildTimestampMs` overflows in two's complement to a large **negative** value
     * on every frame, so the `< refreshIntervalMs` guard fires forever and [latestSnapshot] is
     * never populated. `0L` means "never rebuilt" which is both semantically correct and safe
     * (any positive `now` will be > `refreshIntervalMs`). (#2186)
     */
    private var lastRebuildTimestampMs: Long = 0L

    /** Capacity (in vertices) of the currently-allocated [vertexBuffer]. Render-thread only. */
    private var allocatedVertexCount: Int = INITIAL_VERTEX_CAPACITY

    /** Capacity (in indices) of the currently-allocated [indexBuffer]. Render-thread only. */
    private var allocatedIndexCount: Int = INITIAL_INDEX_CAPACITY

    /**
     * Track owned buffers so [destroy] can free them. (The base [MeshNode] only owns the
     * renderable; reallocations done in [rebuildBuffersIfNeeded] would otherwise leak.)
     */
    private var ownedVertexBuffer: VertexBuffer = vertexBuffer
    private var ownedIndexBuffer: IndexBuffer = indexBuffer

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
    val currentVertexBuffer: VertexBuffer get() = ownedVertexBuffer

    /**
     * Returns the current index buffer (live, may change across rebuilds when capacity grows).
     *
     * Threading: render-thread only (#1811).
     */
    @get:MainThread
    val currentIndexBuffer: IndexBuffer get() = ownedIndexBuffer

    /**
     * Per-rebuild callback. Setter is render-thread only (#1811) — swapping the callback from a
     * background coroutine could race with the next invoke under the [update] call site.
     */
    @set:MainThread
    var onMeshRebuilt: ((DepthMeshSnapshot) -> Unit)? = onMeshRebuilt

    /**
     * Pulls the latest depth image off [frame], rebuilds the mesh if [refreshIntervalMs] has
     * elapsed, and uploads the new geometry to Filament.
     *
     * Called by the AR scene each frame for every [DepthMeshNode] child — same protocol as
     * [PoseNode.update].
     *
     * No-ops when the camera is not tracking, when depth is not supported / not yet computed, or
     * when the refresh interval has not yet elapsed.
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
        if (now - lastRebuildTimestampMs < refreshIntervalMs) return

        val depthImage = runCatching { frame.acquireDepthImage16Bits() }.getOrNull()
            ?: runCatching { frame.acquireRawDepthImage16Bits() }.getOrNull()
            ?: return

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

            uploadGeometry(geometry)
            // Track the camera pose at rebuild time so the node visually follows the camera.
            worldTransform = camera.pose.transform
            lastRebuildTimestampMs = now

            val snapshot = DepthMeshSnapshot(
                positions = geometry.positions,
                indices = geometry.indices,
                width = geometry.width,
                height = geometry.height,
                worldTransform = worldTransform,
                timestampMs = now,
            )
            latestSnapshot = snapshot
            onMeshRebuilt?.invoke(snapshot)
        } finally {
            depthImage.close()
        }
    }

    /**
     * Uploads [geometry] to the Filament [vertexBuffer] / [indexBuffer]. Reallocates the
     * underlying buffers when the new geometry exceeds the current capacity — Filament buffers
     * have a fixed `vertexCount` / `indexCount` set at build time.
     *
     * Reallocation order is **build new → rebind via [RenderableManager.setGeometryAt] → destroy
     * old** (see [rebuildBuffersIfNeeded] return value). Destroying first would leave the
     * renderable referencing freed Filament native handles for a window between
     * [com.google.android.filament.Engine.destroyVertexBuffer]/`destroyIndexBuffer` and
     * `setGeometryAt` — a use-after-free if the render thread picks up the renderable mid-update
     * (#1805).
     */
    @MainThread
    internal fun uploadGeometry(geometry: DepthMeshGeometry) {
        // Build any newly-needed buffers WITHOUT swapping the owned* fields yet (#1840). If the
        // upload below throws (engine teardown mid-frame, OOM, etc.) we still need a clean handle
        // on every buffer this method allocated so we can free them — and we still need the OLD
        // owned* fields intact so [destroy] can release them when the node is torn down.
        val rebuild = rebuildBuffersIfNeeded(geometry.vertexCount, geometry.indices.size)
        val targetVertexBuffer = rebuild.newVertexBuffer ?: ownedVertexBuffer
        val targetIndexBuffer = rebuild.newIndexBuffer ?: ownedIndexBuffer
        val newVertexAllocCount = rebuild.newVertexCount ?: allocatedVertexCount
        val newIndexAllocCount = rebuild.newIndexCount ?: allocatedIndexCount

        val indicesCount = geometry.indices.size
        try {
            // Filament's setBufferAt / setBuffer capture a global ref to the direct ByteBuffer and
            // copy ASYNCHRONOUSLY on the render command stream. Reusing the same ByteBuffer across
            // uploads (cached for GC churn reasons in #1810) is unsafe: the next frame's clear() +
            // overwrite can clobber bytes Filament has not yet consumed → torn vertex uploads,
            // corrupted mesh frames (#1841). Allocating fresh each upload matches the standard
            // pattern used by every other Geometry.kt caller and trades GC churn for correctness.
            // The fresh buffer is unreferenced after this method returns; GC reclaims it once
            // Filament's JNI global ref is dropped (or sooner if Filament has already copied).
            val positions = geometry.positions
            val vertexBytesNeeded = positions.size * Float.SIZE_BYTES
            val vertexBytes =
                ByteBuffer.allocateDirect(vertexBytesNeeded).order(ByteOrder.nativeOrder())
            vertexBytes.asFloatBuffer().put(positions)
            // ByteBuffer position stays at 0 (we mutated the FloatBuffer view only); setBufferAt
            // reads from the underlying ByteBuffer's position.
            targetVertexBuffer.setBufferAt(engine, 0, vertexBytes, 0, vertexBytesNeeded)

            val indices = geometry.indices
            val indexBytesNeeded = indices.size * Int.SIZE_BYTES
            val indexBytes =
                ByteBuffer.allocateDirect(indexBytesNeeded).order(ByteOrder.nativeOrder())
            indexBytes.asIntBuffer().put(indices)
            targetIndexBuffer.setBuffer(engine, indexBytes, 0, indexBytesNeeded)

            // Tell Filament how many indices to actually render. We don't expose the offset/count
            // overload publicly, but we can replace the renderable's geometry in-place.
            // Rebinding the renderable to the NEW buffers BEFORE freeing the old ones closes the
            // use-after-free window (#1805): for one frame between safeDestroy and setGeometryAt the
            // renderable would otherwise reference freed Filament native handles.
            renderableManager.setGeometryAt(
                renderableInstance,
                0,
                PrimitiveType.TRIANGLES,
                targetVertexBuffer,
                targetIndexBuffer,
                0,
                indicesCount,
            )

            // Recompute and apply the AABB so frustum culling works once the mesh has real content.
            renderableManager.setAxisAlignedBoundingBox(renderableInstance, computeAabb(positions))
        } catch (t: Throwable) {
            // setBufferAt / setBuffer / setGeometryAt / setAxisAlignedBoundingBox threw (engine
            // teardown mid-frame is the realistic case). The renderable is still bound to the
            // PREVIOUS owned* buffers — keep those reachable via the unchanged owned* fields, and
            // destroy the freshly-allocated buffers that nothing else owns now (#1840).
            rebuild.newVertexBuffer?.let { engine.safeDestroyVertexBuffer(it) }
            rebuild.newIndexBuffer?.let { engine.safeDestroyIndexBuffer(it) }
            throw t
        }

        // Upload + rebind succeeded — commit the swap (#1840) and free the now-stale OLD buffers.
        // Field updates are render-thread-only, mirror what the previous in-place swap did.
        if (rebuild.newVertexBuffer != null) {
            val stale = ownedVertexBuffer
            ownedVertexBuffer = rebuild.newVertexBuffer
            allocatedVertexCount = newVertexAllocCount
            engine.safeDestroyVertexBuffer(stale)
        }
        if (rebuild.newIndexBuffer != null) {
            val stale = ownedIndexBuffer
            ownedIndexBuffer = rebuild.newIndexBuffer
            allocatedIndexCount = newIndexAllocCount
            engine.safeDestroyIndexBuffer(stale)
        }
    }

    /**
     * Allocate replacement [VertexBuffer] / [IndexBuffer] handles when the requested capacity
     * exceeds the currently-allocated one. Grows in powers of two to amortise allocation churn
     * across rebuilds — the depth image dimensions are constant, so this typically reallocates
     * **once**.
     *
     * **Does NOT mutate** [ownedVertexBuffer] / [ownedIndexBuffer] / [allocatedVertexCount] /
     * [allocatedIndexCount] (#1840). The caller is responsible for the **commit** step after
     * [RenderableManager.setGeometryAt] returns successfully:
     *
     *   - swap the field to the new buffer
     *   - update the allocated-count tracker
     *   - destroy the old buffer
     *
     * If `setGeometryAt` (or any upload step) throws BEFORE the commit, the new buffer is the
     * only reference and the caller must `safeDestroy` it. Mutating the owned* fields up-front,
     * as the previous code did, would have left the OLD buffer unreachable AND undestroyed on
     * any mid-upload exception (#1840).
     *
     * Rebuild → rebind → destroy-old still respects the #1805 ordering invariant — the new
     * `setGeometryAt` happens BEFORE the old buffers are destroyed.
     */
    private fun rebuildBuffersIfNeeded(
        requestedVertexCount: Int,
        requestedIndexCount: Int,
    ): BufferRebuild {
        val plan = planBufferRebuild(
            allocatedVertexCount = allocatedVertexCount,
            allocatedIndexCount = allocatedIndexCount,
            requestedVertexCount = requestedVertexCount,
            requestedIndexCount = requestedIndexCount,
        )
        val newVertexBuffer = plan.newVertexCount?.let { count ->
            VertexBuffer.Builder()
                .bufferCount(1)
                .vertexCount(count)
                .attribute(VertexAttribute.POSITION, 0, AttributeType.FLOAT3)
                .build(engine)
        }
        val newIndexBuffer = plan.newIndexCount?.let { count ->
            IndexBuffer.Builder()
                .bufferType(IndexBuffer.Builder.IndexType.UINT)
                .indexCount(count)
                .build(engine)
        }
        return BufferRebuild(
            newVertexBuffer = newVertexBuffer,
            newIndexBuffer = newIndexBuffer,
            newVertexCount = plan.newVertexCount,
            newIndexCount = plan.newIndexCount,
        )
    }

    /**
     * Freshly-allocated replacement buffers produced by [rebuildBuffersIfNeeded].
     *
     * The fields are **not yet owned** by the node — `uploadGeometry` commits them after a
     * successful `setGeometryAt`, swapping the [ownedVertexBuffer] / [ownedIndexBuffer] fields
     * and destroying the displaced old buffers. On any upload failure, the caller must destroy
     * these new buffers to avoid leaking them (#1840).
     */
    private data class BufferRebuild(
        val newVertexBuffer: VertexBuffer?,
        val newIndexBuffer: IndexBuffer?,
        val newVertexCount: Int?,
        val newIndexCount: Int?,
    )

    override fun destroy() {
        // Once only (#4259): a second call would free handles, material instances and an
        // entity id that may already belong to another node.
        if (isDestroyed) return
        // Destroy the renderable BEFORE the buffers — otherwise Filament's bookkeeping yelps
        // about a renderable still referencing a freed VertexBuffer (#1123 same pattern).
        super.destroy()
        // Destroying the material also frees its default instance. Caller instances stay borrowed.
        fallbackMaterial?.let { engine.safeDestroyMaterial(it) }
        engine.safeDestroyVertexBuffer(ownedVertexBuffer)
        engine.safeDestroyIndexBuffer(ownedIndexBuffer)
    }

    /** Hook for tests — JVM monotonic time. */
    protected open fun nowMs(): Long = System.currentTimeMillis()

    companion object {
        /** Default rebuild rate, in milliseconds — 5 Hz, well below ARCore's ~30 Hz delivery. */
        const val DEFAULT_REFRESH_INTERVAL_MS: Long = 200L

        /** Initial capacity of the vertex buffer — chosen to fit a stride-4 mesh from a 160×90 depth image. */
        internal const val INITIAL_VERTEX_CAPACITY: Int = 1024

        /** Initial capacity of the index buffer — 6 indices per quad for the same stride-4 grid. */
        internal const val INITIAL_INDEX_CAPACITY: Int = 6 * 1024

        /**
         * Half-extent (metres) for the degenerate AABB used before the first real depth frame.
         *
         * Filament SIGABRTs with `Precondition: AABB can't be empty, unless culling is disabled
         * and the object is not a shadow caster/receiver` when the renderable's bounding box has
         * any zero-half-extent and the renderable has culling enabled (the default) or casts /
         * receives shadows. We pre-populate a 1 mm cube at the origin so the precondition passes
         * even before [update] has run with valid camera tracking + depth data — see #1783.
         */
        internal const val DEGENERATE_AABB_HALF_EXTENT_M: Float = 1e-3f

        // DPCF includes shadow receivers in the depth-moments pass. Filament's built-in material
        // filters out that variant (#5820). Match its grey with our position-only unlit shader.
        private fun createFallbackMaterial(engine: Engine): Material {
            // The standalone node has no Context or MaterialLoader. Read the merged APK asset.
            val path = "/assets/materials/opaque_unlit_colored.filamat"
            val payload = checkNotNull(DepthMeshNode::class.java.getResourceAsStream(path)) {
                "Missing depth mesh material $path"
            }.readBuffer()
            return Material.Builder().payload(payload, payload.remaining()).build(engine).apply {
                defaultInstance.setParameter("color", 0.8f, 0.8f, 0.8f, 1f)
            }
        }

        private fun createInitialVertexBuffer(engine: Engine): VertexBuffer =
            VertexBuffer.Builder()
                .bufferCount(1)
                .vertexCount(INITIAL_VERTEX_CAPACITY)
                .attribute(VertexAttribute.POSITION, 0, AttributeType.FLOAT3)
                .build(engine)

        private fun createInitialIndexBuffer(engine: Engine): IndexBuffer =
            IndexBuffer.Builder()
                .bufferType(IndexBuffer.Builder.IndexType.UINT)
                .indexCount(INITIAL_INDEX_CAPACITY)
                .build(engine)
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

/**
 * Computes an axis-aligned bounding box from a flat-packed `xyz` array.
 *
 * Filament rejects empty AABBs (any half-extent ≤ 0) with a `Precondition: AABB can't be empty`
 * SIGABRT when culling is enabled or the renderable casts/receives shadows. Two degenerate paths
 * trigger this:
 *  1. Empty `positions` (no depth samples this frame) — guarded since #1783.
 *  2. All samples share the same coordinate on at least one axis (e.g. a depth image where every
 *     pixel reports the same range, or the first frame after a scene reset where only one
 *     off-grid (0,0,0) vertex made it through). The min/max collapse and at least one half-extent
 *     comes out as 0 — same SIGABRT (#1806).
 *
 * The clamp below substitutes [DepthMeshNode.DEGENERATE_AABB_HALF_EXTENT_M] for any half-extent
 * below that threshold so the returned [Box] always satisfies Filament's `halfExtent > 0`
 * precondition. The centre is preserved so frustum culling still localises the renderable.
 */
internal fun computeAabb(positions: FloatArray): Box {
    // Same precondition guard as the initial AABB — Filament rejects empty boxes (#1783).
    if (positions.isEmpty()) return Box(
        0f, 0f, 0f,
        DepthMeshNode.DEGENERATE_AABB_HALF_EXTENT_M,
        DepthMeshNode.DEGENERATE_AABB_HALF_EXTENT_M,
        DepthMeshNode.DEGENERATE_AABB_HALF_EXTENT_M,
    )
    var minX = Float.POSITIVE_INFINITY
    var minY = Float.POSITIVE_INFINITY
    var minZ = Float.POSITIVE_INFINITY
    var maxX = Float.NEGATIVE_INFINITY
    var maxY = Float.NEGATIVE_INFINITY
    var maxZ = Float.NEGATIVE_INFINITY
    var i = 0
    while (i < positions.size) {
        val x = positions[i]
        val y = positions[i + 1]
        val z = positions[i + 2]
        if (x < minX) minX = x
        if (y < minY) minY = y
        if (z < minZ) minZ = z
        if (x > maxX) maxX = x
        if (y > maxY) maxY = y
        if (z > maxZ) maxZ = z
        i += 3
    }
    val centerX = (minX + maxX) * 0.5f
    val centerY = (minY + maxY) * 0.5f
    val centerZ = (minZ + maxZ) * 0.5f
    // Clamp any half-extent below the degenerate threshold to the minimum half-extent so Filament
    // never sees a zero-extent box (#1806). This catches the all-same-coordinate case that the
    // empty-positions guard from #1783 misses.
    val minHalf = DepthMeshNode.DEGENERATE_AABB_HALF_EXTENT_M
    val halfX = ((maxX - minX) * 0.5f).coerceAtLeast(minHalf)
    val halfY = ((maxY - minY) * 0.5f).coerceAtLeast(minHalf)
    val halfZ = ((maxZ - minZ) * 0.5f).coerceAtLeast(minHalf)
    return Box(centerX, centerY, centerZ, halfX, halfY, halfZ)
}

/**
 * Pure plan describing whether [DepthMeshNode.rebuildBuffersIfNeeded] needs to allocate fresh
 * buffers, and at what capacity. Extracted as a top-level `internal` so JVM unit tests can pin
 * the rebuild decision logic + the **build-new → rebind → destroy-old** ordering invariant
 * (#1805) without touching the Filament JNI surface.
 *
 * - `newVertexCount == null` means the existing vertex buffer is still large enough — no rebuild.
 * - `newIndexCount  == null` means the existing index buffer is still large enough — no rebuild.
 * - When non-null, both counts are guaranteed `≥ INITIAL_*_CAPACITY` and rounded up to the next
 *   power of two for allocation-churn amortisation.
 */
internal data class BufferRebuildPlan(
    val newVertexCount: Int?,
    val newIndexCount: Int?,
)

/** See [BufferRebuildPlan] for the contract. */
internal fun planBufferRebuild(
    allocatedVertexCount: Int,
    allocatedIndexCount: Int,
    requestedVertexCount: Int,
    requestedIndexCount: Int,
    initialVertexCapacity: Int = DepthMeshNode.INITIAL_VERTEX_CAPACITY,
    initialIndexCapacity: Int = DepthMeshNode.INITIAL_INDEX_CAPACITY,
): BufferRebuildPlan {
    val newVertexCount = if (requestedVertexCount > allocatedVertexCount) {
        nextPowerOfTwo(max(requestedVertexCount, initialVertexCapacity))
    } else null
    val newIndexCount = if (requestedIndexCount > allocatedIndexCount) {
        nextPowerOfTwo(max(requestedIndexCount, initialIndexCapacity))
    } else null
    return BufferRebuildPlan(newVertexCount, newIndexCount)
}

private fun nextPowerOfTwo(value: Int): Int {
    if (value <= 1) return 1
    var v = value - 1
    v = v or (v ushr 1)
    v = v or (v ushr 2)
    v = v or (v ushr 4)
    v = v or (v ushr 8)
    v = v or (v ushr 16)
    return v + 1
}
