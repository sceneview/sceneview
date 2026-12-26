package io.github.sceneview.web

import io.github.sceneview.collision.Box as CollisionBox
import io.github.sceneview.math.toVector3
import io.github.sceneview.web.bindings.FilamentAsset
import io.github.sceneview.web.bindings.newEntity
import io.github.sceneview.web.bindings.readFloat3
import io.github.sceneview.web.nodes.CameraNode
import io.github.sceneview.web.nodes.CubeNode
import io.github.sceneview.web.nodes.CylinderNode
import io.github.sceneview.web.nodes.GeometryConfig
import io.github.sceneview.web.nodes.GeometryNode
import io.github.sceneview.web.nodes.localCollisionShape
import io.github.sceneview.web.nodes.LightConfig
import io.github.sceneview.web.nodes.LightNode
import io.github.sceneview.web.nodes.ModelNode
import io.github.sceneview.web.nodes.Node
import io.github.sceneview.web.nodes.PlaneNode
import io.github.sceneview.web.nodes.SphereNode
import io.github.sceneview.web.nodes.SplatNode

// Content factories that return a node: extensions, not members, to keep SceneView small.

/**
 * Loads a glTF/GLB model and wraps it in a [ModelNode] added to the retained
 * node tree — the web mirror of Android's `ModelNode(modelInstance)`.
 *
 * The returned node is usable immediately; the model content attaches to it
 * asynchronously. Transforms set in the meantime apply to the pivot and are
 * inherited by the model before the first frame can paint it. `node.asset`
 * becomes readable once resources finish loading.
 *
 * Each node owns an independent asset, including when URLs match. Destroying
 * the node releases its asset and cancels any pending adoption or load callback.
 */
fun SceneView.addModelNode(
    url: String,
    parent: Node? = null,
    autoAnimate: Boolean = true,
    scale: Float = 1f,
    onLoaded: ((FilamentAsset) -> Unit)? = null,
): ModelNode = addModelNodeInternal(url, parent, autoAnimate, scale, onLoaded)

internal fun SceneView.addModelNodeInternal(
    url: String,
    parent: Node? = null,
    autoAnimate: Boolean = true,
    scale: Float = 1f,
    onLoaded: ((FilamentAsset) -> Unit)? = null,
    onError: ((Throwable) -> Unit)? = null,
): ModelNode {
    val node = ModelNode(engine, newEntity())
    node.onReleaseAsset = { releaseModelAsset(node) }
    addNode(node, parent)
    loadModelInternal(
        url,
        onLoaded = { asset ->
            // The bounds are readable only now, and do not include the root [scale].
            if (!node.isDestroyed) {
                node.asset = asset
                node.collisionShape = assetCollisionBox(asset, scale)
            }
            onLoaded?.invoke(asset)
        },
        autoAnimate = autoAnimate,
        scale = scale,
        modelNode = node,
        onError = onError,
    )
    return node
}

/**
 * Adds a procedural geometry primitive wrapped in a [GeometryNode]. Same
 * pipeline as [SceneView.addGeometry] (KMP core generators → in-memory GLB →
 * gltfio, so primitives get real PBR materials), with the generated asset's
 * root re-parented under the returned node.
 *
 * Prefer the typed factories ([addCubeNode] / [addSphereNode] /
 * [addCylinderNode] / [addPlaneNode]) when the shape is static — they mirror
 * the Android node names an AI already knows.
 */
fun SceneView.addGeometryNode(config: GeometryConfig, parent: Node? = null): GeometryNode =
    GeometryNode(engine, newEntity()).also { attachGeometry(it, config, parent) }

/** Adds a box primitive as a [CubeNode] — web mirror of Android `CubeNode`. */
fun SceneView.addCubeNode(
    size: Double = 1.0,
    parent: Node? = null,
    config: GeometryConfig.() -> Unit = {},
): CubeNode = CubeNode(engine, newEntity()).also {
    attachGeometry(it, GeometryConfig().apply { cube(); size(size) }.apply(config), parent)
}

/** Adds a sphere primitive as a [SphereNode] — web mirror of Android `SphereNode`. */
fun SceneView.addSphereNode(
    radius: Double = 1.0,
    parent: Node? = null,
    config: GeometryConfig.() -> Unit = {},
): SphereNode = SphereNode(engine, newEntity()).also {
    attachGeometry(it, GeometryConfig().apply { sphere(); radius(radius) }.apply(config), parent)
}

/** Adds a cylinder primitive as a [CylinderNode] — web mirror of Android `CylinderNode`. */
fun SceneView.addCylinderNode(
    radius: Double = 1.0,
    height: Double = 2.0,
    parent: Node? = null,
    config: GeometryConfig.() -> Unit = {},
): CylinderNode = CylinderNode(engine, newEntity()).also {
    attachGeometry(
        it,
        GeometryConfig().apply { cylinder(); radius(radius); height(height) }.apply(config),
        parent,
    )
}

/** Adds a plane (quad) primitive as a [PlaneNode] — web mirror of Android `PlaneNode`. */
fun SceneView.addPlaneNode(
    sizeX: Double = 1.0,
    sizeZ: Double = 1.0,
    parent: Node? = null,
    config: GeometryConfig.() -> Unit = {},
): PlaneNode = PlaneNode(engine, newEntity()).also {
    attachGeometry(
        it,
        GeometryConfig().apply { plane(); size(sizeX, 1.0, sizeZ) }.apply(config),
        parent,
    )
}

/**
 * Builds the geometry of [config] under [node]. On failure the node stays an empty pivot in the
 * graph, with `asset == null`, as after a failed model load.
 */
private fun SceneView.attachGeometry(node: GeometryNode, config: GeometryConfig, parent: Node?) {
    node.onReleaseAsset = { releaseModelAsset(node) }
    addNode(node, parent)
    node.collisionShape = config.localCollisionShape()
    addGeometryInternal(config, nodeOwned = true, assetKey = node)?.let { asset ->
        node.adoptChildEntity(asset.getRoot())
        node.asset = asset
    }
}

/**
 * Adds a parsed Gaussian Splatting cloud as a [SplatNode], the web mirror of Android's
 * `SplatNode(splatCloud)`. `node.destroy()` cleans up completely.
 *
 * @throws IllegalArgumentException for an empty cloud or one above 2^24 splats; nothing is
 * allocated in that case.
 */
fun SceneView.addSplatNode(
    splatCloud: io.github.sceneview.core.splat.SplatCloud,
    parent: Node? = null,
): SplatNode {
    // Refuse an unsupported cloud before an entity is allocated for it.
    io.github.sceneview.web.splat.SplatWebBuffers.requireSupportedCount(splatCloud.count)
    val node = SplatNode(engine, newEntity(), splatCloud)
    node.onDetach = { entities ->
        scene.removeEntities(entities)
        requestRender() // Batches can outlive the node's membership in the scene graph.
    }
    node.cameraPositionProvider = { readFloat3(camera.getPosition()) }
    node.isInViewProvider = { x, y, z ->
        io.github.sceneview.web.splat.SplatWebMath.isPointInView(
            matrixOf(camera.getViewMatrix()), matrixOf(camera.getProjectionMatrix()),
            x.toDouble(), y.toDouble(), z.toDouble(),
        )
    }
    // The context the engine already draws with: asking the canvas again returns it.
    node.glContext = runCatching { canvas.asDynamic().getContext("webgl2") }.getOrNull()
    addNode(node, parent)
    scene.addEntities(node.batchEntities.toTypedArray())
    requestRender()
    return node
}

/** A Filament.js `mat4` (a 16-number array, column-major) as a [DoubleArray]. */
private fun matrixOf(mat4: dynamic): DoubleArray = DoubleArray(16) { mat4[it].unsafeCast<Double>() }

/**
 * Fetches a `.ply`, `.spz` or `.splat` file, parses it through the shared KMP parsers, and
 * adds the resulting [SplatNode] — the async URL twin of the [SplatCloud] overload,
 * following [addModelNode]'s contract: the returned pivot [Node] is usable immediately
 * (transform it while the fetch is in flight), and the [SplatNode] attaches under it
 * when the load lands ([onLoaded] fires then; [onError] on fetch/parse failure,
 * or for a cloud above 2^24 splats).
 *
 * If the pivot is destroyed before the load lands, the cloud is dropped — nothing was
 * registered yet, so there is nothing to leak.
 */
fun SceneView.addSplatNode(
    url: String,
    parent: Node? = null,
    onLoaded: ((SplatNode) -> Unit)? = null,
    onError: ((Throwable) -> Unit)? = null,
): Node {
    val pivot = Node(engine, newEntity())
    addNode(pivot, parent)
    loadSplatCloud(url, onError = onError) { cloud ->
        if (pivot.isDestroyed) {
            console.warn(
                "SceneView: splat pivot for $url was destroyed before its load finished — cloud dropped",
            )
            return@loadSplatCloud
        }
        // The file was fetched and parsed: a cloud the renderer refuses is reported as
        // what it is, not as a failed fetch.
        val node = try {
            addSplatNode(cloud, parent = pivot)
        } catch (e: Throwable) {
            console.error("SceneView: cannot render the splat cloud from $url", e)
            onError?.invoke(e)
            return@loadSplatCloud
        }
        onLoaded?.invoke(node)
    }
    return pivot
}

/**
 * Adds a Filament light wrapped in a [LightNode], the web mirror of Android's `LightNode()`. It is
 * the light [SceneView.addLight] builds, under a pivot that moves it; the returned node can also
 * change it (`node.intensity`, `color(...)`, `direction(...)`, `position(...)`).
 */
fun SceneView.addLightNode(config: LightConfig, parent: Node? = null): LightNode {
    val node = LightNode(engine, config.type, newEntity())
    addNode(node, parent)
    val lightEntity = buildLightEntity(config)
    node.onReleaseLight = { releaseLight(lightEntity) }
    node.adoptChildEntity(lightEntity)
    node.bind(engine.getLightManager(), lightEntity, config)
    return node
}

/**
 * Adds a [CameraNode] that drives the [SceneView] camera from its scene-graph transform, the web
 * mirror of Android's `CameraNode()`. **Use with `cameraControls(false)`**: the orbit controller
 * writes the same camera.
 */
fun SceneView.addCameraNode(parent: Node? = null): CameraNode {
    val node = CameraNode(engine, newEntity())
    addNode(node, parent)
    node.camera = camera
    return node
}

/**
 * Adds or removes the asset entities of a [ModelNode] or [GeometryNode] from the Filament scene,
 * according to [Node.isVisible]. A no-op for the other nodes, lights included.
 */
fun SceneView.applyNodeVisibility(node: Node) {
    val asset = when (node) {
        is ModelNode -> node.asset
        is GeometryNode -> node.asset
        else -> null
    } ?: return
    val entities = asset.getEntities()
    if (node.isVisible) scene.addEntities(entities) else scene.removeEntities(entities)
    requestRender()
}

/** The picking box of a loaded asset: its asset-space bounds, times the root's [scale]. */
private fun assetCollisionBox(asset: FilamentAsset, scale: Float): CollisionBox {
    val aabb = asset.getBoundingBox()
    val min = readFloat3(aabb.min)
    val max = readFloat3(aabb.max)
    return CollisionBox(((max - min) * scale).toVector3(), ((max + min) / 2f * scale).toVector3())
}
