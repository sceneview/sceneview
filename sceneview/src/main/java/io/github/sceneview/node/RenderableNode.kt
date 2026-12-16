package io.github.sceneview.node

import com.google.android.filament.Box
import com.google.android.filament.Engine
import com.google.android.filament.Material
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
import io.github.sceneview.Entity
import io.github.sceneview.FilamentEntity
import io.github.sceneview.NULL_ENTITY
import io.github.sceneview.components.RenderableComponent
import io.github.sceneview.components.RenderableInstance
import io.github.sceneview.geometries.Geometry
import io.github.sceneview.geometries.setGeometry
import io.github.sceneview.geometries.mergedForSinglePrimitive
import io.github.sceneview.geometries.geometry
import io.github.sceneview.safeDestroyGeometry
import io.github.sceneview.math.toVector3Box
import io.github.sceneview.bumpRenderableGeneration
import io.github.sceneview.matchToneMapInverse
import io.github.sceneview.renderableGeneration
import io.github.sceneview.safeDestroyMaterialInstance
import io.github.sceneview.safeDestroyRenderable
import io.github.sceneview.utils.readBuffer
import java.util.WeakHashMap

// Standalone nodes have no Context or MaterialLoader. Load the merged APK asset once per
// engine on the main thread. Engine.destroy() reclaims the material with the engine.
private val fallbackMaterials = WeakHashMap<Engine, Material>()

private fun Engine.createFallbackInstance(): MaterialInstance {
    val material = fallbackMaterials.getOrPut(this) {
        val path = "/assets/materials/opaque_unlit_colored.filamat"
        val payload = checkNotNull(RenderableNode::class.java.getResourceAsStream(path)) {
            "Missing mesh material $path"
        }.readBuffer()
        Material.Builder().payload(payload, payload.remaining()).build(this)
    }
    // Match Filament's linear grey. Its built-in material filters out the MNT | DEP variant
    // DPCF needs even for renderables that only receive shadows (#5822).
    return material.createInstance().apply {
        setParameter("color", 0.8f, 0.8f, 0.8f, 1f)
    }
}

/**
 * A Node represents a transformation within the scene graph's hierarchy.
 *
 * This node contains a renderable model for the rendering engine to render.
 *
 * Each node can have an arbitrary number of child nodes and one parent. The parent may be
 * another node, or the scene root
 * .
 */
open class RenderableNode(
    engine: Engine,
    @FilamentEntity entity: Entity = NULL_ENTITY,
) : Node(engine, entity), RenderableComponent {

    private var boundGeometry: Geometry? = null
    private var mergeGeometryPrimitives = false
    private var replayGeometryBuilder: RenderableManager.Builder.() -> Unit = {}
    // Every setLayerMask call folded into one (select, value) pair, replayed on a rebuild. Bits
    // never selected keep whatever the builder gives them (Filament's 0x01 default, or the
    // node's own builderApply) instead of being guessed here.
    private var layerMaskSelect = 0
    private var layerMaskValue = 0

    private val geometryConsumer = object : Geometry.Consumer {
        override fun validate(primitiveCount: Int) {
            require(primitiveCount > 0) { "A rendered geometry requires at least one primitive" }
            if (!mergeGeometryPrimitives && primitiveCount != this@RenderableNode.primitiveCount) {
                require(morphTargetCount == 0) {
                    "Changing primitive count on a morphed renderable is unsupported"
                }
            }
        }
        override fun rebind() { applyBoundGeometry() }
    }

    /** Natural submeshes or one merged primitive are the supported dynamic layouts. */
    internal fun setGeometryRebuildBuilder(builder: RenderableManager.Builder.() -> Unit) {
        replayGeometryBuilder = builder
    }

    private fun bindGeometry(
        geometry: Geometry,
        offsets: List<IntRange>,
        merged: Boolean = false
    ) {
        // From the offsets, not from `primitivesIndices`: while a rebuild waits for the previous
        // upload the indices are already the new ones, and the buffers still the old ones.
        require((merged && offsets == geometry.primitivesOffsets.mergedForSinglePrimitive()) ||
            (!merged && offsets == geometry.primitivesOffsets)) {
            "Dynamic geometry requires natural primitive offsets or one range covering all indices"
        }
        val previous = boundGeometry
        val previousMerge = mergeGeometryPrimitives
        if (previous !== geometry) geometry.attach(geometryConsumer)
        boundGeometry = geometry
        mergeGeometryPrimitives = merged
        try {
            applyBoundGeometry()
        } catch (failure: Throwable) {
            boundGeometry = previous
            mergeGeometryPrimitives = previousMerge
            if (previous !== geometry) geometry.detach(geometryConsumer)
            throw failure
        }
        if (previous !== geometry) {
            previous?.detach(geometryConsumer)
            previous?.let { engine.safeDestroyGeometry(it) }
        }
    }

    private fun applyBoundGeometry() {
        val geometry = boundGeometry ?: return
        val offsets = if (mergeGeometryPrimitives) {
            geometry.primitivesOffsets.mergedForSinglePrimitive()
        } else geometry.primitivesOffsets
        geometryConsumer.validate(geometry.primitivesOffsets.size)
        if (primitiveCount != offsets.size) rebuildGeometryRenderable(geometry, offsets)
        renderableManager.setGeometry(renderableInstance, geometry, offsets)
        onGeometryApplied()
        onComponentChanged()
        if (!hasCustomCollisionShape) updateCollisionShape()
    }

    /**
     * Called each time the bound geometry has been (re)applied to the renderable — by
     * [setGeometry] or by a `Geometry.update` on a geometry this node is bound to — with the new
     * bounding box already pushed to Filament.
     */
    internal open fun onGeometryApplied() {}

    // Filament cannot resize a renderable's primitive array with setGeometryAt. Rebuild only
    // when that array changes, keeping the entity, live materials and accessible render flags.
    // New submeshes inherit the last material; removed submeshes cease drawing.
    //
    // What survives is what Filament lets us read back (priority, channel, culling, fog, shadow
    // flags, light channels, instance count, materials, blend orders), the layer mask tracked by
    // setLayerMask, and whatever GeometryNode's builderApply sets. A skinning buffer, bone
    // matrices, an InstanceBuffer or morph targets configured any other way have no getter and
    // are NOT carried over: set them in builderApply, or re-apply them after the update.
    private fun rebuildGeometryRenderable(geometry: Geometry, offsets: List<IntRange>) {
        val manager = renderableManager
        val materials = List(primitiveCount) { getMaterialInstanceAt(it) }
        // A material retry can invalidate the cached handle.
        val instance = renderableInstance
        val blendOrders = List(primitiveCount) { manager.getBlendOrderAt(instance, it) }
        val globalBlend = List(primitiveCount) { manager.isGlobalBlendOrderEnabledAt(instance, it) }
        val priority = manager.getPriority(instance)
        val channel = manager.getChannel(instance)
        val culling = manager.isCullingEnabled(instance)
        val fog = manager.getFogEnabled(instance)
        val cast = manager.isShadowCaster(instance)
        val receive = manager.isShadowReceiver(instance)
        val contact = manager.isScreenSpaceContactShadowsEnabled(instance)
        val lightChannels = List(8) { manager.getLightChannel(instance, it) }
        val instanceCount = manager.getInstanceCount(instance)
        val builder = RenderableManager.Builder(offsets.size)
            .apply(replayGeometryBuilder)
            .geometry(geometry, offsets)
            .priority(priority).channel(channel).culling(culling).fog(fog)
            .castShadows(cast).receiveShadows(receive).screenSpaceContactShadows(contact)
            .instances(instanceCount)
        lightChannels.forEachIndexed { index, enabled -> builder.lightChannel(index, enabled) }
        if (layerMaskSelect != 0) builder.layerMask(layerMaskSelect, layerMaskValue)
        offsets.indices.forEach { index ->
            val source = index.coerceAtMost(materials.lastIndex)
            builder.material(index, materials[source])
            builder.blendOrder(index, blendOrders[source])
            builder.globalBlendOrderEnabled(index, globalBlend[source])
        }
        try {
            builder.build(engine, entity)
        } finally {
            // Replacing a component can compact the manager, invalidating other nodes' handles.
            engine.bumpRenderableGeneration()
            invalidateRenderableInstance()
        }
    }

    override fun setLayerMask(select: Int, value: Int) {
        layerMaskSelect = layerMaskSelect or select
        layerMaskValue = (layerMaskValue and select.inv()) or (value and select)
        super.setLayerMask(select, value)
    }

    /**
     * Every mutator inherited from [io.github.sceneview.components.RenderableComponent] that changes what is drawn lands here, and asks the
     * scene for the frame that will show it. Under
     * [io.github.sceneview.FrameRatePolicy.OnDemand] — the default — nothing else would: a
     * Filament manager is write-only from here. A no-op while this node is not in a scene.
     */
    override fun onComponentChanged() = requestRender()

    /**
     * Cached [RenderableManager] instance handle for this entity.
     *
     * A non-zero handle can be reused until a component is removed or replaced (#2287).
     *
     * [RenderableManager] compacts on removal by swapping the last live entity into the
     * freed slot, silently reindexing that entity's handle. A stale handle here is a write path
     * too (`setLayerMask`, `setPriority`, `setBonesAsMatrices`, the AABB setter), so it can drive
     * *another* renderable rather than merely misread this one (#3123, the [RenderableManager]
     * half of #2977). [io.github.sceneview.renderableGeneration] is bumped on every renderable
     * destroy, so the snapshotted generation is compared on each read and a mismatch forces a
     * fresh lookup — an Int compare on the hot path, which keeps #2287's point.
     */
    private var _renderableInstance: RenderableInstance = 0
    private var _renderableInstanceGeneration = -1

    internal fun invalidateRenderableInstance() {
        _renderableInstance = 0
    }

    override val renderableInstance: RenderableInstance
        get() {
            // Only freeze a *valid* handle: if the renderable component isn't built yet
            // `getInstance` returns 0, which we must not cache as final — re-look-up next read.
            val currentGeneration = engine.renderableGeneration()
            if (_renderableInstance == 0 || _renderableInstanceGeneration != currentGeneration) {
                _renderableInstance = renderableManager.getInstance(entity)
                _renderableInstanceGeneration = currentGeneration
            }
            return _renderableInstance
        }

    /**
     * Material instances this node owns and will tear down on [destroy].
     *
     * Populated only when the [primitiveCount] constructor is called with
     * `destroyMaterialsOnDispose = true`. Direct callers of the no-arg constructor manage
     * their own materials.
     */
    private var ownedMaterialInstances: List<MaterialInstance> = emptyList()

    // Share the shader across nodes, but keep mutable colour parameters local to this node.
    private var fallbackInstance: MaterialInstance? = null

    @JvmSynthetic
    internal fun fallbackMaterialInstance(): MaterialInstance =
        fallbackInstance ?: engine.createFallbackInstance().also { fallbackInstance = it }

    constructor(
        engine: Engine,
        @FilamentEntity entity: Entity = NULL_ENTITY,
        /**
         * Count the number of primitives that will be supplied to the builder
         */
        primitiveCount: Int,
        boundingBox: Box,
        /**
         * Binds materials in primitive order. Null entries and trailing primitives without
         * an entry use an opaque unlit grey that supports soft shadows.
         */
        materialInstances: List<MaterialInstance?> = listOf(),
        /**
         * If `true`, [destroy] also destroys every non-null entry of [materialInstances] via
         * [Engine.safeDestroyMaterialInstance].
         *
         * Use `true` when this node owns the lifecycle of its materials end-to-end — typically
         * when you build a one-off node with a freshly-created `MaterialInstance` and let the
         * node go out of scope (the common per-demo pattern). Without this flag, the bound
         * `MaterialInstance`s outlive the renderable and accumulate in Filament's internal
         * tables until engine teardown — a steady-state memory leak (#1123).
         *
         * Use `false` (the default) when a `MaterialLoader` or other long-lived owner is
         * responsible for destroying the materials externally — for example via the
         * `rememberMaterialInstance` Compose helper or a manual `DisposableEffect`.
         *
         * Note: this calls `engine.safeDestroyMaterialInstance(...)`. If the material was
         * created through a `MaterialLoader`, the loader's internal tracking set is **not**
         * cleaned up automatically — prefer `materialLoader.destroyMaterialInstance(...)` in
         * an external `DisposableEffect` for loader-managed materials.
         */
        destroyMaterialsOnDispose: Boolean = false,
        builder: RenderableManager.Builder.() -> Unit,
    ) : this(engine, entity) {
        if (destroyMaterialsOnDispose) {
            ownedMaterialInstances = materialInstances.filterNotNull()
        }
        val renderableBuilder = RenderableManager.Builder(primitiveCount)
            .boundingBox(boundingBox)
            .apply {
                repeat(primitiveCount) { index ->
                    material(index, materialInstances.getOrNull(index) ?: fallbackMaterialInstance())
                }
            }.apply(builder)
        // On a borrowed entity Filament may destroy an existing component inside build().
        val replacing = entity != NULL_ENTITY && renderableManager.hasComponent(entity)
        try {
            renderableBuilder.build(engine, this.entity)
        } finally {
            if (replacing) engine.bumpRenderableGeneration()
        }
        updateCollisionShape()
    }

    override fun updateVisibility() {
        super.updateVisibility()

        setLayerVisible(isVisible)
    }

    /**
     * Changes the geometry and re-derives the collision shape from the new bounding box.
     *
     * Binding registers this node with [geometry], and every later change to it — this call, or
     * a `Geometry.update(...)` from any of the `updateGeometry` overloads ([GeometryNode],
     * [PlaneNode], [CubeNode], [SphereNode], [CylinderNode], [ConeNode], [TorusNode],
     * [CapsuleNode], [LineNode], [PathNode], [ShapeNode], [TubeNode]), from [ViewNode]'s
     * `updateGeometrySize()`, from another node sharing the geometry, or from the app directly —
     * lands in the same private `applyBoundGeometry()`. That is the single choke point, and it
     * runs exactly once per change: the overloads call `geometry.update(...)` and nothing else.
     * Refreshing the collider there rather than in `GeometryNode.updateGeometry` is what makes
     * the fix complete: the shape-specific overloads never route through
     * `GeometryNode.updateGeometry`, so hoisting it there would have left `CubeNode` — the
     * issue's own repro — still mis-picking.
     *
     * The binding also transfers the buffers' lifetime: the geometry previously bound, if any,
     * is destroyed once no other node references it, and [geometry] is destroyed with the last
     * node bound to it.
     *
     * Rebinding pushes the new AABB to Filament, which is what culling and rendering use;
     * [collisionShape] is separate state that used to keep whatever box the node was built
     * with. A node resized after construction therefore rendered at its new size and picked at
     * its old one (#3194) — most visibly on [ViewNode], whose quad is sized from the measured
     * view and so kept `Plane.DEFAULT_SIZE`'s 1 × 1 × 0 collider forever.
     *
     * A node whose [collisionShape] was assigned by the app keeps it — see
     * [hasCustomCollisionShape].
     *
     * Runs on the caller's thread, which is the same thread that already had to call
     * `setGeometry`: both this and [axisAlignedBoundingBox] are Filament JNI, so this must
     * stay on the main thread. It adds one AABB read to a call that already re-uploads the
     * whole vertex buffer.
     */
    override fun setGeometry(geometry: Geometry) {
        bindGeometry(geometry, geometry.primitivesOffsets)
    }

    /**
     * [setGeometry] variant that maps [geometry] to an explicit primitive layout instead of its
     * own [Geometry.primitivesOffsets] — for a node whose Filament renderable was built with a
     * different (typically merged, single-primitive) layout than the geometry naturally has. See
     * [GeometryNode]'s merged-primitive constructors and #3855: without this, a resize always
     * re-derived the *new* geometry's raw offsets, which reach past the primitive slots such a
     * node was actually built with and leave everything but the first slot undrawn.
     *
     * Refreshes the collider exactly like the single-argument overload (#3194).
     *
     * `internal`: only [GeometryNode]'s merged-primitive constructors need this, all within this
     * module — keeping it internal avoids growing the public API surface for #3855.
     */
    internal fun setGeometry(
        geometry: Geometry,
        offsets: List<IntRange>,
        mergePrimitives: Boolean = offsets != geometry.primitivesOffsets
    ) {
        bindGeometry(geometry, offsets, mergePrimitives)
    }

    /**
     * Rebinds the material of one primitive, and asks for the frame that shows it.
     *
     * The override exists only for that second half: swapping a `MaterialInstance` is the most
     * common "the scene changed but nothing moved" edit there is — a highlight on selection, a
     * colour picker, a texture finishing its upload — and under
     * [io.github.sceneview.FrameRatePolicy.OnDemand] a parked scene would keep the old material on
     * screen. Filament reports nothing, and neither does the entity's transform.
     *
     * Editing the *parameters* of a material instance you already hold (`setParameter`) still goes
     * straight to Filament and cannot be seen from here: call [requestRender] yourself after it,
     * as [requestRender]'s documentation says.
     *
     * A material with an `inverseFilmic` parameter (the Scene Semantics overlay, say) is pointed at
     * the inverse of the tone mapper of the view this node is drawn in, as when the node was added
     * to the scene: an instance set afterwards would otherwise keep PBR Neutral's inverse in an AR
     * (Filmic) view (#5102).
     */
    override fun setMaterialInstanceAt(primitiveIndex: Int, materialInstance: MaterialInstance) {
        super.setMaterialInstanceAt(primitiveIndex, materialInstance)
        if (this !is ModelNode.RenderableNode) materialInstance.matchToneMapInverse(collisionSystem?.view)
        requestRender()
    }

    /**
     * Re-derives [collisionShape] from the renderable's current Filament AABB.
     *
     * Also clears [hasCustomCollisionShape]: calling this is an explicit request for the
     * derived shape, so the node opts back in to the automatic refresh on geometry change.
     */
    fun updateCollisionShape() {
        collisionShape = axisAlignedBoundingBox.toVector3Box()
        // The assignment above went through Node's public setter, which latches every write as
        // app-owned. This one is derived, not app-owned — unlatch it so future geometry changes
        // keep refreshing the collider.
        hasCustomCollisionShape = false
    }

    override fun destroy() {
        // Once only (#4259): a second call would free handles, material instances and an
        // entity id that may already belong to another node.
        if (isDestroyed) return
        // Destroy the renderable component BEFORE Node.destroy() frees the entity ID.
        // If safeDestroyEntity runs first, renderableManager.destroy(entity) silently fails
        // (entity ID invalid), leaving Filament's internal MI/texture bindings dangling and
        // causing "Invalid texture still bound to MaterialInstance" on the subsequent texture
        // destroy.
        if (!preserveModelComponents) engine.safeDestroyRenderable(entity)
        boundGeometry?.let {
            it.detach(geometryConsumer)
            engine.safeDestroyGeometry(it)
        }
        boundGeometry = null
        // Then tear down owned MaterialInstances if the constructor opted in (#1123).
        // safeDestroyMaterialInstance is a no-op (via runCatching) if the instance is already
        // destroyed or invalid — robust against double-destroy.
        ownedMaterialInstances.forEach { engine.safeDestroyMaterialInstance(it) }
        fallbackInstance?.let { engine.safeDestroyMaterialInstance(it) }
        fallbackInstance = null
        super.destroy()
    }
}
