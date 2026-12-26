// SceneScope is the base class for both 3D and AR scopes.
// The class hierarchy (SceneScope -> ARSceneScope -> NodeScope) is designed so that arsceneview
// extends sceneview without code duplication. Modules are kept separate intentionally:
// sceneview = lightweight 3D-only (no ARCore dependency), arsceneview = opt-in AR.

package io.github.sceneview

import android.graphics.Bitmap
import android.media.MediaPlayer
import androidx.annotation.DrawableRes
import androidx.annotation.RestrictTo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshots.SnapshotStateList
import com.google.android.filament.Box
import com.google.android.filament.Engine
import com.google.android.filament.IndexBuffer
import com.google.android.filament.LightManager
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
import com.google.android.filament.Scene as FilamentScene
import com.google.android.filament.VertexBuffer
import io.github.sceneview.core.splat.SplatCloud
import io.github.sceneview.environment.Environment
import io.github.sceneview.geometries.Capsule
import io.github.sceneview.geometries.Cone
import io.github.sceneview.geometries.Cube
import io.github.sceneview.geometries.Cylinder
import io.github.sceneview.geometries.Plane
import io.github.sceneview.geometries.Sphere
import io.github.sceneview.geometries.Torus
import io.github.sceneview.geometries.Tube
import io.github.sceneview.geometries.UvScale
import io.github.sceneview.loaders.EnvironmentLoader
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Size
import io.github.sceneview.model.ModelInstance
import io.github.sceneview.model.isDestroyed
import io.github.sceneview.math.Color
import io.github.sceneview.math.Position2
import io.github.sceneview.node.BillboardNode as BillboardNodeImpl
import io.github.sceneview.node.CameraNode as CameraNodeImpl
import io.github.sceneview.node.CapsuleNode as CapsuleNodeImpl
import io.github.sceneview.node.ConeNode as ConeNodeImpl
import io.github.sceneview.node.ContactShadowContext
import io.github.sceneview.node.ContactShadowFootprint
import io.github.sceneview.node.ContactShadowNode as ContactShadowNodeImpl
import io.github.sceneview.node.CubeNode as CubeNodeImpl
import io.github.sceneview.node.CylinderNode as CylinderNodeImpl
import io.github.sceneview.node.ImageNode as ImageNodeImpl
import io.github.sceneview.node.LightNode as LightNodeImpl
import io.github.sceneview.node.LineNode as LineNodeImpl
import io.github.sceneview.node.MeshNode as MeshNodeImpl
import io.github.sceneview.node.ModelNode as ModelNodeImpl
import io.github.sceneview.node.Node as NodeImpl
import io.github.sceneview.node.PathNode as PathNodeImpl
import io.github.sceneview.node.PlaneNode as PlaneNodeImpl
import io.github.sceneview.node.PhysicsBody
import io.github.sceneview.node.ReflectionProbeNode as ReflectionProbeNodeComposable
import io.github.sceneview.node.ShapeNode as ShapeNodeImpl
import io.github.sceneview.node.SphereNode as SphereNodeImpl
import io.github.sceneview.node.SplatNode as SplatNodeImpl
import io.github.sceneview.node.TextNode as TextNodeImpl
import io.github.sceneview.node.TorusNode as TorusNodeImpl
import io.github.sceneview.node.TubeNode as TubeNodeImpl
import io.github.sceneview.node.VideoNode as VideoNodeImpl
import io.github.sceneview.node.ViewNode as ViewNodeImpl

/**
 * DSL marker annotation that prevents implicit access to outer [SceneScope] from inside a
 * [NodeScope], enforcing correct nesting.
 */
@DslMarker
annotation class SceneDsl

/**
 * The composable DSL scope for building 3D scenes inside [Scene].
 *
 * `SceneScope` is the receiver of `SceneView { }` content blocks. Every node type — models, lights,
 * geometry, images, Compose UI planes, custom meshes — is a `@Composable` function in this scope.
 * Nodes enter the Filament scene on first composition and are automatically destroyed when they
 * leave, with no manual lifecycle management.
 *
 * Build scenes the same way you build Compose UI: nest composables, react to state, use
 * `remember` and `LaunchedEffect`. The 3D scene graph mirrors the Compose tree.
 *
 * ```kotlin
 * SceneView(modifier = Modifier.fillMaxSize()) {
 *     // Async model — null while loading, node appears on recomposition when ready
 *     rememberModelInstance(modelLoader, "models/helmet.glb")?.let { instance ->
 *         ModelNode(modelInstance = instance, scaleToUnits = 0.5f)
 *     }
 *     // Nested nodes build a scene graph hierarchy
 *     Node(position = Position(y = 1.0f)) {
 *         CubeNode(size = Size(0.1f))
 *         SphereNode(radius = 0.05f)
 *     }
 *     LightNode(type = LightManager.Type.DIRECTIONAL)
 * }
 * ```
 *
 * **Naming convention:** Composable functions in this scope (e.g. `ModelNode`, `CubeNode`) share
 * their names with the underlying imperative node classes they wrap (e.g. `io.github.sceneview.node.ModelNode`).
 * This is intentional — the composable is the primary API surface and internally creates/manages
 * the imperative node instance. Import aliases (`ModelNodeImpl`, `CubeNodeImpl`, etc.) are used
 * internally to disambiguate.
 *
 * @param engine            The Filament [Engine] shared with the parent [Scene].
 * @param modelLoader       [ModelLoader] for loading glTF/GLB models.
 * @param materialLoader    [MaterialLoader] for creating material instances.
 * @param environmentLoader [EnvironmentLoader] for loading HDR/KTX environments.
 * @param _nodes            Internal SnapshotStateList backing the scene's root node list.
 */
@Suppress("FunctionName") // Composable functions follow PascalCase (Compose convention)
@SceneDsl
open class SceneScope @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP_PREFIX) constructor(
    val engine: Engine,
    val modelLoader: ModelLoader,
    val materialLoader: MaterialLoader,
    val environmentLoader: EnvironmentLoader,
    internal val _nodes: SnapshotStateList<NodeImpl>,
    // Called synchronously in detach() to remove the node from the Filament scene before
    // node.destroy() runs. This prevents the SIGABRT caused by destroying a MaterialInstance
    // while its Renderable entity is still registered in the scene.
    internal val nodeRemover: ((NodeImpl) -> Unit)? = null
) {

    // ── Attachment helpers ────────────────────────────────────────────────────────────────────────

    /** What [attach] adds nodes to: the scene's list here, the parent node in a [NodeScope]. */
    internal open val container: Any get() = _nodes

    /**
     * Attach [node] to this scope's container. Overridden in [NodeScope] to attach to a parent.
     */
    internal open fun attach(node: NodeImpl) {
        _nodes.add(node)
    }

    /**
     * Detach [node] from this scope's container. Overridden in [NodeScope] to remove from parent.
     */
    internal open fun detach(node: NodeImpl) {
        // Remove from the Filament scene synchronously before node.destroy() is called.
        // For child nodes (NodeScope) this happens via parentNode.removeChildNode → onChildRemoved.
        // For root-level nodes the LaunchedEffect that watches scopeChildNodes is async, so we
        // must remove explicitly here to guarantee the entity leaves the scene first.
        nodeRemover?.invoke(node)
        _nodes.remove(node)
    }

    // ── Base Node ─────────────────────────────────────────────────────────────────────────────────

    /**
     * A base scene-graph node with no renderable geometry.
     *
     * Useful as a pivot/anchor point for grouping other nodes or for attaching a camera.
     *
     * @param position  Local position relative to the scene root (or parent node in [NodeScope]).
     * @param rotation  Local rotation in Euler angles (degrees).
     * @param scale     Local scale.
     * @param isVisible Whether the node (and all its children) should be rendered.
     * @param isEditable Turns on pinch to scale and two-finger twist to rotate. A one-finger drag
     *                  also needs [NodeImpl.isPositionEditable], which is `false` by default.
     * @param apply     Additional imperative configuration applied once on creation.
     * @param content   Optional child nodes declared in a [NodeScope].
     */
    @Composable
    fun Node(
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        // `Scale(1f)` (positional) calls kotlin-math's single-arg Float3(v) which fills
        // all three components → (1, 1, 1). The named-arg form `Scale(x = 1f)` only sets x
        // and leaves y/z at 0 → (1, 0, 0), a singular transform that cascades NaN through
        // every subsequent matrix op (quaternion decomposition returns NaN, children
        // inherit zero volume, physics integration produces NaN positions). Use the
        // positional form. Every specialised node composable (SphereNode, CubeNode, …)
        // already does this — only the bare Node composable had the buggy default.
        scale: Scale = Scale(1f),
        isVisible: Boolean = true,
        isEditable: Boolean = false,
        apply: NodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val node = remember(engine) { NodeImpl(engine = engine).apply(apply) }
        // Push declarative props to the underlying node only when they actually change —
        // NOT on every successful recomposition. The previous `SideEffect { node.position =
        // position }` ran each frame and overwrote any position that a frame-loop driver
        // (PhysicsBody, animations, camera follow) had just written via `node.onFrame`,
        // so PhysicsDemo spheres never appeared to move.
        //
        // Keyed on the individual scalar components (not the Float3 wrapper): `Float3` from
        // `dev.romainguy.kotlin.math` is a mutable data class — keying on the wrapper instance
        // can miss in-place mutations of a retained instance, so we key on the scalar components;
        // a fresh structurally-equal instance per recomposition keeps the effect idle while a
        // frame driver owns the node.
        DisposableEffect(node, position.x, position.y, position.z) {
            node.position = position; onDispose {}
        }
        DisposableEffect(node, rotation.x, rotation.y, rotation.z) {
            node.rotation = rotation; onDispose {}
        }
        DisposableEffect(node, scale.x, scale.y, scale.z) {
            node.scale = scale; onDispose {}
        }
        DisposableEffect(node, isVisible) { node.isVisible = isVisible; onDispose {} }
        DisposableEffect(node, isEditable) { node.isEditable = isEditable; onDispose {} }
        NodeLifecycle(node, content)
    }

    // ── ModelNode ─────────────────────────────────────────────────────────────────────────────────

    /**
     * A node that renders a glTF/GLB 3D model.
     *
     * Typically used in combination with [rememberModelInstance] to load a model asynchronously:
     * ```kotlin
     * SceneView {
     *     rememberModelInstance(modelLoader, "models/helmet.glb")?.let { instance ->
     *         ModelNode(modelInstance = instance, scaleToUnits = 0.5f)
     *     }
     * }
     * ```
     *
     * **Reactive animation** — drive animations from Compose state:
     * ```kotlin
     * var isWalking by remember { mutableStateOf(false) }
     *
     * ModelNode(
     *     modelInstance = instance,
     *     autoAnimate = false,
     *     animationName = if (isWalking) "Walk" else "Idle"
     * )
     * ```
     * When [animationName] changes the previous animation is stopped and the new one starts.
     * When it becomes `null` the animation stops: [autoAnimate] does not start the others then.
     *
     * @param modelInstance  The loaded model instance to render.
     * @param autoAnimate    Automatically play all animations in the model when [animationName]
     *                       is `null`. Default `true`. Read once, when the node is created.
     * @param animationName  Name of the glTF animation to play. `null` defers to [autoAnimate].
     *                       Changing this value from Compose state switches animations reactively.
     * @param animationLoop  Whether [animationName] loops. Default `true`. Read when
     *                       [animationName] changes.
     * @param animationSpeed Playback speed multiplier for [animationName]. Default `1f`. Read when
     *                       [animationName] changes.
     * @param scaleToUnits   Uniformly scales the model to fit within a cube of this size (meters).
     *                       Read once, when the node is created: to resize a model from Compose
     *                       state, change the scale of a parent [Node].
     *                       **Note:** when set, the [scale] parameter is ignored — the model's scale
     *                       is computed from its bounding box. Use `null` to control scale manually.
     * @param centerOrigin   Origin alignment relative to the model's bounding box, applied once on
     *                       creation: the bounding-box point selected by the normalized origin
     *                       (`-1..1` per axis, `0` = AABB center) lands on the node origin. The
     *                       resulting translation (`-(center + origin * halfExtent) * scale`) is
     *                       composed **additively** with [position] — so a non-zero `centerOrigin`
     *                       is honoured even when [position] keeps its default, and the two can be
     *                       combined (e.g. bottom-align a model *and* place it at a point).
     *                       - `null` keeps the model's authored pivot
     *                       - `Position(0,0,0)` centers the bounding box on the node origin
     *                       - `Position(0,-1,0)` = centered horizontally, bottom-aligned (the
     *                         model sits on the node origin)
     * @param position       Local position, added on top of the [centerOrigin] offset. Defaults to
     *                       the origin, so by default the node sits exactly where [centerOrigin]
     *                       placed it.
     * @param rotation       Local rotation in Euler angles (degrees).
     * @param scale          Local scale.
     * @param isVisible      Whether to render the node.
     * @param isEditable     Turns on pinch to scale and two-finger twist to rotate. A one-finger
     *                       drag also needs [NodeImpl.isPositionEditable], `false` by default.
     * @param apply          Additional imperative configuration applied once on creation.
     * @param content        Optional child nodes declared in a [NodeScope].
     */
    @Composable
    fun ModelNode(
        modelInstance: ModelInstance,
        autoAnimate: Boolean = true,
        animationName: String? = null,
        animationLoop: Boolean = true,
        animationSpeed: Float = 1f,
        scaleToUnits: Float? = null,
        centerOrigin: Position? = null,
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        // Positional `Scale(1f)` fills all three axes → (1, 1, 1). Using the named form
        // `Scale(x = 1f)` would leave y/z at 0 and produce a singular transform — see the
        // Node() doc for the full breakdown.
        scale: Scale = Scale(1f),
        isVisible: Boolean = true,
        isEditable: Boolean = false,
        apply: ModelNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        // A model destroyed under the composition (`ModelLoader.destroyModel`, `clear`, or a
        // `rememberModelInstance` that left first) has nothing left to show, and building or
        // re-keying a node over it would throw: the node leaves the scene instead.
        if (modelInstance.isDestroyed) return
        // `centerOriginOffset` is the translation ModelNodeImpl's constructor bakes into the node
        // for `centerOrigin` (`-(center + origin * halfExtent) * scale`). Capture it BEFORE applying the
        // declarative props (and before the user `apply` lambda) so the `position` param can be
        // composed additively on top of it. Previously the composable assigned
        // `node.position = position` here and again in the position DisposableEffect below, which overwrote — and
        // so silently discarded — any non-zero `centerOrigin` (e.g. `Position(0,-1,0)` to
        // bottom-align). Discovered while fixing the Materials → Occlusion demo (#2304).
        val (node, centerOriginOffset) = remember(engine, modelInstance) {
            val modelNode = ModelNodeImpl(
                modelInstance = modelInstance,
                autoAnimate = autoAnimate && animationName == null,
                scaleToUnits = scaleToUnits,
                centerOrigin = centerOrigin
            )
            val offset = modelNode.position
            modelNode.apply {
                this.rotation = rotation
                // Don't reset position/scale here — the constructor already baked `centerOrigin`
                // into position and `scaleToUnits` into scale. `position` is applied additively in
                // the position DisposableEffect below; if scaleToUnits is null, scale stays at its default
                // (Scale(1f)) and apply() can override either way.
                if (scaleToUnits == null) this.scale = scale
                this.isVisible = isVisible
                this.isEditable = isEditable
                apply()
            }
            modelNode to offset
        }
        // Push declarative props to the underlying node only when they actually change — NOT on
        // every successful recomposition. The previous `SideEffect { node.rotation = rotation; … }`
        // re-applied the declared transform each frame, silently clobbering any rotation/position/
        // scale a gesture (NodeGestureDelegate) or a frame-loop driver (physics, animation, camera
        // follow) had written on the runtime node — so a user-rotated model snapped back to its
        // declared `rotation` on the next recomposition (#2639). This mirrors the exact idiom the
        // bare `Node` composable already uses: component-keyed `DisposableEffect`s. The keys are the
        // individual scalar components (not the `Float3` wrapper): `Float3` from
        // `dev.romainguy.kotlin.math` is a mutable data class — keying on the wrapper instance can
        // miss in-place mutations of a retained instance, so we key on the scalar components; a
        // fresh structurally-equal `Rotation` per recomposition keeps the effect idle, leaving any
        // gesture-mutated rotation untouched.
        DisposableEffect(node, position.x, position.y, position.z) {
            // Additive so a non-zero `centerOrigin` survives — see resolveModelNodePosition.
            node.position = resolveModelNodePosition(centerOriginOffset, position); onDispose {}
        }
        DisposableEffect(node, rotation.x, rotation.y, rotation.z) {
            node.rotation = rotation; onDispose {}
        }
        DisposableEffect(node, scale.x, scale.y, scale.z) {
            // Don't clobber scaleToUnits-computed scale on every recomposition.
            if (scaleToUnits == null) {
                node.scale = scale
            }
            onDispose {}
        }
        DisposableEffect(node, isVisible) { node.isVisible = isVisible; onDispose {} }
        DisposableEffect(node, isEditable) { node.isEditable = isEditable; onDispose {} }
        // Switch animation reactively when animationName changes.
        if (animationName != null) {
            DisposableEffect(node, animationName) {
                if (!node.isModelDestroyed) {
                    node.playAnimation(animationName, speed = animationSpeed, loop = animationLoop)
                }
                onDispose { node.stopAnimation(animationName) }
            }
        }
        NodeLifecycle(node, content)
    }

    // ── LightNode ─────────────────────────────────────────────────────────────────────────────────

    /**
     * A light source node (directional, point, spot, or sun).
     *
     * At least one light must be added to the scene to see anything unless using unlit materials.
     *
     * Simplified overload — pass common properties directly without needing `apply` lambdas:
     * ```kotlin
     * LightNode(
     *     type = LightManager.Type.DIRECTIONAL,
     *     intensity = 100_000f,
     *     color = Color(1f, 0.95f, 0.9f),
     *     direction = Direction(0f, -1f, 0f),
     *     position = Position(0f, 5f, 0f)
     * )
     * ```
     *
     * Advanced overload — use `apply` for full [LightManager.Builder] access:
     * ```kotlin
     * LightNode(
     *     type = LightManager.Type.SPOT,
     *     apply = {
     *         intensity(50_000f)
     *         falloff(10f)
     *         spotLightCone(0.1f, 0.5f)
     *     }
     * )
     * ```
     *
     * @param type       The [LightManager.Type] of light (DIRECTIONAL, POINT, SPOT, SUN, etc.).
     * @param intensity  Lumens (point/spot) or lux (directional/sun).
     * @param direction  Direction vector for directional/spot/sun lights.
     * @param position   World-space position of the light node.
     * @param color      Linear RGB light colour (defaults to white when null).
     * @param apply      Builder configuration for [LightManager.Builder] — for advanced properties
     *                   (falloff, spotLightCone, sunAngularRadius, etc.).
     * @param nodeApply  Additional imperative configuration on the [LightNodeImpl] after creation.
     * @param content    Optional child nodes declared in a [NodeScope].
     */
    @Composable
    fun LightNode(
        type: LightManager.Type,
        intensity: Float? = null,
        direction: Direction? = null,
        position: Position = Position(x = 0f),
        color: io.github.sceneview.math.Color? = null,
        apply: LightManager.Builder.() -> Unit = {},
        nodeApply: LightNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val node = remember(engine, type) {
            LightNodeImpl(engine = engine, type = type, apply = {
                intensity?.let { intensity(it) }
                direction?.let { direction(it.x, it.y, it.z) }
                color?.let { color(it.r, it.g, it.b) }
                apply()
            }).apply(nodeApply)
        }
        val prevLightProps = remember { mutableStateOf<List<Any?>?>(null) }
        SideEffect {
            // Push the light props on each recomposition so Compose state changes
            // (sliders, colour pickers, toggles) actually drive the underlying Light.
            // The builder `apply` block only runs at creation time — without this
            // SideEffect, sliders that live-modified intensity / direction / colour
            // silently had no effect on the rendered scene.
            intensity?.let { node.intensity = it }
            direction?.let { node.lightDirection = it }
            color?.let { node.color = it }
            // …and ask for the frame that shows them, on the change and never on the mere
            // recomposition. `LightManager` reports nothing and the light has not moved, so
            // under `FrameRatePolicy.OnDemand` a parked scene would keep the old lighting.
            val current = listOf<Any?>(intensity, direction, color)
            if (current != prevLightProps.value) {
                prevLightProps.value = current
                node.requestRender()
            }
        }
        // The transform is component-keyed so a position a gesture or a frame-loop driver wrote
        // on the runtime node survives a bare recomposition — see SphereNode for the full
        // rationale (#2653).
        DisposableEffect(node, position.x, position.y, position.z) {
            node.position = position; onDispose {}
        }
        NodeLifecycle(node, content)
    }

    // ── SecondaryCamera (formerly CameraNode) ───────────────────────────────────────────────────

    /**
     * A secondary camera node that can be used as an alternative viewpoint.
     *
     * **Note:** This does NOT automatically become the scene's active rendering camera.
     * The main rendering camera is configured via the `cameraNode` parameter of [Scene].
     * Use this composable to add cameras as named scene nodes (e.g. imported from a glTF model).
     *
     * @param apply   Configuration applied to the [CameraNodeImpl] on creation.
     * @param content Optional child nodes declared in a [NodeScope].
     */
    @Composable
    fun SecondaryCamera(
        apply: CameraNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val node = remember(engine) {
            CameraNodeImpl(engine = engine).apply(apply)
        }
        NodeLifecycle(node, content)
    }

    /**
     * @deprecated Use [SecondaryCamera] instead. This composable creates a non-active camera —
     * the name `CameraNode` is misleading because the scene's active camera is set via the
     * `cameraNode` parameter of [Scene], not via this composable.
     */
    @Deprecated(
        message = "Renamed to SecondaryCamera for clarity. CameraNode creates a non-active camera.",
        replaceWith = ReplaceWith("SecondaryCamera(apply, content)")
    )
    @Composable
    fun CameraNode(
        apply: CameraNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) = SecondaryCamera(apply, content)

    // ── CubeNode ──────────────────────────────────────────────────────────────────────────────────

    /**
     * A box/cube geometry node.
     *
     * @param size             Full size (width × height × depth) of the cube in meters.
     * @param center           Center of the cube in local space.
     * @param materialInstance The material instance to apply to all faces.
     * @param position         World-space position.
     * @param rotation         World-space rotation (Euler angles in degrees).
     * @param scale            Uniform or non-uniform scale.
     * @param apply            Additional configuration on the [CubeNodeImpl].
     * @param content          Optional child nodes.
     */
    @Composable
    fun CubeNode(
        size: Size = Cube.DEFAULT_SIZE,
        center: Position = Cube.DEFAULT_CENTER,
        materialInstance: MaterialInstance? = null,
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        scale: Scale = Scale(1f),
        apply: CubeNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val node = remember(engine) {
            CubeNodeImpl(
                engine = engine,
                size = size,
                center = center,
                materialInstance = materialInstance
            ).apply(apply)
        }
        val prevCubeGeometry = remember { mutableStateOf(listOf<Any?>(size, center)) }
        val prevCubeMaterial = remember { mutableStateOf(materialInstance) }
        SideEffect {
            val current = listOf<Any?>(size, center)
            if (current != prevCubeGeometry.value) {
                node.updateGeometry(center = center, size = size)
                prevCubeGeometry.value = current
            }
            // Propagate MaterialInstance reassignments — see SphereNode for rationale.
            if (materialInstance != null && materialInstance != prevCubeMaterial.value) {
                node.setMaterialInstanceAt(0, materialInstance)
                prevCubeMaterial.value = materialInstance
            }
        }
        // Transform props are component-keyed so a bare recomposition never re-applies the
        // declared transform over one a gesture or a frame-loop driver wrote on the runtime
        // node — see SphereNode for the full rationale (#2639, #2653).
        DisposableEffect(node, position.x, position.y, position.z) {
            node.position = position; onDispose {}
        }
        DisposableEffect(node, rotation.x, rotation.y, rotation.z) {
            node.rotation = rotation; onDispose {}
        }
        DisposableEffect(node, scale.x, scale.y, scale.z) {
            node.scale = scale; onDispose {}
        }
        NodeLifecycle(node, content)
    }

    // ── SphereNode ────────────────────────────────────────────────────────────────────────────────

    /**
     * A sphere geometry node.
     *
     * @param radius           Radius of the sphere in meters.
     * @param center           Center of the sphere in local space.
     * @param stacks           Number of horizontal subdivisions.
     * @param slices           Number of vertical subdivisions.
     * @param materialInstance The material instance to apply.
     * @param position         World-space position.
     * @param rotation         World-space rotation (Euler angles in degrees).
     * @param scale            Uniform or non-uniform scale.
     * @param apply            Additional configuration on the [SphereNodeImpl].
     * @param content          Optional child nodes.
     */
    @Composable
    fun SphereNode(
        radius: Float = Sphere.DEFAULT_RADIUS,
        center: Position = Sphere.DEFAULT_CENTER,
        stacks: Int = Sphere.DEFAULT_STACKS,
        slices: Int = Sphere.DEFAULT_SLICES,
        materialInstance: MaterialInstance? = null,
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        scale: Scale = Scale(1f),
        apply: SphereNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val node = remember(engine) {
            SphereNodeImpl(
                engine = engine,
                radius = radius,
                center = center,
                stacks = stacks,
                slices = slices,
                materialInstance = materialInstance
            ).apply(apply)
        }
        val prevSphereGeometry = remember { mutableStateOf(listOf<Any?>(radius, center, stacks, slices)) }
        val prevSphereMaterial = remember { mutableStateOf(materialInstance) }
        SideEffect {
            val current = listOf<Any?>(radius, center, stacks, slices)
            if (current != prevSphereGeometry.value) {
                node.updateGeometry(radius = radius, center = center, stacks = stacks, slices = slices)
                prevSphereGeometry.value = current
            }
            // Propagate MaterialInstance reassignments from the caller — without this,
            // swapping `materialInstance = highlightMaterial` on recomposition leaves the
            // node with its construction-time material forever. Filament's
            // `setMaterialInstanceAt(primitiveIndex, newInstance)` is cheap (no geometry
            // rebuild), so doing it unconditionally on change is fine.
            if (materialInstance != null && materialInstance != prevSphereMaterial.value) {
                node.setMaterialInstanceAt(0, materialInstance)
                prevSphereMaterial.value = materialInstance
            }
        }
        // Push declarative transform props ONLY when they actually change — never on every
        // recomposition. A bare `SideEffect { node.position = position }` re-runs after each
        // successful recomposition and clobbers any position a frame-loop driver
        // (PhysicsBody, animations, camera follow) wrote via `node.onFrame` in between, so
        // PhysicsDemo spheres never appeared to move. Component-wise keys (not the Float3
        // wrapper — `dev.romainguy.kotlin.math.Float3` is a mutable data class, so keying on the
        // wrapper instance can miss in-place mutations of a retained instance; a fresh
        // structurally-equal `Position` per recomposition keeps the effect idle) let
        // `DisposableEffect` stay idle while a frame driver owns the node. Mirrors the fix
        // already applied to the bare `Node` composable above.
        DisposableEffect(node, position.x, position.y, position.z) {
            node.position = position; onDispose {}
        }
        DisposableEffect(node, rotation.x, rotation.y, rotation.z) {
            node.rotation = rotation; onDispose {}
        }
        DisposableEffect(node, scale.x, scale.y, scale.z) {
            node.scale = scale; onDispose {}
        }
        NodeLifecycle(node, content)
    }

    // ── CylinderNode ──────────────────────────────────────────────────────────────────────────────

    /**
     * A cylinder geometry node.
     *
     * @param radius           Radius of the cylinder in meters.
     * @param height           Height of the cylinder in meters.
     * @param center           Center of the cylinder in local space.
     * @param sideCount        Number of sides (polygon resolution of the cylinder).
     * @param materialInstance The material instance to apply.
     * @param position         World-space position.
     * @param rotation         World-space rotation (Euler angles in degrees).
     * @param scale            Uniform or non-uniform scale.
     * @param apply            Additional configuration on the [CylinderNodeImpl].
     * @param content          Optional child nodes.
     */
    @Composable
    fun CylinderNode(
        radius: Float = Cylinder.DEFAULT_RADIUS,
        height: Float = Cylinder.DEFAULT_HEIGHT,
        center: Position = Cylinder.DEFAULT_CENTER,
        sideCount: Int = Cylinder.DEFAULT_SIDE_COUNT,
        materialInstance: MaterialInstance? = null,
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        scale: Scale = Scale(1f),
        apply: CylinderNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val node = remember(engine) {
            CylinderNodeImpl(
                engine = engine,
                radius = radius,
                height = height,
                center = center,
                sideCount = sideCount,
                materialInstance = materialInstance
            ).apply(apply)
        }
        val prevCylinderGeometry = remember { mutableStateOf(listOf<Any?>(radius, height, center, sideCount)) }
        val prevCylinderMaterial = remember { mutableStateOf(materialInstance) }
        SideEffect {
            val current = listOf<Any?>(radius, height, center, sideCount)
            if (current != prevCylinderGeometry.value) {
                node.updateGeometry(
                    radius = radius, height = height, center = center, sideCount = sideCount
                )
                prevCylinderGeometry.value = current
            }
            // Propagate MaterialInstance reassignments — see SphereNode for rationale.
            if (materialInstance != null && materialInstance != prevCylinderMaterial.value) {
                node.setMaterialInstanceAt(0, materialInstance)
                prevCylinderMaterial.value = materialInstance
            }
        }
        // Component-keyed transform push — see SphereNode for rationale (#2653).
        DisposableEffect(node, position.x, position.y, position.z) {
            node.position = position; onDispose {}
        }
        DisposableEffect(node, rotation.x, rotation.y, rotation.z) {
            node.rotation = rotation; onDispose {}
        }
        DisposableEffect(node, scale.x, scale.y, scale.z) {
            node.scale = scale; onDispose {}
        }
        NodeLifecycle(node, content)
    }

    // ── ConeNode ─────────────────────────────────────────────────────────────────────────────────

    /**
     * A cone geometry node.
     *
     * @param radius           Base radius in meters.
     * @param height           Height of the cone in meters.
     * @param center           Center of the cone in local space.
     * @param sideCount        Number of sides (polygon resolution).
     * @param materialInstance The material instance to apply.
     * @param position         World-space position.
     * @param rotation         World-space rotation (Euler angles in degrees).
     * @param scale            Uniform or non-uniform scale.
     * @param apply            Additional configuration on the [ConeNodeImpl].
     * @param content          Optional child nodes.
     */
    @Composable
    fun ConeNode(
        radius: Float = Cone.DEFAULT_RADIUS,
        height: Float = Cone.DEFAULT_HEIGHT,
        center: Position = Cone.DEFAULT_CENTER,
        sideCount: Int = Cone.DEFAULT_SIDE_COUNT,
        materialInstance: MaterialInstance? = null,
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        scale: Scale = Scale(1f),
        apply: ConeNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val node = remember(engine) {
            ConeNodeImpl(
                engine = engine,
                radius = radius,
                height = height,
                center = center,
                sideCount = sideCount,
                materialInstance = materialInstance
            ).apply(apply)
        }
        val prevConeGeometry = remember { mutableStateOf(listOf<Any?>(radius, height, center, sideCount)) }
        val prevConeMaterial = remember { mutableStateOf(materialInstance) }
        SideEffect {
            val current = listOf<Any?>(radius, height, center, sideCount)
            if (current != prevConeGeometry.value) {
                node.updateGeometry(radius = radius, height = height, center = center, sideCount = sideCount)
                prevConeGeometry.value = current
            }
            if (materialInstance != null && materialInstance != prevConeMaterial.value) {
                node.setMaterialInstanceAt(0, materialInstance)
                prevConeMaterial.value = materialInstance
            }
        }
        // Component-keyed transform push — see SphereNode for rationale (#2653).
        DisposableEffect(node, position.x, position.y, position.z) {
            node.position = position; onDispose {}
        }
        DisposableEffect(node, rotation.x, rotation.y, rotation.z) {
            node.rotation = rotation; onDispose {}
        }
        DisposableEffect(node, scale.x, scale.y, scale.z) {
            node.scale = scale; onDispose {}
        }
        NodeLifecycle(node, content)
    }

    // ── TorusNode ────────────────────────────────────────────────────────────────────────────────

    /**
     * A torus (donut) geometry node.
     *
     * @param majorRadius      Distance from centre to tube centre in meters.
     * @param minorRadius      Tube radius in meters.
     * @param center           Center of the torus in local space.
     * @param majorSegments    Segments around the ring.
     * @param minorSegments    Segments around the tube cross-section.
     * @param materialInstance The material instance to apply.
     * @param position         World-space position.
     * @param rotation         World-space rotation (Euler angles in degrees).
     * @param scale            Uniform or non-uniform scale.
     * @param apply            Additional configuration on the [TorusNodeImpl].
     * @param content          Optional child nodes.
     */
    @Composable
    fun TorusNode(
        majorRadius: Float = Torus.DEFAULT_MAJOR_RADIUS,
        minorRadius: Float = Torus.DEFAULT_MINOR_RADIUS,
        center: Position = Torus.DEFAULT_CENTER,
        majorSegments: Int = Torus.DEFAULT_MAJOR_SEGMENTS,
        minorSegments: Int = Torus.DEFAULT_MINOR_SEGMENTS,
        materialInstance: MaterialInstance? = null,
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        scale: Scale = Scale(1f),
        apply: TorusNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val node = remember(engine) {
            TorusNodeImpl(
                engine = engine,
                majorRadius = majorRadius,
                minorRadius = minorRadius,
                center = center,
                majorSegments = majorSegments,
                minorSegments = minorSegments,
                materialInstance = materialInstance
            ).apply(apply)
        }
        val prevTorusGeometry = remember { mutableStateOf(listOf<Any?>(majorRadius, minorRadius, center, majorSegments, minorSegments)) }
        val prevTorusMaterial = remember { mutableStateOf(materialInstance) }
        SideEffect {
            val current = listOf<Any?>(majorRadius, minorRadius, center, majorSegments, minorSegments)
            if (current != prevTorusGeometry.value) {
                node.updateGeometry(
                    majorRadius = majorRadius, minorRadius = minorRadius,
                    center = center, majorSegments = majorSegments, minorSegments = minorSegments
                )
                prevTorusGeometry.value = current
            }
            if (materialInstance != null && materialInstance != prevTorusMaterial.value) {
                node.setMaterialInstanceAt(0, materialInstance)
                prevTorusMaterial.value = materialInstance
            }
        }
        // Component-keyed transform push — see SphereNode for rationale (#2653).
        DisposableEffect(node, position.x, position.y, position.z) {
            node.position = position; onDispose {}
        }
        DisposableEffect(node, rotation.x, rotation.y, rotation.z) {
            node.rotation = rotation; onDispose {}
        }
        DisposableEffect(node, scale.x, scale.y, scale.z) {
            node.scale = scale; onDispose {}
        }
        NodeLifecycle(node, content)
    }

    // ── CapsuleNode ──────────────────────────────────────────────────────────────────────────────

    /**
     * A capsule geometry node (cylinder with hemispherical caps).
     *
     * @param radius           Hemisphere/tube radius in meters.
     * @param height           Cylindrical section height in meters (total = height + 2*radius).
     * @param center           Center of the capsule in local space.
     * @param capStacks        Hemisphere subdivision stacks.
     * @param sideSlices       Circumference slices.
     * @param materialInstance The material instance to apply.
     * @param position         World-space position.
     * @param rotation         World-space rotation (Euler angles in degrees).
     * @param scale            Uniform or non-uniform scale.
     * @param apply            Additional configuration on the [CapsuleNodeImpl].
     * @param content          Optional child nodes.
     */
    @Composable
    fun CapsuleNode(
        radius: Float = Capsule.DEFAULT_RADIUS,
        height: Float = Capsule.DEFAULT_HEIGHT,
        center: Position = Capsule.DEFAULT_CENTER,
        capStacks: Int = Capsule.DEFAULT_CAP_STACKS,
        sideSlices: Int = Capsule.DEFAULT_SIDE_SLICES,
        materialInstance: MaterialInstance? = null,
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        scale: Scale = Scale(1f),
        apply: CapsuleNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val node = remember(engine) {
            CapsuleNodeImpl(
                engine = engine,
                radius = radius,
                height = height,
                center = center,
                capStacks = capStacks,
                sideSlices = sideSlices,
                materialInstance = materialInstance
            ).apply(apply)
        }
        val prevCapsuleGeometry = remember { mutableStateOf(listOf<Any?>(radius, height, center, capStacks, sideSlices)) }
        val prevCapsuleMaterial = remember { mutableStateOf(materialInstance) }
        SideEffect {
            val current = listOf<Any?>(radius, height, center, capStacks, sideSlices)
            if (current != prevCapsuleGeometry.value) {
                node.updateGeometry(
                    radius = radius, height = height, center = center,
                    capStacks = capStacks, sideSlices = sideSlices
                )
                prevCapsuleGeometry.value = current
            }
            if (materialInstance != null && materialInstance != prevCapsuleMaterial.value) {
                node.setMaterialInstanceAt(0, materialInstance)
                prevCapsuleMaterial.value = materialInstance
            }
        }
        // Component-keyed transform push — see SphereNode for rationale (#2653).
        DisposableEffect(node, position.x, position.y, position.z) {
            node.position = position; onDispose {}
        }
        DisposableEffect(node, rotation.x, rotation.y, rotation.z) {
            node.rotation = rotation; onDispose {}
        }
        DisposableEffect(node, scale.x, scale.y, scale.z) {
            node.scale = scale; onDispose {}
        }
        NodeLifecycle(node, content)
    }

    // ── PlaneNode ─────────────────────────────────────────────────────────────────────────────────

    /**
     * A flat quad/plane geometry node.
     *
     * @param size             Extent in meters. It orients the quad: `Size(x, z = …)` lies flat,
     *                         `Size(x, y)` stands upright.
     * @param center           Center of the plane in local space.
     * @param normal           Normal used for lighting. It does not turn the quad.
     * @param uvScale          UV texture coordinate scale.
     * @param materialInstance The material instance to apply.
     * @param position         World-space position.
     * @param rotation         World-space rotation (Euler angles in degrees).
     * @param scale            Uniform or non-uniform scale.
     * @param apply            Additional configuration on the [PlaneNodeImpl].
     * @param content          Optional child nodes.
     */
    @Composable
    fun PlaneNode(
        size: Size = Plane.DEFAULT_SIZE,
        center: Position = Plane.DEFAULT_CENTER,
        normal: Direction = Plane.DEFAULT_NORMAL,
        uvScale: UvScale = UvScale(1.0f),
        materialInstance: MaterialInstance? = null,
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        scale: Scale = Scale(1f),
        apply: PlaneNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val node = remember(engine) {
            PlaneNodeImpl(
                engine = engine,
                size = size,
                center = center,
                normal = normal,
                uvScale = uvScale,
                materialInstance = materialInstance
            ).apply(apply)
        }
        val prevPlaneGeometry = remember { mutableStateOf(listOf<Any?>(size, center, normal)) }
        val prevPlaneMaterial = remember { mutableStateOf(materialInstance) }
        SideEffect {
            val current = listOf<Any?>(size, center, normal)
            if (current != prevPlaneGeometry.value) {
                node.updateGeometry(size = size, center = center, normal = normal)
                prevPlaneGeometry.value = current
            }
            if (materialInstance != null && materialInstance != prevPlaneMaterial.value) {
                node.setMaterialInstanceAt(0, materialInstance)
                prevPlaneMaterial.value = materialInstance
            }
        }
        // Component-keyed transform push — see SphereNode for rationale (#2653).
        DisposableEffect(node, position.x, position.y, position.z) {
            node.position = position; onDispose {}
        }
        DisposableEffect(node, rotation.x, rotation.y, rotation.z) {
            node.rotation = rotation; onDispose {}
        }
        DisposableEffect(node, scale.x, scale.y, scale.z) {
            node.scale = scale; onDispose {}
        }
        NodeLifecycle(node, content)
    }

    /**
     * Invisible horizontal ground at [position]: only the shadow a directional light casts on it
     * shows. It takes no touch and does not count when the camera frames the content.
     *
     * In AR, use one `ShadowReceiverPlane(plane)` per tracked plane instead: it follows the real floor.
     */
    @Composable
    @ExperimentalSceneViewApi
    fun ShadowGround(
        size: Size = Size(10f, 0f, 10f),
        position: Position = Position(0f),
        shadowIntensity: Float = 0.6f
    ) {
        val node = remember(engine, materialLoader, size.x, size.z) {
            io.github.sceneview.node.ShadowGroundNode(engine, materialLoader, size)
        }
        DisposableEffect(node, position.x, position.y, position.z, shadowIntensity) {
            node.position = position
            node.shadowIntensity = shadowIntensity
            onDispose {}
        }
        NodeLifecycle(node, null)
    }

    // ── ContactShadow ─────────────────────────────────────────────────────────────────────────────

    /**
     * Binary-compatibility shim for the pre-`footprint` descriptor of [ContactShadow]. The Compose
     * compiler puts every parameter in the JVM signature, so the new parameter retyped the
     * function: this keeps a library compiled against the old signature linking, with no
     * footprint (the context's ellipse).
     */
    @Deprecated(
        "Binary-compatibility overload. Use the ContactShadow overload that takes `footprint`.",
        level = DeprecationLevel.HIDDEN,
    )
    @Composable
    fun ContactShadow(
        size: Size = ContactShadowNodeImpl.DEFAULT_SIZE,
        context: ContactShadowContext = ContactShadowContext.Floor,
        normal: Direction = Direction(y = 1.0f),
        intensity: Float = context.intensity,
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        scale: Scale = Scale(1f),
        apply: ContactShadowNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) = ContactShadow(
        size = size,
        context = context,
        normal = normal,
        intensity = intensity,
        footprint = null,
        position = position,
        rotation = rotation,
        scale = scale,
        apply = apply,
        content = content,
    )

    /**
     * A procedural contact shadow — the soft dark pool that makes an object read as *touching* a
     * surface instead of floating above it (#2740).
     *
     * The gradient is drawn by the shader, not by Filament's shadow map, so it works at any light
     * angle and on any surface orientation. That matters most on a **wall**: indoor light comes
     * from the ceiling, nearly parallel to the wall, so a real shadow map casts almost nothing
     * onto it and a mounted TV reads as floating.
     *
     * Size the quad generously — the gradient fades out well before the edge — and match [normal]
     * to how [size] is built: `Size(x, 0f, z)` is a floor quad (normal `+Y`), `Size(x, y, 0f)` is
     * a wall quad (normal `+Z`).
     *
     * With custom AR placement and depth occlusion, also declare `ARSceneScope.GroundContact`
     * with a world-space surface centre, normal and radius covering this shadow and any placement
     * ring. It prevents surface depth noise from cutting them; `AutoPlacementModel` does this
     * automatically.
     *
     * ```kotlin
     * ContactShadow(
     *     size = Size(1.6f, 1.0f, 0f),
     *     context = ContactShadowContext.Wall,
     *     normal = Direction(z = 1f),
     * )
     * ```
     *
     * For a rectangular object (a sofa, a bed), pass a [footprint] instead of relying on the
     * context's ellipse: the rectangle is fully dark up to the object's outline and fades out
     * the same distance on every side.
     *
     * ```kotlin
     * ContactShadow(
     *     size = Size(2.5f, 0f, 1.2f),
     *     intensity = 0.4f,
     *     footprint = ContactShadowFootprint(halfU = 1.1f, halfV = 0.47f, fade = 0.12f),
     * )
     * ```
     *
     * @param size      Quad size in metres.
     * @param context   Which surface this grounds against; sets the gradient shape.
     * @param normal    Facing direction of the quad; also drives the surface lift.
     * @param intensity Peak opacity. Defaults to the context's own value.
     * @param footprint A rounded rectangle to draw instead of the context's ellipse, or `null`
     *                  (the default) for the ellipse. See [ContactShadowFootprint].
     * @param position  World-space position.
     * @param rotation  World-space rotation (Euler angles in degrees).
     * @param scale     Uniform or non-uniform scale.
     * @param apply     Additional configuration on the [ContactShadowNodeImpl].
     * @param content   Optional child nodes.
     *
     * @see ContactShadowContext
     */
    @Composable
    fun ContactShadow(
        size: Size = ContactShadowNodeImpl.DEFAULT_SIZE,
        context: ContactShadowContext = ContactShadowContext.Floor,
        normal: Direction = Direction(y = 1.0f),
        intensity: Float = context.intensity,
        footprint: ContactShadowFootprint? = null,
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        scale: Scale = Scale(1f),
        apply: ContactShadowNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        // Keyed on the geometry inputs: size/normal are baked into the vertex buffer at
        // construction, so a change there needs a new node rather than a parameter push.
        val node = remember(engine, materialLoader, size, normal) {
            ContactShadowNodeImpl(
                engine = engine,
                materialLoader = materialLoader,
                size = size,
                context = context,
                normal = normal,
                intensity = intensity
            ).apply(apply)
        }
        val prevContactShadow = remember { mutableStateOf<List<Any?>?>(null) }
        SideEffect {
            node.context = context
            node.intensity = intensity
            node.footprint = footprint
            val current = listOf<Any?>(context, intensity, footprint)
            if (current != prevContactShadow.value) {
                prevContactShadow.value = current
                node.requestRender()
            }
        }
        // Component-keyed transform push — see SphereNode for rationale (#2653).
        DisposableEffect(node, position.x, position.y, position.z) {
            node.position = position; onDispose {}
        }
        DisposableEffect(node, rotation.x, rotation.y, rotation.z) {
            node.rotation = rotation; onDispose {}
        }
        DisposableEffect(node, scale.x, scale.y, scale.z) {
            node.scale = scale; onDispose {}
        }
        NodeLifecycle(node, content)
    }

    // ── ImageNode ─────────────────────────────────────────────────────────────────────────────────

    /**
     * A flat plane node that renders a [Bitmap] image.
     *
     * The plane size is automatically derived from the image's aspect ratio unless [size] is set.
     *
     * @param bitmap           The image to display.
     * @param size             Override size. `null` derives size from the bitmap's aspect ratio.
     * @param center           Center of the image plane in local space.
     * @param normal           Facing direction of the image plane.
     * @param apply            Additional configuration on the [ImageNodeImpl].
     * @param content          Optional child nodes.
     */
    @Composable
    fun ImageNode(
        bitmap: Bitmap,
        size: Size? = null,
        center: Position = Plane.DEFAULT_CENTER,
        normal: Direction = Plane.DEFAULT_NORMAL,
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        scale: Scale = Scale(1f),
        apply: ImageNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val node = remember(engine, materialLoader, bitmap) {
            ImageNodeImpl(
                materialLoader = materialLoader,
                bitmap = bitmap,
                size = size,
                center = center,
                normal = normal
            ).apply(apply)
        }
        val prevBitmap = remember { mutableStateOf(bitmap) }
        SideEffect {
            // Guarded: the `remember` above is keyed on `bitmap`, so a *different* bitmap already
            // produces a different node — re-assigning the same one on every recomposition only
            // re-uploaded the texture (and, when `size == null`, re-uploaded the vertex buffer
            // through `updateGeometry`, which is a push invalidation). That made every
            // recomposition of this screen a reason to draw.
            if (bitmap !== prevBitmap.value) {
                node.bitmap = bitmap
                prevBitmap.value = bitmap
                node.requestRender()
            }
        }
        // Component-keyed transform push — see SphereNode for rationale (#2653).
        DisposableEffect(node, position.x, position.y, position.z) {
            node.position = position; onDispose {}
        }
        DisposableEffect(node, rotation.x, rotation.y, rotation.z) {
            node.rotation = rotation; onDispose {}
        }
        DisposableEffect(node, scale.x, scale.y, scale.z) {
            node.scale = scale; onDispose {}
        }
        NodeLifecycle(node, content)
    }

    /**
     * A flat plane node that renders an image loaded from [imageFileLocation] in the asset folder.
     *
     * @param imageFileLocation Path to the image file relative to the `assets` folder.
     * @param size              Override size. `null` derives size from the image's aspect ratio.
     * @param center            Center of the image plane in local space.
     * @param normal            Facing direction of the image plane.
     * @param apply             Additional configuration on the [ImageNodeImpl].
     * @param content           Optional child nodes.
     */
    @Composable
    fun ImageNode(
        imageFileLocation: String,
        size: Size? = null,
        center: Position = Plane.DEFAULT_CENTER,
        normal: Direction = Plane.DEFAULT_NORMAL,
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        scale: Scale = Scale(1f),
        apply: ImageNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val node = remember(engine, materialLoader, imageFileLocation) {
            ImageNodeImpl(
                materialLoader = materialLoader,
                imageFileLocation = imageFileLocation,
                size = size,
                center = center,
                normal = normal
            ).apply(apply)
        }
        // Component-keyed transform push — see SphereNode for rationale (#2653).
        DisposableEffect(node, position.x, position.y, position.z) {
            node.position = position; onDispose {}
        }
        DisposableEffect(node, rotation.x, rotation.y, rotation.z) {
            node.rotation = rotation; onDispose {}
        }
        DisposableEffect(node, scale.x, scale.y, scale.z) {
            node.scale = scale; onDispose {}
        }
        NodeLifecycle(node, content)
    }

    /**
     * A flat plane node that renders an image from a drawable resource.
     *
     * @param imageResId Drawable resource ID.
     * @param size       Override size. `null` derives size from the image's aspect ratio.
     * @param center     Center of the image plane in local space.
     * @param normal     Facing direction of the image plane.
     * @param apply      Additional configuration on the [ImageNodeImpl].
     * @param content    Optional child nodes.
     */
    @Composable
    fun ImageNode(
        @DrawableRes imageResId: Int,
        size: Size? = null,
        center: Position = Plane.DEFAULT_CENTER,
        normal: Direction = Plane.DEFAULT_NORMAL,
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        scale: Scale = Scale(1f),
        apply: ImageNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val node = remember(engine, materialLoader, imageResId) {
            ImageNodeImpl(
                materialLoader = materialLoader,
                imageResId = imageResId,
                size = size,
                center = center,
                normal = normal
            ).apply(apply)
        }
        // Component-keyed transform push — see SphereNode for rationale (#2653).
        DisposableEffect(node, position.x, position.y, position.z) {
            node.position = position; onDispose {}
        }
        DisposableEffect(node, rotation.x, rotation.y, rotation.z) {
            node.rotation = rotation; onDispose {}
        }
        DisposableEffect(node, scale.x, scale.y, scale.z) {
            node.scale = scale; onDispose {}
        }
        NodeLifecycle(node, content)
    }

    // ── BillboardNode ─────────────────────────────────────────────────────────────────────────────

    /**
     * A flat quad showing a bitmap, which turns to face the camera when given a
     * [cameraPositionProvider] (billboard behaviour).
     *
     * Pass a [Bitmap] and optionally explicit [widthMeters]/[heightMeters] to control the world-
     * space size of the quad.
     *
     * **Facing the camera** is opt-in and means the same thing on [BillboardNode], [TextNode] and
     * [ViewNode]: with a [cameraPositionProvider] the quad does a full look-at — front toward the
     * camera position, top toward world `+Y`, so it yaws and pitches and never rolls. Without one
     * it keeps the orientation of its parent.
     *
     * ```kotlin
     * val cameraNode = rememberCameraNode(engine)
     * SceneView(cameraNode = cameraNode) {
     *     BillboardNode(bitmap = badge, cameraPositionProvider = { cameraNode.worldPosition })
     * }
     * ```
     *
     * @param bitmap                 The bitmap texture to display.
     * @param widthMeters            Quad width in meters. If it is the only dimension supplied,
     *                               the height is derived from the bitmap aspect ratio.
     * @param heightMeters           Quad height in meters. If it is the only dimension supplied,
     *                               the width is derived from the bitmap aspect ratio. When both
     *                               dimensions are `null`, the width/height vector has unit length.
     * @param position               Local position.
     * @param cameraPositionProvider The camera world position to face, read every frame; `null`
     *                               (default) leaves the orientation alone. Follows recomposition:
     *                               pass `null` and back to switch the behaviour off and on.
     * @param apply                  Additional configuration on the [BillboardNodeImpl].
     * @param content                Optional child nodes.
     */
    @Composable
    fun BillboardNode(
        bitmap: Bitmap,
        widthMeters: Float? = null,
        heightMeters: Float? = null,
        position: Position = Position(x = 0f),
        scale: Scale = Scale(1f),
        cameraPositionProvider: (() -> Position)? = null,
        apply: BillboardNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val node = remember(engine, materialLoader, bitmap) {
            BillboardNodeImpl(
                materialLoader = materialLoader,
                bitmap = bitmap,
                widthMeters = widthMeters,
                heightMeters = heightMeters,
                cameraPositionProvider = cameraPositionProvider
            ).apply(apply)
        }
        val prevBitmap = remember { mutableStateOf(bitmap) }
        SideEffect {
            // Guarded: the `remember` above is keyed on `bitmap`, so a *different* bitmap already
            // produces a different node — re-assigning the same one on every recomposition only
            // re-uploaded the texture (and, when `size == null`, re-uploaded the vertex buffer
            // through `updateGeometry`, which is a push invalidation). That made every
            // recomposition of this screen a reason to draw.
            if (bitmap !== prevBitmap.value) {
                node.bitmap = bitmap
                prevBitmap.value = bitmap
                node.requestRender()
            }
        }
        // Every recomposition, like the callbacks `SceneView` takes: the node was built with the
        // provider of the FIRST composition, and before #4387 kept it for good.
        SideEffect { node.cameraPositionProvider = cameraPositionProvider }
        // Component-keyed transform push — see SphereNode for rationale (#2653). No `rotation`
        // param here: a billboard is given a `cameraPositionProvider` to orient it.
        DisposableEffect(node, position.x, position.y, position.z) {
            node.position = position; onDispose {}
        }
        DisposableEffect(node, scale.x, scale.y, scale.z) {
            node.scale = scale; onDispose {}
        }
        NodeLifecycle(node, content)
    }

    // ── TextNode ──────────────────────────────────────────────────────────────────────────────────

    /**
     * A 3D text label, which turns to face the camera when given a [cameraPositionProvider].
     *
     * Text is rendered to an Android [android.graphics.Bitmap] via [android.graphics.Canvas] and
     * displayed on a flat quad.
     *
     * **Facing the camera** is opt-in and means the same thing on [BillboardNode], [TextNode] and
     * [ViewNode]: with a [cameraPositionProvider] the quad does a full look-at — front toward the
     * camera position, top toward world `+Y`, so it yaws and pitches and never rolls. Without one
     * the label keeps the orientation of its parent.
     *
     * @param text                   The string to display.
     * @param fontSize               Font size in pixels used when rendering the bitmap (default 48).
     * @param textColor              ARGB text colour (default opaque white).
     * @param backgroundColor        ARGB background fill colour (default semi-transparent black).
     * @param widthMeters            Quad width in meters (default 0.6).
     * @param heightMeters           Quad height in meters (default 0.2).
     * @param position               Local position.
     * @param cameraPositionProvider The camera world position to face, read every frame; `null`
     *                               (default) leaves the orientation alone. Follows recomposition:
     *                               pass `null` and back to switch the behaviour off and on.
     * @param apply                  Additional configuration on the [TextNodeImpl].
     * @param content                Optional child nodes.
     */
    @Composable
    fun TextNode(
        text: String,
        fontSize: Float = 48f,
        textColor: Int = android.graphics.Color.WHITE,
        backgroundColor: Int = 0xCC000000.toInt(),
        typeface: android.graphics.Typeface = android.graphics.Typeface.DEFAULT_BOLD,
        widthMeters: Float = 0.6f,
        heightMeters: Float = 0.2f,
        position: Position = Position(x = 0f),
        scale: Scale = Scale(1f),
        cameraPositionProvider: (() -> Position)? = null,
        apply: TextNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val node = remember(engine, materialLoader) {
            TextNodeImpl(
                materialLoader = materialLoader,
                text = text,
                fontSize = fontSize,
                textColor = textColor,
                backgroundColor = backgroundColor,
                typeface = typeface,
                widthMeters = widthMeters,
                heightMeters = heightMeters,
                cameraPositionProvider = cameraPositionProvider
            ).apply(apply)
        }
        val prevTextProps = remember { mutableStateOf<List<Any?>?>(null) }
        SideEffect {
            node.text = text
            node.fontSize = fontSize
            node.textColor = textColor
            node.backgroundColor = backgroundColor
            node.typeface = typeface
            // The setters above already skip unchanged values, so the bitmap is only refreshed on
            // a real edit — but nothing reports that refresh to the render loop.
            val current = listOf<Any?>(text, fontSize, textColor, backgroundColor, typeface)
            if (current != prevTextProps.value) {
                prevTextProps.value = current
                node.requestRender()
            }
        }
        // Every recomposition — see BillboardNode above (#4387).
        SideEffect { node.cameraPositionProvider = cameraPositionProvider }
        // Component-keyed transform push — see SphereNode for rationale (#2653). No `rotation`
        // param here: a label is given a `cameraPositionProvider` to orient it.
        DisposableEffect(node, position.x, position.y, position.z) {
            node.position = position; onDispose {}
        }
        DisposableEffect(node, scale.x, scale.y, scale.z) {
            node.scale = scale; onDispose {}
        }
        NodeLifecycle(node, content)
    }

        // ── VideoNode ─────────────────────────────────────────────────────────────────────────────────

    /**
     * A node that renders video from an Android [android.media.MediaPlayer] onto a flat plane in
     * 3D space.
     *
     * The plane is auto-sized to the video's aspect ratio (longer edge = 1.0 world unit) unless
     * you provide an explicit [size]. When the video dimensions become known via
     * [android.media.MediaPlayer.OnVideoSizeChangedListener] the geometry is updated automatically.
     *
     * ```kotlin
     * SceneView {
     *     when (val video = rememberMediaPlayer("videos/promo.mp4")) {
     *         is MediaPlayerState.Ready -> VideoNode(player = video.player, position = Position(z = -2f))
     *         is MediaPlayerState.Failed -> Unit // video.cause says why
     *         MediaPlayerState.Preparing -> Unit
     *     }
     * }
     * ```
     *
     * [rememberMediaPlayer] prepares the player off the main thread and releases it. A player you
     * build yourself must be prepared before it gets here — with `prepareAsync()`, never the
     * blocking `prepare()` during composition — and released by you.
     *
     * @param player           [android.media.MediaPlayer] whose frames are rendered on this node.
     * @param chromaKeyColor   Optional ARGB chroma-key colour for green-screen compositing.
     * @param size             Fixed plane size in world units. `null` = auto-size from video.
     * @param apply            Additional configuration on the [VideoNodeImpl] instance.
     * @param content          Optional child nodes in a [NodeScope].
     */
    @Composable
    fun VideoNode(
        player: MediaPlayer,
        chromaKeyColor: Int? = null,
        size: Size? = null,
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        scale: Scale = Scale(1f),
        apply: VideoNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val node = remember(materialLoader, player) {
            VideoNodeImpl(
                materialLoader = materialLoader,
                player = player,
                chromaKeyColor = chromaKeyColor,
                size = size
            ).apply(apply)
        }
        // Component-keyed transform push — see SphereNode for rationale (#2653).
        DisposableEffect(node, position.x, position.y, position.z) {
            node.position = position; onDispose {}
        }
        DisposableEffect(node, rotation.x, rotation.y, rotation.z) {
            node.rotation = rotation; onDispose {}
        }
        DisposableEffect(node, scale.x, scale.y, scale.z) {
            node.scale = scale; onDispose {}
        }
        NodeLifecycle(node, content)
    }

    /**
     * Plays the video at [videoPath] on a flat plane, and owns its [MediaPlayer].
     *
     * The video is prepared off the main thread by [rememberMediaPlayer]: the node appears once it
     * is ready, sized to the video's aspect ratio, and nothing is drawn before that. A video that
     * cannot be played — missing file, unsupported codec, broken stream — is reported to [onError]
     * and logged once; the node then stays out of the scene.
     *
     * ```kotlin
     * SceneView {
     *     VideoNode(
     *         videoPath = "videos/promo.mp4",
     *         position = Position(z = -2f),
     *         onError = { cause -> videoError = cause }
     *     )
     * }
     * ```
     *
     * To draw a placeholder while the video is prepared, or something else when it fails, call
     * [rememberMediaPlayer] yourself and branch on its [MediaPlayerState].
     *
     * @param videoPath        Path to the video relative to the `assets` folder
     *                         (`"videos/promo.mp4"`), or a location with a scheme: `https://…`,
     *                         `file://…`, `content://…`, `android.resource://…`.
     * @param autoPlay         Whether the video plays. Applied when the video becomes ready and
     *                         each time the value changes: `true` starts playback, `false` pauses
     *                         it. Default `true`.
     * @param isLooping        Whether the video loops. Applied when it changes. Default `true`.
     * @param chromaKeyColor   Optional ARGB chroma-key colour for green-screen compositing.
     * @param size             Fixed plane size in world units. `null` = auto-size from video.
     * @param position         World-space position.
     * @param rotation         World-space rotation.
     * @param scale            World-space scale.
     * @param onError          Called once when the video cannot be played, with the cause: the
     *                         exception thrown while opening [videoPath], or a
     *                         [MediaPlayerException] carrying the codes the player reported.
     * @param apply            Additional configuration on the [VideoNodeImpl] instance. Runs when
     *                         the node is created, that is once the video is ready.
     * @param content          Optional child nodes in a [NodeScope].
     */
    @ExperimentalSceneViewApi
    @Composable
    fun VideoNode(
        videoPath: String,
        autoPlay: Boolean = true,
        isLooping: Boolean = true,
        chromaKeyColor: Int? = null,
        size: Size? = null,
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        scale: Scale = Scale(1f),
        onError: ((Exception) -> Unit)? = null,
        apply: VideoNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val state = rememberMediaPlayer(
            fileLocation = videoPath,
            isLooping = isLooping,
            autoPlay = autoPlay
        )
        MediaPlayerFailureEffect(state, onError)
        if (state is MediaPlayerState.Ready) {
            VideoNode(
                player = state.player,
                chromaKeyColor = chromaKeyColor,
                size = size,
                position = position,
                rotation = rotation,
                scale = scale,
                apply = apply,
                content = content
            )
        }
    }

    // ── ViewNode ──────────────────────────────────────────────────────────────────────────────────

    /**
     * A node that renders Jetpack Compose UI content onto a flat plane in 3D space.
     *
     * The Compose [viewContent] is rendered to an OpenGL texture and displayed on a plane node,
     * enabling rich UI overlays in the 3D scene (labels, info cards, HUDs, etc.).
     *
     * **Requires a [ViewNodeImpl.WindowManager]** — obtain one with [rememberViewNodeManager]:
     * ```kotlin
     * val windowManager = rememberViewNodeManager()
     * SceneView {
     *     ViewNode(windowManager = windowManager) {
     *         Text("Hello from 3D!")
     *     }
     * }
     * ```
     *
     * **The content is interactive** (#2845): the scene's picking hit is converted to a view pixel
     * and the whole touch stream is dispatched into it, so `Button.onClick`, press states, ripples
     * and inner scrolling work. As on screen, a gesture the content consumes never reaches
     * `onGestureListener` or the camera manipulator — a Material `Surface`/`Card` consumes touches
     * even with nothing clickable inside. Pass `apply = { isTouchForwardingEnabled = false }` for a
     * decorative overlay that must never steal a gesture.
     *
     * Two consequences of [viewContent] living in its own off-screen window:
     * - **It inherits none of the caller's `CompositionLocal`s** — `MaterialTheme`,
     *   `LocalContentColor`, your own locals. A themed card therefore falls back to Material 3
     *   defaults unless the theme is re-applied inside: `ViewNode(windowManager) { MyAppTheme
     *   { Card { … } } }`.
     * - **Its window is `WRAP_CONTENT`**, so the content is measured `AT_MOST(display)` and
     *   `fillMaxWidth()` resolves to the whole display width — a metres-wide quad in the
     *   scene, not a zero-width one. Give the content an explicit size
     *   (`Modifier.width(320.dp)`).
     * - **One `WindowManager` sizes itself to its largest child.** When several `ViewNode`s
     *   share one, every node's quad is re-measured to the biggest content, so a node whose
     *   content grows silently resizes and shifts all the others. Give every node that shares
     *   a manager the same explicit size, or give each its own manager.
     *
     * @param windowManager         The [ViewNodeImpl.WindowManager] to attach the view to.
     * @param unlit                 If `true`, ignores scene lighting (always fully bright).
     * @param invertFrontFaceWinding Inverts face winding — useful for front-facing AR cameras.
     * @param position              World-space position.
     * @param rotation              World-space rotation (Euler angles in degrees). Ignored while
     *                              [cameraPositionProvider] is set, and applied again when it
     *                              goes back to `null`.
     * @param scale                 Uniform or non-uniform scale.
     * @param isVisible             Whether the node renders this frame.
     * @param cameraPositionProvider The camera world position to face, read every frame; `null`
     *                              (default) leaves the orientation to [rotation]. The same
     *                              parameter, with the same meaning, as on [BillboardNode] and
     *                              [TextNode] (#4387): a full look-at — front toward the camera
     *                              position, top toward world `+Y`, so the card yaws and pitches
     *                              and never rolls. Follows recomposition. Typical value:
     *                              `{ cameraNode.worldPosition }`.
     * @param apply                 Additional configuration on the [ViewNodeImpl] instance,
     *                              applied once at construction time. For reactive props,
     *                              prefer the top-level [position]/[rotation]/[scale]/[isVisible]
     *                              parameters above, which propagate changes on recomposition.
     * @param content               Optional 3D child nodes in a [NodeScope].
     * @param viewContent           The Compose UI to render inside the 3D node.
     */
    @Composable
    fun ViewNode(
        windowManager: ViewNodeImpl.WindowManager,
        unlit: Boolean = false,
        invertFrontFaceWinding: Boolean = false,
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        scale: Scale = Scale(1f),
        isVisible: Boolean = true,
        cameraPositionProvider: (() -> Position)? = null,
        apply: ViewNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null,
        viewContent: @Composable () -> Unit
    ) {
        // The node is remembered, so the `viewContent` lambda handed to its constructor is the one
        // from the FIRST composition — and a composable lambda captures the state it reads. A card
        // whose label comes from `if (spinning) "Pause spin" else "Resume spin"` therefore kept
        // saying "Resume spin" while the model span: the hosted view re-drew faithfully, from a
        // closure frozen at construction (#3718). Route it through `rememberUpdatedState` and let
        // the node call through the state, so each draw runs the current lambda. This is the same
        // treatment `SceneView` already gives `onFrame` and the gesture callbacks.
        val currentViewContent = rememberUpdatedState(viewContent)
        val node = remember(engine, windowManager) {
            ViewNodeImpl(
                engine = engine,
                windowManager = windowManager,
                materialLoader = materialLoader,
                unlit = unlit,
                invertFrontFaceWinding = invertFrontFaceWinding,
                cameraPositionProvider = cameraPositionProvider,
                content = { currentViewContent.value() }
            ).apply(apply)
        }
        // Every recomposition — see BillboardNode above (#4387).
        SideEffect { node.cameraPositionProvider = cameraPositionProvider }
        val facesCamera = cameraPositionProvider != null
        // Keyed on scalar components (Float3 is a mutable data class — keying on the wrapper
        // instance can miss in-place mutations of a retained instance; a fresh structurally-equal
        // Position per recomposition keeps the effect idle).
        DisposableEffect(node, position.x, position.y, position.z) {
            node.position = position; onDispose {}
        }
        // While the node faces the camera it owns its orientation, so `rotation` is not pushed —
        // it would be undone at the next camera move, after showing for however long the camera
        // held still. `facesCamera` is a key so that dropping the provider puts `rotation` back.
        DisposableEffect(node, facesCamera, rotation.x, rotation.y, rotation.z) {
            if (!facesCamera) node.rotation = rotation
            onDispose {}
        }
        DisposableEffect(node, scale.x, scale.y, scale.z) {
            node.scale = scale; onDispose {}
        }
        DisposableEffect(node, isVisible) { node.isVisible = isVisible; onDispose {} }
        NodeLifecycle(node, content)
    }

    // ── LineNode ──────────────────────────────────────────────────────────────────────────────────

    /**
     * A node that renders a single line segment between two 3D points.
     *
     * Draws a **one-device-pixel hairline** — mobile backends expose no line width, so this is
     * near-invisible at phone density (#3397). For a visible stroke use [TubeNode] instead.
     *
     * ```kotlin
     * SceneView {
     *     val mat = remember(materialLoader) { materialLoader.createColorInstance(Color.Red) }
     *     LineNode(
     *         start = Position(0f, 0f, 0f),
     *         end   = Position(1f, 0f, 0f),
     *         materialInstance = mat
     *     )
     * }
     * ```
     *
     * @param start            Start point of the line in local space (meters).
     * @param end              End point of the line in local space (meters).
     * @param materialInstance The material instance to apply (color, unlit, etc.).
     * @param position         Local position of the node's origin.
     * @param rotation         Local rotation in Euler angles (degrees).
     * @param scale            Uniform or non-uniform scale.
     * @param apply            Additional configuration on the [LineNodeImpl].
     * @param content          Optional child nodes.
     */
    @Composable
    fun LineNode(
        start: Position = io.github.sceneview.geometries.Line.DEFAULT_START,
        end: Position = io.github.sceneview.geometries.Line.DEFAULT_END,
        materialInstance: MaterialInstance? = null,
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        scale: Scale = Scale(1f),
        apply: LineNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val node = remember(engine) {
            LineNodeImpl(
                engine = engine,
                start = start,
                end = end,
                materialInstance = materialInstance
            ).apply(apply)
        }
        val prevLineGeometry = remember { mutableStateOf(listOf<Any?>(start, end)) }
        val prevLineMaterial = remember { mutableStateOf(materialInstance) }
        SideEffect {
            val current = listOf<Any?>(start, end)
            if (current != prevLineGeometry.value) {
                node.updateGeometry(start = start, end = end)
                prevLineGeometry.value = current
            }
            if (materialInstance != null && materialInstance != prevLineMaterial.value) {
                node.setMaterialInstanceAt(0, materialInstance)
                prevLineMaterial.value = materialInstance
            }
        }
        // Component-keyed transform push — see SphereNode for rationale (#2653).
        DisposableEffect(node, position.x, position.y, position.z) {
            node.position = position; onDispose {}
        }
        DisposableEffect(node, rotation.x, rotation.y, rotation.z) {
            node.rotation = rotation; onDispose {}
        }
        DisposableEffect(node, scale.x, scale.y, scale.z) {
            node.scale = scale; onDispose {}
        }
        NodeLifecycle(node, content)
    }

    // ── PathNode ──────────────────────────────────────────────────────────────────────────────────

    /**
     * A node that renders a polyline through a list of 3D points.
     *
     * Draws **one-device-pixel hairlines** — mobile backends expose no line width, so this is
     * near-invisible at phone density (#3397). For a visible stroke use [TubeNode] instead.
     *
     * ```kotlin
     * SceneView {
     *     val mat = remember(materialLoader) { materialLoader.createColorInstance(Color.Green) }
     *     PathNode(
     *         points = spiralPoints,
     *         closed = false,
     *         materialInstance = mat
     *     )
     * }
     * ```
     *
     * @param points           Ordered list of 3D points forming the polyline (at least 2).
     * @param closed           When `true`, adds a closing segment from the last to the first point.
     * @param materialInstance The material instance to apply.
     * @param position         Local position of the node's origin.
     * @param rotation         Local rotation in Euler angles (degrees).
     * @param scale            Uniform or non-uniform scale.
     * @param apply            Additional configuration on the [PathNodeImpl].
     * @param content          Optional child nodes.
     */
    @Composable
    fun PathNode(
        points: List<Position> = io.github.sceneview.geometries.Path.DEFAULT_POINTS,
        closed: Boolean = false,
        materialInstance: MaterialInstance? = null,
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        scale: Scale = Scale(1f),
        apply: PathNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val node = remember(engine) {
            PathNodeImpl(
                engine = engine,
                points = points,
                closed = closed,
                materialInstance = materialInstance
            ).apply(apply)
        }
        val prevPathGeometry = remember { mutableStateOf(listOf<Any?>(points, closed)) }
        val prevPathMaterial = remember { mutableStateOf(materialInstance) }
        SideEffect {
            val current = listOf<Any?>(points, closed)
            if (current != prevPathGeometry.value) {
                node.updateGeometry(points = points, closed = closed)
                prevPathGeometry.value = current
            }
            if (materialInstance != null && materialInstance != prevPathMaterial.value) {
                node.setMaterialInstanceAt(0, materialInstance)
                prevPathMaterial.value = materialInstance
            }
        }
        // Component-keyed transform push — see SphereNode for rationale (#2653).
        DisposableEffect(node, position.x, position.y, position.z) {
            node.position = position; onDispose {}
        }
        DisposableEffect(node, rotation.x, rotation.y, rotation.z) {
            node.rotation = rotation; onDispose {}
        }
        DisposableEffect(node, scale.x, scale.y, scale.z) {
            node.scale = scale; onDispose {}
        }
        NodeLifecycle(node, content)
    }

    // ── TubeNode ─────────────────────────────────────────────────────────────────────────────────

    /**
     * A polyline drawn as a tube with a **real, visible width**.
     *
     * Prefer this over [LineNode] / [PathNode] for anything a user has to see: those draw
     * `PrimitiveType.LINES`, which every mobile backend rasterises at one device pixel with no
     * width control — a hairline that disappears at phone density (#3397). A tube is ordinary
     * lit geometry, so it has a radius in metres, occludes correctly and anti-aliases.
     *
     * ```kotlin
     * SceneView {
     *     val mat = rememberMaterialInstance(materialLoader, Color(0.16f, 0.44f, 0.96f))
     *     TubeNode(
     *         points = catmullRomSpline(controlPoints, segments = 24),
     *         radius = 0.015f,
     *         closed = true,
     *         materialInstance = mat
     *     )
     * }
     * ```
     *
     * Reserve [capacity] when the path grows: updates within it rewrite the existing buffers.
     * `0`, the default, sizes the buffers to exactly [points] and reallocates when its size
     * changes; any positive value reserves `max(capacity, points.size)` points, kept and doubled
     * when exceeded, never shrunk.
     *
     * @param points           Ordered polyline to sweep along (at least 2 points).
     * @param radius           Cross-section radius in meters.
     * @param radialSegments   Sides of the cross-section (at least 3). 8 reads as round.
     * @param closed           When `true`, joins the last point back to the first seamlessly.
     * @param capStyle         End treatment for an open tube; ignored when [closed].
     * @param radii            Optional radius per point in meters; `null` uses [radius].
     * @param capacity         Points reserved in the buffers: `0` is exactly [points], any
     *                         positive value reserves at least that many (see above).
     * @param materialInstance The material instance to apply.
     * @param position         Local position of the node's origin.
     * @param rotation         Local rotation in Euler angles (degrees).
     * @param scale            Uniform or non-uniform scale.
     * @param apply            Additional configuration on the [TubeNodeImpl].
     * @param content          Optional child nodes.
     */
    @Composable
    fun TubeNode(
        points: List<Position> = Tube.DEFAULT_POINTS,
        radius: Float = Tube.DEFAULT_RADIUS,
        radialSegments: Int = Tube.DEFAULT_RADIAL_SEGMENTS,
        closed: Boolean = Tube.DEFAULT_CLOSED,
        capStyle: Tube.CapStyle = Tube.DEFAULT_CAP_STYLE,
        radii: List<Float>? = null,
        capacity: Int = 0,
        materialInstance: MaterialInstance? = null,
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        scale: Scale = Scale(1f),
        apply: TubeNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val node = remember(engine) {
            TubeNodeImpl(
                engine = engine,
                points = points,
                radius = radius,
                radii = radii,
                radialSegments = radialSegments,
                closed = closed,
                capStyle = capStyle,
                capacity = capacity,
                materialInstance = materialInstance
            ).apply(apply)
        }
        val prevTubeGeometry = remember {
            mutableStateOf(
                listOf<Any?>(points, radius, radii, radialSegments, closed, capStyle, capacity)
            )
        }
        val prevTubeMaterial = remember { mutableStateOf(materialInstance) }
        SideEffect {
            val current =
                listOf<Any?>(points, radius, radii, radialSegments, closed, capStyle, capacity)
            if (current != prevTubeGeometry.value) {
                node.updateGeometry(
                    points = points, radius = radius, radii = radii,
                    radialSegments = radialSegments, closed = closed,
                    capStyle = capStyle, capacity = capacity,
                )
                prevTubeGeometry.value = current
            }
            if (materialInstance != null && materialInstance != prevTubeMaterial.value) {
                node.setMaterialInstanceAt(0, materialInstance)
                prevTubeMaterial.value = materialInstance
            }
        }
        // Component-keyed transform push — see SphereNode for rationale (#2653).
        DisposableEffect(node, position.x, position.y, position.z) {
            node.position = position; onDispose {}
        }
        DisposableEffect(node, rotation.x, rotation.y, rotation.z) {
            node.rotation = rotation; onDispose {}
        }
        DisposableEffect(node, scale.x, scale.y, scale.z) {
            node.scale = scale; onDispose {}
        }
        NodeLifecycle(node, content)
    }

    /**
     * Binary bridge for code compiled against the flat-cap composable. It keeps the JVM signature
     * and the original `caps = true` default, so an old call that omitted `caps` still gets flat
     * caps. Hidden so it does not compete with the `capStyle` overload in source.
     */
    @Composable
    @Deprecated("Use capStyle", level = DeprecationLevel.HIDDEN)
    @Suppress("DEPRECATION")
    fun TubeNode(
        points: List<Position> = Tube.DEFAULT_POINTS,
        radius: Float = Tube.DEFAULT_RADIUS,
        radialSegments: Int = Tube.DEFAULT_RADIAL_SEGMENTS,
        closed: Boolean = Tube.DEFAULT_CLOSED,
        caps: Boolean = Tube.DEFAULT_CAPS,
        materialInstance: MaterialInstance? = null,
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        scale: Scale = Scale(1f),
        apply: TubeNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null,
    ) = TubeNode(
        points, radius, radialSegments, closed, Tube.legacyCapStyle(caps),
        null, 0, materialInstance, position, rotation, scale, apply, content,
    )

    /** Source-compatible flat-cap overload: `true` is flat caps, `false` none. */
    @Composable
    @Deprecated(
        "Use capStyle",
        ReplaceWith("TubeNode(points, radius, radialSegments, closed, if (caps) Tube.CapStyle.Flat else Tube.CapStyle.None, materialInstance = materialInstance, position = position, rotation = rotation, scale = scale, apply = apply, content = content)"),
    )
    @JvmName("TubeNodeWithCaps")
    fun TubeNode(
        points: List<Position> = Tube.DEFAULT_POINTS,
        radius: Float = Tube.DEFAULT_RADIUS,
        radialSegments: Int = Tube.DEFAULT_RADIAL_SEGMENTS,
        closed: Boolean = Tube.DEFAULT_CLOSED,
        caps: Boolean,
        materialInstance: MaterialInstance? = null,
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        scale: Scale = Scale(1f),
        apply: TubeNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null,
    ) = TubeNode(
        points, radius, radialSegments, closed, Tube.legacyCapStyle(caps),
        null, 0, materialInstance, position, rotation, scale, apply, content,
    )

    // ── MeshNode ──────────────────────────────────────────────────────────────────────────────────

    /**
     * A node with custom mesh geometry defined by a [VertexBuffer] and [IndexBuffer].
     *
     * @param primitiveType    How vertices are interpreted (TRIANGLES, LINES, POINTS, etc.).
     * @param vertexBuffer     The GPU vertex buffer.
     * @param indexBuffer      The GPU index buffer.
     * @param boundingBox      Optional bounding box, in local space. Pass one whenever the vertices
     *                         are known. When `null` (default), Filament computes none: culling,
     *                         shadow casting and shadow receiving are all disabled.
     * @param materialInstance Optional material to apply to the mesh.
     * @param apply            Additional configuration on the [MeshNodeImpl].
     * @param content          Optional child nodes.
     */
    @Composable
    fun MeshNode(
        primitiveType: RenderableManager.PrimitiveType,
        vertexBuffer: VertexBuffer,
        indexBuffer: IndexBuffer,
        boundingBox: Box? = null,
        materialInstance: MaterialInstance? = null,
        apply: MeshNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val node = remember(engine, vertexBuffer, indexBuffer) {
            MeshNodeImpl(
                engine = engine,
                primitiveType = primitiveType,
                vertexBuffer = vertexBuffer,
                indexBuffer = indexBuffer,
                boundingBox = boundingBox,
                materialInstance = materialInstance
            ).apply(apply)
        }
        val prevMeshMaterial = remember { mutableStateOf(materialInstance) }
        SideEffect {
            if (materialInstance != null && materialInstance != prevMeshMaterial.value) {
                node.setMaterialInstanceAt(0, materialInstance)
                prevMeshMaterial.value = materialInstance
            }
        }
        NodeLifecycle(node, content)
    }

    // ── SplatNode ─────────────────────────────────────────────────────────────────────────────────

    /**
     * A 3D Gaussian Splatting renderer node — draws a [SplatCloud] as oriented gaussian
     * ellipses (each splat's rotation and per-axis scale projected to the screen) with
     * view-dependent back-to-front compositing (#2646).
     *
     * ```kotlin
     * val cloud = rememberSplatCloud("splats/scan.spz") // .spz or .ply; null while loading
     * SceneView {
     *     cloud?.let { SplatNode(splatCloud = it) }
     * }
     * ```
     *
     * The painter's sort follows the scene's camera on its own, in `SceneView` and `ARSceneView`.
     *
     * @param splatCloud             The gaussians to render (must be non-empty). Changing the
     *                               instance recreates the node.
     * @param cameraPositionProvider Optional per-frame **world** position to sort for instead of
     *                               the scene camera. `null` (the default) uses the scene camera.
     * @param splatCount             Number of splats rendered, coerced to `0..splatCloud.count`.
     *                               Defaults to the full cloud; lower it for LOD / reveal effects.
     * @param shownSplats            Which splats are drawn (`shownSplats[i] == false` hides splat
     *                               `i`), or `null` for all. Pass a new array to change it: the
     *                               node keeps its textures and applies it at its next sort.
     * @param position               World-space position.
     * @param rotation               World-space rotation (Euler angles in degrees).
     * @param scale                  Uniform or non-uniform scale.
     * @param apply                  Additional configuration on the [SplatNodeImpl].
     * @param content                Optional child nodes.
     *
     * @see io.github.sceneview.node.SplatNode
     * @see rememberSplatCloud
     */
    @Composable
    fun SplatNode(
        splatCloud: SplatCloud,
        cameraPositionProvider: (() -> Position)? = null,
        splatCount: Int = splatCloud.count,
        shownSplats: BooleanArray? = null,
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        scale: Scale = Scale(1f),
        apply: SplatNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val node = remember(engine, splatCloud) {
            SplatNodeImpl(
                materialLoader = materialLoader,
                splatCloud = splatCloud,
                cameraPositionProvider = cameraPositionProvider
            ).apply(apply)
        }
        val prevSplatCount = remember { mutableStateOf(splatCount) }
        SideEffect {
            // Cheap var assignments — keep the latest lambda + count without re-keying the node.
            node.cameraPositionProvider = cameraPositionProvider
            node.splatCount = splatCount
            node.shownSplats = shownSplats // a no-op while the same array; re-sorts otherwise
            // Only the count changes what is drawn; the provider is read per frame.
            if (splatCount != prevSplatCount.value) {
                prevSplatCount.value = splatCount
                node.requestRender()
            }
        }
        // Transform props are component-keyed so a bare recomposition never re-applies the
        // declared transform over one a gesture or a frame-loop driver wrote on the runtime
        // node — see SphereNode for the full rationale (#2639, #2653).
        DisposableEffect(node, position.x, position.y, position.z) {
            node.position = position; onDispose {}
        }
        DisposableEffect(node, rotation.x, rotation.y, rotation.z) {
            node.rotation = rotation; onDispose {}
        }
        DisposableEffect(node, scale.x, scale.y, scale.z) {
            node.scale = scale; onDispose {}
        }
        NodeLifecycle(node, content)
    }

    // ── ReflectionProbeNode ───────────────────────────────────────────────────────────────────────

    /**
     * Overrides the scene's indirect light (IBL) with a baked [Environment] for a defined zone.
     *
     * When [radius] is greater than zero, the probe is a **local zone**: the IBL override is only
     * applied while [cameraPosition] is within [radius] metres of [position]. Set [radius] to `0f`
     * (or any non-positive value) for a **global probe** that always overrides the scene IBL.
     *
     * All probes of a scene are resolved together: the active probe with the highest [priority]
     * wins (on a tie, the one added most recently), and with no active probe the scene shows its
     * current environment again. In `ARSceneView`, the fallback is the latest estimated IBL,
     * or the base environment before the first estimate. A probe overrides the entire IBL;
     * environment changes and estimates never override an active probe. Directional-light
     * estimation continues independently (#4939).
     *
     * ```kotlin
     * val scene = rememberScene(engine)
     * val cameraNode = rememberCameraNode(engine)
     * val probeEnv = rememberEnvironment(environmentLoader) {
     *     environmentLoader.createHDREnvironment("environments/office.hdr") ?: createEnvironment(environmentLoader)
     * }
     * var cameraPos by remember { mutableStateOf(Position()) }
     *
     * SceneView(
     *     engine = engine,
     *     scene = scene,
     *     cameraNode = cameraNode,
     *     onFrame = { cameraPos = cameraNode.worldPosition }
     * ) {
     *     // Local probe — active only when the camera is within 3 m of the origin
     *     ReflectionProbeNode(
     *         filamentScene = scene,
     *         environment = probeEnv,
     *         position = Position(x = 0f, y = 1f, z = 0f),
     *         radius = 3f,
     *         cameraPosition = cameraPos
     *     )
     * }
     * ```
     *
     * @param filamentScene  The Filament [com.google.android.filament.Scene] whose indirect light
     *                       is overridden. Obtain via [rememberScene] and pass it to `SceneView`.
     * @param environment    The [Environment] whose [Environment.indirectLight] is applied.
     * @param position       Centre of the reflection zone in world space. Defaults to the origin.
     * @param radius         Sphere radius in metres. `0f` or negative means always-active (global).
     * @param priority       Higher value wins when multiple probes are simultaneously active; on
     *                       a tie, the probe added most recently wins.
     * @param cameraPosition Current camera world-space position, updated each frame.
     */
    @Composable
    fun ReflectionProbeNode(
        filamentScene: FilamentScene,
        environment: Environment,
        position: Position = Position(x = 0f, y = 0f, z = 0f),
        radius: Float = 0f,
        priority: Int = 0,
        cameraPosition: Position = Position(x = 0f, y = 0f, z = 0f)
    ) {
        ReflectionProbeNodeComposable(
            filamentScene = filamentScene,
            environment = environment,
            position = position,
            radius = radius,
            priority = priority,
            cameraPosition = cameraPosition
        )
    }

    // ── ShapeNode ──────────────────────────────────────────────────────────────────────────────────

    /**
     * A node that renders a 2D polygon as a flat, triangulated mesh placed in 3D space. The mesh
     * has no thickness: the outline is not extruded into a solid.
     *
     * Useful for rendering custom shapes like floor plans, map overlays, or UI elements generated
     * from 2D polygon paths.
     *
     * ```kotlin
     * SceneView {
     *     val mat = remember(materialLoader) { materialLoader.createColorInstance(Color.Blue) }
     *     ShapeNode(
     *         polygonPath = listOf(
     *             Position2(-0.5f, -0.5f),
     *             Position2( 0.5f, -0.5f),
     *             Position2( 0.5f,  0.5f),
     *             Position2(-0.5f,  0.5f)
     *         ),
     *         materialInstance = mat,
     *         position = Position(0f, 0f, -2f)
     *     )
     * }
     * ```
     *
     * @param polygonPath      Ordered 2D vertices of the polygon outline (at least 3).
     * @param polygonHoles     Indices into [polygonPath] marking the start of each hole.
     * @param delaunayPoints   Points triangulated on their own (Delaunay, over their convex hull;
     *                         at least 3, or none), in the same plane as the polygon. They do not
     *                         refine the polygon's own triangles.
     * @param normal           Shading normal assigned to every vertex. Default +Z. It does not rotate
     *                         the mesh, which always lies in the local XY plane: use [rotation].
     * @param uvScale          UV texture coordinate scale.
     * @param color            Optional vertex colour.
     * @param materialInstance The material instance to apply.
     * @param position         World-space position.
     * @param rotation         World-space rotation (Euler angles in degrees).
     * @param scale            Uniform or non-uniform scale.
     * @param apply            Additional configuration on the [ShapeNodeImpl].
     * @param content          Optional child nodes.
     */
    @Composable
    fun ShapeNode(
        polygonPath: List<Position2> = listOf(),
        polygonHoles: List<Int> = listOf(),
        delaunayPoints: List<Position2> = listOf(),
        normal: Direction = io.github.sceneview.geometries.Shape.DEFAULT_NORMAL,
        uvScale: UvScale = UvScale(1.0f),
        color: Color? = null,
        materialInstance: MaterialInstance? = null,
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        scale: Scale = Scale(1f),
        apply: ShapeNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val node = remember(engine) {
            ShapeNodeImpl(
                engine = engine,
                polygonPath = polygonPath,
                polygonHoles = polygonHoles,
                delaunayPoints = delaunayPoints,
                normal = normal,
                uvScale = uvScale,
                color = color,
                materialInstance = materialInstance
            ).apply(apply)
        }
        val prevShapeGeometry = remember { mutableStateOf(listOf<Any?>(polygonPath, polygonHoles, delaunayPoints, normal, uvScale, color)) }
        val prevShapeMaterial = remember { mutableStateOf(materialInstance) }
        SideEffect {
            val current = listOf<Any?>(polygonPath, polygonHoles, delaunayPoints, normal, uvScale, color)
            if (current != prevShapeGeometry.value) {
                node.updateGeometry(
                    polygonPath = polygonPath,
                    polygonHoles = polygonHoles,
                    delaunayPoints = delaunayPoints,
                    normal = normal,
                    uvScale = uvScale,
                    color = color
                )
                prevShapeGeometry.value = current
            }
            if (materialInstance != null && materialInstance != prevShapeMaterial.value) {
                node.setMaterialInstanceAt(0, materialInstance)
                prevShapeMaterial.value = materialInstance
            }
        }
        // Component-keyed transform push — see SphereNode for rationale (#2653).
        DisposableEffect(node, position.x, position.y, position.z) {
            node.position = position; onDispose {}
        }
        DisposableEffect(node, rotation.x, rotation.y, rotation.z) {
            node.rotation = rotation; onDispose {}
        }
        DisposableEffect(node, scale.x, scale.y, scale.z) {
            node.scale = scale; onDispose {}
        }
        NodeLifecycle(node, content)
    }

    // ── PhysicsNode ──────────────────────────────────────────────────────────────────────────────────

    /**
     * Attaches a simple rigid-body physics simulation to a node.
     *
     * Applies gravity (-9.8 m/s²), floor collision, and bouncing via Euler integration. The target
     * node must already exist in the scene graph — this composable drives its position each frame.
     *
     * ```kotlin
     * SceneView {
     *     val mat = remember(materialLoader) { materialLoader.createColorInstance(Color.Red) }
     *     var sphereNode by remember { mutableStateOf<io.github.sceneview.node.SphereNode?>(null) }
     *     SphereNode(
     *         radius = 0.15f,
     *         materialInstance = mat,
     *         position = Position(0f, 3f, -2f),
     *         apply = { sphereNode = this }
     *     )
     *     sphereNode?.let { node ->
     *         PhysicsNode(
     *             node = node,
     *             restitution = 0.7f,
     *             linearVelocity = Position(x = 0.5f, y = 2f, z = 0f),
     *             radius = 0.15f
     *         )
     *     }
     * }
     * ```
     *
     * @param node           The [Node] whose position is driven by the simulation. Must be in scene.
     * @param restitution    Bounciness in [0, 1]. 0 = inelastic, 1 = perfectly elastic.
     * @param linearVelocity Initial velocity in m/s (world space).
     * @param floorY         World Y coordinate of the floor plane. Default 0.
     * @param radius         Collision radius in metres (offsets contact point for sphere surface).
     */
    @Composable
    fun PhysicsNode(
        node: NodeImpl,
        restitution: Float = 0.6f,
        linearVelocity: Position = Position(0f, 0f, 0f),
        floorY: Float = 0f,
        radius: Float = 0f
    ) {
        val body = remember(node) {
            PhysicsBody(
                node = node,
                restitution = restitution,
                floorY = floorY,
                radius = radius,
                initialVelocity = linearVelocity
            )
        }
        // `internalOnFrame` + an explicit activity term, rather than the public `onFrame` slot.
        //
        // Two things were wrong with taking the public slot. It is the caller's — attaching physics
        // to a node silently discarded whatever the caller had put there. And `Node.isFrameActive`
        // reads it as a standing request for frames, so a body that had come to rest kept its scene
        // at full cadence forever: the sphere stack in the animation-physics demo held 878 frames
        // per 15 s on a picture identical to the byte (#3718).
        //
        // `PhysicsBody` already knows when it has nothing left to do — `isAsleep`, which `step`
        // checks on entry — so the honest term is simply "not asleep". It is also a *pull* term on
        // purpose: while the body is in flight `node.position = …` pushes a frame per step, but a
        // body that has just been given a velocity needs the first frame before any step can push
        // one, and the settle tail has to be topped up by something that survives the vote.
        DisposableEffect(node) {
            var prevFrameTime: Long? = null
            node.internalOnFrame = { frameTimeNanos ->
                body.step(frameTimeNanos, prevFrameTime)
                prevFrameTime = frameTimeNanos
            }
            val removeActivityProvider = node.addFrameActivityProvider { !body.isAsleep }
            onDispose {
                node.internalOnFrame = null
                removeActivityProvider()
            }
        }
    }

    /**
     * Deprecated overload kept for source compatibility — the `mass` parameter is a no-op.
     *
     * The Euler integration applies only gravity, which is an acceleration and therefore
     * mass-independent. Use the [PhysicsNode] overload without `mass`.
     */
    @Deprecated(
        "The 'mass' parameter is currently a no-op (the Euler integration applies only " +
            "gravity, which is mass-independent). Use the PhysicsNode overload without 'mass'.",
        ReplaceWith("PhysicsNode(node, restitution, linearVelocity, floorY, radius)"),
        DeprecationLevel.WARNING
    )
    @Composable
    fun PhysicsNode(
        node: NodeImpl,
        @Suppress("UNUSED_PARAMETER") mass: Float,
        restitution: Float = 0.6f,
        linearVelocity: Position = Position(0f, 0f, 0f),
        floorY: Float = 0f,
        radius: Float = 0f
    ) = PhysicsNode(
        node = node,
        restitution = restitution,
        linearVelocity = linearVelocity,
        floorY = floorY,
        radius = radius
    )

    // ── Internal lifecycle helper ─────────────────────────────────────────────────────────────────

    /**
     * Internal helper shared by all node composables.
     *
     * Attaches [node] to this scope's container on entry and detaches/destroys it on exit.
     * Also runs any nested [content] inside a [NodeScope] receiver.
     *
     * A composable whose key changed (another model, another anchor) passes a new [node] here. What
     * [content] declares is still declared, so it moves to the new node as it is: only [node] is
     * destroyed. Effects are disposed in the reverse order of their declaration, which takes each
     * child off the old node before that node goes, and run in order, which puts it under the new
     * one once that one is in the scene.
     *
     * **Extension point:** subclasses (e.g. [io.github.sceneview.ar.ARSceneScope]) should call this
     * method from their own node composables to get automatic lifecycle management. The [attach] and
     * [detach] methods can be overridden to customize how nodes are added/removed (see [NodeScope]).
     */
    @Composable
    @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP_PREFIX)
    fun NodeLifecycle(
        node: NodeImpl,
        content: (@Composable NodeScope.() -> Unit)?
    ) {
        DisposableEffect(node) {
            onDispose {
                // Already done by the effect below. Repeated because a renderable still in the
                // scene when its material is destroyed is a native abort; idempotent.
                nodeRemover?.invoke(node)
                node.destroy()
            }
        }
        DisposableEffect(node, container) {
            if (!node.isDestroyed) attach(node)
            onDispose { detach(node) }
        }
        if (content != null) {
            NodeScope(parentNode = node, scope = this).content()
        }
    }
}

/**
 * Resolves the effective node position for the [SceneScope.ModelNode] composable.
 *
 * `ModelNode`'s constructor bakes its `centerOrigin` alignment into the node as a translation
 * (`position -= (center + origin * halfExtent) * scale`, see `centerOriginTranslation`);
 * [centerOriginOffset] is that baked translation, captured once right after construction. The
 * declarative `position` param is then composed **additively** on top of it.
 *
 * This is the fix for a silent no-op: the composable previously assigned `node.position = position`
 * (default `(0,0,0)`) on creation and on every recomposition, which overwrote — and so discarded —
 * any non-zero `centerOrigin`. Passing e.g. `centerOrigin = Position(0,-1,0)` to bottom-align a
 * model therefore did nothing. Composing `position` additively makes `centerOrigin` take effect
 * while still letting callers place the (re-centered) model anywhere. Discovered while fixing the
 * Materials → Occlusion demo (#2304).
 *
 * `internal` rather than private so the JVM unit test can drive the production code directly
 * instead of re-implementing the contract (the `ModelNode` composable itself cannot be exercised
 * under `createComposeRule` — Compose's test dispatcher trips Filament's thread-adoption check,
 * see RenderQualityComposeTest).
 */
internal fun resolveModelNodePosition(centerOriginOffset: Position, position: Position): Position =
    centerOriginOffset + position

// ── NodeScope ─────────────────────────────────────────────────────────────────────────────────────

/**
 * Composable DSL scope for declaring child nodes under a specific parent node.
 *
 * `NodeScope` is the receiver of the optional `content` trailing lambda accepted by every node
 * composable in [SceneScope]. Composables declared inside are attached as children of
 * [parentNode] rather than the scene root, mirroring how nested `Column`/`Box` composables
 * work in standard Compose UI.
 *
 * ```kotlin
 * SceneView {
 *     Node(position = Position(y = 0.5f)) {  // <- this block is a NodeScope
 *         ModelNode(modelInstance = helmet)   // child of the Node above
 *         CubeNode(size = Size(0.05f))        // sibling, also a child of Node
 *     }
 * }
 * ```
 *
 * @param parentNode The node that newly declared composables are attached to as children.
 * @param scope      The parent [SceneScope] providing shared resources (engine, loaders, etc.).
 */
@SceneDsl
class NodeScope internal constructor(
    val parentNode: NodeImpl,
    scope: SceneScope
) : SceneScope(
    engine = scope.engine,
    modelLoader = scope.modelLoader,
    materialLoader = scope.materialLoader,
    environmentLoader = scope.environmentLoader,
    _nodes = scope._nodes,
    // Inherit the parent's synchronous-detach hook so a child node's renderable
    // entity is removed from the Filament scene BEFORE node.destroy() runs.
    // Without this, destroying a child's MaterialInstance while its Renderable
    // is still registered triggers the same SIGABRT class as PR #851/#852.
    // Mirrors the contract enforced by SceneScope (root) and ARSceneScope.
    nodeRemover = scope.nodeRemover
) {
    override val container: Any get() = parentNode

    /**
     * Attaches [node] as a child of [parentNode].
     */
    override fun attach(node: NodeImpl) {
        parentNode.addChildNode(node)
    }

    /**
     * Removes [node] from [parentNode]'s children, then asks the parent scope's
     * [nodeRemover] to detach the renderable entity from the Filament scene
     * synchronously (see super [detach] for the lifecycle contract).
     */
    override fun detach(node: NodeImpl) {
        parentNode.removeChildNode(node)
        // super.detach also calls nodeRemover + removes from _nodes — but
        // child nodes are NOT in _nodes (they're tracked via parentNode.children),
        // so we only invoke nodeRemover directly to avoid a no-op _nodes.remove
        // and keep the per-frame Filament-scene contract honest.
        nodeRemover?.invoke(node)
    }
}
