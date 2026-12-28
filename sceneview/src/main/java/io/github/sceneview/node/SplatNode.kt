package io.github.sceneview.node

import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.MainThread
import com.google.android.filament.Box
import com.google.android.filament.EntityManager
import com.google.android.filament.Fence
import com.google.android.filament.IndexBuffer
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
import com.google.android.filament.Texture
import com.google.android.filament.VertexBuffer
import dev.romainguy.kotlin.math.Float4
import dev.romainguy.kotlin.math.inverse
import dev.romainguy.kotlin.math.max
import io.github.sceneview.EngineDestroyQueue
import io.github.sceneview.Entity
import io.github.sceneview.core.splat.SplatCloud
import io.github.sceneview.destroyRenderable
import io.github.sceneview.isValid
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.math.Position
import io.github.sceneview.math.Scale
import io.github.sceneview.math.centerPosition
import io.github.sceneview.math.halfExtentSize
import io.github.sceneview.math.toVector3Box
import io.github.sceneview.safeDestroyEntity
import io.github.sceneview.safeDestroyIndexBuffer
import io.github.sceneview.safeDestroyRenderable
import io.github.sceneview.safeDestroyVertexBuffer
import io.github.sceneview.safeRecycleEntity
import io.github.sceneview.splat.BackendLatencyProbe
import io.github.sceneview.splat.SplatBuffers
import io.github.sceneview.splat.SplatDetailGovernor
import io.github.sceneview.splat.SplatOrderUpload
import io.github.sceneview.splat.SplatOrderUploads
import io.github.sceneview.splat.SplatViewpoint
import io.github.sceneview.splat.isPointInView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * A node that renders a 3D Gaussian Splatting ([SplatCloud]) scene — the radiance-field capture
 * format produced by Scaniverse, Polycam, Luma, and every INRIA-style trainer (#2646).
 *
 * ### How it renders
 *
 * Each gaussian is drawn as a **hardware-instanced quad** using the dedicated `splat.filamat`
 * material: the vertex shader fetches the splat's centre, colour, opacity, rotation and
 * per-axis scale from square data textures, projects its 3D covariance to the screen and
 * stretches the quad over the resulting **oriented ellipse** (the standard anisotropic 3DGS
 * projection); the fragment applies the gaussian falloff with premultiplied-alpha blending
 * (see [SplatBuffers] for the exact texel layout contract). Splat centres are therefore
 * stored as **half-floats**: positional precision degrades with distance from the model
 * origin (~1 cm at 16 m) — fine for object/room-scale captures; very large outdoor scans
 * may show sub-splat wobble. Filament's Android Java API exposes no compute shaders, so correct
 * alpha compositing relies on a **CPU painter's sort**:
 *
 * - **Oriented ellipses** — each splat covers exactly its projected gaussian (out to 3σ, less
 *   for faint splats), so thin and flat gaussians stay thin and flat instead of rendering as
 *   the round disc of their largest axis. Colours are pre-distorted by the exact inverse of
 *   the View's default tone mapper (PBR Neutral, or Filmic in an AR view) and sRGB output, so
 *   a capture displays with the colours it was trained on. A custom `view.colorGrading` is not
 *   compensated.
 * - **View-dependent sort** — the node re-sorts back-to-front on a background thread whenever
 *   the camera has moved beyond a small threshold (relative to the cloud radius), then
 *   re-uploads the draw-order texture (4 bytes per splat — the attribute textures never
 *   change) on the main thread. Between re-sorts the order is stale by at most the camera
 *   delta, so slow orbits stay visually correct. The camera is the one of the scene the node is
 *   in (`SceneView` or `ARSceneView`), read every frame; pass a [cameraPositionProvider] only
 *   to sort for a different viewpoint.
 * - **Draw batching** — Filament clamps hardware instancing to 32767 instances per renderable
 *   ([SplatBuffers.MAX_INSTANCES_PER_BATCH]), silently. Larger clouds are split into multiple renderable
 *   batches under this single node, all sharing the same textures via each batch's
 *   `instanceOffset` material parameter. With multiple batches, per-batch `blendOrder` keys
 *   (global blend order) keep the batches compositing in texel order — which the sort keeps
 *   globally back-to-front.
 *
 * ### Adaptive detail
 *
 * A scan is drawn whole on a phone whose GPU keeps up, and with fewer splats on one that does
 * not: the node starts from a few thousand, measures how late the GPU is, and adds splats while
 * it stays responsive, so opening a large capture on a modest phone shows a lighter picture
 * instead of ending the process. Nothing to set — see [adaptiveDetail] and [drawnSplatCount].
 *
 * ### Threading
 *
 * Construction performs Filament JNI calls (texture/buffer/renderable builders) and **must run
 * on the main thread** — in Compose use the `SceneScope.SplatNode` composable /
 * `rememberSplatCloud`. The depth sort runs on a background dispatcher; only the resulting
 * draw-order `Texture.setImage` upload hops back to the main thread (mirroring
 * `ModelLoader.loadModelAsync`'s contract).
 *
 * ```kotlin
 * val cloud = rememberSplatCloud("splats/scan.spz") // null while loading
 * SceneView {
 *     cloud?.let { SplatNode(splatCloud = it) } // sorts against the scene camera
 * }
 * ```
 *
 * @param materialLoader Used to create the splat material instances (and to resolve their
 *                       lifecycle on [destroy]).
 * @param splatCloud     The gaussians to render (must be non-empty). The arrays are read
 *                       (never written) by this node — also from the background sort thread,
 *                       so callers must not mutate them while the node is alive.
 * @param cameraPositionProvider Optional override, invoked on the frame loop, of the
 *                       **world** position the painter's sort orders splats for (the node maps
 *                       it into its own model space, so transformed/parented nodes sort
 *                       correctly). `null` (the default) sorts for the camera of the scene the
 *                       node is attached to; a detached node keeps its current order.
 * @param scaleToUnits   Uniformly scales the scan so that its subject fits within a cube of this
 *                       size (meters), as on [ModelNode]. `null` (the default) keeps the size of
 *                       the capture. The size is the subject's: the outermost 0.5 % of the splats
 *                       at each end of each axis, usually lost far from it, are left out, so they
 *                       may draw outside the cube.
 * @param centerOrigin   Makes this point of the subject's box the origin of the node, `-1..1` per
 *                       axis in the axes of the file, as on [ModelNode]: the scan turns and is
 *                       scaled about it, and [position] says where it goes.
 *                       `Position(0f, 0f, 0f)` centers the subject,
 *                       `Position(0f, -1f, 0f)` stands it on the origin. `null` (the default) keeps
 *                       the capture's own origin.
 *
 * With either of the two, the node also has the box of its subject as [collisionShape], so a finger
 * finds it, and `SceneView` centers and fits it with the rest of the content, as it does a model.
 * Without them it has no collision shape and `SceneView` leaves it where it is.
 *
 * @see SplatBuffers
 * @see io.github.sceneview.loaders.MaterialLoader.createSplatInstance
 */
open class SplatNode(
    val materialLoader: MaterialLoader,
    val splatCloud: SplatCloud,
    var cameraPositionProvider: (() -> Position)? = null,
    scaleToUnits: Float? = null,
    centerOrigin: Position? = null
) : Node(materialLoader.engine) {

    /**
     * Binary-compatibility shim for the constructor without `scaleToUnits` and `centerOrigin`: a
     * library compiled against it keeps linking.
     */
    @Deprecated(
        "Binary-compatibility overload. Use the constructor that takes `scaleToUnits`.",
        level = DeprecationLevel.HIDDEN,
    )
    constructor(
        materialLoader: MaterialLoader,
        splatCloud: SplatCloud,
        cameraPositionProvider: (() -> Position)? = null
    ) : this(materialLoader, splatCloud, cameraPositionProvider, scaleToUnits = null, centerOrigin = null)

    init {
        require(splatCloud.count > 0) { "splatCloud must contain at least one splat" }
    }

    /** Side of the four square per-splat textures. */
    val textureSize = SplatBuffers.textureSize(splatCloud.count)

    /** Contiguous instance ranges, one renderable batch each (Filament draws at most 32767 instances). */
    val batches = SplatBuffers.batchRanges(splatCloud.count)

    /** Per-splat `xyz = centre, w = 3σ of the largest axis` (static) — see [SplatBuffers]. */
    val positionScaleTexture: Texture = buildDataTexture(Texture.InternalFormat.RGBA16F)

    /** Per-splat `rgb = colour, a = straight opacity` (static) — see [SplatBuffers]. */
    val colorOpacityTexture: Texture = buildDataTexture(Texture.InternalFormat.RGBA16F)

    /** Per-splat rotation quaternion + per-axis scale, as half floats (static) — see [SplatBuffers]. */
    val rotationScaleTexture: Texture = buildDataTexture(Texture.InternalFormat.RGBA32UI)

    /** Per draw slot, the splat index drawn there — the painter's sort, re-uploaded on re-sort. */
    val orderTexture: Texture = buildDataTexture(Texture.InternalFormat.R32UI)

    /** One material instance per batch (distinct `instanceOffset`), created via [materialLoader]. */
    val materialInstances: List<MaterialInstance> = batches.map { range ->
        materialLoader.createSplatInstance(
            positionScaleTexture = positionScaleTexture,
            colorOpacityTexture = colorOpacityTexture,
            rotationScaleTexture = rotationScaleTexture,
            orderTexture = orderTexture,
            textureSize = textureSize,
            instanceOffset = range.first
        )
    }

    /**
     * Culling AABB of the whole cloud, in the coordinates of the file (splat centres grown by 3σ of
     * their largest axis). Every splat counts here, unlike in [boundingBox], or some would vanish at
     * the edges.
     */
    private val cullingBox: Box = SplatBuffers.boundingBox(splatCloud).let {
        Box(it[0], it[1], it[2], it[3], it[4], it[5])
    }

    /** Rough cloud radius — scales the camera-motion threshold that gates a re-sort. */
    private val boundingRadius: Float =
        max(cullingBox.halfExtent[0], max(cullingBox.halfExtent[1], cullingBox.halfExtent[2]))

    /** The box of the subject in the file, measured for who asks: it reads thousands of splats. */
    private val subjectBox: Box by lazy(LazyThreadSafetyMode.NONE) {
        SplatBuffers.subjectBox(splatCloud).let { Box(it[0], it[1], it[2], it[3], it[4], it[5]) }
    }

    /**
     * The bounds of the scan's subject, in the coordinates of the file, as on [ModelNode]: the box
     * that `scaleToUnits` and `centerOrigin` measure. The outermost 0.5 % of the splats at each end
     * of each axis, usually lost far from the subject, are left out; a cloud under 1 000 splats
     * counts them all.
     */
    val boundingBox: Box get() = subjectBox

    /** The center of [boundingBox]. */
    val center: Position get() = subjectBox.centerPosition

    /**
     * Axis-aligned box enclosing [boundingBox] after the full [worldTransform] (parents, rotation,
     * scale, translation): what a camera has to frame. Its lowest Y is where the subject stands.
     */
    val worldBoundingBox: Box
        get() {
            val (min, max) = worldAxisAlignedBounds(center, subjectBox.halfExtentSize, worldTransform)
            return Box(((min + max) * 0.5f).toFloatArray(), ((max - min) * 0.5f).toFloatArray())
        }

    /**
     * [boundingBox] for a scan given `scaleToUnits` or `centerOrigin`: what a finger, the editing
     * overlay and the framing of the camera take it for. `null` for one left as the file has it.
     */
    internal val measuredBox: Box? get() = if (isMeasured) subjectBox else null
    private val isMeasured = scaleToUnits != null || centerOrigin != null

    private val quadVertexBuffer: VertexBuffer
    private val quadIndexBuffer: IndexBuffer
    private val batchEntities: List<Entity>

    /** Instance count currently baked into each batch renderable (rebuilds are in place). */
    private val batchBuiltCounts: IntArray = IntArray(batches.size) { batches[it].count() }

    /** Instance count currently displayed per batch — `0` means hidden via layer mask. */
    private val batchVisibleCounts: IntArray = IntArray(batches.size) { batches[it].count() }

    private val coroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var sortJob: Job? = null
    private var lastSortCameraPosition: Position? = null
    private val cameraPositionScratch = DoubleArray(3)

    /** The sort's two arrays, reused: at most one sort is in flight ([sortJob]). */
    private val sortKeys = LongArray(splatCloud.count)
    private val sortOrder = IntArray(splatCloud.count)

    /** How many splats the GPU sustains, found by measuring it — see [adaptiveDetail]. */
    private val detail = SplatDetailGovernor(splatCloud.count)

    /**
     * [SplatBuffers.detailOrder], computed on the sort thread by the first sort that leaves
     * splats out, and kept: a cut must not wait for it. 4 bytes per splat.
     */
    @Volatile
    private var detailOrder: IntArray? = null

    /** Whether the last frame had a camera to sort for: without one no order ever lands. */
    private var hasSortCamera = false
    private var isDetailCutLogged = false
    private val viewMatrixScratch = DoubleArray(MATRIX_SIZE)
    private val projectionMatrixScratch = DoubleArray(MATRIX_SIZE)

    private val backendLatency = BackendLatencyProbe<Fence>(
        createFence = { if (engine.isValid) engine.createFence() else null },
        // FLUSH with no wait: the fence must reach the backend even on a tick that renders nothing.
        isReached = { fence ->
            when (runCatching { fence.wait(Fence.Mode.FLUSH, 0L) }.getOrNull()) {
                Fence.FenceStatus.CONDITION_SATISFIED -> true
                Fence.FenceStatus.TIMEOUT_EXPIRED -> false
                else -> null
            }
        },
        // After the engine went (imperative use) its fences went with it.
        destroyFence = { if (engine.isValid) engine.destroyFence(it) },
    )

    /**
     * Whether the node draws fewer splats than asked while the GPU cannot keep up. `true` by
     * default.
     *
     * Every splat costs the GPU on every frame, and a scan that a recent phone draws at full rate
     * can hold a modest one for seconds on a single frame — long enough for some drivers to
     * declare the GPU hung and end the process, with no exception to catch. So the node does not
     * draw a large cloud at once. It starts with a few thousand splats, measures how far behind
     * the GPU is, and adds splats while it stays within about a tenth of a second:
     *
     * - a phone that keeps up reaches the whole cloud within a few frames, and then draws
     *   exactly what it drew before this existed;
     * - a phone that does not settles on what it sustains — a lighter picture of the whole scan,
     *   the large splats that close its surfaces kept in preference to the small ones.
     *
     * The answer is checked again about once a second for as long as the scene renders: splats
     * come back when the load drops (the camera backs away, another node leaves), and go when
     * the GPU falls behind, whatever the cause. They are added only on frames that show the
     * cloud with as many splats as the node allows: lowering [splatCount] never teaches it that
     * the whole cloud is affordable. [splatCount] and [shownSplats] still apply, among the splats
     * the GPU sustains; [drawnSplatCount] is what ends up on screen. A cloud of a few thousand
     * splats is always drawn whole.
     *
     * Set it to `false` to draw every splat asked for on every device, as before — for a
     * benchmark, a screenshot test, or content you have sized for your slowest device yourself.
     * Main thread only.
     */
    var adaptiveDetail: Boolean = true
        @MainThread set(value) {
            if (field == value) return
            field = value
            if (!value && !hasSortLanded && shownSplats == null) {
                // As before: the order uploaded at construction, whole, until a sort lands.
                sortedCount = splatCloud.count
                showDrawSlots(splatCount)
            }
            // What the probe was timing was drawn under the other rule.
            backendLatency.restart()
            // Re-sort for the new budget on the next frame, whatever the camera did.
            lastSortCameraPosition = null
            requestRender()
        }

    /** Splats the next sort may include: what the GPU sustains, or all of them. */
    private val detailBudget: Int
        get() = if (adaptiveDetail) detail.budget else splatCloud.count

    /**
     * Number of splats currently drawn: [splatCount], or fewer while [shownSplats] hides some or
     * [adaptiveDetail] holds some back. A cloud that [adaptiveDetail] does not draw whole at
     * once reads `0` until its first sorted order reaches the GPU, a frame or two after the node
     * is attached. Main thread only.
     */
    val drawnSplatCount: Int
        get() = min(splatCount, sortedCount)

    /**
     * Number of splats rendered, `0..splatCloud.count`. Defaults to the full cloud.
     *
     * Lowering it truncates the draw to the first N texels of the current (sorted) order —
     * a cheap LOD / reveal-animation hook. Batches that become empty are hidden; partially
     * visible batches are rebuilt in place with the reduced instance count (the entity —
     * and therefore the scene registration — never changes). Main thread only.
     */
    var splatCount: Int = splatCloud.count
        @MainThread set(value) {
            val clamped = value.coerceIn(0, splatCloud.count)
            if (field == clamped) return
            field = clamped
            showDrawSlots(min(clamped, sortedCount))
            requestRender()
        }

    private val orderUploads = SplatOrderUploads(
        upload = { value, onReleased -> uploadOrder(value, onReleased) },
        onDeferredUpload = { requestRender() },
        // A release can arrive after the engine went (imperative use): never upload on a dead one.
        targetAlive = { engine.isValid },
    )
    private val orderReleaseHandler by lazy { Handler(Looper.getMainLooper()) }

    /**
     * Which splats are drawn: splat `i` is left out while `shownSplats[i]` is `false`; `null`
     * (the default) draws them all. The array must hold one entry per splat of [splatCloud].
     *
     * Use it to hide part of a cloud that changes often (back faces, a clipping box, a selection)
     * without building a new node — a new `SplatNode` re-packs and re-uploads every texture on
     * the main thread. The filter is applied by the next back-to-front sort, off the main thread,
     * so the change shows a frame or two later. Assign a new array to change it: the node does
     * not see writes into the array it holds. [splatCount] still caps the splats drawn, counted
     * among the shown ones. Main thread only.
     */
    var shownSplats: BooleanArray? = null
        @MainThread set(value) {
            if (field === value) return
            require(value == null || value.size >= splatCloud.count) {
                "shownSplats must hold one entry per splat: expected ${splatCloud.count}, was ${value?.size}"
            }
            field = value
            // An order sorted under the previous filter and still waiting would draw the splats
            // this filter hides: drop it, the re-sort below replaces it.
            orderUploads.discardPending()
            // The order uploaded at construction holds every splat: until a filtered sort lands,
            // draw none rather than the hidden ones.
            if (value != null && !hasSortLanded) {
                sortedCount = 0
                showDrawSlots(0)
            }
            // Re-sort on the next frame, whatever the camera did.
            lastSortCameraPosition = null
            requestRender()
        }

    /** Draw slots the last uploaded order fills: every splat, or the [shownSplats] ones. */
    private var sortedCount: Int = splatCloud.count

    /** Whether a background sort has uploaded its order yet. */
    private var hasSortLanded = false

    /** Draws the first [count] slots of the current order, batch by batch as [splatCount] says. */
    @MainThread
    private fun showDrawSlots(count: Int) {
        batches.forEachIndexed { index, range ->
            val visible = SplatBuffers.visibleInBatch(count, range)
            if (visible == batchVisibleCounts[index]) return@forEachIndexed
            val entity = batchEntities[index]
            val renderableManager = engine.renderableManager
            // Instanced draws need >= 1 instance: an empty batch keeps its renderable, hidden.
            if (visible != 0 && visible != batchBuiltCounts[index]) {
                // The instance count is baked at build time, with no runtime setter: rebuild the
                // renderable in place on the same entity. destroyRenderable first, so that other
                // nodes drop the slots they cached (#5805).
                engine.destroyRenderable(entity)
                buildBatchRenderable(entity, index, visible)
                batchBuiltCounts[index] = visible
            }
            // After the rebuild, which resets the layer mask.
            renderableManager.setLayerMask(
                renderableManager.getInstance(entity), 0xff, if (visible == 0) 0x00 else 0xff
            )
            batchVisibleCounts[index] = visible
        }
    }

    init {
        // The attribute textures are written once, in cloud order; only the draw order changes
        // afterwards. Initial order = as loaded; the first frame with a camera re-sorts.
        val identityOrder = IntArray(splatCloud.count) { it }
        uploadFloatTexture(
            positionScaleTexture,
            SplatBuffers.packPositionScale(splatCloud, identityOrder, textureSize)
        )
        uploadFloatTexture(
            colorOpacityTexture,
            SplatBuffers.packColorOpacity(splatCloud, identityOrder, textureSize)
        )
        rotationScaleTexture.setImage(
            engine, 0,
            Texture.PixelBufferDescriptor(
                SplatBuffers.packRotationScale(splatCloud, identityOrder, textureSize),
                Texture.Format.RGBA_INTEGER, Texture.Type.UINT
            )
        )
        orderUploads.submit(
            SplatOrderUpload(
                SplatBuffers.packOrder(identityOrder, textureSize),
                splatCloud.count,
                isSorted = false,
            )
        )

        // The shared unit quad ([-1, 1]^2 at z = 0) instanced once per splat.
        quadVertexBuffer = VertexBuffer.Builder()
            .bufferCount(1)
            .vertexCount(4)
            .attribute(
                VertexBuffer.VertexAttribute.POSITION, 0,
                VertexBuffer.AttributeType.FLOAT3, 0, 3 * Float.SIZE_BYTES
            )
            .build(engine)
            .apply {
                setBufferAt(
                    engine, 0,
                    floatBufferOf(
                        -1f, -1f, 0f,
                        1f, -1f, 0f,
                        1f, 1f, 0f,
                        -1f, 1f, 0f
                    )
                )
            }
        quadIndexBuffer = IndexBuffer.Builder()
            .indexCount(6)
            .bufferType(IndexBuffer.Builder.IndexType.USHORT)
            .build(engine)
            .apply {
                setBuffer(
                    engine,
                    ByteBuffer.allocateDirect(6 * Short.SIZE_BYTES)
                        .order(ByteOrder.nativeOrder())
                        .asShortBuffer()
                        .put(shortArrayOf(0, 1, 2, 0, 2, 3))
                        .apply { rewind() }
                )
            }

        // One renderable entity per batch, transform-parented to this node so the node's
        // (world) transform drives every batch (the shader reads getWorldFromModelMatrix()).
        batchEntities = batches.indices.map { index ->
            EntityManager.get().create().also { entity ->
                // null local transform = identity; parent = this node's transform component.
                transformManager.create(entity, transformInstance)
                buildBatchRenderable(entity, index, batches[index].count())
            }
        }
        if (detailBudget < splatCloud.count) {
            // The order on the GPU is the file's, whole, and the first frame must not draw it
            // (#6058): nothing shows until the first sort lands, with the splats of the budget.
            sortedCount = 0
            showDrawSlots(0)
        }
    }

    /**
     * All Filament entities this node contributes to the scene: its own (transform-only)
     * entity plus one renderable entity per instance batch.
     */
    override val sceneEntities get() = listOf(entity) + batchEntities

    /**
     * (Re)builds one batch renderable in place on [entity] with [instanceCount] instances.
     *
     * All batches share the unit quad geometry, the full-cloud [cullingBox] (instances are
     * displaced in the vertex shader, so per-batch tight boxes would not survive re-sorts),
     * and the four textures. With several batches, a global `blendOrder` keyed on the
     * batch index keeps Filament compositing them in texel order — the painter's sort packs
     * texels globally back-to-front, so batch 0 is always the farthest slice.
     */
    private fun buildBatchRenderable(entity: Entity, batchIndex: Int, instanceCount: Int) {
        RenderableManager.Builder(1)
            .boundingBox(cullingBox)
            .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, quadVertexBuffer, quadIndexBuffer)
            .material(0, materialInstances[batchIndex])
            .instances(instanceCount)
            .culling(true)
            .castShadows(false)
            .receiveShadows(false)
            .apply {
                if (batches.size > 1) {
                    blendOrder(0, batchIndex)
                    globalBlendOrderEnabled(0, true)
                }
            }
            .build(engine, entity)
    }

    init {
        // A splat re-sort running in the background finishes by swapping the draw order, which is
        // a change no transform setter reports: stay active until it lands. The sort finishes on
        // its own thread and reports to nobody, so the scene asks on every tick (#3724).
        addFrameActivityProvider { sortJob?.isActive == true }
        // So is a detail budget being judged: it is judged on frames that follow one another,
        // and a scene that parked after the first would keep a capable phone on a few thousand
        // splats. A few frames each time; once the budget holds, the scene is free to park.
        addFrameActivityProvider { isJudgingDetail }
        // Whether a re-sort is owed depends on where the camera is, and a camera reports its moves
        // to nobody — the scene's own, and even less a caller's [cameraPositionProvider]. So the
        // question is asked on every rendered frame for as long as the node lives: one camera read
        // and one comparison, which is what a frame with an unmoved camera costs here.
        hasOwnFrameWork = true
    }

    init {
        if (scaleToUnits != null) {
            val maxExtent = max(subjectBox.halfExtentSize) * 2f
            // As ModelNode does: nothing to scale from when every splat is at the same point.
            if (maxExtent > 0f) scale = Scale(scaleToUnits / maxExtent)
        }
        if (centerOrigin != null) {
            val shift = centerOriginTranslation(center, subjectBox.halfExtentSize, Scale(1f), centerOrigin)
            if (shift.x.isFinite() && shift.y.isFinite() && shift.z.isFinite()) shiftOrigin(shift)
        }
        if (isMeasured) collisionShape = subjectBox.toVector3Box()
    }

    /**
     * Kept for binary compatibility, and does nothing of its own: the re-sort moved to
     * `onOwnFrame` (#4451), so the scene no longer has to call this on every frame to reach it.
     * `SceneFrameDispatch` relies on this body being `super` alone, and
     * `LibraryOnFrameOverridesContractTest` fails the build the day it is not.
     */
    override fun onFrame(frameTimeNanos: Long) {
        super.onFrame(frameTimeNanos)
    }

    override fun onOwnFrame(frameTimeNanos: Long) {
        syncToneMapInverse()
        adaptDetail()
        maybeResort()
    }

    private val isJudgingDetail: Boolean
        get() = !isDestroyed && adaptiveDetail && detail.canAdapt && hasSortCamera && detail.isJudging

    /**
     * Asks the backend how late it is and lets [detail] decide whether the next sort draws more
     * splats or fewer. One fence at a time, checked without waiting, and only while a budget is
     * being judged; nothing at all for a cloud small enough to be drawn whole from the start.
     */
    private fun adaptDetail() {
        if (isDestroyed || !adaptiveDetail || !detail.canAdapt) return
        val now = System.nanoTime()
        if (!detail.wantsSample(now)) return
        val latency = backendLatency.poll(now)
        if (latency == BackendLatencyProbe.NO_SAMPLE) return
        val before = detail.budget
        // The budget limited these frames if they showed the cloud with every splat it allows:
        // not while [splatCount] or [shownSplats] ask for fewer, whose frames cost less.
        val limits = drawnSplatCount >= before && isCloudInView()
        val changed = detail.onSample(latency, limits, now)
        if (Log.isLoggable(DETAIL_LOG_TAG, Log.VERBOSE)) {
            Log.v(
                DETAIL_LOG_TAG,
                "backend ${latency / NANOS_PER_MS} ms behind, drawing $drawnSplatCount, " +
                    "budget $before -> ${detail.budget} of ${splatCloud.count}, limits=$limits" +
                    if (detail.isJudging) "" else ", holds",
            )
        }
        // The budget holds, or a sort for another is owed: either way this fence series is over.
        if (!detail.isJudging || changed) backendLatency.restart()
        // Held by slow samples: they may have been the app starting up. Ask again, unasked.
        val retryDelay = detail.takeRetryDelayNanos()
        if (retryDelay >= 0) {
            orderReleaseHandler.postDelayed(
                { if (!isDestroyed) requestRender() },
                retryDelay / NANOS_PER_MS,
            )
        }
        if (!changed) return
        // Re-sort for the new budget on this frame, whatever the camera did.
        lastSortCameraPosition = null
        if (detail.budget < before && !isDetailCutLogged) {
            isDetailCutLogged = true
            Log.i(
                "Sceneview",
                "SplatNode: the GPU was ${latency / NANOS_PER_MS} ms behind with $before of " +
                    "${splatCloud.count} splats; drawing fewer until it keeps up " +
                    "(SplatNode.adaptiveDetail). Logged once per node.",
            )
        }
    }

    /**
     * Whether the frames being timed draw this cloud: its centre is in the frame, or the camera
     * is inside it (a room scan). A cloud seen only by a corner, or not at all, costs little now
     * and everything once the camera turns to it, so its budget must not grow meanwhile.
     */
    private fun isCloudInView(): Boolean {
        if (!isVisible) return false
        // No scene camera to judge by: a node sorted through its own [cameraPositionProvider].
        val camera = collisionSystem?.view?.camera ?: return true
        val world = worldTransform
        val eye = camera.getPosition(cameraPositionScratch)
        val local = inverse(world) * Float4(eye[0].toFloat(), eye[1].toFloat(), eye[2].toFloat(), 1f)
        val centre = cullingBox.center
        val halfExtent = cullingBox.halfExtent
        val inside = abs(local.x - centre[0]) <= halfExtent[0] &&
            abs(local.y - centre[1]) <= halfExtent[1] &&
            abs(local.z - centre[2]) <= halfExtent[2]
        if (inside) return true
        val worldCentre = world * Float4(centre[0], centre[1], centre[2], 1f)
        return isPointInView(
            camera.getViewMatrix(viewMatrixScratch),
            camera.getProjectionMatrix(projectionMatrixScratch),
            worldCentre.x.toDouble(), worldCentre.y.toDouble(), worldCentre.z.toDouble(),
        )
    }

    /** Whether the materials currently invert Filmic (an AR view) rather than PBR Neutral. */
    private var invertsFilmic = false

    /**
     * Points the materials at the inverse of the tone mapper of the view this node is drawn in:
     * Filmic for a [io.github.sceneview.createARView] view, PBR Neutral for every other one (the
     * [io.github.sceneview.createView] default). One set lookup per frame; a parameter write only
     * when the node moves between an AR and a non-AR view.
     */
    private fun syncToneMapInverse() {
        val view = collisionSystem?.view ?: return
        val filmic = view in io.github.sceneview.filmicViews
        if (filmic == invertsFilmic) return
        invertsFilmic = filmic
        materialInstances.forEach { it.setParameter("inverseFilmic", filmic) }
    }

    /**
     * Kicks a background re-sort when the camera has moved more than ~1% of the cloud radius
     * since the last sorted position. At most one sort is in flight; a skipped frame simply
     * retries on the next one.
     */
    private fun maybeResort() {
        if (sortJob?.isActive == true) return
        // Map the camera world position into this node's model space so parented/transformed
        // nodes sort correctly (the splat positions are model-space).
        val cameraWorld = sortCameraWorldPosition()
        hasSortCamera = cameraWorld != null
        if (cameraWorld == null) return
        val local = inverse(worldTransform) * Float4(cameraWorld, 1f)
        val cameraLocal = Position(local.x, local.y, local.z)
        val last = lastSortCameraPosition
        if (last != null) {
            val dx = cameraLocal.x - last.x
            val dy = cameraLocal.y - last.y
            val dz = cameraLocal.z - last.z
            val threshold = max(boundingRadius * 0.01f, 1e-5f)
            if (dx * dx + dy * dy + dz * dz < threshold * threshold) return
        }
        lastSortCameraPosition = cameraLocal
        val shown = shownSplats
        val budget = detailBudget
        sortJob = coroutineScope.launch {
            // Only when the budget leaves splats out, and once.
            val keptFirst = if (budget < splatCloud.count) {
                detailOrder ?: SplatBuffers.detailOrder(splatCloud).also { detailOrder = it }
            } else {
                null
            }
            val sorted = SplatBuffers.sortBackToFront(
                splatCloud.positions, splatCloud.count,
                cameraLocal.x, cameraLocal.y, cameraLocal.z,
                sortKeys, sortOrder, shown, keptFirst, budget
            )
            // A fresh buffer per sort: Filament owns an upload buffer asynchronously until the
            // GPU copy completes, so re-using one would race. 4 bytes per splat.
            val packedOrder = SplatBuffers.packOrder(sortOrder, sorted, textureSize)
            withContext(Dispatchers.Main) {
                orderUploads.submit(SplatOrderUpload(packedOrder, sorted, detailBudget = budget))
            }
        }
    }

    /** Trial build only: splats drawn, pixels they blend from here, budget in splats, bound in pixels. */
    @MainThread
    fun qaState(): DoubleArray {
        val drawn = min(drawnSplatCount, splatCloud.count)
        val shown = BooleanArray(splatCloud.count)
        for (slot in 0 until drawn) sortOrder[slot].let { if (it < splatCloud.count) shown[it] = true }
        return doubleArrayOf(
            drawn.toDouble(), viewpoint()?.blendedPixels(splatCloud, shown) ?: 0.0, detailBudget.toDouble(), 0.0
        )
    }

    var qaReach = 0f

    /** The camera of the scene in the coordinates of the cloud; `null` before there is one. */
    private fun viewpoint(): SplatViewpoint? {
        val view = collisionSystem?.view ?: return null
        val camera = view.camera ?: return null
        val viewport = view.viewport
        val viewFromWorld = camera.getViewMatrix(viewMatrixScratch)
        val projection = camera.getProjectionMatrix(projectionMatrixScratch)
        val world = worldTransform
        val viewFromModel = FloatArray(MATRIX_SIZE) { i ->
            val column = world[i / 4]
            (0 until 4).sumOf { k -> viewFromWorld[k * 4 + i % 4] * column[k] }.toFloat()
        }
        return SplatViewpoint(
            viewFromModel, projection[0].toFloat(), projection[5].toFloat(), viewport.width, viewport.height
        )
    }

    /**
     * The world position the painter's sort orders splats for: [cameraPositionProvider] when set,
     * else the camera of the view this node is rendered in. The scene hands every node it adds
     * (children included) its [collisionSystem], whose view is the one on screen — also in AR,
     * where that camera follows the device.
     */
    private fun sortCameraWorldPosition(): Position? {
        cameraPositionProvider?.let { return it() }
        val camera = collisionSystem?.view?.camera ?: return null
        val p = camera.getPosition(cameraPositionScratch)
        return Position(p[0].toFloat(), p[1].toFloat(), p[2].toFloat())
    }

    private fun buildDataTexture(format: Texture.InternalFormat): Texture = Texture.Builder()
        .width(textureSize)
        .height(textureSize)
        .levels(1)
        .sampler(Texture.Sampler.SAMPLER_2D)
        .format(format)
        .build(engine)

    @MainThread
    private fun uploadFloatTexture(texture: Texture, texels: FloatBuffer) {
        // FLOAT32 pixel data into an RGBA16F texture: the backend converts on upload (GL ES 3
        // accepts GL_FLOAT for RGBA16F), which keeps the packing pure-JVM testable and skips a
        // manual half-float conversion.
        texture.setImage(
            engine, 0,
            Texture.PixelBufferDescriptor(texels, Texture.Format.RGBA, Texture.Type.FLOAT)
        )
    }

    @MainThread
    private fun uploadOrder(value: SplatOrderUpload, onReleased: () -> Unit) {
        orderTexture.setImage(
            engine, 0,
            Texture.PixelBufferDescriptor(
                value.order, Texture.Format.R_INTEGER, Texture.Type.UINT
            ).apply {
                setCallback(orderReleaseHandler, Runnable { onReleased() })
            }
        )
        if (value.isSorted) {
            // The order first, then the slots it fills: a pending sort must not expose slots
            // from its count while the texture still contains the previous order.
            sortedCount = value.sortedCount
            hasSortLanded = true
            showDrawSlots(min(splatCount, sortedCount))
            // From here on the frames draw this budget: time them, not the ones before.
            if (detail.onDrawn(min(value.detailBudget, splatCloud.count))) backendLatency.restart()
        }
    }

    private fun floatBufferOf(vararg values: Float): FloatBuffer =
        ByteBuffer.allocateDirect(values.size * Float.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .put(values)
            .apply { rewind() }

    /**
     * Destroys the batch renderables + entities, this node, the material instances (via
     * [materialLoader]), the shared quad buffers, and frame-defers the four textures' destroy
     * (textures still bound to a reclaiming MaterialInstance must outlive it by a few frames —
     * the [EngineDestroyQueue] contract, see ImageNode / #874).
     */
    override fun destroy() {
        // Once only (#4259): a second call would free handles, material instances and
        // entity ids that may already belong to another node.
        if (isDestroyed) return
        orderUploads.destroy()
        backendLatency.restart()
        hasOwnFrameWork = false
        coroutineScope.cancel()
        // Renderable components first (while entity ids are still valid), then the entities.
        batchEntities.forEach { engine.safeDestroyRenderable(it) }
        batchEntities.forEach { engine.safeDestroyEntity(it) }
        super.destroy()
        // Ids last, and only AFTER super.destroy(): the batch entities are part of
        // [sceneEntities], which Node.destroy() removes from the scene. Recycling them any
        // earlier could let Filament reissue an id that this very teardown then removes from
        // the scene on the new owner's behalf. They are allocated here and referenced nowhere
        // else, so this node is unambiguously their owner (#2859).
        batchEntities.forEach { engine.safeRecycleEntity(it) }
        materialInstances.forEach { materialLoader.destroyMaterialInstance(it) }
        engine.safeDestroyVertexBuffer(quadVertexBuffer)
        engine.safeDestroyIndexBuffer(quadIndexBuffer)
        EngineDestroyQueue.of(engine).enqueueTexture(positionScaleTexture)
        EngineDestroyQueue.of(engine).enqueueTexture(colorOpacityTexture)
        EngineDestroyQueue.of(engine).enqueueTexture(rotationScaleTexture)
        EngineDestroyQueue.of(engine).enqueueTexture(orderTexture)
    }

    private companion object {
        /** `adb shell setprop log.tag.SplatDetail VERBOSE` prints every latency sample. */
        private const val DETAIL_LOG_TAG = "SplatDetail"
        private const val NANOS_PER_MS = 1_000_000L
        private const val MATRIX_SIZE = 16
    }
}
