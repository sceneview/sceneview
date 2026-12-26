package io.github.sceneview.web.nodes

import io.github.sceneview.collision.Box as CollisionBox
import io.github.sceneview.collision.Vector3
import io.github.sceneview.core.splat.SplatCloud
import io.github.sceneview.math.Position
import io.github.sceneview.math.computeWorldToLocal
import io.github.sceneview.math.worldToLocalPosition
import io.github.sceneview.web.bindings.Engine
import io.github.sceneview.web.bindings.Entity
import io.github.sceneview.web.bindings.IndexBuffer
import io.github.sceneview.web.bindings.Material
import io.github.sceneview.web.bindings.MaterialInstance
import io.github.sceneview.web.bindings.VertexBuffer
import io.github.sceneview.web.splat.FrameLatencyProbe
import io.github.sceneview.web.splat.SplatDetailGovernor
import io.github.sceneview.web.bindings.newEntity
import io.github.sceneview.web.splat.SplatWebBuffers
import io.github.sceneview.web.splat.createSplatMaterial
import io.github.sceneview.web.splat.filamentBox
import io.github.sceneview.web.splat.indexBufferBuilder
import io.github.sceneview.web.splat.indexTypeUshort
import io.github.sceneview.web.splat.nearestClampSampler
import io.github.sceneview.web.splat.pixelBufferFloat
import io.github.sceneview.web.splat.pixelBufferUbyte
import io.github.sceneview.web.splat.primitiveTypeTriangles
import io.github.sceneview.web.splat.renderableManagerBuilder
import io.github.sceneview.web.splat.sampler2d
import io.github.sceneview.web.splat.formatRgba16f
import io.github.sceneview.web.splat.formatRgba8
import io.github.sceneview.web.splat.textureBuilder
import io.github.sceneview.web.splat.vertexAttributePosition
import io.github.sceneview.web.splat.attributeTypeFloat3
import io.github.sceneview.web.splat.vertexBufferBuilder
import dev.romainguy.kotlin.math.Float4
import kotlinx.browser.document
import kotlinx.browser.window
import org.khronos.webgl.Float32Array
import org.khronos.webgl.Uint16Array
import org.w3c.dom.events.Event
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * A node that renders a 3D Gaussian Splatting ([SplatCloud]) scene on the web — the
 * Kotlin/JS + Filament.js port of Android's `io.github.sceneview.node.SplatNode`
 * (#2646 P2). Same Filament engine (WASM/WebGL2 backend), same rendering design:
 *
 * Each gaussian is an oriented screen-space ellipse, projected from its 3D covariance.
 * Four static RGBA16F attribute textures are uploaded in cloud order; a fifth, RGBA8,
 * texture carries the draw order (one 3-byte index per slot) and is the only upload on a
 * painter's re-sort.
 * The shader reverses sRGB/Filmic before the View applies its display colour transform:
 * splat colours are display-referred, and [io.github.sceneview.web.SceneView] tone-maps
 * with Filmic (as Android does), so a 0.5 grey splat reads 0.5 on screen. A view switched
 * to another tone mapper shows splats with shifted colours.
 * Draws are split at 32767 instances, sharing textures and using global blend order.
 * A cloud holds at most 2^24 splats ([SplatWebBuffers.MAX_SPLATS]).
 *
 * A scan is drawn whole on a device that keeps up, and with fewer splats on one that does
 * not: the node starts from a few thousand, measures how late its frames are, and adds
 * splats while the page stays responsive — see [adaptiveDetail] and [drawnSplatCount].
 *
 * Construction performs Filament WASM calls and must run after `Filament.init()` —
 * always create through [io.github.sceneview.web.addSplatNode], which also registers the
 * batch entities with the scene.
 *
 * The parsers are the shared KMP `sceneview-core` ones — `SplatParser.parse(bytes, url)`
 * accepts INRIA `.ply`, Niantic `.spz` and headerless `.splat` as on Android.
 */
class SplatNode internal constructor(
    private val filamentEngine: Engine,
    entity: Entity,
    val splatCloud: SplatCloud,
) : Node(filamentEngine, entity) {

    init {
        SplatWebBuffers.requireSupportedCount(splatCloud.count)
    }

    /**
     * Invoked on the frame loop to obtain the current camera **world** position for the
     * painter's sort (the node maps it into its own model space, so transformed/parented
     * nodes sort correctly). `null` disables view-dependent sorting (expect popping when
     * orbiting to the far side). Wired by `addSplatNode`.
     */
    var cameraPositionProvider: (() -> Position)? = null

    /**
     * Whether a world point is inside the camera's frame — wired by `addSplatNode` to the
     * view's camera. `null` counts every point as in view.
     */
    internal var isInViewProvider: ((x: Float, y: Float, z: Float) -> Boolean)? = null

    /**
     * The WebGL 2 context the engine draws with, for the sync objects that time its frames —
     * wired by `addSplatNode`. `null`, or a context without them, times ticks instead.
     */
    internal var glContext: dynamic = null

    // Repaint hook: inherits Node.onInvalidate (#2024 P5b) — the render gate
    // cannot infer a texture re-upload, so re-sorts invoke it explicitly.

    /** Scene-detach hook run first on [destroy] — set by the factory. */
    internal var onDetach: ((Array<Entity>) -> Unit)? = null

    /** Side of the five square textures. */
    val textureSize = SplatWebBuffers.textureSize(splatCloud.count)

    /** Contiguous instance ranges, one renderable batch each (cap 32767 instances per draw). */
    val batches = SplatWebBuffers.batchRanges(splatCloud.count)

    /** Model-space culling AABB `[cx, cy, cz, hx, hy, hz]` of the whole cloud. */
    private val boundingBox: FloatArray = SplatWebBuffers.boundingBox(splatCloud)

    /** Rough cloud radius — scales the camera-motion threshold that gates a re-sort. */
    private val boundingRadius: Float = max(boundingBox[3], max(boundingBox[4], boundingBox[5]))

    init {
        // Real per-node picking bounds (#2024 P5c): the cloud's model-space
        // AABB, known at construction — no post-load gate like glTF assets.
        collisionShape = CollisionBox(
            Vector3(boundingBox[3] * 2f, boundingBox[4] * 2f, boundingBox[5] * 2f),
            Vector3(boundingBox[0], boundingBox[1], boundingBox[2]),
        )
    }

    private val material: Material = createSplatMaterial(filamentEngine)
    private val positionScaleTexture = buildDataTexture()
    private val colorOpacityTexture = buildDataTexture()
    private val rotationTexture = buildDataTexture()
    private val scaleTexture = buildDataTexture()
    private val orderTexture = buildDataTexture(formatRgba8())

    /** One material instance per batch (distinct `instanceOffset`). */
    private val materialInstances: List<MaterialInstance> = batches.map { range ->
        material.createInstance().also { instance ->
            val sampler = nearestClampSampler()
            instance.setTextureParameter("splatPositionScale", positionScaleTexture, sampler)
            instance.setTextureParameter("splatColorOpacity", colorOpacityTexture, sampler)
            instance.setTextureParameter("splatRotation", rotationTexture, sampler)
            instance.setTextureParameter("splatScale", scaleTexture, sampler)
            instance.setTextureParameter("splatOrder", orderTexture, sampler)
            // float parameters carrying integral values — the web runtime's embind has no
            // setIntParameter (see splat_web.mat's header for the full rationale).
            instance.setFloatParameter("texWidth", textureSize.toDouble())
            instance.setFloatParameter("instanceOffset", range.first.toDouble())
        }
    }

    private val quadVertexBuffer: VertexBuffer
    private val quadIndexBuffer: IndexBuffer

    /** One renderable entity per batch, transform-parented under this node's entity. */
    internal val batchEntities: List<Entity>

    /** Instance count currently baked into each batch renderable (rebuilds are in place). */
    private val batchBuiltCounts: IntArray = IntArray(batches.size) { batches[it].count() }

    /** Instance count currently displayed per batch — `0` means hidden via layer mask. */
    private val batchVisibleCounts: IntArray = IntArray(batches.size) { batches[it].count() }

    private var lastSortCameraPosition: Position? = null

    /** How many splats this device sustains, found by measuring it — see [adaptiveDetail]. */
    private val detail = SplatDetailGovernor(splatCloud.count)

    /** [SplatWebBuffers.detailOrder], built the first time a budget leaves splats out, and kept. */
    private var detailOrder: IntArray? = null

    /** Draw slots the uploaded order fills: every splat, or the detail budget. */
    private var sortedCount = 0

    /** A sort is owed whatever the camera did: the budget changed. */
    private var isResortOwed = false

    /** The camera moved since the budget was last judged: what it costs may have changed. */
    private var isRejudgeOwed = false
    private var isDetailCutLogged = false

    /** Sync objects are never signalled on this context: frames are timed tick to tick. */
    private var isSyncAbandoned = false

    private val frameLatency = FrameLatencyProbe<Any>(
        createFence = {
            val gl = glContext
            if (!isSyncAbandoned && gl != null && gl.fenceSync != undefined &&
                !(gl.isContextLost() as Boolean)
            ) {
                val sync: Any? = gl.fenceSync(gl.SYNC_GPU_COMMANDS_COMPLETE, 0)
                // A sync object only signals once the commands before it were sent.
                gl.flush()
                sync ?: TICK_FENCE
            } else {
                TICK_FENCE
            }
        },
        isReached = { fence ->
            val gl = glContext
            when {
                fence === TICK_FENCE -> true
                gl == null || (gl.isContextLost() as Boolean) -> null
                else -> gl.getSyncParameter(fence, gl.SYNC_STATUS) == gl.SIGNALED
            }
        },
        destroyFence = { fence -> if (fence !== TICK_FENCE) glContext?.deleteSync(fence) },
    )

    /**
     * A tab that comes back from the background has not drawn a slow frame: what was being
     * timed when it left, or while it was away, says nothing about the device.
     */
    private val visibilityListener: (Event) -> Unit = { frameLatency.restart() }

    init {
        document.addEventListener(VISIBILITY_EVENT, visibilityListener)
    }

    /**
     * Whether the node draws fewer splats than asked while the device cannot keep up. `true`
     * by default.
     *
     * Every splat costs the GPU on every frame, and its place in the back-to-front sort costs
     * the page's only thread on every camera move. A scan that a laptop draws at full rate can
     * hold a phone for seconds on one frame: the page stops answering, and the browser may take
     * its graphics context away. So the node does not draw a large cloud at once. It starts
     * with a few thousand splats, measures how late its frames are, and adds splats while they
     * stay within about a tenth of a second:
     *
     * - a device that keeps up reaches the whole cloud within a few frames, and then draws
     *   exactly what it drew before this existed;
     * - a device that does not settles on what it sustains — a lighter picture of the whole
     *   scan, the large splats that close its surfaces kept in preference to the small ones.
     *
     * The answer is checked again when the camera moves, at most once a second: splats come
     * back when the load drops (the camera backs away), and go when the frames fall behind,
     * whatever the cause. They are added only on frames that show the cloud with as many splats
     * as the node allows: lowering [splatCount] never teaches it that the whole cloud is
     * affordable. [splatCount] still applies, among the splats the device sustains;
     * [drawnSplatCount] is what ends up on screen. A cloud of a few thousand splats is always
     * drawn whole.
     *
     * Set it to `false` to draw every splat asked for on every device, as before — for a
     * benchmark, a screenshot test, or content you have sized for your slowest device yourself.
     */
    var adaptiveDetail: Boolean = true
        set(value) {
            if (field == value || isDestroyed) return
            field = value
            // What the probe was timing was drawn under the other rule.
            frameLatency.restart()
            isResortOwed = true
            onInvalidate?.invoke()
        }

    /** Splats the next sort may include: what the device sustains, or all of them. */
    private val detailBudget: Int
        get() = if (adaptiveDetail) detail.budget else splatCloud.count

    /**
     * Number of splats currently drawn: [splatCount], or fewer while [adaptiveDetail] holds
     * some back.
     */
    val drawnSplatCount: Int
        get() = min(splatCount, sortedCount)

    init {
        // The first frames draw the detail budget, in the file's order; the first frame with a
        // cameraPositionProvider sorts it. A cloud within the budget is uploaded whole.
        val identityOrder = IntArray(splatCloud.count) { it }
        positionScaleTexture.setImage(filamentEngine, 0, pixelBufferFloat(
            SplatWebBuffers.packPositionScale(splatCloud, identityOrder, textureSize)))
        colorOpacityTexture.setImage(filamentEngine, 0, pixelBufferFloat(
            SplatWebBuffers.packColorOpacity(splatCloud, identityOrder, textureSize)))
        val (rotation, scale) = SplatWebBuffers.packRotationScale(splatCloud, textureSize)
        rotationTexture.setImage(filamentEngine, 0, pixelBufferFloat(rotation))
        scaleTexture.setImage(filamentEngine, 0, pixelBufferFloat(scale))
        val firstBudget = detailBudget
        uploadOrder(if (firstBudget < splatCloud.count) keptFirst().copyOf(firstBudget) else identityOrder)
        sortedCount = firstBudget
        detail.onDrawn(firstBudget)

        // The shared unit quad ([-1, 1]^2 at z = 0) instanced once per splat.
        quadVertexBuffer = vertexBufferBuilder()
            .bufferCount(1)
            .vertexCount(4)
            .attribute(vertexAttributePosition(), 0, attributeTypeFloat3(), 0, 3 * 4)
            .build(filamentEngine)
            .also { vb ->
                val corners = Float32Array(
                    arrayOf(
                        -1f, -1f, 0f,
                        1f, -1f, 0f,
                        1f, 1f, 0f,
                        -1f, 1f, 0f
                    )
                )
                vb.setBufferAt(filamentEngine, 0, corners)
            }
        quadIndexBuffer = indexBufferBuilder()
            .indexCount(6)
            .bufferType(indexTypeUshort())
            .build(filamentEngine)
            .also { ib ->
                ib.setBuffer(filamentEngine, Uint16Array(arrayOf<Short>(0, 1, 2, 0, 2, 3)))
            }

        // One renderable entity per batch, parented under this node's transform so the
        // node's (world) transform drives every batch (the shader reads
        // getWorldFromModelMatrix()).
        batchEntities = batches.indices.map { index ->
            newEntity().also { batchEntity ->
                adoptChildEntity(batchEntity)
                // Never the whole cloud first: a batch is built with the slots it shows.
                val visible = SplatWebBuffers.visibleInBatch(sortedCount, batches[index])
                val built = if (visible > 0) visible else batches[index].count()
                buildBatchRenderable(batchEntity, index, built)
                batchBuiltCounts[index] = built
                if (visible == 0) {
                    val renderableManager = filamentEngine.getRenderableManager()
                    renderableManager.setLayerMask(renderableManager.getInstance(batchEntity), 0xff, 0x00)
                }
                batchVisibleCounts[index] = visible
            }
        }
    }

    private fun keptFirst(): IntArray =
        detailOrder ?: SplatWebBuffers.detailOrder(splatCloud).also { detailOrder = it }

    /**
     * Number of splats rendered, `0..splatCloud.count`. Defaults to the full cloud.
     *
     * Lowering it truncates the draw to the first N texels of the current (sorted) order —
     * a cheap LOD / reveal-animation hook, mirroring the Android node. Batches that become
     * empty are hidden via layer mask (instanced draws need >= 1 instance); partially
     * visible batches are rebuilt in place with the reduced instance count.
     */
    var splatCount: Int = splatCloud.count
        set(value) {
            val clamped = value.coerceIn(0, splatCloud.count)
            if (field == clamped || isDestroyed) return
            field = clamped
            showDrawSlots(min(clamped, sortedCount))
            onInvalidate?.invoke()
        }

    /**
     * Draws the first [count] slots of the current order. Batches that become empty are hidden
     * via layer mask; partially filled batches are rebuilt in place with the reduced instance
     * count.
     */
    private fun showDrawSlots(count: Int) {
        val renderableManager = filamentEngine.getRenderableManager()
        batches.forEachIndexed { index, range ->
            val visible = SplatWebBuffers.visibleInBatch(count, range)
            if (visible == batchVisibleCounts[index]) return@forEachIndexed
            val batchEntity = batchEntities[index]
            if (visible == 0) {
                renderableManager.setLayerMask(
                    renderableManager.getInstance(batchEntity), 0xff, 0x00
                )
            } else {
                if (visible != batchBuiltCounts[index]) {
                    // Instance count is baked at build time (no runtime setter) —
                    // rebuild the renderable in place on the same entity. The rebuild
                    // resets the layer mask, so re-assert visibility below.
                    renderableManager.destroy(batchEntity)
                    buildBatchRenderable(batchEntity, index, visible)
                    batchBuiltCounts[index] = visible
                }
                renderableManager.setLayerMask(
                    renderableManager.getInstance(batchEntity), 0xff, 0xff
                )
            }
            batchVisibleCounts[index] = visible
        }
    }

    /**
     * (Re)builds one batch renderable on [batchEntity] with [instanceCount] instances.
     *
     * All batches share the unit quad geometry, the full-cloud bounding box (instances
     * are displaced in the vertex shader, so per-batch tight boxes would not survive
     * re-sorts), and the shared data textures. With several batches, a global `blendOrder`
     * keyed on the batch index keeps Filament compositing them in texel order — the
     * painter's sort orders slots globally back-to-front, so batch 0 is always the
     * farthest slice.
     */
    private fun buildBatchRenderable(batchEntity: Entity, batchIndex: Int, instanceCount: Int) {
        val builder = renderableManagerBuilder()
            .boundingBox(filamentBox(boundingBox))
            .geometry(0, primitiveTypeTriangles(), quadVertexBuffer, quadIndexBuffer)
            .material(0, materialInstances[batchIndex])
            .instances(instanceCount)
            .culling(true)
            .castShadows(false)
            .receiveShadows(false)
        if (batches.size > 1) {
            builder.blendOrder(0, batchIndex)
            builder.globalBlendOrderEnabled(0, true)
        }
        builder.build(filamentEngine, batchEntity)
    }

    /**
     * Judges the detail budget, then re-sorts back-to-front when the budget changed or the
     * camera has moved more than ~1% of the cloud radius since the last sorted position — the
     * same threshold as the Android node. Runs synchronously on the frame tick (single-threaded
     * JS), so the splats a budget leaves out are also splats the page does not sort.
     */
    override fun onFrame(deltaTime: Float) {
        super.onFrame(deltaTime)
        if (isDestroyed) return
        // The first frame back must not count time offscreen as GPU latency.
        if (deltaTime == 0f) frameLatency.restart()
        // Map the camera world position into this node's model space so
        // parented/transformed nodes sort correctly (splat positions are model-space).
        val cameraLocal = cameraPositionProvider
            ?.let { worldToLocalPosition(it(), computeWorldToLocal(worldTransform)) }
        adaptDetail(cameraLocal)
        val last = lastSortCameraPosition
        var moved = cameraLocal != null
        if (cameraLocal != null && last != null) {
            val dx = cameraLocal.x - last.x
            val dy = cameraLocal.y - last.y
            val dz = cameraLocal.z - last.z
            val threshold = max(boundingRadius * 0.01f, 1e-5f)
            moved = dx * dx + dy * dy + dz * dz >= threshold * threshold
        }
        if (!moved && !isResortOwed) return
        isResortOwed = false
        if (moved) isRejudgeOwed = true
        val budget = detailBudget
        val keptFirst = if (budget < splatCloud.count) keptFirst() else null
        val order = if (cameraLocal != null) {
            lastSortCameraPosition = cameraLocal
            SplatWebBuffers.sortBackToFront(
                splatCloud.positions, splatCloud.count,
                cameraLocal.x, cameraLocal.y, cameraLocal.z,
                keptFirst, budget,
            )
        } else {
            // No camera to sort for: the budget still applies, in the file's order.
            keptFirst?.copyOf(budget) ?: IntArray(splatCloud.count) { it }
        }
        uploadOrder(order)
        sortedCount = order.size
        showDrawSlots(min(splatCount, sortedCount))
        // From here on the frames draw this budget: time them, not the ones before.
        if (detail.onDrawn(min(budget, splatCloud.count))) frameLatency.restart()
        onInvalidate?.invoke()
    }

    /**
     * Asks how late the frames are and lets [detail] decide whether the next sort draws more
     * splats or fewer. One sync object at a time, checked without waiting, and only while a
     * budget is being judged; nothing at all for a cloud small enough to be drawn whole.
     */
    private fun adaptDetail(cameraLocal: Position?) {
        if (!adaptiveDetail || !detail.canAdapt) return
        val now = window.performance.now()
        if (!detail.wantsSample(now, reopen = isRejudgeOwed)) return
        isRejudgeOwed = false
        // Samples only mean something while frames follow one another: keep the view painting.
        onInvalidate?.invoke()
        val latency = frameLatency.poll(now)
        if (frameLatency.takeStuck() && !isSyncAbandoned) {
            isSyncAbandoned = true
            console.info(
                "SceneView: a WebGL sync object was still pending after " +
                    "${FrameLatencyProbe.STUCK_MS.toInt()} ms; SplatNode now times its frames " +
                    "from one animation tick to the next."
            )
        }
        if (latency == FrameLatencyProbe.NO_SAMPLE) return
        val before = detail.budget
        // The budget limited these frames if they showed the cloud with every splat it allows:
        // not while [splatCount] asks for fewer, whose frames cost less.
        val limits = drawnSplatCount >= before && isCloudInView(cameraLocal)
        val changed = detail.onSample(latency, limits, now)
        // The budget holds, or a sort for another is owed: either way this series is over.
        if (!detail.isJudging || changed) frameLatency.restart()
        // Held by slow samples: they may have been the page loading. Judge again, unasked.
        val retryDelay = detail.takeRetryDelayMs()
        if (retryDelay >= 0.0) {
            window.setTimeout({
                if (!isDestroyed) {
                    isRejudgeOwed = true
                    onInvalidate?.invoke()
                }
            }, retryDelay.toInt())
        }
        if (!changed) return
        isResortOwed = true
        if (detail.budget < before && !isDetailCutLogged) {
            isDetailCutLogged = true
            console.info(
                "SceneView: frames were ${latency.toInt()} ms late with $before of " +
                    "${splatCloud.count} splats; drawing fewer until the device keeps up " +
                    "(SplatNode.adaptiveDetail). Logged once per node."
            )
        }
    }

    /**
     * Whether the frames being timed draw this cloud: its centre is in the frame, or the camera
     * is inside it (a room scan). A cloud seen only by a corner, or not at all, costs little now
     * and everything once the camera turns to it, so its budget must not grow meanwhile.
     */
    private fun isCloudInView(cameraLocal: Position?): Boolean {
        if (cameraLocal != null &&
            abs(cameraLocal.x - boundingBox[0]) <= boundingBox[3] &&
            abs(cameraLocal.y - boundingBox[1]) <= boundingBox[4] &&
            abs(cameraLocal.z - boundingBox[2]) <= boundingBox[5]
        ) {
            return true
        }
        val isInView = isInViewProvider ?: return true
        val centre = worldTransform * Float4(boundingBox[0], boundingBox[1], boundingBox[2], 1f)
        return isInView(centre.x, centre.y, centre.z)
    }

    private fun buildDataTexture(format: dynamic = formatRgba16f()) = textureBuilder()
        .width(textureSize)
        .height(textureSize)
        .levels(1)
        .sampler(sampler2d())
        .format(format)
        .build(filamentEngine)

    private fun uploadOrder(order: IntArray) {
        orderTexture.setImage(
            filamentEngine, 0,
            pixelBufferUbyte(SplatWebBuffers.packOrder(order, textureSize, splatCloud.count)),
        )
    }

    /**
     * Destroys the batch renderables + entities, this node (via `super`), the material
     * instances, the material, the shared quad buffers, and the shared data textures —
     * instances strictly before material and textures (Filament asserts on a texture
     * still bound to a live MaterialInstance), the same ordering as the Android node and
     * the light teardown's component-then-entity rule (#1700).
     */
    override fun destroy() {
        if (isDestroyed) return
        // Remove the batch entities from the scene FIRST (the factory's hook) — a
        // destroyed renderable must never be left registered.
        onDetach?.invoke(batchEntities.toTypedArray())
        onDetach = null
        frameLatency.restart()
        document.removeEventListener(VISIBILITY_EVENT, visibilityListener)
        val renderableManager = filamentEngine.getRenderableManager()
        val transformManager = filamentEngine.getTransformManager()
        batchEntities.forEach { batchEntity ->
            if (renderableManager.hasComponent(batchEntity)) renderableManager.destroy(batchEntity)
            if (transformManager.hasComponent(batchEntity)) transformManager.destroy(batchEntity)
            filamentEngine.destroyEntity(batchEntity)
        }
        // Flips isDestroyed, destroys children, detaches, frees this node's entity.
        super.destroy()
        materialInstances.forEach { filamentEngine.destroyMaterialInstance(it) }
        filamentEngine.destroyMaterial(material)
        filamentEngine.destroyVertexBuffer(quadVertexBuffer)
        filamentEngine.destroyIndexBuffer(quadIndexBuffer)
        filamentEngine.destroyTexture(positionScaleTexture)
        filamentEngine.destroyTexture(colorOpacityTexture)
        filamentEngine.destroyTexture(rotationTexture)
        filamentEngine.destroyTexture(scaleTexture)
        filamentEngine.destroyTexture(orderTexture)
    }

    private companion object {
        /** Stands for a fence where WebGL has no sync object: reached on the next tick. */
        val TICK_FENCE = Any()

        const val VISIBILITY_EVENT = "visibilitychange"
    }
}
