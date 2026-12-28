package io.github.sceneview.node

import com.google.android.filament.Box
import com.google.android.filament.Engine
import com.google.android.filament.Material
import com.google.android.filament.Material.CullingMode
import io.github.sceneview.Aabb
import io.github.sceneview.BoundsAccumulator
import io.github.sceneview.countedBox
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.math.Position
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Size
import io.github.sceneview.math.Transform
import kotlin.math.abs

/** Reserve a 45-degree shadow in every direction inside the fully opaque part of the receiver. */
internal fun shadowGroundFit(bounds: Aabb, fixed: Position?): Pair<Position, Scale>? {
    if (bounds.isEmpty) return null
    val half = bounds.halfExtent
    val center = bounds.center
    val floor = fixed ?: Position(center.x, center.y - half.y, center.z)
    val reach = maxOf(center.y + half.y - floor.y, 0.1f * maxOf(half.x, half.z))
    // The material starts fading at 75% of each half-extent.
    val width = (abs(center.x - floor.x) + half.x + reach) * (2f / 0.75f)
    val depth = (abs(center.z - floor.z) + half.z + reach) * (2f / 0.75f)
    if (!width.isFinite() || !depth.isFinite() || width <= 0f || depth <= 0f) return null
    return floor to Scale(width, 1f, depth)
}

/** Ground surface that displays only received shadows. */
internal class ShadowGroundNode private constructor(
    engine: Engine,
    private val materialLoader: MaterialLoader,
    size: Size,
    val automatic: Boolean,
    private val material: Material
) : PlaneNode(
    engine = engine,
    size = Size(size.x, 0f, size.z),
    materialInstance = material.defaultInstance,
    builderApply = {
        castShadows(false)
        receiveShadows(true)
        culling(false)
    }
) {
    constructor(engine: Engine, materialLoader: MaterialLoader, size: Size?) :
        this(engine, materialLoader, size ?: Size(1f, 0f, 1f), size == null,
            materialLoader.createMaterial("materials/shadow_receiver.filamat"))

    var fixedPosition: Position? = null
        private set

    fun place(center: Position?) {
        if (automatic) {
            fixedPosition = center?.copy()
            requestRender()
        } else {
            position = center ?: Position(0f)
        }
    }

    /** Scale a unit plane in its parent's coordinates. No geometry upload or extra frame driver. */
    fun fit(bounds: Aabb) {
        val fit = shadowGroundFit(bounds, fixedPosition)
        isVisible = fit != null
        if (fit == null) return
        if (position != fit.first) position = fit.first
        if (scale != fit.second) scale = fit.second
    }

    var shadowIntensity = Float.NaN
        set(value) {
            val clamped = value.coerceIn(0f, 1f)
            if (field == clamped) return
            field = clamped
            material.defaultInstance.setParameter("shadowIntensity", field)
            requestRender()
        }

    init {
        // Under soft shadows Filament draws every receiver into the shadow map, castShadows(false)
        // or not: this ground would lay a dark slab on one below it (#6001).
        material.defaultInstance.run { setCullingMode(cullingMode, CullingMode.FRONT_AND_BACK) }
        material.defaultInstance.setParameter("groundScale", 2f / size.x, 2f / size.z)
        isTouchable = false
        isHittable = false
        axisAlignedBoundingBox = Box(0f, 0.5f, 0f, size.x / 2f, 1f, size.z / 2f)
        shadowIntensity = 0.6f
    }

    override fun destroy() {
        if (isDestroyed) return
        super.destroy()
        materialLoader.destroyMaterial(material)
    }
}

/** Lives with the frame plan. An idle camera orbit does no mesh reads or corner transforms. */
internal class GroundFit(val ground: ShadowGroundNode, roots: List<Node>) {
    private class Caster(val node: RenderableNode) {
        var world: Transform? = null
        var revision = -1
        var box: Aabb? = null

        fun refresh(): Boolean {
            val visible = !node.isDestroyed && node.isVisible
            val transform = if (visible) node.worldTransform else null
            val changed = transform !== world
            world = transform
            if (!visible || node.componentRevision == revision) return changed
            val local = node.countedBox()
            // An asynchronous model may have an empty box and casting disabled until it loads.
            if (local != null) revision = node.componentRevision
            // Under soft shadows, the default, Filament also draws the receivers into the shadow map:
            // a CubeNode shades the ground without ever being declared a caster.
            box = local?.takeIf { node.isShadowCaster || node.isShadowReceiver }
            return true
        }
    }

    private val casters = mutableListOf<Caster>()
    private var lastPosition: Position? = null
    private var dirty = true

    init {
        fun collect(node: Node) {
            // A label turns with the camera, and is no object to put on the ground.
            if (node is RenderableNode && node !is ShadowGroundNode && node !is BillboardNode) {
                casters.add(Caster(node))
            }
            node.childNodes.forEach { collect(it) }
        }
        ground.parent?.childNodes?.forEach { collect(it) }
        // Alone in a group, or at the root: the whole scene.
        if (casters.isEmpty()) roots.forEach { collect(it) }
    }

    fun update() {
        for (index in casters.indices) if (casters[index].refresh()) dirty = true
        if (!dirty && lastPosition == ground.fixedPosition) return
        val inverse = ground.parent?.worldToLocal
        val bounds = BoundsAccumulator()
        for (caster in casters) {
            val world = caster.world ?: continue
            bounds.add(caster.box ?: continue, inverse?.times(world) ?: world)
        }
        ground.fit(bounds.bounds)
        lastPosition = ground.fixedPosition
        dirty = false
    }
}
