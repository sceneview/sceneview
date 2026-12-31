package io.github.sceneview.node

import com.google.android.filament.Engine
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
import io.github.sceneview.FrameDispatchEpoch
import io.github.sceneview.geometries.Geometry
import io.github.sceneview.geometries.geometry
import io.github.sceneview.geometries.mergedForSinglePrimitive

/**
 * Renders a [Geometry] with one material for the whole mesh or one per submesh.
 * In Compose, use [io.github.sceneview.SceneScope.GeometryNode] to manage the node's lifetime.
 *
 * For imperative use, attach `GeometryNode(engine, geometry, materialInstance)` to a parent
 * and call [destroy] when finished. [updateGeometry] can change vertex and index counts.
 */
open class GeometryNode(
    engine: Engine,
    geometry: Geometry,
    materialInstances: List<MaterialInstance?>,
    primitivesOffsets: List<IntRange> = geometry.primitivesOffsets,
    /**
     * If `true`, [destroy] also destroys the supplied instances in [materialInstances],
     * except the shared engine fallback.
     *
     * See [RenderableNode]'s `destroyMaterialsOnDispose` KDoc for usage guidance. Default
     * `false` for backward compatibility (#1123).
     */
    destroyMaterialsOnDispose: Boolean = false,
    builderApply: RenderableManager.Builder.() -> Unit = {},
    /** Whether all source submeshes share a single renderable primitive and material. */
    private val mergePrimitives: Boolean = primitivesOffsets != geometry.primitivesOffsets
) : RenderableNode(
    engine = engine,
    primitiveCount = primitivesOffsets.size,
    boundingBox = geometry.boundingBox,
    materialInstances = materialInstances,
    destroyMaterialsOnDispose = destroyMaterialsOnDispose,
    builder = {
        geometry(geometry, primitivesOffsets)
        apply(builderApply)
    }) {

    /** Only the round Compose shapes with no explicit subdivision counts opt in. */
    internal var adaptiveDetail = false
        set(value) {
            if (field == value) return
            field = value
            FrameDispatchEpoch.bump()
            if (value) requestRender()
        }

    private var currentGeometry = geometry
    open val geometry: Geometry get() = currentGeometry

    init {
        // Register even when Geometry.update is called directly, or through another shared node.
        setGeometryRebuildBuilder(builderApply)
        setGeometry(geometry, primitivesOffsets, mergePrimitives)
    }

    constructor(
        engine: Engine,
        geometry: Geometry,
        materialInstance: MaterialInstance? = null,
        destroyMaterialsOnDispose: Boolean = false,
        builderApply: RenderableManager.Builder.() -> Unit = {}
    ) : this(
        engine = engine,
        geometry = geometry,
        materialInstances = listOf(materialInstance),
        primitivesOffsets = listOf(0..geometry.primitivesOffsets.last().last),
        destroyMaterialsOnDispose = destroyMaterialsOnDispose,
        builderApply = builderApply,
        mergePrimitives = true
    )

    fun updateGeometry(
        vertices: List<Geometry.Vertex> = geometry.vertices,
        indices: List<List<Int>> = geometry.primitivesIndices
    ) {
        geometry.update(engine, vertices, indices)
    }

    /**
     * Rebinds this node's current geometry with its natural or merged primitive policy.
     * To replace the geometry object, pass it to [io.github.sceneview.SceneScope.GeometryNode]
     * or use [RenderableNode] in imperative code.
     */
    override fun setGeometry(geometry: Geometry) {
        require(geometry === this.geometry) { "GeometryNode owns a fixed geometry object" }
        replaceGeometry(geometry)
    }

    /** Only the generic scene composable can switch shapes. A CubeNode must keep its Cube. */
    internal fun replaceGeometry(geometry: Geometry) {
        setGeometry(
            geometry,
            if (mergePrimitives) {
                geometry.primitivesOffsets.mergedForSinglePrimitive()
            } else {
                geometry.primitivesOffsets
            },
            mergePrimitives
        )
        currentGeometry = geometry
    }
}
