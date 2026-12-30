package io.github.sceneview.node

import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.MainThread
import com.google.android.filament.Box
import com.google.android.filament.Camera
import com.google.android.filament.Engine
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
import io.github.sceneview.Entity
import io.github.sceneview.RenderedFrames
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
import io.github.sceneview.splat.SplatLevel
import io.github.sceneview.splat.SplatLevels
import io.github.sceneview.splat.SplatOrderUpload
import io.github.sceneview.splat.SplatOrderUploads
import io.github.sceneview.splat.SplatTextures
import io.github.sceneview.splat.SplatViewpoint
import io.github.sceneview.splat.isPointInView
import io.github.sceneview.splatFramingShape
import io.github.sceneview.toAabb
import io.github.sceneview.utils.renderedViewMatrix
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
import java.util.WeakHashMap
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
 * per-axis scale from data textures, projects its 3D covariance to the screen and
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
 *   the camera has moved beyond a small threshold (relative to the cloud radius), at most once
 *   per accepted frame. It uploads the draw order on the main thread (4 bytes per splat), rotating
 *   through three textures so earlier frames can finish reading theirs. Between re-sorts the order is stale by
 *   at most the camera delta, so slow orbits stay visually correct. The camera is the one of the
 *   scene the node is in (`SceneView` or `ARSceneView`), read every frame; pass a
 *   [cameraPositionProvider] only to sort for a different viewpoint.
 * - **Draw batching** — Filament clamps hardware instancing to 32767 instances per renderable
 *   ([SplatBuffers.MAX_INSTANCES_PER_BATCH]), silently. Larger clouds are split into multiple renderable
 *   batches under this single node, all sharing the same textures via each batch's
 *   `instanceOffset` material parameter. With multiple batches, per-batch `blendOrder` keys
 *   (global blend order) keep the batches compositing in texel order — which the sort keeps
 *   globally back-to-front.
 *
 * ### Adaptive detail
 *
 * The node starts large scans with a few thousand splats and adds detail as the GPU allows.
 * It merges neighboring splats to preserve the shape of the subject at lower counts. See
 * [adaptiveDetail] and [drawnSplatCount].
 *
 * ### Threading
 *
 * Construction performs Filament JNI calls (texture/buffer/renderable builders) and **must run
 * on the main thread** — in Compose use the `SceneScope.SplatNode` composable /
 * `rememberSplatCloud`. Merging and sorting run on a background dispatcher. All texture
 * uploads and material changes run on the main thread.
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

    /** Width in texels, shared by every level of detail. Texture height depends on the level. */
    val textureSize = SplatBuffers.textureSize(splatCloud.count)

    /** Contiguous instance ranges, one renderable batch each (Filament draws at most 32767 instances). */
    val batches = SplatBuffers.batchRanges(splatCloud.count)

    /** The node's own materials follow the current level. */
    private var textures = SplatTextures(
        engine, textureSize,
        rows = SplatBuffers.rows(min(splatCloud.count, SplatDetailGovernor.START_BUDGET), textureSize),
    )

    // A material outside this node may still sample any texture it was given. Keep one set
    // until destroy(), only if asked. Never expose a succession of disposable level textures.
    private var retainedTextures: SplatTextures? = null
    private var retainedWhole: SplatLevel? = null

    @MainThread
    private fun cloudTextures(): SplatTextures {
        retainedTextures?.let { return it }
        if (isDestroyed) return textures
        val original = if (uploadedLevel?.isWhole == true) null else packCloud()
        val retained = if (original == null) textures else {
            val texels = checkNotNull(original.level?.takeTexels())
            SplatTextures(engine, textureSize, texels.rows).apply {
                write(texels)
                writeOrder(original.order, 0, emptyList(), orderReleaseHandler) {}
            }
        }
        // Reuse the static attributes when the scene can draw the original cloud again.
        // Never keep a merged cloud alive on the heap for the sake of a texture handle.
        retainedWhole = original?.level ?: uploadedLevel?.takeIf { it.isWhole }
        retainedTextures = retained
        return retained
    }

    /**
     * Centers (xyz) and 3σ of the largest axis (w). The four public textures stay valid until
     * [destroy]. Reading them on the main thread can upload the original cloud if the scene is
     * drawing a merged level. If memory is tight, they keep that level instead.
     */
    @get:MainThread
    val positionScaleTexture: Texture get() = cloudTextures().positionScale

    /** Colors (rgb) and straight opacity (a) for [positionScaleTexture]. */
    @get:MainThread
    val colorOpacityTexture: Texture get() = cloudTextures().colorOpacity

    /** Rotation and per-axis scale as half floats for [positionScaleTexture]. */
    @get:MainThread
    val rotationScaleTexture: Texture get() = cloudTextures().rotationScale

    /** Last draw order for [positionScaleTexture], initially file order. Merged indices stay private. */
    @get:MainThread
    val orderTexture: Texture get() = cloudTextures().retainOrder()

    /** One material instance per batch (distinct `instanceOffset`), created via [materialLoader]. */
    val materialInstances: List<MaterialInstance> = batches.map { range ->
        materialLoader.createSplatInstance(
            positionScaleTexture = textures.positionScale,
            colorOpacityTexture = textures.colorOpacity,
            rotationScaleTexture = textures.rotationScale,
            orderTexture = textures.order,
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
    internal val framingShape by lazy(LazyThreadSafetyMode.NONE) {
        measuredBox?.let { splatFramingShape(splatCloud, it.toAabb()) }
    }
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
    private val sortKeys by lazy(LazyThreadSafetyMode.NONE) { LongArray(splatCloud.count) }
    private val sortOrder by lazy(LazyThreadSafetyMode.NONE) { IntArray(splatCloud.count) }

    /** How many splats the GPU sustains, found by measuring it — see [adaptiveDetail]. */
    private val detail = SplatDetailGovernor(
        splatCloud.count,
        // The nodes of an engine share its GPU, and what the first frames may cost.
        startPixels = SplatDetailGovernor.START_PIXELS / (1 + (adaptingNodes[materialLoader.engine] ?: 0)),
    ).also {
        if (it.canAdapt) adaptingNodes.merge(materialLoader.engine, 1, Int::plus)
    }

    /** Merges the splats a budget cannot draw one by one. Used by the sort, one at a time. */
    private val levels = SplatLevels(splatCloud, textureSize)

    /** The level of the last order submitted: the next sort keeps it while it still fits. */
    private var level: SplatLevel? = null

    /** Keep sorting the affordable level until the app changes its request. */
    private var heldForMemory = false

    /** The level the data textures hold, `null` until one was uploaded. */
    private var uploadedLevel: SplatLevel? = null

    /** A filter change only affects pixel coverage once its draw order reaches the GPU. */
    private var uploadedShown: BooleanArray? = null

    /** Counts the pixels of the splats on screen, and how short to cut them. */
    private val viewpoint = SplatViewpoint()
    private val viewFromModelScratch = FloatArray(MATRIX_SIZE)

    /** What the materials draw: how many sigmas a splat reaches at most. */
    private var reach = SplatViewpoint.WHOLE_REACH

    /** What [reach] was found for: the splats, and the pixels they may blend. */
    private var fittedLevel: SplatLevel? = null
    private var fittedBudget = 0.0

    /** About how many pixels the splats on screen blend at their longest, and how many as drawn. */
    private var wantedPixels = 0.0
    private val drawnPixels get() = min(wantedPixels, detail.pixelBudget)

    /** Whether the last frame had a camera to sort for: without one no order ever lands. */
    private var hasSortCamera = false
    private var isDetailCutLogged = false
    private val viewMatrixScratch = DoubleArray(MATRIX_SIZE)
    private val projectionMatrixScratch = DoubleArray(MATRIX_SIZE)
    private val projectionScale = DoubleArray(4)
    private val projectionShift = DoubleArray(2)

    /** The frames of the scene, `null` when an app renders this node with a loop of its own. */
    private val renderedFrames get() = collisionSystem?.view?.let(RenderedFrames::of)

    /** Frames the GPU was given; with no word of them, those the node was asked for. */
    private val submittedFrames get() = renderedFrames?.submitted ?: ownFrames
    private var ownFrames = 0L

    /** [submittedFrames] at the last sort, and whether the camera moved again since. */
    private var sortedAtFrame = 0L
    private var isSortOwed = false

    /**
     * How long the GPU takes to be ready for one more frame, counted from the last one.
     *
     * A Filament fence would not tell: it is reached as soon as the driver has handed the frame
     * over, however long the GPU then takes. It is all there is for an app with a loop of its own.
     */
    private val backendLatency = BackendLatencyProbe<Pair<Long, Fence?>>(
        createFence = {
            refusedBefore = renderedFrames?.refused ?: 0L
            when {
                renderedFrames != null -> submittedFrames to null
                engine.isValid -> submittedFrames to engine.createFence()
                else -> null
            }
        },
        waitingForFrame = { (submitted, fence) ->
            val frames = renderedFrames
            fence == null && frames != null && frames.submitted == submitted && frames.refused == refusedBefore
        },
        isReached = { (submitted, fence) ->
            val frames = renderedFrames
            when {
                fence != null -> fence.isReached()
                frames != null -> frames.submitted > submitted && !frames.isGpuBehind
                else -> null
            }
        },
        // After the engine went (imperative use) its fences went with it.
        destroyFence = { (_, fence) -> if (fence != null && engine.isValid) engine.destroyFence(fence) },
    )

    /** [RenderedFrames.refused] when the frame being timed was asked for. */
    private var refusedBefore = 0L

    /** FLUSH with no wait: the fence must reach the backend even on a tick that renders nothing. */
    private fun Fence.isReached(): Boolean? = when (runCatching { wait(Fence.Mode.FLUSH, 0L) }.getOrNull()) {
        Fence.FenceStatus.CONDITION_SATISFIED -> true
        Fence.FenceStatus.TIMEOUT_EXPIRED -> false
        else -> null
    }

    /**
     * Adjust the splat count and pixel coverage to the GPU. Enabled by default.
     *
     * Every splat costs the GPU on every frame, and a scan that a recent phone draws at full rate
     * can hold a modest one for seconds on a single frame — long enough for some drivers to
     * declare the GPU hung and end the process, with no exception to catch. So the node does not
     * draw a large cloud at once. It starts with a few thousand splats, measures how far behind
     * the GPU is, and draws more while it stays within about a tenth of a second:
     *
     * - A fast GPU can reach the original splats within a few frames.
     * - To reduce vertex work, the node merges neighboring splats into fewer, larger ones.
     * - To reduce blending, it shortens each splat and increases its opacity. It recomputes
     *   coverage as the camera moves, favoring a closed surface over a higher frame rate.
     *   Extreme close-ups or a severely overloaded GPU can still leave gaps.
     *
     * The answer is checked again about once a second for as long as the scene renders: splats
     * come back when the load drops (the camera backs away, another node leaves), and go when
     * the GPU falls behind, whatever the cause. They are added only on frames that show the
     * cloud with as many splats as the node allows: lowering [splatCount] never teaches it that
     * the whole cloud is affordable. [splatCount] and [shownSplats] still apply, among the splats
     * the GPU sustains; [drawnSplatCount] is what ends up on screen. A cloud of a few thousand
     * splats is always drawn whole.
     *
     * Set it to `false` to draw every splat asked for on every device — for a benchmark, a
     * screenshot test, or content you have sized for your slowest device yourself. In either
     * mode the scan can stay at its current detail if the next level would exhaust the heap.
     * Main thread only.
     */
    var adaptiveDetail: Boolean = true
        @MainThread set(value) {
            if (field == value) return
            field = value
            heldForMemory = false
            if (!value && !hasSortLanded && shownSplats == null) {
                showCloudUnsorted()
            }
            // What the probe was timing was drawn under the other rule.
            backendLatency.restart()
            fittedLevel = null
            // Re-sort for the new budget on the next frame, whatever the camera did.
            lastSortCameraPosition = null
            requestRender()
        }

    /** Splats the next sort may include: what the GPU sustains, or all of them. */
    private val detailBudget: Int
        get() = if (adaptiveDetail) detail.budget else splatCloud.count

    /**
     * Number of splats currently drawn: [splatCount], or fewer while [shownSplats] hides some or
     * [adaptiveDetail] merges more of them. A cloud that [adaptiveDetail] does not draw whole at
     * once reads `0` until its first sorted order reaches the GPU, a frame or two after the node
     * is attached. Main thread only.
     */
    val drawnSplatCount: Int
        get() = when {
            splatCount == 0 -> 0
            hasSortLanded -> sortedCount
            else -> min(splatCount, sortedCount)
        }

    /**
     * Maximum number of splats to draw, `0..splatCloud.count`. Defaults to the full cloud.
     *
     * Lower counts merge neighboring splats into larger ones. The scan keeps its shape and loses
     * fine detail. Fewer splats reduce sorting and vertex work. The number of pixels blended
     * still depends on how much of the screen the scan covers.
     *
     * The change takes effect after a background sort. Zero hides the cloud immediately.
     * To hide a part of it, use [shownSplats]. Before a first sort (a node
     * without a camera yet), lowering it draws the first splats of the file. Main thread only.
     */
    var splatCount: Int = splatCloud.count
        @MainThread set(value) {
            val clamped = value.coerceIn(0, splatCloud.count)
            if (field == clamped) return
            field = clamped
            heldForMemory = false
            // A hidden scan may stay parked indefinitely. Exclude that wait from GPU latency.
            if (clamped == 0) backendLatency.restart()
            showDrawSlots(drawnSplatCount)
            // Merge for the new count on the next frame, whatever the camera did.
            lastSortCameraPosition = null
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
            heldForMemory = false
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

    /** Draw slots the last uploaded order fills: every splat, the [shownSplats] ones, or fewer merged ones. */
    private var sortedCount: Int = splatCloud.count

    /** Whether a background sort has uploaded its order yet. */
    private var hasSortLanded = false

    override fun updateVisibility() {
        super.updateVisibility()
        if (isDestroyed) return
        if (!isVisible) backendLatency.restart()
        showDrawSlots(drawnSplatCount)
    }

    /** Draws the first [count] slots of the current order, batch by batch. */
    @MainThread
    private fun showDrawSlots(count: Int) {
        // The batch entities inherit the transform but have their own layer masks. A sort can
        // finish while an ancestor is hidden. Restore only its occupied slots when it returns.
        val slots = if (isVisible) count else 0
        batches.forEachIndexed { index, range ->
            val visible = SplatBuffers.visibleInBatch(slots, range)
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
            // The first frame must not draw the whole cloud (#6058): nothing shows until the first
            // sort lands, with the splats of the budget. Nothing is uploaded either: the sort
            // brings its own splats, packed off the main thread.
            sortedCount = 0
            showDrawSlots(0)
        } else {
            showCloudUnsorted()
        }
    }

    /**
     * Uploads the cloud's own splats in the order of the file and draws them, without waiting for a
     * sort: the first frame with a camera brings one.
     */
    @MainThread
    private fun showCloudUnsorted() {
        val upload = packCloud(retainedWhole ?: level?.takeIf { it.isWhole })
        if (upload == null) {
            // The first camera sort can still try the small starting level.
            heldForMemory = true
            sortedCount = 0
            return showDrawSlots(0)
        }
        level = upload.level
        orderUploads.submit(upload)
        sortedCount = splatCloud.count
        showDrawSlots(drawnSplatCount)
    }

    private fun packCloud(existing: SplatLevel? = null) = prepareUpload {
        (existing ?: levels.whole())?.let { whole ->
            SplatOrderUpload(
                SplatBuffers.packOrder(IntArray(splatCloud.count) { it }, splatCloud.count, textureSize),
                splatCloud.count,
                isSorted = false,
                level = whole,
            )
        }
    }

    // Fragmentation or a concurrent allocation can invalidate the heap snapshot. Catch only
    // during CPU preparation, before touching any of the displayed textures or materials.
    private inline fun prepareUpload(pack: () -> SplatOrderUpload?): SplatOrderUpload? =
        try {
            pack()
        } catch (_: OutOfMemoryError) {
            null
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
        // Keep drawing until the order lands and the GPU budget settles. A hidden scan needs
        // neither, even if a refused frame left a sort pending. Raising the count wakes it.
        addFrameActivityProvider {
            splatCount > 0 && isVisible && (sortJob?.isActive == true || isSortOwed || isJudgingDetail)
        }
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
        if (splatCount == 0 || !isVisible) return
        ownFrames++
        syncToneMapInverse()
        adaptDetail()
        fitReach()
        maybeResort()
    }

    internal val adaptsDetail: Boolean
        get() = !isDestroyed && adaptiveDetail && detail.canAdapt

    private val isJudgingDetail: Boolean
        get() = adaptsDetail && !heldForMemory && hasSortCamera && detail.needsFrames

    /**
     * Asks the backend how late it is and lets [detail] decide whether the next sort draws more
     * splats or fewer. One fence at a time, checked without waiting, and only while a budget is
     * being judged; nothing at all for a cloud small enough to be drawn whole from the start.
     */
    private fun adaptDetail() {
        if (!adaptsDetail || heldForMemory) return
        val now = System.nanoTime()
        val isShort = wantedPixels > detail.pixelBudget
        if (!detail.wantsSample(now, isShort)) return
        val refusedUntilNow = refusedBefore
        var latency = backendLatency.poll(now)
        if (latency == BackendLatencyProbe.NO_SAMPLE) return
        if (latency < BackendLatencyProbe.OVERDUE_NANOS && renderedFrames?.refused == refusedUntilNow) {
            // Late with no frame refused: not for the GPU, but for an app that is busy or caps its rate.
            latency = min(latency, SplatDetailGovernor.LIMIT_NANOS)
        }
        val before = detail.budget
        val pixelsBefore = drawnPixels
        // The budget limited these frames if they showed the cloud with every splat it allows:
        // not while [splatCount] or [shownSplats] ask for fewer, whose frames cost less.
        val limits = drawnSplatCount >= before && isCloudInView()
        val changed = detail.onSample(latency, limits, now, isShort, pixelsBefore)
        if (Log.isLoggable(DETAIL_LOG_TAG, Log.VERBOSE)) {
            Log.v(
                DETAIL_LOG_TAG,
                "backend ${latency / NANOS_PER_MS} ms behind, drawing $drawnSplatCount, " +
                    "budget $before -> ${detail.budget} of ${splatCloud.count}, limits=$limits, " +
                    "${pixelsBefore.toLong()} of ${wantedPixels.toLong()} pixels at $reach sigmas, " +
                    "pixel budget -> ${detail.pixelBudget.toLong()}" +
                    if (detail.isJudging) "" else ", holds",
            )
        }
        // The budget holds, or a sort for another is owed: either way this fence series is over.
        if (!detail.isJudging || changed) backendLatency.restart()
        // Held by slow samples: they may have been the app starting up. Ask again, unasked.
        val retryDelay = detail.takeRetryDelayNanos()
        if (retryDelay >= 0) {
            orderReleaseHandler.postDelayed(
                { if (!isDestroyed && isVisible && splatCount > 0 && adaptsDetail && !heldForMemory) requestRender() },
                retryDelay / NANOS_PER_MS,
            )
        }
        // The pixels follow on this very frame, without a sort: [fitReach].
        if (detail.budget == before) return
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
            camera.renderedViewMatrix(viewMatrixScratch),
            renderedProjection(camera),
            worldCentre.x.toDouble(), worldCentre.y.toDouble(), worldCentre.z.toDouble(),
        )
    }

    /** Apply the same post-projection scale and shift as the renderer, without allocating a matrix per tick. */
    private fun renderedProjection(camera: Camera): DoubleArray {
        val p = camera.getProjectionMatrix(projectionMatrixScratch)
        camera.getScaling(projectionScale)
        camera.getShift(projectionShift)
        for (i in 0 until MATRIX_SIZE step 4) {
            p[i] = p[i] * projectionScale[0] + 2 * projectionShift[0] * p[i + 3]
            p[i + 1] = p[i + 1] * projectionScale[1] + 2 * projectionShift[1] * p[i + 3]
        }
        return p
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
     * since the last sorted position. At most one sort is in flight, and one per frame that the GPU
     * takes: a slow one is not worth orders that no frame draws. A skipped frame simply retries on
     * the next one.
     */
    private fun maybeResort() {
        if (sortJob?.isActive == true) return
        isSortOwed = false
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
            isSortOwed = submittedFrames == sortedAtFrame
            if (isSortOwed) return
        }
        lastSortCameraPosition = cameraLocal
        sortedAtFrame = submittedFrames
        val shown = shownSplats
        val lastLevel = level
        val whole = retainedWhole
        val held = lastLevel.takeIf { heldForMemory }
        val budget = if (heldForMemory) held?.splats?.count ?: SplatDetailGovernor.START_BUDGET else detailBudget
        val wanted = min(splatCount, budget).coerceAtLeast(1)
        sortJob = coroutineScope.launch {
            val upload = prepareUpload {
                // Allocate both scratch arrays before checking the headroom for the new level.
                val order = sortOrder
                val next = held ?: levels.of(wanted, shown, lastLevel, sortKeys, whole) ?: return@prepareUpload null
                // A merged splat stands for shown ones only: there is nothing left to hide.
                val drawable = if (next.isWhole) shown else null
                val sorted = SplatBuffers.sortBackToFront(
                    next.splats.positions, next.splats.count,
                    cameraLocal.x, cameraLocal.y, cameraLocal.z,
                    sortKeys, order, drawable
                )
                // Filament owns the packed order until the GPU copy completes.
                val packedOrder = SplatBuffers.packOrder(order, sorted, textureSize)
                SplatOrderUpload(packedOrder, sorted, detailBudget = budget, level = next, shown = drawable)
            }
            withContext(Dispatchers.Main) {
                if (upload != null) {
                    level = upload.level
                    orderUploads.submit(upload)
                } else if (lastSortCameraPosition != null) {
                    // A setter may already have requested a different sort.
                    heldForMemory = true
                    backendLatency.restart()
                }
            }
        }
    }

    /**
     * Shortens the splats to what the GPU sustains from where the camera is on this frame: a sort
     * answers a frame or two later, and only to a camera that moves. Costs one matrix when nothing
     * moved since the last call: `SceneView` places its camera after the nodes had their frame, and
     * calls it again.
     */
    internal fun fitReach() {
        if (isDestroyed || splatCount == 0 || !isVisible) return
        val level = uploadedLevel ?: return
        val most = if (level.isWhole) SplatViewpoint.WHOLE_REACH else SplatViewpoint.MERGED_REACH
        if (!adaptiveDetail || !detail.canAdapt) return applyReach(most)
        if (!moveViewpoint(level)) return
        val shown = uploadedShown
        wantedPixels = viewpoint.blendedPixels(level.splats, shown, most)
        detail.closedPixels = viewpoint.closedPixels(level.splats, shown)
        fittedBudget = detail.pixelBudget
        applyReach(viewpoint.reachWithin(level.splats, shown, most, wantedPixels, detail.pixelBudget))
    }

    private fun applyReach(value: Float) {
        if (value == reach) return
        reach = value
        materialInstances.forEach { it.setParameter("reach", value) }
    }

    /**
     * Puts the camera of the scene in the coordinates of the cloud.
     *
     * @return `false` when [reach] still holds: neither the camera, nor [level], nor what the GPU
     * sustains changed since it was found, or there is no camera to find it for.
     */
    private fun moveViewpoint(level: SplatLevel): Boolean {
        val view = collisionSystem?.view ?: return false
        val camera = view.camera ?: return false
        val viewport = view.viewport
        val viewFromWorld = camera.renderedViewMatrix(viewMatrixScratch)
        val projection = renderedProjection(camera)
        val world = worldTransform
        // Column-major, as Filament has them: view · world.
        for (column in 0 until 4) {
            val w = world[column]
            for (row in 0 until 4) {
                viewFromModelScratch[column * 4 + row] = (
                    viewFromWorld[row] * w.x + viewFromWorld[4 + row] * w.y +
                        viewFromWorld[8 + row] * w.z + viewFromWorld[12 + row] * w.w
                    ).toFloat()
            }
        }
        val hasMoved = viewpoint.set(
            viewFromModelScratch, projection[0].toFloat(), projection[5].toFloat(), viewport.width, viewport.height,
            offsetX = -projection[8].toFloat(), offsetY = -projection[9].toFloat(),
        )
        val isFitted = level === fittedLevel && detail.pixelBudget == fittedBudget
        fittedLevel = level
        fittedBudget = detail.pixelBudget
        return hasMoved || !isFitted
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

    /** Gives [level] to the materials, unless they have it already. */
    @MainThread
    private fun uploadLevel(level: SplatLevel) {
        if (level === uploadedLevel) return
        val texels = level.takeTexels()
        val next = if (level.isWhole && retainedWhole != null) {
            checkNotNull(retainedTextures)
        } else {
            if (texels == null) return
            // Only reuse empty textures. The last level may still be on the GPU.
            val empty = textures.takeIf { uploadedLevel == null && it.rows == texels.rows }
            (empty ?: SplatTextures(engine, textureSize, texels.rows)).apply { write(texels) }
        }
        if (next !== textures) {
            next.bindTo(materialInstances)
            if (textures !== retainedTextures) textures.destroy()
            textures = next
        }
        uploadedLevel = level
    }

    @MainThread
    private fun uploadOrder(value: SplatOrderUpload, onReleased: () -> Unit) {
        // The splats, then the order that numbers them, with no frame in between.
        value.level?.let(::uploadLevel)
        textures.writeOrder(value.order, submittedFrames, materialInstances, orderReleaseHandler, onReleased)
        if (uploadedShown !== value.shown) {
            uploadedShown = value.shown
            fittedLevel = null
        }
        if (value.isSorted) {
            // The order first, then the slots it fills: a pending sort must not expose slots
            // from its count while the texture still contains the previous order.
            sortedCount = value.sortedCount
            hasSortLanded = true
            showDrawSlots(drawnSplatCount)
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
        if (detail.canAdapt) adaptingNodes.merge(engine, -1, Int::plus)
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
        if (retainedTextures !== textures) retainedTextures?.destroy()
        textures.destroy()
    }

    private companion object {
        /** `adb shell setprop log.tag.SplatDetail VERBOSE` prints every latency sample. */
        private const val DETAIL_LOG_TAG = "SplatDetail"
        private const val NANOS_PER_MS = 1_000_000L
        private const val MATRIX_SIZE = 16

        /** How many nodes of each engine are large enough to adapt. Main thread only. */
        private val adaptingNodes = WeakHashMap<Engine, Int>()
    }
}
