package io.github.sceneview.web.nodes

import io.github.sceneview.collision.Box
import io.github.sceneview.math.Position
import io.github.sceneview.math.Scale
import io.github.sceneview.math.centerOriginTranslation
import io.github.sceneview.math.localToWorldDirection
import io.github.sceneview.math.toTransform
import io.github.sceneview.math.toVector3
import io.github.sceneview.web.bindings.Engine
import io.github.sceneview.web.bindings.Entity
import io.github.sceneview.web.bindings.FilamentAsset
import io.github.sceneview.web.bindings.newEntity
import io.github.sceneview.web.bindings.readFloat3
import kotlin.math.abs

/**
 * A [Node] whose subtree is a loaded glTF/GLB model, the web mirror of Android's `ModelNode`.
 * Create it with `SceneView.addModelNode(url)`.
 *
 * Loading is asynchronous: [asset] is `null` until the model's resources finish loading. The node
 * itself is usable immediately: transforms set while loading apply to the pivot, and the model
 * inherits them when it lands.
 *
 * Each node owns a distinct [FilamentAsset], even when URLs match. The `SceneView` tracker releases
 * that asset on [destroy] or scene teardown.
 */
class ModelNode internal constructor(
    backend: NodeBackend,
) : Node(backend) {

    /** See [Node]'s secondary constructor. */
    constructor(engine: Engine, entity: Entity = newEntity()) :
        this(FilamentNodeBackend(engine, entity))

    /**
     * The loaded gltfio asset, `null` while the async load is in flight (or
     * after it failed — check the console for the pipeline's error log).
     */
    var asset: FilamentAsset? = null
        internal set

    private var pendingOrigin: Position? = null
    private var assetBox: Box? = null

    /** The bounds become readable after upload and exclude the scale on the asset root. */
    internal fun bind(asset: FilamentAsset, scale: Float) {
        this.asset = asset
        asset.placeModel(pendingOrigin, scale)
        pendingOrigin = null
    }

    internal fun alignOrigin(origin: Position) {
        if (isDestroyed) return
        val loaded = asset
        if (loaded == null) {
            pendingOrigin = origin.copy()
        } else {
            loaded.placeModel(origin)
        }
    }

    private fun FilamentAsset.placeModel(origin: Position?, loadScale: Float? = null) {
        val bounds = getBoundingBox()
        val min = readFloat3(bounds.min)
        val max = readFloat3(bounds.max)
        val center = (min + max) / 2f
        val size = max - min
        // Install the default shape only on load. Callers can replace or disable it.
        if (loadScale != null) {
            assetBox = Box((size * abs(loadScale)).toVector3(), (center * loadScale).toVector3())
            collisionShape = assetBox
        }
        if (origin == null) return

        val tm = (backend as? FilamentNodeBackend)?.engine?.getTransformManager() ?: return
        val instance = tm.getInstance(getRoot())
        val matrix: dynamic = tm.getTransform(instance)
        // Keep the root's linear part (including load scale). Ignore its previous translation.
        val root = FloatArray(16) { (matrix[it] as Number).toFloat() }.toTransform()
        val shift = centerOriginTranslation(center, size / 2f, Scale(1f), origin)
        val offset = localToWorldDirection(shift, root)
        matrix[12] = offset.x
        matrix[13] = offset.y
        matrix[14] = offset.z
        tm.setTransform(instance, matrix)
        assetBox?.setCenter(localToWorldDirection(center + shift, root).toVector3())
        onInvalidate?.invoke()
    }

    /** Scene-owned release hook, also used before async resources finish loading. */
    internal var onReleaseAsset: (() -> Unit)? = null

    override fun destroy() {
        if (isDestroyed) return
        asset = null
        assetBox = null
        pendingOrigin = null
        collisionShape = null
        onReleaseAsset?.invoke()
        onReleaseAsset = null
        super.destroy()
    }
}

/**
 * Makes a point in the model's bounding box the node's origin. On each axis `0` selects
 * the center and `±1` a face. Use `Position(0f, -1f, 0f)` to stand the model on the origin.
 *
 * The model turns and scales about that point. [Node.position] stays unchanged. Each call
 * replaces the last. While loading, the last choice takes effect before `onLoaded`.
 */
fun ModelNode.centerOrigin(origin: Position = Position()) = alignOrigin(origin)
