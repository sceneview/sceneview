// ARSceneScope and NodeScope extend SceneScope. ModelScope specializes NodeScope for both 3D and AR.
// Modules are kept separate intentionally:
// sceneview = lightweight 3D-only (no ARCore dependency), arsceneview = opt-in AR.

package io.github.sceneview

import android.graphics.Bitmap
import android.media.MediaPlayer
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import androidx.annotation.DrawableRes
import androidx.annotation.RestrictTo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.runtime.NonSkippableComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCompositionContext
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import com.google.android.filament.Box
import com.google.android.filament.Engine
import com.google.android.filament.IndexBuffer
import com.google.android.filament.LightManager
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
import com.google.android.filament.Scene as FilamentScene
import com.google.android.filament.VertexBuffer
import dev.romainguy.kotlin.math.Float3
import io.github.sceneview.core.splat.SplatCloud
import io.github.sceneview.environment.Environment
import io.github.sceneview.geometries.Capsule
import io.github.sceneview.geometries.Cone
import io.github.sceneview.geometries.Cube
import io.github.sceneview.geometries.Cylinder
import io.github.sceneview.geometries.Geometry
import io.github.sceneview.geometries.Plane
import io.github.sceneview.geometries.Sphere
import io.github.sceneview.geometries.Torus
import io.github.sceneview.geometries.Tube
import io.github.sceneview.geometries.UvScale
import io.github.sceneview.loaders.EnvironmentLoader
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.material.kMaterialDefaultMetallic
import io.github.sceneview.material.kMaterialDefaultRoughness
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.Position2
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Size
import io.github.sceneview.math.colorOf
import io.github.sceneview.model.ModelInstance
import io.github.sceneview.model.getAnimationIndex
import io.github.sceneview.model.isDestroyed
import io.github.sceneview.node.BillboardNode as BillboardNodeImpl
import io.github.sceneview.node.CameraNode as CameraNodeImpl
import io.github.sceneview.node.CapsuleNode as CapsuleNodeImpl
import io.github.sceneview.node.ConeNode as ConeNodeImpl
import io.github.sceneview.node.ContactShadowContext
import io.github.sceneview.node.ContactShadowFootprint
import io.github.sceneview.node.ContactShadowNode as ContactShadowNodeImpl
import io.github.sceneview.node.CubeNode as CubeNodeImpl
import io.github.sceneview.node.CylinderNode as CylinderNodeImpl
import io.github.sceneview.node.GeometryNode as GeometryNodeImpl
import io.github.sceneview.node.ImageNode as ImageNodeImpl
import io.github.sceneview.node.LABEL_EM
import io.github.sceneview.node.LightNode as LightNodeImpl
import io.github.sceneview.node.LineNode as LineNodeImpl
import io.github.sceneview.node.MeshNode as MeshNodeImpl
import io.github.sceneview.node.ModelNode as ModelNodeImpl
import io.github.sceneview.node.ModelPart
import io.github.sceneview.node.ModelPartHit
import io.github.sceneview.node.Node as NodeImpl
import io.github.sceneview.node.PathNode as PathNodeImpl
import io.github.sceneview.node.PlaneNode as PlaneNodeImpl
import io.github.sceneview.node.PhysicsBody
import io.github.sceneview.node.ReflectionProbeNode as ReflectionProbeNodeComposable
import io.github.sceneview.node.RenderableNode
import io.github.sceneview.node.ShapeNode as ShapeNodeImpl
import io.github.sceneview.node.SphereNode as SphereNodeImpl
import io.github.sceneview.node.SplatNode as SplatNodeImpl
import io.github.sceneview.node.TextNode as TextNodeImpl
import io.github.sceneview.node.TorusNode as TorusNodeImpl
import io.github.sceneview.node.TubeNode as TubeNodeImpl
import io.github.sceneview.node.VideoNode as VideoNodeImpl
import io.github.sceneview.node.ViewNode as ViewNodeImpl
import io.github.sceneview.node.measureLabel
import io.github.sceneview.node.ownedComposeView
import io.github.sceneview.utils.DebugStats
import io.github.sceneview.utils.SceneDebugOverlay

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
 *     ModelNode("models/helmet.glb", scaleToUnits = 0.5f)
 *     // Nested nodes build a scene graph hierarchy
 *     Node(position = Position(y = 1.0f)) {
 *         CubeNode(size = Size(0.1f))
 *         SphereNode(radius = 0.05f)
 *     }
 *     LightNode(type = LightManager.Type.DIRECTIONAL)
 * }
 * ```
 *
 * Pass a Compose color directly to a shape, e.g. `SphereNode(color = Color.Red)`.
 * SceneView owns that material. Color and finish follow state, including changes to alpha.
 * Omit the color or pass `Color.Unspecified` for light gray. Shapes with normals are lit.
 * Read `node.materialInstance` again after crossing between opaque and translucent or changing
 * whether a mesh has normals. SceneView replaces the instance and releases the previous one.
 * Pass `materialInstance` instead for a shared or custom material you own.
 *
 * **Naming convention:** Composable functions in this scope (e.g. `ModelNode`, `CubeNode`) share
 * their names with the underlying imperative node classes they wrap (e.g. `io.github.sceneview.node.ModelNode`).
 * This is intentional — the composable is the primary API surface and internally creates/manages
 * the imperative node instance. Import aliases (`ModelNodeImpl`, `CubeNodeImpl`, etc.) are used
 * internally to disambiguate.
 *
 * @param engine            The Filament [Engine] shared with the parent [Scene].
 * @param modelLoader       [ModelLoader] for loading GLB, glTF, STL, OBJ, PLY and 3MF models.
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

    /**
     * Show frame rate, frame time and content node count over this 3D or AR surface.
     *
     * `SceneView { DebugOverlay() }` and `ARSceneView { DebugOverlay() }` observe presented
     * frames without taking over the app's callbacks. The count includes descendants (also
     * those inside a model), excluding the camera, lights and stage supplied by the view.
     * After 1.2 seconds without a frame the reading says idle and sleeps until the next one.
     *
     * @param modifier Applied to the overlay at the top start of the scene.
     * @param content Optional replacement for the three lines, updated four times a second
     * while rendering. For example, `DebugOverlay { Text("${it.nodeCount} nodes") }`.
     */
    @ExperimentalSceneViewApi
    @Composable
    fun DebugOverlay(
        modifier: Modifier = Modifier,
        content: (@Composable (DebugStats) -> Unit)? = null,
    ) = SceneDebugOverlay(modifier, content)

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
        TransformEffects(node, position, rotation, scale)
        DisposableEffect(node, isVisible) { node.isVisible = isVisible; onDispose {} }
        DisposableEffect(node, isEditable) { node.isEditable = isEditable; onDispose {} }
        NodeLifecycle(node, content)
    }

    // ── ModelNode ─────────────────────────────────────────────────────────────────────────────────

    /**
     * A node that renders a 3D model loaded from a GLB, glTF, STL, OBJ, PLY or 3MF file.
     *
     * If this scene is on screen and its [modelLoader] is still uploading the model's textures,
     * the node and its children join the scene after the upload or 10 seconds without progress.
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
     * A name replaces the previous named clip or the clips started by [autoAnimate].
     * When it becomes `null` the named clip stops without restarting the others.
     *
     * @param modelInstance  The loaded model instance to render.
     * @param autoAnimate    Automatically play all animations in the model when [animationName]
     *                       is `null`. Default `true`. Read once, when the node is created.
     * @param animationName  Name of the glTF animation to play. `null` defers to [autoAnimate].
     *                       Changing this value from Compose state switches animations reactively.
     * @param animationLoop  Whether [animationName] loops. Default `true`. Read when
     *                       [animationName] changes.
     * @param animationSpeed Playback speed for [animationName]. Changes keep the current pose.
     *                       Use `0f` to pause, `1f` to resume or a negative speed to play backward.
     * @param scaleToUnits   Uniformly scales the model to fit within a cube of this size (meters).
     *                       Read once, when the node is created: to resize a model from Compose
     *                       state, change the scale of a parent [Node].
     *                       **Note:** when set, the [scale] parameter is ignored — the model's scale
     *                       is computed from its bounding box. Use `null` to control scale manually.
     * @param centerOrigin   The point of the model's bounding box that becomes the origin of
     *                       the node, in normalized coordinates (`-1..1` per axis, `0` = AABB
     *                       center), read once on creation. The model turns ([rotation], a
     *                       two-finger twist) and is scaled about it, and [position] says where
     *                       it goes, whatever the pivot of the file:
     *                       `centerOrigin = Position(0f, 0f, 0f)` with
     *                       `rotation = Rotation(y = angle)` is a turntable.
     *                       - `null` keeps the model's authored pivot
     *                       - `Position(0,0,0)` centers the bounding box on the node origin
     *                       - `Position(0,-1,0)` = centered horizontally, bottom-aligned (the
     *                         model sits on the node origin)
     * @param position       Local position: where the node's origin is, the point [centerOrigin]
     *                       chose when there is one.
     * @param rotation       Local rotation in Euler angles (degrees).
     * @param scale          Local scale.
     * @param isVisible      Whether to render the node.
     * @param isEditable     Turns on pinch to scale and two-finger twist to rotate. A one-finger
     *                       drag also needs [NodeImpl.isPositionEditable], `false` by default.
     * @param onPartTap      Called with the part of the model that was tapped, such as the seat of a
     *                       chair, and the point touched, in world space:
     *                       `onPartTap = { selected = it.part }`, then
     *                       `selected?.setColor(Color.Red)` and `selected?.reset()`. See [ModelPart].
     * @param apply          Additional imperative configuration applied once on creation.
     * @param content        Child nodes and [ModelScope.Hotspot] annotations in a [ModelScope].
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
        onPartTap: ((hit: ModelPartHit) -> Unit)? = null,
        apply: ModelNodeImpl.() -> Unit = {},
        content: (@Composable ModelScope.() -> Unit)? = null
    ) {
        // A model destroyed under the composition (`ModelLoader.destroyModel`, `clear`, or a
        // `rememberModelInstance` that left first) has nothing left to show, and building or
        // re-keying a node over it would throw: the node leaves the scene instead.
        if (modelInstance.isDestroyed) return
        // `loadedPosition` is where the file's root stands in a freshly built node: the origin for
        // nearly every model. `centerOrigin` does not add to it: it moves the model inside the
        // node, so `position` is simply added on top and a rotation turns about the chosen point.
        val (node, loadedPosition) = remember(engine, modelInstance) {
            val modelNode = ModelNodeImpl(
                modelInstance = modelInstance,
                autoAnimate = autoAnimate && animationName == null,
                scaleToUnits = scaleToUnits,
                centerOrigin = centerOrigin
            )
            val offset = modelNode.position
            modelNode.apply {
                this.rotation = rotation
                // Don't reset the scale here: the constructor already baked `scaleToUnits` into
                // it. `position` is applied in the position DisposableEffect below; if scaleToUnits
                // is null, scale stays at its default (Scale(1f)) and apply() can override either way.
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
            node.position = loadedPosition + position; onDispose {}
        }
        RotationEffect(node, rotation)
        DisposableEffect(node, scale.x, scale.y, scale.z) {
            // Don't clobber scaleToUnits-computed scale on every recomposition.
            if (scaleToUnits == null) {
                node.scale = scale
            }
            onDispose {}
        }
        DisposableEffect(node, isVisible) { node.isVisible = isVisible; onDispose {} }
        DisposableEffect(node, isEditable) { node.isEditable = isEditable; onDispose {} }
        // The parameter takes over from apply when it enters. A tap already in flight belongs
        // to the previous listener. Ordinary updates to the parameter keep its registration.
        if (onPartTap != null) {
            DisposableEffect(node) {
                node.onPartTap = null
                onDispose { node.onPartTap = null }
            }
            SideEffect { node.onPartTap = onPartTap }
        }
        if (animationName != null) {
            val clip = remember(node, animationName) {
                ModelNodeImpl.PlayingAnimation(speed = animationSpeed, loop = animationLoop)
            }
            DisposableEffect(node, animationName) {
                val index = if (node.isModelDestroyed) null else {
                    // The node can have started with every clip playing, before it had a name.
                    node.playingAnimations.entries.removeAll { it.value.startedAutomatically }
                    node.animator.getAnimationIndex(animationName)
                }
                if (index != null) node.playingAnimations[index] = clip
                onDispose { node.stopAnimation(animationName) }
            }
            // A speed change must neither replay a finished clip nor take over an app's replacement.
            DisposableEffect(node, animationName, animationSpeed) {
                clip.speed = animationSpeed
                onDispose {}
            }
        }
        ModelNodeLifecycle(node, content)
    }

    /**
     * Binary-compatibility shim for the pre-`onPartTap` descriptor of [ModelNode]: a library compiled
     * against it keeps linking.
     */
    @Deprecated(
        "Binary-compatibility overload. Use the ModelNode overload that takes `onPartTap`.",
        level = DeprecationLevel.HIDDEN,
    )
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
        scale: Scale = Scale(1f),
        isVisible: Boolean = true,
        isEditable: Boolean = false,
        apply: ModelNodeImpl.() -> Unit = {},
        content: (@Composable ModelScope.() -> Unit)? = null
    ) = ModelNode(
        modelInstance = modelInstance,
        autoAnimate = autoAnimate,
        animationName = animationName,
        animationLoop = animationLoop,
        animationSpeed = animationSpeed,
        scaleToUnits = scaleToUnits,
        centerOrigin = centerOrigin,
        position = position,
        rotation = rotation,
        scale = scale,
        isVisible = isVisible,
        isEditable = isEditable,
        onPartTap = null,
        apply = apply,
        content = content,
    )

    /**
     * Load and show a model from an asset, absolute path, file or content URI, or HTTP(S) URL.
     * `SceneView(stage = SceneStage.Studio) { ModelNode("models/chair.glb") }`
     *
     * Each call owns a separate instance from this scene's loader. The HTTP cache shares the
     * download. No node or [content] appears until the first success. Change [fileLocation] in
     * place to keep the last model while loading and on failure. It keeps its [scaleToUnits],
     * [centerOrigin], animation and [apply] configuration. Changes to [position], [rotation],
     * [scale], [isVisible] and [isEditable] still reach it. If each product has its own
     * [position], the previous model moves to the next product's position while it loads.
     * Its [content] leaves and part taps stop until the replacement succeeds, including
     * [onPartTap] set in [apply]. Leaving releases the model.
     *
     * The same options as the instance overload, including [onPartTap] and [apply].
     * [apply] runs once per node. A new [animationName] starts that clip with [animationLoop].
     * Change [animationSpeed] to pause or reverse it. Set `autoAnimate = false` to start with no clip.
     *
     * In a scene already on screen, the model and its children wait for the model's textures.
     * After 10 seconds without upload progress, the model appears with the textures it has.
     *
     * [onState] reports each request (see [AssetLoadState]). A canceled load has no final
     * callback. Clear a screen's indicator when removing the node. Use [rememberModelLoadState]
     * for texture progress or [rememberModelInstance] to share the instance with the screen.
     *
     * [autoAnimate], [scaleToUnits] and [centerOrigin] apply on creation. By default the model
     * keeps its authored size and pivot. When [scaleToUnits] is set, [scale] is ignored.
     */
    @Composable
    fun ModelNode(
        fileLocation: String,
        autoAnimate: Boolean = true,
        animationName: String? = null,
        animationLoop: Boolean = true,
        animationSpeed: Float = 1f,
        scaleToUnits: Float? = null,
        centerOrigin: Position? = null,
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        scale: Scale = Scale(1f),
        isVisible: Boolean = true,
        isEditable: Boolean = false,
        onPartTap: ((hit: ModelPartHit) -> Unit)? = null,
        apply: ModelNodeImpl.() -> Unit = {},
        onState: ((AssetLoadState) -> Unit)? = null,
        content: (@Composable ModelScope.() -> Unit)? = null,
    ) {
        val settings = ModelSettings(
            autoAnimate, animationName, animationLoop, animationSpeed,
            FileFit(scaleToUnits, centerOrigin?.copy()),
        )
        val (instance, shown, current) = rememberDisplayedAsset(fileLocation, settings, onState) {
            rememberModelForNode(modelLoader, fileLocation, it)
        } ?: return
        ModelNode(
            modelInstance = instance,
            autoAnimate = shown.autoAnimate,
            animationName = shown.animationName,
            animationLoop = shown.animationLoop,
            animationSpeed = shown.animationSpeed,
            scaleToUnits = shown.fit.scaleToUnits,
            centerOrigin = shown.fit.centerOrigin,
            position = position,
            rotation = rotation,
            scale = scale,
            isVisible = isVisible,
            isEditable = isEditable,
            onPartTap = if (current) onPartTap else null,
            apply = { if (current) apply.invoke(this) },
            // A null parameter leaves the listener installed in apply alone. While this file
            // is only a placeholder, remove that listener too, without rerunning apply.
            content = if (current) content else {
                { SideEffect { model.onPartTap = null } }
            },
        )
    }

    // ── LightNode ─────────────────────────────────────────────────────────────────────────────────

    /**
     * A light source node (directional, point, spot, or sun).
     * For a Compose color, use the `color` overload, e.g. `LightNode(color = Color.Red)`.
     *
     * At least one light must be added to the scene to see anything unless using unlit materials.
     *
     * Simplified overload — pass common properties directly without needing `apply` lambdas:
     * ```kotlin
     * LightNode(
     *     type = LightManager.Type.DIRECTIONAL,
     *     intensity = 100_000f,
     *     color = colorOf(1f, 0.95f, 0.9f),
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
        // The builder `apply` runs only at creation: later values are pushed here.
        DisposableEffect(node, intensity) {
            intensity?.let { node.intensity = it }
            onDispose {}
        }
        DisposableEffect(node, direction?.x, direction?.y, direction?.z) {
            direction?.let { node.lightDirection = it }
            onDispose {}
        }
        DisposableEffect(node, color?.r, color?.g, color?.b) {
            color?.let { node.color = it }
            onDispose {}
        }
        PositionEffect(node, position)
        NodeLifecycle(node, content)
    }

    /**
     * A directional light by default, e.g. `LightNode(color = Color.Red)`.
     * Converts [color] to linear RGB. Alpha is ignored and `Color.Unspecified` gives white.
     * A scene draws only its strongest directional light or sun: this one starts from the side of
     * the default main light at five times its intensity, 50,000 lux, and takes its place.
     */
    @Composable
    fun LightNode(
        type: LightManager.Type = LightManager.Type.DIRECTIONAL,
        intensity: Float? = null,
        direction: Direction? = null,
        position: Position = Position(x = 0f),
        color: Color,
        apply: LightManager.Builder.() -> Unit = {},
        nodeApply: LightNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val linear = remember(color) {
            colorOf(color.takeOrElse { Color.White }.convert(ColorSpaces.LinearSrgb))
        }
        // Enough to read as a color over the image-based light, not enough to burn it out.
        val directional = type == LightManager.Type.DIRECTIONAL || type == LightManager.Type.SUN
        LightNode(type, intensity, direction, position, linear, {
            if (directional) {
                intensity(5 * DEFAULT_MAIN_LIGHT_INTENSITY)
                DEFAULT_MAIN_LIGHT_DIRECTION.let { direction(it.x, it.y, it.z) }
            }
            apply()
        }, nodeApply, content)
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
     * For a plain color, use the `color` overload.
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
    @NonSkippableComposable
    fun CubeNode(
        size: Size = Cube.DEFAULT_SIZE,
        center: Position = Cube.DEFAULT_CENTER,
        materialInstance: MaterialInstance?,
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
        OnChangeEffect(size, center) { node.updateGeometry(center = center, size = size) }
        MaterialEffect(node, materialInstance)
        TransformEffects(node, position, rotation, scale)
        NodeLifecycle(node, content)
    }

    /** A lit box in a Compose [color]. The material follows state and is released on exit. */
    @Composable
    @NonSkippableComposable
    fun CubeNode(
        size: Size = Cube.DEFAULT_SIZE,
        center: Position = Cube.DEFAULT_CENTER,
        color: Color = Color.Unspecified,
        metallic: Float = kMaterialDefaultMetallic,
        roughness: Float = kMaterialDefaultRoughness,
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        scale: Scale = Scale(1f),
        apply: CubeNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        ColoredShape(color, metallic, roughness, apply = apply) { material, initialize ->
            CubeNode(size, center, material, position, rotation, scale, initialize, content)
        }
    }

    // ── SphereNode ────────────────────────────────────────────────────────────────────────────────

    /**
     * A sphere geometry node.
     * For a plain color, use the `color` overload.
     *
     * @param radius           Radius of the sphere in meters.
     * @param center           Center of the sphere in local space.
     * @param stacks           Number of horizontal subdivisions. Leave both counts at zero for screen-size detail.
     * @param slices           Number of vertical subdivisions. Leave both counts at zero for screen-size detail.
     * @param materialInstance The material instance to apply.
     * @param position         World-space position.
     * @param rotation         World-space rotation (Euler angles in degrees).
     * @param scale            Uniform or non-uniform scale.
     * @param apply            Additional configuration on the [SphereNodeImpl].
     * @param content          Optional child nodes.
     */
    @Composable
    @NonSkippableComposable
    fun SphereNode(
        radius: Float = Sphere.DEFAULT_RADIUS,
        center: Position = Sphere.DEFAULT_CENTER,
        stacks: Int = 0,
        slices: Int = 0,
        materialInstance: MaterialInstance?,
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        scale: Scale = Scale(1f),
        apply: SphereNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val automatic = stacks == 0 && slices == 0
        val fixedStacks = if (stacks == 0) Sphere.DEFAULT_STACKS else stacks
        val fixedSlices = if (slices == 0) Sphere.DEFAULT_SLICES else slices
        val node = remember(engine) {
            SphereNodeImpl(
                engine = engine,
                radius = radius,
                center = center,
                stacks = if (automatic) 12 else fixedStacks,
                slices = if (automatic) 24 else fixedSlices,
                materialInstance = materialInstance
            ).apply(apply).also { it.adaptiveDetail = automatic }
        }
        OnChangeEffect(radius, center, stacks, slices) {
            val keepDetail = automatic && node.adaptiveDetail
            node.adaptiveDetail = automatic
            node.updateGeometry(
                radius = radius, center = center,
                stacks = if (keepDetail) node.geometry.stacks else if (automatic) 12 else fixedStacks,
                slices = if (keepDetail) node.geometry.slices else if (automatic) 24 else fixedSlices,
            )
        }
        MaterialEffect(node, materialInstance)
        TransformEffects(node, position, rotation, scale)
        NodeLifecycle(node, content)
    }

    /** A lit sphere, e.g. `SphereNode(color = Color.Red, metallic = 1f, roughness = 0.2f)`. */
    @Composable
    @NonSkippableComposable
    fun SphereNode(
        radius: Float = Sphere.DEFAULT_RADIUS,
        center: Position = Sphere.DEFAULT_CENTER,
        stacks: Int = 0,
        slices: Int = 0,
        color: Color = Color.Unspecified,
        metallic: Float = kMaterialDefaultMetallic,
        roughness: Float = kMaterialDefaultRoughness,
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        scale: Scale = Scale(1f),
        apply: SphereNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        ColoredShape(color, metallic, roughness, apply = apply) { material, initialize ->
            SphereNode(
                radius, center, stacks, slices,
                material, position, rotation, scale, initialize, content
            )
        }
    }

    // ── CylinderNode ──────────────────────────────────────────────────────────────────────────────

    /**
     * A cylinder geometry node.
     * For a plain color, use the `color` overload.
     *
     * @param radius           Radius of the cylinder in meters.
     * @param height           Height of the cylinder in meters.
     * @param center           Center of the cylinder in local space.
     * @param sideCount        Fixed side count, or zero to adapt to the projected radius.
     * @param materialInstance The material instance to apply.
     * @param position         World-space position.
     * @param rotation         World-space rotation (Euler angles in degrees).
     * @param scale            Uniform or non-uniform scale.
     * @param apply            Additional configuration on the [CylinderNodeImpl].
     * @param content          Optional child nodes.
     */
    @Composable
    @NonSkippableComposable
    fun CylinderNode(
        radius: Float = Cylinder.DEFAULT_RADIUS,
        height: Float = Cylinder.DEFAULT_HEIGHT,
        center: Position = Cylinder.DEFAULT_CENTER,
        sideCount: Int = 0,
        materialInstance: MaterialInstance?,
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        scale: Scale = Scale(1f),
        apply: CylinderNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val automatic = sideCount == 0
        val node = remember(engine) {
            CylinderNodeImpl(
                engine = engine,
                radius = radius,
                height = height,
                center = center,
                sideCount = if (automatic) 24 else sideCount,
                materialInstance = materialInstance
            ).apply(apply).also { it.adaptiveDetail = automatic }
        }
        OnChangeEffect(radius, height, center, sideCount) {
            val keepDetail = automatic && node.adaptiveDetail
            node.adaptiveDetail = automatic
            node.updateGeometry(
                radius = radius, height = height, center = center,
                sideCount = if (keepDetail) node.geometry.sideCount else if (automatic) 24 else sideCount
            )
        }
        MaterialEffect(node, materialInstance)
        TransformEffects(node, position, rotation, scale)
        NodeLifecycle(node, content)
    }

    /** A lit cylinder in a Compose [color]. The material follows state and is released on exit. */
    @Composable
    @NonSkippableComposable
    fun CylinderNode(
        radius: Float = Cylinder.DEFAULT_RADIUS,
        height: Float = Cylinder.DEFAULT_HEIGHT,
        center: Position = Cylinder.DEFAULT_CENTER,
        sideCount: Int = 0,
        color: Color = Color.Unspecified,
        metallic: Float = kMaterialDefaultMetallic,
        roughness: Float = kMaterialDefaultRoughness,
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        scale: Scale = Scale(1f),
        apply: CylinderNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        ColoredShape(color, metallic, roughness, apply = apply) { material, initialize ->
            CylinderNode(
                radius, height, center, sideCount,
                material, position, rotation, scale, initialize, content
            )
        }
    }

    // ── ConeNode ─────────────────────────────────────────────────────────────────────────────────

    /**
     * A cone geometry node.
     * For a plain color, use the `color` overload.
     *
     * @param radius           Base radius in meters.
     * @param height           Height of the cone in meters.
     * @param center           Center of the cone in local space.
     * @param sideCount        Fixed side count, or zero to adapt to the projected radius.
     * @param materialInstance The material instance to apply.
     * @param position         World-space position.
     * @param rotation         World-space rotation (Euler angles in degrees).
     * @param scale            Uniform or non-uniform scale.
     * @param apply            Additional configuration on the [ConeNodeImpl].
     * @param content          Optional child nodes.
     */
    @Composable
    @NonSkippableComposable
    fun ConeNode(
        radius: Float = Cone.DEFAULT_RADIUS,
        height: Float = Cone.DEFAULT_HEIGHT,
        center: Position = Cone.DEFAULT_CENTER,
        sideCount: Int = 0,
        materialInstance: MaterialInstance?,
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        scale: Scale = Scale(1f),
        apply: ConeNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val automatic = sideCount == 0
        val node = remember(engine) {
            ConeNodeImpl(
                engine = engine,
                radius = radius,
                height = height,
                center = center,
                sideCount = if (automatic) 24 else sideCount,
                materialInstance = materialInstance
            ).apply(apply).also { it.adaptiveDetail = automatic }
        }
        OnChangeEffect(radius, height, center, sideCount) {
            val keepDetail = automatic && node.adaptiveDetail
            node.adaptiveDetail = automatic
            node.updateGeometry(
                radius = radius, height = height, center = center,
                sideCount = if (keepDetail) node.geometry.sideCount else if (automatic) 24 else sideCount
            )
        }
        MaterialEffect(node, materialInstance)
        TransformEffects(node, position, rotation, scale)
        NodeLifecycle(node, content)
    }

    /** A lit cone in a Compose [color]. The material follows state and is released on exit. */
    @Composable
    @NonSkippableComposable
    fun ConeNode(
        radius: Float = Cone.DEFAULT_RADIUS,
        height: Float = Cone.DEFAULT_HEIGHT,
        center: Position = Cone.DEFAULT_CENTER,
        sideCount: Int = 0,
        color: Color = Color.Unspecified,
        metallic: Float = kMaterialDefaultMetallic,
        roughness: Float = kMaterialDefaultRoughness,
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        scale: Scale = Scale(1f),
        apply: ConeNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        ColoredShape(color, metallic, roughness, apply = apply) { material, initialize ->
            ConeNode(
                radius, height, center, sideCount,
                material, position, rotation, scale, initialize, content
            )
        }
    }

    // ── TorusNode ────────────────────────────────────────────────────────────────────────────────

    /**
     * A torus (donut) geometry node.
     * For a plain color, use the `color` overload.
     *
     * @param majorRadius      Distance from centre to tube centre in meters.
     * @param minorRadius      Tube radius in meters.
     * @param center           Center of the torus in local space.
     * @param majorSegments    Segments around the ring. Leave both counts at zero for screen-size detail.
     * @param minorSegments    Segments around the tube cross-section. Leave both counts at zero for screen-size detail.
     * @param materialInstance The material instance to apply.
     * @param position         World-space position.
     * @param rotation         World-space rotation (Euler angles in degrees).
     * @param scale            Uniform or non-uniform scale.
     * @param apply            Additional configuration on the [TorusNodeImpl].
     * @param content          Optional child nodes.
     */
    @Composable
    @NonSkippableComposable
    fun TorusNode(
        majorRadius: Float = Torus.DEFAULT_MAJOR_RADIUS,
        minorRadius: Float = Torus.DEFAULT_MINOR_RADIUS,
        center: Position = Torus.DEFAULT_CENTER,
        majorSegments: Int = 0,
        minorSegments: Int = 0,
        materialInstance: MaterialInstance?,
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        scale: Scale = Scale(1f),
        apply: TorusNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val automatic = majorSegments == 0 && minorSegments == 0
        val fixedMajorSegments = if (majorSegments == 0) Torus.DEFAULT_MAJOR_SEGMENTS else majorSegments
        val fixedMinorSegments = if (minorSegments == 0) Torus.DEFAULT_MINOR_SEGMENTS else minorSegments
        val node = remember(engine) {
            TorusNodeImpl(
                engine = engine,
                majorRadius = majorRadius,
                minorRadius = minorRadius,
                center = center,
                majorSegments = if (automatic) 24 else fixedMajorSegments,
                minorSegments = if (automatic) 12 else fixedMinorSegments,
                materialInstance = materialInstance
            ).apply(apply).also { it.adaptiveDetail = automatic }
        }
        OnChangeEffect(majorRadius, minorRadius, center, majorSegments, minorSegments) {
            val keepDetail = automatic && node.adaptiveDetail
            node.adaptiveDetail = automatic
            node.updateGeometry(
                majorRadius = majorRadius, minorRadius = minorRadius, center = center,
                majorSegments = if (keepDetail) node.geometry.majorSegments else if (automatic) 24 else fixedMajorSegments,
                minorSegments = if (keepDetail) node.geometry.minorSegments else if (automatic) 12 else fixedMinorSegments,
            )
        }
        MaterialEffect(node, materialInstance)
        TransformEffects(node, position, rotation, scale)
        NodeLifecycle(node, content)
    }

    /** A lit torus in a Compose [color]. The material follows state and is released on exit. */
    @Composable
    @NonSkippableComposable
    fun TorusNode(
        majorRadius: Float = Torus.DEFAULT_MAJOR_RADIUS,
        minorRadius: Float = Torus.DEFAULT_MINOR_RADIUS,
        center: Position = Torus.DEFAULT_CENTER,
        majorSegments: Int = 0,
        minorSegments: Int = 0,
        color: Color = Color.Unspecified,
        metallic: Float = kMaterialDefaultMetallic,
        roughness: Float = kMaterialDefaultRoughness,
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        scale: Scale = Scale(1f),
        apply: TorusNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        ColoredShape(color, metallic, roughness, apply = apply) { material, initialize ->
            TorusNode(
                majorRadius, minorRadius, center, majorSegments, minorSegments,
                material, position, rotation, scale, initialize, content
            )
        }
    }

    // ── CapsuleNode ──────────────────────────────────────────────────────────────────────────────

    /**
     * A capsule geometry node (cylinder with hemispherical caps).
     * For a plain color, use the `color` overload.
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
    @NonSkippableComposable
    fun CapsuleNode(
        radius: Float = Capsule.DEFAULT_RADIUS,
        height: Float = Capsule.DEFAULT_HEIGHT,
        center: Position = Capsule.DEFAULT_CENTER,
        capStacks: Int = Capsule.DEFAULT_CAP_STACKS,
        sideSlices: Int = Capsule.DEFAULT_SIDE_SLICES,
        materialInstance: MaterialInstance?,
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
        OnChangeEffect(radius, height, center, capStacks, sideSlices) {
            node.updateGeometry(
                radius = radius, height = height, center = center,
                capStacks = capStacks, sideSlices = sideSlices
            )
        }
        MaterialEffect(node, materialInstance)
        TransformEffects(node, position, rotation, scale)
        NodeLifecycle(node, content)
    }

    /** A lit capsule in a Compose [color]. The material follows state and is released on exit. */
    @Composable
    @NonSkippableComposable
    fun CapsuleNode(
        radius: Float = Capsule.DEFAULT_RADIUS,
        height: Float = Capsule.DEFAULT_HEIGHT,
        center: Position = Capsule.DEFAULT_CENTER,
        capStacks: Int = Capsule.DEFAULT_CAP_STACKS,
        sideSlices: Int = Capsule.DEFAULT_SIDE_SLICES,
        color: Color = Color.Unspecified,
        metallic: Float = kMaterialDefaultMetallic,
        roughness: Float = kMaterialDefaultRoughness,
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        scale: Scale = Scale(1f),
        apply: CapsuleNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        ColoredShape(color, metallic, roughness, apply = apply) { material, initialize ->
            CapsuleNode(
                radius, height, center, capStacks, sideSlices,
                material, position, rotation, scale, initialize, content
            )
        }
    }

    // ── PlaneNode ─────────────────────────────────────────────────────────────────────────────────

    /**
     * A flat quad/plane geometry node.
     * For a plain color, use the `color` overload.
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
    @NonSkippableComposable
    fun PlaneNode(
        size: Size = Plane.DEFAULT_SIZE,
        center: Position = Plane.DEFAULT_CENTER,
        normal: Direction = Plane.DEFAULT_NORMAL,
        uvScale: UvScale = UvScale(1.0f),
        materialInstance: MaterialInstance?,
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
        OnChangeEffect(size, center, normal) { node.updateGeometry(size = size, center = center, normal = normal) }
        MaterialEffect(node, materialInstance)
        TransformEffects(node, position, rotation, scale)
        NodeLifecycle(node, content)
    }

    /** A lit quad in a Compose [color]. The material follows state and is released on exit. */
    @Composable
    @NonSkippableComposable
    fun PlaneNode(
        size: Size = Plane.DEFAULT_SIZE,
        center: Position = Plane.DEFAULT_CENTER,
        normal: Direction = Plane.DEFAULT_NORMAL,
        uvScale: UvScale = UvScale(1.0f),
        color: Color = Color.Unspecified,
        metallic: Float = kMaterialDefaultMetallic,
        roughness: Float = kMaterialDefaultRoughness,
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        scale: Scale = Scale(1f),
        apply: PlaneNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        ColoredShape(color, metallic, roughness, apply = apply) { material, initialize ->
            PlaneNode(
                size, center, normal, uvScale,
                material, position, rotation, scale, initialize, content
            )
        }
    }

    /**
     * A horizontal surface showing only directional shadows, fading at its edges. By default
     * it fits visible shadow casters in this group and follows their lowest point. The ground
     * takes no touch and stays out of camera framing.
     *
     * @param position Fixed local center in meters. Set it to keep a floor under a jumping object.
     * @param size Fixed XZ dimensions in meters. Skips measuring and defaults [position] to the origin.
     * @param shadowIntensity Opacity of full shadow, clamped to 0..1.
     *
     * In AR, use one `ShadowReceiverPlane(plane)` per tracked plane to follow the real floor.
     */
    @Composable
    @ExperimentalSceneViewApi
    fun ShadowGround(
        size: Size? = null,
        position: Position? = null,
        shadowIntensity: Float = 0.6f
    ) {
        val node = remember(engine, materialLoader, size?.x, size?.z) {
            io.github.sceneview.node.ShadowGroundNode(engine, materialLoader, size)
        }
        DisposableEffect(node, position?.x, position?.y, position?.z, shadowIntensity) {
            node.place(position)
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
        SideEffect {
            node.context = context
            node.intensity = intensity
            node.footprint = footprint
        }
        OnChangeEffect(context, intensity, footprint, first = true) { node.requestRender() }
        TransformEffects(node, position, rotation, scale)
        NodeLifecycle(node, content)
    }

    // ── ImageNode ─────────────────────────────────────────────────────────────────────────────────

    /**
     * A flat plane node that renders a [Bitmap] image.
     *
     * Unless you specify [size], the plane keeps the image's aspect ratio with a diagonal of one world unit.
     *
     * @param bitmap           The image to display.
     * @param size             Override size. `null` derives size from the bitmap's aspect ratio.
     * @param center           Center of the image plane in local space.
     * @param normal           Facing direction of the image plane.
     * @param apply            Additional configuration on the [ImageNodeImpl].
     * @param content          Optional child nodes.
     */
    @Composable
    @NonSkippableComposable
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
        // The node was built with this bitmap; one that `apply` set must still give way to a new one.
        OnChangeEffect(bitmap) {
            node.bitmap = bitmap
            node.requestRender()
        }
        OnChangeEffect(size, center, normal) { node.updateImageGeometry(size, center, normal) }
        TransformEffects(node, position, rotation, scale)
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
    @NonSkippableComposable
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
        OnChangeEffect(size, center, normal) { node.updateImageGeometry(size, center, normal) }
        TransformEffects(node, position, rotation, scale)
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
    @NonSkippableComposable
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
        OnChangeEffect(size, center, normal) { node.updateImageGeometry(size, center, normal) }
        TransformEffects(node, position, rotation, scale)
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
        // The node was built with this bitmap; one that `apply` set must still give way to a new one.
        OnChangeEffect(bitmap) {
            node.bitmap = bitmap
            node.requestRender()
        }
        // Every recomposition, like the callbacks `SceneView` takes: the node was built with the
        // provider of the FIRST composition, and before #4387 kept it for good.
        SideEffect { node.cameraPositionProvider = cameraPositionProvider }
        // No `rotation` param: a billboard is given a `cameraPositionProvider` to orient it.
        PositionEffect(node, position)
        ScaleEffect(node, scale)
        NodeLifecycle(node, content)
    }

    // ── TextNode ──────────────────────────────────────────────────────────────────────────────────

    /**
     * Binary-compatibility shim for the fixed panel of 4.87 and earlier: a library compiled against
     * it keeps linking, with the same picture.
     */
    @Deprecated(
        "Binary-compatibility overload. Use TextNode(text, color, height).",
        level = DeprecationLevel.HIDDEN,
    )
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
                materialLoader, text, fontSize, textColor, backgroundColor, typeface,
                widthMeters, heightMeters, cameraPositionProvider
            ).apply(apply)
        }
        SideEffect {
            node.text = text
            node.fontSize = fontSize
            node.textColor = textColor
            node.backgroundColor = backgroundColor
            node.typeface = typeface
            node.cameraPositionProvider = cameraPositionProvider
        }
        OnChangeEffect(text, fontSize, textColor, backgroundColor, typeface, first = true) { node.requestRender() }
        PositionEffect(node, position)
        ScaleEffect(node, scale)
        NodeLifecycle(node, content)
    }

    /**
     * A single line on a rounded background. `TextNode("Hello")` faces the scene camera.
     * For a floor label use `TextNode("Here", rotation = Rotation(x = -90f))`.
     *
     * @param height Height of the whole label in meters, padding included. Width follows the
     *   measured text and [typeface]. [maxWidth] shrinks both dimensions to fit a narrow space.
     * @param color Compose text color. Use `backgroundColor = Color.Transparent` for letters alone.
     * @param rotation Fixed local Euler angles in degrees. Even `Rotation(0f)` fixes the label
     *   to its parent. Omit to face [cameraPositionProvider], the scene camera by default.
     * @param cameraPositionProvider Custom world position to face. Pass null to keep local +Z.
     * @param apply Runs once per texture allocation. Similar widths share a resolution.
     *
     * The label uses a Canvas texture. Movement and resizing do not redraw it. For multiple
     * lines, styled spans or interaction use `ViewNode { Text(…) }`.
     */
    @Composable
    @NonSkippableComposable
    fun TextNode(
        text: String,
        color: Color = Color.White,
        height: Float = 0.1f,
        maxWidth: Float? = null,
        backgroundColor: Color = Color(0xCC000000),
        typeface: android.graphics.Typeface = android.graphics.Typeface.DEFAULT_BOLD,
        position: Position = Position(x = 0f),
        rotation: Rotation? = null,
        scale: Scale = Scale(1f),
        cameraPositionProvider: (() -> Position)? = defaultViewNodeCamera(),
        apply: TextNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val layout = remember(text, typeface) { measureLabel(text, typeface) }
        val size = remember(layout, height, maxWidth) { layout.size(height, maxWidth) }
        val target = if (rotation == null) cameraPositionProvider else null
        val foreground = color.takeOrElse { Color.White }.toArgb()
        val background = backgroundColor.takeOrElse { Color.Transparent }.toArgb()
        val node = remember(engine, materialLoader, layout.bitmapWidth, layout.bitmapHeight) {
            TextNodeImpl(
                materialLoader, text, LABEL_EM, foreground, background, typeface,
                size.x, size.y, target, layout.bitmapWidth, layout.bitmapHeight, layout
            ).apply(apply)
        }
        SideEffect {
            node.updateLabel(layout, text, typeface, foreground, background)
            if (node.size != size) node.updateImageGeometry(size, node.geometry.center, node.geometry.normal)
            node.cameraPositionProvider = target
        }
        PositionEffect(node, position)
        if (target == null) RotationEffect(node, rotation ?: Rotation(0f))
        ScaleEffect(node, scale)
        NodeLifecycle(node, content)
    }

    // ── VideoNode ─────────────────────────────────────────────────────────────────────────────────

    /**
     * A node that renders video from an Android [android.media.MediaPlayer] onto a flat plane in
     * 3D space.
     *
     * Unless you specify [size], the plane keeps the video's aspect ratio with a diagonal of one
     * world unit. When the video dimensions become known via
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
    @NonSkippableComposable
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
        OnChangeEffect(size) { node.updateVideoSize(size) }
        TransformEffects(node, position, rotation, scale)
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
    @NonSkippableComposable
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
     * Renders interactive Compose UI on a plane in [SceneView] or ARSceneView.
     *
     * ```kotlin
     * SceneView {
     *     ViewNode { Button(onClick = onClick) { Text("Use gold") } }
     * }
     * ```
     *
     * Since 4.87 the scene supplies a shared off-screen window on demand. The panel inherits
     * the caller's theme and custom composition locals. It faces the camera, ignores scene
     * lighting and measures 250 dp per meter in [SceneView] at scale 1. In ARSceneView it
     * measures 600 dp per meter at the root and under anchors, so 48 dp spans 8 cm.
     * Content wraps independently. Give expanding layouts a width, e.g. `Modifier.width(160.dp)`,
     * since `fillMaxWidth()` can take the entire display width.
     *
     * The node forwards touches to the UI (#2845). A consumed tap never reaches the scene.
     * A drag orbits the camera unless the UI claims it, for example to scroll a list.
     * For a decorative panel use `apply = { isTouchForwardingEnabled = false }`.
     *
     * A `Popup` or `DropdownMenu` opens a separate Android window outside the panel.
     * A `TextField` cannot open the soft keyboard.
     * `LocalView` belongs to the hidden window. Capture the scene's view outside the panel if needed.
     *
     * @param position Local position in meters, defaulting to the origin except at the AR root,
     *   where the panel appears one meter along the camera's view on its first tracked frame
     *   and stays at that world position. A new AR session places it again.
     *   ARCore never reports a tracked front camera: pass a position there, e.g. `Position(z = -1f)`.
     * @param rotation Fixed local Euler angles in degrees. Omit or pass `null` to face the camera.
     *   An explicit rotation takes precedence over [cameraPositionProvider].
     * @param scale Multiplier of the measured size, uniform or per axis.
     * @param isVisible Whether the node renders this frame.
     * @param unlit Ignore scene lighting. Read once at construction.
     * @param invertFrontFaceWinding Invert face winding for a mirrored view. Read once.
     * @param cameraPositionProvider World position to face when [rotation] is null. Defaults to
     *   the scene camera. For an upright sign, return the camera position at the sign's height.
     * @param apply Additional configuration applied once. Setting `pxPerUnits` here fixes the
     *   number of pixels per meter even when the display density changes.
     * @param content Optional 3D children in a [NodeScope].
     * @param viewContent The Compose UI on the plane.
     */
    @Composable
    fun ViewNode(
        position: Position? = null,
        rotation: Rotation? = null,
        scale: Scale = Scale(1f),
        isVisible: Boolean = true,
        unlit: Boolean = true,
        invertFrontFaceWinding: Boolean = false,
        cameraPositionProvider: () -> Position = defaultViewNodeCamera(),
        apply: ViewNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null,
        viewContent: @Composable () -> Unit
    ) {
        val host = LocalViewNodeHost.current
        val manager = host.window.manager()
        val parent = rememberCompositionContext()
        // Android supplies these locals anew in each window. Keep the caller's overrides live,
        // along with the latest content lambda, even though the node is created only once (#3718).
        val density = LocalDensity.current
        val pixelsPerMeter = host.dpPerMeter * density.density
        val direction = LocalLayoutDirection.current
        val currentViewContent = rememberUpdatedState<@Composable () -> Unit> {
            CompositionLocalProvider(
                LocalDensity provides density,
                LocalLayoutDirection provides direction,
                content = viewContent,
            )
        }
        val target = if (rotation == null) cameraPositionProvider else null
        val node = remember(engine, manager, parent) {
            ViewNodeImpl(
                engine = engine,
                windowManager = manager,
                materialLoader = materialLoader,
                view = ownedComposeView(materialLoader.context, parent) { currentViewContent.value() },
                unlit = unlit,
                invertFrontFaceWinding = invertFrontFaceWinding,
                cameraPositionProvider = target,
            ).apply {
                // With MATCH_PARENT a growing sibling resizes this quad and moves its targets (#2918).
                layout.layoutParams = FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)
                updateDefaultPixelsPerUnit(pixelsPerMeter)
                apply()
            }
        }
        SideEffect { node.updateDefaultPixelsPerUnit(pixelsPerMeter) }
        ViewNodeEffects(node, position, rotation, scale, isVisible, target, content)
    }

    @Composable
    private fun defaultViewNodeCamera(): () -> Position = LocalViewNodeHost.current.cameraPosition

    /**
     * Hosts Compose UI with the pre-4.87 defaults. The separate composition needs its own
     * theme. The panel is lit, measures 250 pixels per meter and stays fixed unless given a
     * [cameraPositionProvider]. While that provider is set it takes precedence over [rotation].
     *
     * @param windowManager The node's own manager. Panels sharing it take the largest panel's
     *   size. Give them equal sizes or separate managers. For automatic sizing and theme
     *   inheritance with your own manager, pass `viewNodeWindowManager` only to the scene.
     */
    @Deprecated(
        "Use ViewNode { … } without windowManager. It inherits the theme, ignores scene lighting, " +
            "measures 250 dp per meter in 3D or 600 in AR, and faces the camera unless you set rotation."
    )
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
        val currentViewContent = rememberUpdatedState(viewContent)
        val node = remember(engine, windowManager) {
            ViewNodeImpl(
                engine = engine,
                windowManager = windowManager,
                materialLoader = materialLoader,
                unlit = unlit,
                invertFrontFaceWinding = invertFrontFaceWinding,
                cameraPositionProvider = cameraPositionProvider,
                content = { currentViewContent.value() },
            ).apply(apply)
        }
        val fixedRotation = if (cameraPositionProvider == null) rotation else null
        ViewNodeEffects(node, position, fixedRotation, scale, isVisible, cameraPositionProvider, content)
    }

    @Composable
    @NonRestartableComposable
    private fun ViewNodeEffects(
        node: ViewNodeImpl,
        position: Position?,
        rotation: Rotation?,
        scale: Scale,
        isVisible: Boolean,
        target: (() -> Position)?,
        content: (@Composable NodeScope.() -> Unit)?,
    ) {
        SideEffect { node.cameraPositionProvider = target }
        val host = if (position == null && this !is NodeScope) LocalViewNodeHost.current else null
        if (host?.trackedSession != null) {
            PlaceRootViewNode(node, host, isVisible)
        } else {
            PositionEffect(node, position ?: Position(x = 0f))
            DisposableEffect(node, isVisible) { node.isVisible = isVisible; onDispose {} }
        }
        if (rotation != null) RotationEffect(node, rotation)
        ScaleEffect(node, scale)
        NodeLifecycle(node, content)
    }

    // ── LineNode ──────────────────────────────────────────────────────────────────────────────────

    /**
     * A node that renders a single line segment between two 3D points.
     * For a plain color, use the `color` overload.
     *
     * Draws a **one-device-pixel hairline** — mobile backends expose no line width, so this is
     * near-invisible at phone density (#3397). For a visible stroke use [TubeNode] instead.
     *
     * ```kotlin
     * SceneView {
     *     LineNode(
     *         start = Position(0f, 0f, 0f),
     *         end   = Position(1f, 0f, 0f),
     *         color = Color.Red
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
        materialInstance: MaterialInstance?,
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
        OnChangeEffect(start, end) { node.updateGeometry(start = start, end = end) }
        MaterialEffect(node, materialInstance)
        TransformEffects(node, position, rotation, scale)
        NodeLifecycle(node, content)
    }

    /** An unlit hairline in a Compose [color]. For a thicker stroke use [TubeNode]. */
    @Composable
    fun LineNode(
        start: Position = io.github.sceneview.geometries.Line.DEFAULT_START,
        end: Position = io.github.sceneview.geometries.Line.DEFAULT_END,
        color: Color = Color.Unspecified,
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        scale: Scale = Scale(1f),
        apply: LineNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        ColoredShape(color, lit = false, apply = apply) { material, initialize ->
            LineNode(start, end, material, position, rotation, scale, initialize, content)
        }
    }

    // ── PathNode ──────────────────────────────────────────────────────────────────────────────────

    /**
     * A node that renders a polyline through a list of 3D points.
     * For a plain color, use the `color` overload.
     *
     * Draws **one-device-pixel hairlines** — mobile backends expose no line width, so this is
     * near-invisible at phone density (#3397). For a visible stroke use [TubeNode] instead.
     *
     * ```kotlin
     * SceneView {
     *     PathNode(
     *         points = spiralPoints,
     *         closed = false,
     *         color = Color.Green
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
        materialInstance: MaterialInstance?,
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
        OnChangeEffect(points, closed) { node.updateGeometry(points = points, closed = closed) }
        MaterialEffect(node, materialInstance)
        TransformEffects(node, position, rotation, scale)
        NodeLifecycle(node, content)
    }

    /** An unlit path in a Compose [color]. For a thicker stroke use [TubeNode]. */
    @Composable
    fun PathNode(
        points: List<Position> = io.github.sceneview.geometries.Path.DEFAULT_POINTS,
        closed: Boolean = false,
        color: Color = Color.Unspecified,
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        scale: Scale = Scale(1f),
        apply: PathNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        ColoredShape(color, lit = false, apply = apply) { material, initialize ->
            PathNode(points, closed, material, position, rotation, scale, initialize, content)
        }
    }

    // ── TubeNode ─────────────────────────────────────────────────────────────────────────────────

    /**
     * A polyline drawn as a tube with a **real, visible width**.
     * For a plain color, use the `color` overload.
     *
     * Prefer this over [LineNode] / [PathNode] for anything a user has to see: those draw
     * `PrimitiveType.LINES`, which every mobile backend rasterises at one device pixel with no
     * width control — a hairline that disappears at phone density (#3397). A tube is ordinary
     * lit geometry, so it has a radius in metres, occludes correctly and anti-aliases.
     *
     * ```kotlin
     * SceneView {
     *     TubeNode(
     *         points = catmullRomSpline(controlPoints, segments = 24),
     *         radius = 0.015f,
     *         closed = true,
     *         color = Color(0.16f, 0.44f, 0.96f)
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
        materialInstance: MaterialInstance?,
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
        OnChangeEffect(points, radius, radii, radialSegments, closed, capStyle, capacity) {
            node.updateGeometry(
                points = points, radius = radius, radii = radii,
                radialSegments = radialSegments, closed = closed,
                capStyle = capStyle, capacity = capacity,
            )
        }
        MaterialEffect(node, materialInstance)
        TransformEffects(node, position, rotation, scale)
        NodeLifecycle(node, content)
    }

    /** A lit tube in a Compose [color]. The material follows state and is released on exit. */
    @Composable
    fun TubeNode(
        points: List<Position> = Tube.DEFAULT_POINTS,
        radius: Float = Tube.DEFAULT_RADIUS,
        radialSegments: Int = Tube.DEFAULT_RADIAL_SEGMENTS,
        closed: Boolean = Tube.DEFAULT_CLOSED,
        capStyle: Tube.CapStyle = Tube.DEFAULT_CAP_STYLE,
        radii: List<Float>? = null,
        capacity: Int = 0,
        color: Color = Color.Unspecified,
        metallic: Float = kMaterialDefaultMetallic,
        roughness: Float = kMaterialDefaultRoughness,
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        scale: Scale = Scale(1f),
        apply: TubeNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        ColoredShape(color, metallic, roughness, apply = apply) { material, initialize ->
            TubeNode(
                points, radius, radialSegments, closed, capStyle, radii, capacity,
                material, position, rotation, scale, initialize, content
            )
        }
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

    // ── GeometryNode ──────────────────────────────────────────────────────────────────────────────

    /**
     * Builds a [Geometry] for [GeometryNode] and updates its vertices and indices together.
     * Pass new lists for edits. Buffers are reused while counts and attributes match.
     * Changing [primitiveType] creates a new geometry. Use three counterclockwise indices
     * per triangle or two per line.
     */
    @Composable
    fun rememberGeometry(
        vertices: List<Geometry.Vertex>,
        indices: List<Int>,
        primitiveType: RenderableManager.PrimitiveType = RenderableManager.PrimitiveType.TRIANGLES
    ): Geometry {
        require(indices.isNotEmpty()) { "Geometry requires at least one index" }
        val geometry = remember(engine, primitiveType) {
            Geometry.Builder(primitiveType).vertices(vertices).indices(indices).build(engine)
        }
        RetainGeometry(geometry)
        OnChangeEffect(vertices, indices) { geometry.update(engine, vertices, listOf(indices)) }
        return geometry
    }

    /**
     * Draws all submeshes of [geometry] with one material, keeping the node and its children
     * when either input changes. [apply] runs once when the node is created. As on [CubeNode],
     * a null material starts with flat gray and keeps the current material on update.
     * For a plain color, use the `color` overload.
     *
     * The last node or [rememberGeometry] holding [geometry] releases its buffers, and the
     * caller owns [materialInstance].
     */
    @Composable
    @NonSkippableComposable
    fun GeometryNode(
        geometry: Geometry,
        materialInstance: MaterialInstance?,
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        scale: Scale = Scale(1f),
        apply: GeometryNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        RetainGeometry(geometry)
        val node = remember(engine) {
            GeometryNodeImpl(engine, geometry, materialInstance).apply(apply)
        }
        SideEffect { if (node.geometry !== geometry) node.replaceGeometry(geometry) }
        MaterialEffect(node, materialInstance)
        TransformEffects(node, position, rotation, scale)
        NodeLifecycle(node, content)
    }

    /**
     * One [color] for all submeshes. Adding or removing normals in [geometry] turns lighting on or
     * off; [metallic] and [roughness] need it on.
     */
    @Composable
    @NonSkippableComposable
    fun GeometryNode(
        geometry: Geometry,
        color: Color = Color.Unspecified,
        metallic: Float = kMaterialDefaultMetallic,
        roughness: Float = kMaterialDefaultRoughness,
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        scale: Scale = Scale(1f),
        apply: GeometryNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        ColoredShape(color, metallic, roughness, geometry = geometry, apply = apply) { material, initialize ->
            GeometryNode(geometry, material, position, rotation, scale, initialize, content)
        }
    }

    // Keep a remembered geometry alive with no nodes, and a node's next geometry alive until
    // its SideEffect binds it. When two nodes trade shapes, either may release its old one first.
    @Composable
    @NonRestartableComposable
    private fun RetainGeometry(geometry: Geometry) {
        remember<Geometry.Consumer>(geometry) {
            object : Geometry.Consumer {
                override fun validate(primitiveCount: Int) = Unit
                override fun rebind() = Unit
            }.also { geometry.attach(it) }
        }.releaseOnExit {
            geometry.detach(it)
            engine.safeDestroyGeometry(geometry)
        }
    }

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
        MaterialEffect(node, materialInstance)
        NodeLifecycle(node, content)
    }

    // ── SplatNode ─────────────────────────────────────────────────────────────────────────────────

    /**
     * A 3D Gaussian Splatting renderer node — draws a [SplatCloud] as oriented gaussian
     * ellipses (each splat's rotation and per-axis scale projected to the screen) with
     * view-dependent back-to-front compositing (#2646).
     *
     * ```kotlin
     * val cloud = rememberSplatCloud("splats/scan.spz") // .spz, .ply or .splat, null while loading
     * SceneView(autoCenterContent = false) { // by default, it centers what it shows
     *     // 30 cm for its longest side, standing on the origin of the scene
     *     cloud?.let {
     *         SplatNode(splatCloud = it, scaleToUnits = 0.3f, centerOrigin = Position(0f, -1f, 0f))
     *     }
     * }
     * ```
     *
     * The painter's sort follows the scene's camera on its own, in `SceneView` and `ARSceneView`.
     *
     * @param splatCloud             The gaussians to render (must be non-empty). Changing the
     *                               instance recreates the node.
     * @param cameraPositionProvider Optional per-frame **world** position to sort for instead of
     *                               the scene camera. `null` (the default) uses the scene camera.
     * @param splatCount             Maximum number of splats to draw, clamped to `0..splatCloud.count`.
     *                               Lower counts merge neighbors into larger splats. The scan softens
     *                               once the background sort finishes. Zero hides it immediately.
     * @param shownSplats            Which splats are drawn (`shownSplats[i] == false` hides splat
     *                               `i`), or `null` for all. Pass a new array to change the selection.
     *                               The next sort merges only the selected splats.
     * @param scaleToUnits           Uniformly scales the scan so that its subject fits within a cube
     *                               of this size (meters), as on [ModelNode]: a scan rarely comes at
     *                               the size you need. The size is the subject's: the outermost 0.5 %
     *                               of the splats at each end of each axis, usually lost far from it,
     *                               are left out, so they may draw outside the cube. Read once, when
     *                               the node is created. When set, [scale] is ignored. `null` (the
     *                               default) leaves the size to [scale].
     * @param centerOrigin           The point of the subject's box that becomes the origin of the
     *                               node, `-1..1` per axis, as on [ModelNode], read once, when the
     *                               node is created. The scan turns ([rotation], a two-finger twist)
     *                               and is scaled about it, and [position] says where it goes.
     *                               - `null` (the default) keeps the capture's own origin
     *                               - `Position(0f, 0f, 0f)` centers the subject
     *                               - `Position(0f, -1f, 0f)` stands it on the node origin
     *
     *                               The axes are those of the file. In a scan stored Y down, shown
     *                               with `rotation = Rotation(x = 180f)`, the bottom is `y = 1f`.
     *
     *                               A scan given [scaleToUnits] or [centerOrigin] is touched, centered
     *                               and fitted by the box of its subject, as a model is by its own.
     *                               Without them the node has no collision shape, and `SceneView`
     *                               leaves it where it is.
     * @param position               Local position: where the node's origin is, the point
     *                               [centerOrigin] chose when there is one.
     * @param rotation               Local rotation (Euler angles in degrees).
     * @param scale                  Uniform or non-uniform scale. Ignored when [scaleToUnits] is set.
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
        scaleToUnits: Float? = null,
        centerOrigin: Position? = null,
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        scale: Scale = Scale(1f),
        apply: SplatNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val (node, isSized) = remember(engine, splatCloud) {
            val splatNode = SplatNodeImpl(
                materialLoader = materialLoader,
                splatCloud = splatCloud,
                cameraPositionProvider = cameraPositionProvider,
                scaleToUnits = scaleToUnits,
                centerOrigin = centerOrigin
            )
            splatNode.apply(apply) to (scaleToUnits != null)
        }
        SideEffect {
            // Cheap var assignments — keep the latest lambda + count without re-keying the node.
            node.cameraPositionProvider = cameraPositionProvider
            node.splatCount = splatCount
            node.shownSplats = shownSplats // a no-op while the same array; re-sorts otherwise
        }
        PositionEffect(node, position)
        RotationEffect(node, rotation)
        DisposableEffect(node, scale.x, scale.y, scale.z) {
            if (!isSized) node.scale = scale // else the node computed its own
            onDispose {}
        }
        NodeLifecycle(node, content)
    }

    /**
     * Binary-compatibility shim for the [SplatNode] without `scaleToUnits` and `centerOrigin`: a
     * library compiled against it keeps linking.
     */
    @Deprecated(
        "Binary-compatibility overload. Use the SplatNode overload that takes `scaleToUnits`.",
        level = DeprecationLevel.HIDDEN,
    )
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
    ) = SplatNode(
        splatCloud = splatCloud,
        cameraPositionProvider = cameraPositionProvider,
        splatCount = splatCount,
        shownSplats = shownSplats,
        scaleToUnits = null,
        centerOrigin = null,
        position = position,
        rotation = rotation,
        scale = scale,
        apply = apply,
        content = content,
    )

    /**
     * Show a Gaussian scan from any location [rememberSplatCloud] accepts. The subject is
     * centered by default so Studio can frame it. The cloud overload keeps the scan's own
     * origin. Pass `centerOrigin = Position(0f)` there to keep this framing, or `null` here
     * to use the file's origin.
     * [scaleToUnits] and [centerOrigin] apply on creation. [scaleToUnits] overrides [scale].
     *
     * While a replacement loads or after it fails, the previous scan keeps its [scaleToUnits]
     * and [centerOrigin] and follows changes to [position], [rotation] and [scale].
     * [onState] and [content] behave as for [ModelNode]. Each scan loads separately. For a
     * shared cloud, a splat limit or a mask, use [rememberSplatCloud] and the cloud overload.
     */
    @Composable
    fun SplatNode(
        fileLocation: String,
        scaleToUnits: Float? = null,
        centerOrigin: Position? = Position(0f),
        position: Position = Position(0f),
        rotation: Rotation = Rotation(0f),
        scale: Scale = Scale(1f),
        onState: ((AssetLoadState) -> Unit)? = null,
        content: (@Composable NodeScope.() -> Unit)? = null,
    ) {
        val fit = FileFit(scaleToUnits, centerOrigin?.copy())
        val (cloud, shown, current) = rememberDisplayedAsset(fileLocation, fit, onState) {
            rememberSplatForNode(fileLocation, it)
        } ?: return
        SplatNode(
            splatCloud = cloud,
            scaleToUnits = shown.scaleToUnits,
            centerOrigin = shown.centerOrigin,
            position = position,
            rotation = rotation,
            scale = scale,
            content = if (current) content else null,
        )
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
     * For a plain color, use the `color` overload.
     *
     * Useful for rendering custom shapes like floor plans, map overlays, or UI elements generated
     * from 2D polygon paths.
     *
     * ```kotlin
     * SceneView {
     *     ShapeNode(
     *         polygonPath = listOf(
     *             Position2(-0.5f, -0.5f),
     *             Position2( 0.5f, -0.5f),
     *             Position2( 0.5f,  0.5f),
     *             Position2(-0.5f,  0.5f)
     *         ),
     *         color = Color.Blue,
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
     * @param vertexColor      Optional vertex data for a custom material. Called `color` before 4.88.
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
        vertexColor: io.github.sceneview.math.Color? = null,
        materialInstance: MaterialInstance?,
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
                color = vertexColor,
                materialInstance = materialInstance
            ).apply(apply)
        }
        OnChangeEffect(polygonPath, polygonHoles, delaunayPoints, normal, uvScale, vertexColor) {
            node.updateGeometry(
                polygonPath = polygonPath,
                polygonHoles = polygonHoles,
                delaunayPoints = delaunayPoints,
                normal = normal,
                uvScale = uvScale,
                color = vertexColor
            )
        }
        MaterialEffect(node, materialInstance)
        TransformEffects(node, position, rotation, scale)
        NodeLifecycle(node, content)
    }

    /** A lit polygon. The Compose [color] sets its material, leaving the vertex data alone. */
    @Composable
    fun ShapeNode(
        polygonPath: List<Position2> = listOf(),
        polygonHoles: List<Int> = listOf(),
        delaunayPoints: List<Position2> = listOf(),
        normal: Direction = io.github.sceneview.geometries.Shape.DEFAULT_NORMAL,
        uvScale: UvScale = UvScale(1.0f),
        color: Color = Color.Unspecified,
        metallic: Float = kMaterialDefaultMetallic,
        roughness: Float = kMaterialDefaultRoughness,
        position: Position = Position(x = 0f),
        rotation: Rotation = Rotation(x = 0f),
        scale: Scale = Scale(1f),
        apply: ShapeNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        ColoredShape(color, metallic, roughness, apply = apply) { material, initialize ->
            ShapeNode(
                polygonPath, polygonHoles, delaunayPoints, normal, uvScale, null,
                material, position, rotation, scale, initialize, content
            )
        }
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
     *     var sphereNode by remember { mutableStateOf<io.github.sceneview.node.SphereNode?>(null) }
     *     SphereNode(
     *         radius = 0.15f,
     *         color = Color.Red,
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

    /** Shared by ModelNode and automatic AR placement, including the model's children. */
    @Composable
    @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP_PREFIX)
    fun ModelNodeLifecycle(
        node: ModelNodeImpl,
        content: (@Composable ModelScope.() -> Unit)?
    ) {
        if (attachWhenReady(node) && content != null) ModelScope(node, this).content()
    }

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
        if (attachWhenReady(node) && content != null) NodeScope(parentNode = node, scope = this).content()
    }

    @Composable
    private fun attachWhenReady(node: NodeImpl): Boolean {
        // Effects dispose in reverse order. Detach from the current manager before destroying
        // the node. Own it even if the composition leaves while its textures are pending.
        node.releaseOnExit { it.destroy() }
        // An instance can come straight from createModelInstance or loadModelInstance. Neither
        // waits for texture uploads. Keep the whole subtree out of a running scene until ready.
        if (node is ModelNodeImpl) {
            val ready = remember(node, modelLoader) {
                if (modelLoader.needsTexturesForDisplay(node.model)) mutableStateOf(false) else null
            }
            if (ready != null && !ready.value) {
                LaunchedEffect(node, modelLoader) {
                    ready.value = modelLoader.awaitTextures(node.model)
                }
                return false
            }
            if (node.isModelDestroyed) return false
        }
        DisposableEffect(node, container, nodeRemover) {
            if (!node.isDestroyed) attach(node)
            onDispose { detach(node) }
        }
        return true
    }
}

// Copy the mutable centerOrigin at the call site. A catalog can reuse it for its next product.
private data class FileFit(
    val scaleToUnits: Float?,
    val centerOrigin: Position?,
)

private data class ModelSettings(
    val autoAnimate: Boolean,
    val animationName: String?,
    val animationLoop: Boolean,
    val animationSpeed: Float,
    val fit: FileFit,
)

// ── Effects shared by the node composables ───────────────────────────────────────────────────────

/**
 * Pushes the declared transform to [node], each part only when it changed: a recomposition for
 * another reason must not undo what a gesture or a frame-loop driver wrote on the node (#2639, #2653).
 *
 * Keyed on the components, and never skipped: `Float3` is mutable, so a vector changed in place is
 * still the same instance.
 */
@Composable
@NonRestartableComposable
private fun TransformEffects(node: NodeImpl, position: Position, rotation: Rotation, scale: Scale) {
    PositionEffect(node, position)
    RotationEffect(node, rotation)
    ScaleEffect(node, scale)
}

@Composable
@NonRestartableComposable
private fun PositionEffect(node: NodeImpl, position: Position) =
    DisposableEffect(node, position.x, position.y, position.z) { node.position = position; onDispose {} }

@Composable
@NonRestartableComposable
private fun RotationEffect(node: NodeImpl, rotation: Rotation) =
    DisposableEffect(node, rotation.x, rotation.y, rotation.z) { node.rotation = rotation; onDispose {} }

@Composable
@NonRestartableComposable
private fun ScaleEffect(node: NodeImpl, scale: Scale) =
    DisposableEffect(node, scale.x, scale.y, scale.z) { node.scale = scale; onDispose {} }

/** Runs [block] after each composition in which [values] differ from the last ones, and after the [first] one. */
@Composable
@NonRestartableComposable
private fun OnChangeEffect(vararg values: Any?, first: Boolean = false, block: () -> Unit) {
    // A caller can edit a size or center in place. Keep the previous coordinates for comparison.
    val current = values.map { if (it is Float3) Float3(it) else it }
    val last = remember { mutableStateOf(if (first) null else current) }
    SideEffect {
        if (current != last.value) {
            block()
            last.value = current
        }
    }
}

/** Gives [node] another material when the caller passes one; `null` keeps the material it has. */
@Composable
@NonRestartableComposable
private fun MaterialEffect(node: RenderableNode, materialInstance: MaterialInstance?) {
    val last = remember(node) { mutableStateOf(materialInstance) }
    SideEffect {
        if (materialInstance != null && materialInstance != last.value) {
            node.setMaterialInstanceAt(0, materialInstance)
            last.value = materialInstance
        }
    }
}

// ── NodeScope ─────────────────────────────────────────────────────────────────────────────────────

/**
 * Composable DSL scope for declaring child nodes under a specific parent node.
 *
 * Node composables in [SceneScope] give their child block a `NodeScope`, specialized to
 * [ModelScope] for a model. Composables declared inside are attached as children of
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
open class NodeScope internal constructor(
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

/**
 * Children of a model, including [Hotspot] annotations in the model's own coordinates.
 * Inside a child such as `Node { }`, the receiver is that child's [NodeScope] again.
 */
@SceneDsl
class ModelScope internal constructor(
    internal val model: ModelNodeImpl,
    scope: SceneScope
) : NodeScope(model, scope) {
    /**
     * A Compose button at [position] on this model. Tap to read [text], tap again to close. The
     * button has a 48 dp target at any zoom. TalkBack gets its text.
     * With [onClick], a tap runs your code instead:
     * `Hotspot(position, "Crown", onClick = { showSheet = true })`. No note opens, so [text] is only
     * for TalkBack. For words that show without a tap, declare [TextNode] at another point: the
     * button covers this one.
     *
     * The note leaves a margin inside `contentPadding` and prefers the side away from the model's
     * center. It keeps its side while it fits. If no side has room for a readable line, the note
     * can cover the button. Tap the note to close it. Long notes scroll and keep your place when
     * the point passes behind the model.
     *
     * ```kotlin
     * ModelNode(modelInstance = watch, scaleToUnits = 1f) {
     *     Hotspot(Position(z = 0.97f), "Crystal")
     * }
     * ```
     *
     * Write the point in the model file's coordinates, before scaling or centering. To find it,
     * hold the model still and print `hit.part.node.getLocalPosition(hit.worldPosition)` in
     * `onPartTap` when `hit.isExact`. For a moving piece, pass its unique glTF node name as
     * [part] and use `hit.part.renderableNode.getLocalPosition(hit.worldPosition)` instead.
     * A named node follows its animation, including a named joint, but not vertex deformations.
     *
     * The model's own triangles hide the point, including glass, and an open note comes back with
     * it. Other models and real-world AR depth do not hide it. When the triangles cannot be read,
     * the button stays in front, and the log says so: as with [ModelNodeImpl.onPartTap], the file
     * must be readable again or loaded with `ModelLoader.keepPartTriangles`, and Draco, meshopt
     * and very large models have none. For a translucent surface use [SurfaceType.TextureSurface]
     * so Compose can draw on top.
     *
     * @param number Printed on the button, and read by TalkBack. A plain dot without it.
     * @param onOpenChange `true` when the note opens, `false` when it closes, whatever closed it:
     *   to pause a turntable while someone reads, for example. Not called with [onClick].
     * @param onClick Runs on a tap, a key press or a TalkBack activation, in place of the note. If
     *   the note of this button is open, it closes. The note of another button stays open.
     */
    @Composable
    fun Hotspot(
        position: Position,
        text: String,
        number: Int? = null,
        part: String? = null,
        onOpenChange: (open: Boolean) -> Unit = {},
        onClick: (() -> Unit)? = null,
    ) {
        ModelHotspot(model, position, text, number, part, onOpenChange, onClick)
    }
}
