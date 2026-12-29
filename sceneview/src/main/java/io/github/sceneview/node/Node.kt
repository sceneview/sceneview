package io.github.sceneview.node

import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.view.GestureDetector
import android.view.GestureDetector.OnContextClickListener
import android.view.GestureDetector.OnDoubleTapListener
import android.view.MotionEvent
import androidx.annotation.RestrictTo
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.Scene
import com.google.android.filament.TransformManager
import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.Float4
import dev.romainguy.kotlin.math.Quaternion
import dev.romainguy.kotlin.math.cross
import dev.romainguy.kotlin.math.dot
import dev.romainguy.kotlin.math.inverse
import dev.romainguy.kotlin.math.lookAt
import dev.romainguy.kotlin.math.lookTowards
import dev.romainguy.kotlin.math.translation
import io.github.sceneview.Entity
import io.github.sceneview.EntityInstance
import io.github.sceneview.FilamentEntity
import io.github.sceneview.FrameActivityTracker
import io.github.sceneview.FrameDispatchEpoch
import io.github.sceneview.SceneRenderInvalidators
import io.github.sceneview.animation.NodeAnimator
import io.github.sceneview.collision.Collider
import io.github.sceneview.collision.CollisionShape
import io.github.sceneview.collision.CollisionSystem
import io.github.sceneview.collision.HitResult
import io.github.sceneview.collision.Matrix
import io.github.sceneview.collision.TransformProvider
import io.github.sceneview.gesture.Inertia
import io.github.sceneview.gesture.MoveGestureDetector
import io.github.sceneview.gesture.RotateGestureDetector
import io.github.sceneview.gesture.ScaleGestureDetector
import io.github.sceneview.managers.getParentOrNull
import io.github.sceneview.managers.getTransform
import io.github.sceneview.managers.getWorldTransform
import io.github.sceneview.managers.setTransform
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Transform
import io.github.sceneview.math.localToWorldQuaternion
import io.github.sceneview.math.quaternion
import io.github.sceneview.math.times
import io.github.sceneview.math.toMatrix
import io.github.sceneview.math.toQuaternion
import io.github.sceneview.math.worldToLocalQuaternion
import io.github.sceneview.NULL_ENTITY
import io.github.sceneview.overridesOnFrameCached
import io.github.sceneview.safeDestroyEntity
import io.github.sceneview.safeDestroyTransformable
import io.github.sceneview.markTransformOrderUnsorted
import io.github.sceneview.transformState
import io.github.sceneview.safeRecycleEntity

/**
 * The world matrix a [Node] caches, its TRS, and the Euler reading of that rotation.
 *
 * Kept out of [Node] so the decomposition can be pinned on the JVM: a [Node] needs a Filament
 * engine, this does not (`NodeRotationConventionTest`, #3745).
 */
internal class WorldDecomposition(
    val transform: Transform,
    val position: Position,
    val quaternion: Quaternion,
    val scale: Scale,
    val rotation: Rotation,
)

/**
 * Decomposes a world matrix the way [Node.worldPosition], [Node.worldQuaternion],
 * [Node.worldScale] and [Node.worldRotation] report it.
 */
internal fun decomposeWorld(world: Transform): WorldDecomposition {
    // `Mat4.quaternion` normalises the basis columns first and uses the orthogonal polar
    // factor only when they reveal shear. The kotlin-math `toQuaternion()` member runs the
    // trace method on the raw basis, which folds any scale — uniform included — into the
    // extracted rotation (#3738, #3744).
    val quaternion = world.quaternion
    return WorldDecomposition(
        transform = world,
        position = world.position,
        quaternion = quaternion,
        scale = world.scale,
        // Euler angles come from the quaternion, like `Node.rotation`: degrees, ZYX, the inverse
        // of `Quaternion.fromEuler`. kotlin-math's `Mat4.rotation` is a different convention (YXZ
        // with the yaw sign negated), so reading it here made a root node with
        // `rotation = Rotation(y = 30f)` report `worldRotation.y == -30f` (#3745).
        rotation = quaternion.toEulerAngles(),
    )
}

/** Use the same signed scale at both ends of a smooth move. A quaternion needs a right-handed basis. */
internal inline fun <T> Transform.decomposeLocal(result: (Position, Quaternion, Scale) -> T): T {
    val lengths = scale
    val orientation = if (dot(cross(right, up), forward) < 0f) {
        lengths.x = -lengths.x
        copy(x = -x).quaternion
    } else quaternion
    return result(position, orientation, lengths)
}

/**
 * One axis of a world-to-local scale conversion: [target] divided by the [length] the axis is
 * stretched by, or [fallback] when that length is zero (or not finite) and no quotient exists.
 */
private fun divideScaleAxis(target: Float, length: Float, fallback: Float): Float =
    if (length == 0f || !length.isFinite()) fallback else target / length

/** [divideScaleAxis] on each axis. */
private fun divideScale(target: Scale, lengths: Scale, fallback: Scale) = Scale(
    divideScaleAxis(target.x, lengths.x, fallback.x),
    divideScaleAxis(target.y, lengths.y, fallback.y),
    divideScaleAxis(target.z, lengths.z, fallback.z),
)

/**
 * A Node represents a transformation within the scene graph's hierarchy.
 *
 * It can contain a renderable for the rendering engine to render.
 *
 * Each node can have an arbitrary number of child nodes and one parent. The parent may be
 * another node, or the scene.
 *
 * Gesture handling is delegated to [gestureDelegate] and smooth animation to
 * [animationDelegate]. The node itself retains transform management, parent/child
 * relationships, collision, visibility and scene lifecycle.
 *
 * ------- +y ----- -z
 *
 * ---------|----/----
 *
 * ---------|--/------
 *
 * -x - - - 0 - - - +x
 *
 * ------/--|---------
 *
 * ----/----|---------
 *
 * +z ---- -y --------
 */
open class Node protected constructor(
    val engine: Engine,
    /**
     * The Filament entity this node drives — already resolved, never the [NULL_ENTITY]
     * sentinel.
     *
     * Declared on the **primary** constructor on purpose: Kotlin resolves a bare `entity` in
     * an `init` block or a property initializer to the constructor *parameter*, so a
     * same-named property declared in the body would silently shadow it and every initializer
     * below would read the sentinel instead of the real id (it did: `transformManager.create`
     * ran on entity 0, and the #2762 canary caught it).
     */
    @FilamentEntity val entity: Entity,
    /**
     * Whether [destroy] returns [entity]'s id to the [EntityManager].
     *
     * `true` only when this node allocated the entity itself. An entity handed in by the
     * caller is **borrowed**: [ModelNode] wraps `modelInstance.root` and its children wrap
     * `gltfio` node entities, all owned by the `AssetLoader`, which destroys them with the
     * asset. Recycling those ids here would let Filament reissue them while the asset is
     * still alive — a use-after-free that surfaces as one node silently driving another's
     * transform.
     *
     * Mirrors the ownership flags this codebase already uses for the same reason
     * (`RenderableNode.destroyMaterialsOnDispose`, `MeshNode.destroyBuffersOnDispose`).
     * Subclasses that allocate an entity through some other route can pass `true` here.
     */
    private val ownsEntity: Boolean,
) : GestureDetector.OnGestureListener,
    OnDoubleTapListener,
    OnContextClickListener,
    MoveGestureDetector.OnMoveListener,
    RotateGestureDetector.OnRotateListener,
    ScaleGestureDetector.OnScaleListener,
    TransformProvider {

    /**
     * @param entity the Filament entity to drive. Leave it out (the default) to have the node
     * allocate — and, on [destroy], recycle — its own entity. Pass one to **borrow** an entity
     * someone else owns: the node then drives its components but never returns the id to the
     * [EntityManager] (#2859).
     */
    constructor(engine: Engine, @FilamentEntity entity: Entity = NULL_ENTITY) : this(
        engine = engine,
        entity = if (entity == NULL_ENTITY) EntityManager.get().create() else entity,
        ownsEntity = entity == NULL_ENTITY,
    )

    /**
     * The Filament scene this node's entities are currently registered in, or `null`.
     *
     * Tracked by [io.github.sceneview.SceneNodeManager] so [destroy] can un-register the
     * entities before recycling their ids. The composable path already detaches before
     * destroying (`SceneScope.detach` → `node.destroy()`), but an imperative caller may not:
     * an id left in a `Scene` and then reissued would make the next renderable built on it
     * appear in that scene without ever having been added to it.
     */
    internal var attachedScene: Scene? = null

    // ---- Delegates ----

    /** Handles all gesture detection and callback logic. */
    val gestureDelegate = NodeGestureDelegate(this)

    /** Handles smooth transform interpolation. */
    val animationDelegate = NodeAnimationDelegate(this)

    // ---- Identity & flags ----

    var isHittable: Boolean = true

    /** Define your own custom name. */
    open var name: String? = null

    /**
     * The node can be selected when a touch event happened.
     *
     * If a not touchable child [Node] is touched, we check the parent hierarchy to find the
     * closest touchable parent. In this case, the first selectable parent will be the one to have
     * its [isTouchable] value to `true`.
     */
    open var isTouchable: Boolean = true

    /** Master switch of the editing gestures. Alone, it turns on the twist and the pinch. */
    open var isEditable: Boolean = false

    /**
     * Whether a one-finger drag moves the node. Default `false`; also needs [isEditable].
     *
     * The drag slides the node over the collision shape of its [parent] and puts the node's origin
     * under the finger: give the node a parent with a surface, such as a [PlaneNode]. Without one
     * (at the root of the scene), the node takes the drag and does not move. In AR, leave this
     * `false` on a model and set [isEditable] on its `AnchorNode`, which follows the planes.
     */
    open var isPositionEditable: Boolean = false
        get() = isEditable && field
    open var isRotationEditable: Boolean = true
        get() = isEditable && field
    open var isScaleEditable: Boolean = true
        get() = isEditable && field

    var editableScaleRange = 0.1f..10.0f

    /**
     * How far a pinch resizes the node for the way the fingers went. `1` (default): the node keeps
     * its size between the fingers, twice as large when they are twice as far apart. `0.5`: 1.4 times
     * as large, `2`: four times (the ratio of the fingers to this power). `0`: not at all.
     */
    var scaleGestureSensitivity: Float = 1f

    /**
     * How a drag, twist or pinch editing this node coasts once the finger lifts.
     *
     * [Inertia.Default] (the default): a flick keeps the node sliding, turning or growing at the
     * finger's speed and slows down to a stop — a drag keeps following the surface under its
     * coasting point, so an AR object stays on its plane and stops where the plane ends.
     * [Inertia.None]: the node stops dead on release. A new touch always stops a coast.
     *
     * The node's `onMoveEnd` / `onRotateEnd` / `onScaleEnd` (and the editing listeners'
     * `onEditingEnd`) fire when the coast is over, i.e. once the node is at rest — an AR anchor is
     * re-created where the node stopped, not where the finger lifted.
     *
     * Read on the node that owns the edit (the first editable one up the parent chain).
     *
     * ```kotlin
     * ModelNode(modelInstance, isEditable = true, apply = { editingInertia = Inertia.None })
     * ```
     */
    var editingInertia: Inertia = Inertia.Default

    /**
     * The visible state of this node.
     *
     * Note that a Node may be visible but still not rendered if its parent is not visible or if it
     * isn't part of the scene.
     */
    open var isVisible = true
        get() = field && parent?.isVisible != false
        set(value) {
            if (field != value) {
                field = value
                updateVisibility()
            }
        }

    // ---- Smooth animation aliases (delegated) ----

    var isSmoothTransformEnabled
        get() = animationDelegate.isSmoothTransformEnabled
        set(value) { animationDelegate.isSmoothTransformEnabled = value }

    /**
     * The smooth position, rotation and scale speed.
     *
     * This value is used by [smoothTransform]
     */
    var smoothTransformSpeed
        get() = animationDelegate.smoothTransformSpeed
        set(value) { animationDelegate.smoothTransformSpeed = value }

    var smoothTransform: Transform?
        get() = animationDelegate.smoothTransform
        set(value) { animationDelegate.smoothTransform = value }

    // ---- Transform ----

    // Pristine backing fields for the local TRS components (#2187).
    //
    // The previous design read `position`, `quaternion`, and `scale` from the Filament
    // TransformManager 4×4 matrix on every individual-property getter call. Each getter
    // decomposed the matrix (scale = column vector lengths, quaternion = polar decomposition).
    // When a caller updated a single axis at 60–120 Hz, the setter re-read the other two
    // components from the matrix to compose a new Transform — feeding float imprecision back in
    // on every tick. After ~10 000 frames the scale drifted by ~1e-4 per axis and the mesh
    // visibly warped.
    //
    // Keep component writes pristine (#2335). Only a new matrix can replace all three values.
    // A new transform starts at identity. For an existing entity or an external write,
    // wait for the first local read or partial write before asking Filament for the pose.
    private var _position: Position = Position()
    private var _quaternion: Quaternion = Quaternion()
    private var _scale: Scale = Scale(1.0f)
    private var localTransformDirty = false

    // Local-space transform cache (#2405). Keep the last matrix across invalidations so that
    // an animation of a sibling cannot cause drift here. The local matrix is read once per frame per
    // animated node (`NodeAnimationDelegate.onFrame` reads `node.transform`), plus every
    // collision/query read — and each read otherwise paid a `TransformManager.getTransform()`
    // JNI round-trip (which itself allocates a `FloatArray(16)` + a `Mat4`).
    //
    // This node's own writers (the `transform` setter and `applyCachedTransform()`) POPULATE this
    // cache with a copy of the exact matrix they push, so even mid-animation (write then read each
    // frame) the read is served without JNI. Filament round-trips the matrix unchanged, so the
    // cached value is byte-identical to a `getTransform()` read. A reparent does NOT change the
    // local (parent-relative) matrix, so it deliberately leaves this cache valid; only a LOCAL
    // transform write refreshes it.
    //
    // They are NOT the only writers of the entity's Filament matrix: glTF animation
    // (`Animator.applyAnimation`), the camera helpers (`Camera.lookAt` / `Camera.setModelMatrix`)
    // and any third-party `TransformManager.setTransform()` on [entity] move it behind this Node's
    // back. Every such writer must call [invalidateTransformCache] — see it for why.
    private var _transform: Transform? = null

    /** Lets StageGround track edits without reading every glTF part back from Filament. */
    internal var localTransformRevision = 0
        private set

    // World-space TRS cache (#2264, completes the #2187 fix for world-space getters).
    //
    // `null` whenever the cache is dirty (initially, after a
    // local transform write, or after `onWorldTransformChanged()` propagates from a
    // moving ancestor). On the next world-space read we re-fetch the matrix from
    // Filament once and decompose its TRS — so
    // subsequent reads of `worldPosition / worldQuaternion / worldScale / worldRotation`
    // never re-decompose the matrix or JNI back into TransformManager.
    private var _world: WorldDecomposition? = null
    private val world: WorldDecomposition get() = _world ?: refreshWorldCache()

    /**
     * Marks this node's local matrix and its components stale.
     *
     * The cached matrix serves [transform] reads (#2405) and filters redundant writes (#3718).
     * Both assume it still describes what Filament holds for [entity]. These writers bypass
     * the node and must invalidate its cache.
     *
     * - glTF animation — `Animator.applyAnimation()` writes every animated sub-node of a
     *   [ModelNode] straight into the `TransformManager`;
     * - the camera helpers — `Camera.lookAt()` and `Camera.setModelMatrix()` write the camera
     *   entity's transform ([CameraNode]);
     * - any application code calling `TransformManager.setTransform()` on [entity] itself.
     *
     * Call this right after such a write. The next local read or component edit picks up the
     * current pose. For a change in world space, call [onWorldTransformChanged] as well.
     * Call it on the main thread, as anything that touches a node.
     */
    fun invalidateTransformCache() {
        localTransformDirty = true
        localTransformRevision++
    }

    private fun ensureLocalTransform() {
        if (!localTransformDirty) return
        val local = readLocalTransform()
        // ModelNode invalidates every part, including those the clip never moved.
        if (local != _transform) cacheLocalTransform(local)
        localTransformDirty = false
    }

    private fun readLocalTransform() = withoutOriginShift(transformManager.getTransform(transformInstance))

    private fun cacheLocalTransform(local: Transform) {
        _transform = local
        local.decomposeLocal { position, quaternion, scale ->
            _position = position
            _quaternion = quaternion
            _scale = scale
        }
    }

    private fun refreshWorldCache(): WorldDecomposition =
        decomposeWorld(transformManager.getWorldTransform(transformInstance)).also { _world = it }

    /**
     * Where the content of this node is moved inside it, in the content's own units, or `null`
     * when it is not: `ModelNode.centerOrigin` sets it, so that a point of the model is the origin
     * of the node.
     *
     * [position], [quaternion], [scale] and [transform] are the node's: they place and turn that
     * origin. The matrix given to Filament is [transform] followed by this move, so
     * [worldTransform] still takes the coordinates of the content, and of child nodes, to the
     * world. With no move the two are the same, and nothing here costs more than a check.
     */
    internal var originShift: Float3? = null
        private set

    /** Sets [originShift] and moves the content accordingly: the node itself stays as it is. */
    internal fun shiftOrigin(shift: Float3?) {
        if (shift == originShift) return
        val own = transform // read with the move it was written with
        originShift = shift
        // Keep the original components, including which scale axis the app mirrored.
        transformManager.setTransform(transformInstance, withOriginShift(own))
        onTransformChanged()
    }

    /** What Filament has for this node: [transform], then [originShift]. */
    internal val contentTransform: Transform get() = withOriginShift(transform)

    private fun withOriginShift(own: Transform): Transform =
        originShift?.let { own * translation(it) } ?: own

    private fun withoutOriginShift(content: Transform): Transform =
        originShift?.let { content * translation(-it) } ?: content

    /**
     * Pushes the pristine [_position] / [_quaternion] / [_scale] caches to Filament without
     * re-decomposing them.
     *
     * A per-frame component setter ([position] / [quaternion] / [scale] / [rotation]) must NOT
     * route through the [transform] setter: that setter re-decomposes the composed matrix back into
     * TRS, and the column-length / polar decomposition drifts off the pristine values a little every
     * frame (local scale 1.0 → 1.000354 over 10 000 frames). The #2187/#2217 fix corrected the
     * getters, but the setter path still round-tripped through decomposition — this completes the
     * fix (#2335) by composing the matrix from the caches and pushing it straight to Filament, never
     * reading it back.
     */
    private fun applyCachedTransform(positionOnly: Boolean = false) {
        // A translation can keep the exact basis, even when it contains shear.
        val previous = _transform
        val composed = if (positionOnly && previous != null) {
            Transform(previous).apply { position = _position }
        } else Transform(_position, _quaternion, _scale)
        // Only write what changed (#3718). A per-frame producer keeps writing once its motion has
        // settled: a physics step re-pushes the resting position of every body, an animation
        // sampler re-pushes the last keyframe. The matrix is then byte-identical to the one
        // Filament already holds, so both the JNI write and the notification below are no-ops —
        // except that the notification calls `requestRender()`, which alone held a settled scene
        // at full cadence for as long as the stepper ran.
        //
        // The setter called ensureLocalTransform() before editing, so this comparison is current.
        if (previous == composed) return
        transformManager.setTransform(transformInstance, withOriginShift(composed))
        // Populate the local-matrix cache with the exact matrix just pushed to Filament, so a
        // subsequent `transform` read is served without a `getTransform()` JNI round-trip (#2405).
        _transform = composed
        localTransformRevision++
        onTransformChanged()
    }

    /**
     * Position in the parent's coordinate system. A new node starts at the parent's origin.
     * A node wrapping an existing entity starts at that entity's local position.
     *
     * **Horizontal (X):**
     * - left: x < 0.0f
     * - center horizontal: x = 0.0f
     * - right: x > 0.0f
     *
     * **Vertical (Y):**
     * - top: y > 0.0f
     * - center vertical : y = 0.0f
     * - bottom: y < 0.0f
     *
     * **Depth (Z):**
     * - forward: z < 0.0f
     * - origin/camera position: z = 0.0f
     * - backward: z > 0.0f
     *
     * ------- +y ----- -z
     *
     * ---------|----/----
     *
     * ---------|--/------
     *
     * -x - - - 0 - - - +x
     *
     * ------/--|---------
     *
     * ----/----|---------
     *
     * +z ---- -y --------
     *
     * @see transform
     */
    open var position: Position
        get() {
            ensureLocalTransform()
            return _position
        }
        set(value) {
            ensureLocalTransform()
            _position = value
            applyCachedTransform(positionOnly = true)
        }

    /**
     * World-space position.
     *
     * The world position of this component (i.e. relative to the scene root).
     * This is the composition of this component's local position with its parent's world position.
     *
     * @see worldTransform
     */
    open var worldPosition: Position
        get() = originShift?.let { (world.transform * Float4(-it, 1f)).xyz } ?: world.position
        set(value) {
            position = parent?.getLocalPosition(value) ?: value
        }

    /**
     * Quaternion rotation.
     *
     * @see transform
     */
    open var quaternion: Quaternion
        get() {
            ensureLocalTransform()
            return _quaternion
        }
        set(value) {
            ensureLocalTransform()
            _quaternion = value
            applyCachedTransform()
        }

    /**
     * The world-space quaternion.
     *
     * The world quaternion of this component (i.e. relative to the scene root).
     * This is the composition of this component's local quaternion with its parent's world
     * quaternion.
     *
     * The value is decomposed out of the Filament world matrix, so a scale anywhere up the
     * hierarchy affects what can be recovered:
     *
     *  - **Uniform scale, or a non-uniform scale on this node itself** — exact. (Before #3738
     *    it was not: the extraction folded the scale into the rotation, so a node under a
     *    parent scaled 2 reported a 106° rotation where 90° was set.)
     *  - **Non-uniform scale on an *ancestor*, with a rotation below it** — the world basis is
     *    sheared. Its polar decomposition recovers the exact composed rotation for one
     *    non-uniformly scaled ancestor. With nested non-uniform scales it returns the closest
     *    orthonormal frame, which is not necessarily the composition of the nodes' quaternions.
     *  - **Negative scale (mirror)** — an *odd* number of negative axes leaves a left-handed
     *    basis, which is not a rotation at all: the value is finite and unit but otherwise
     *    meaningless. An *even* number is a real rotation and comes back exact. Nothing can tell
     *    the two apart from [worldScale], which reports column lengths (`-2` reads back as `2`).
     *  - **Zero scale on an axis** — the collapsed axis is rebuilt from the other two rather
     *    than returning NaN; with two or more axes collapsed the identity is returned.
     *
     * @see worldTransform
     */
    open var worldQuaternion: Quaternion
        get() = world.quaternion
        set(value) {
            quaternion = parent?.getLocalQuaternion(value) ?: value
        }

    /**
     * Orientation in Euler Angles Degrees per axis from `0.0f` to `360.0f`.
     *
     * The three-component rotation vector specifies the direction of the rotation axis in degrees.
     * Rotation is applied relative to the component's origin property.
     *
     * Default is `Rotation(x = 0.0f, y = 0.0f, z = 0.0f)`, specifying no rotation.
     *
     * Note that modifying the individual components of the returned rotation doesn't have any
     * effect.
     *
     * The getter derives the Euler angles from [quaternion] on every read and deliberately does
     * **not** cache the result. Euler `rotation` is not read by any per-frame render or animation
     * path (those read [quaternion] / [worldQuaternion] directly), so a cache would only add
     * invalidation cost to every — hot — [quaternion] write for no hot-loop benefit. The only
     * internal callers are one-shot (animator setup, debug inspection). See #2328 (N2).
     *
     * **Euler convention:** degrees, ZYX order — the getter is `quaternion.toEulerAngles()` and the
     * setter is `Quaternion.fromEuler(value)`, so it reads back what was written. [worldRotation]
     * uses the same convention.
     *
     * @see transform
     */
    open var rotation: Rotation
        get() = quaternion.toEulerAngles()
        set(value) {
            quaternion = Quaternion.fromEuler(value)
        }

    /**
     * World-space rotation.
     *
     * The world rotation of this component (i.e. relative to the scene root).
     * This is the composition of this component's local rotation with its parent's world rotation.
     *
     * The getter derives its Euler angles from [worldQuaternion], so it inherits that property's
     * polar-decomposition, mirror, and collapsed-axis caveats.
     *
     * **Euler convention:** degrees, ZYX order, the same as [rotation] — the getter is
     * `worldQuaternion.toEulerAngles()` and the setter `worldQuaternion = Quaternion.fromEuler(value)`.
     * A node with no parent reads the same angles through [rotation] and [worldRotation], and
     * `node.worldRotation = node.worldRotation` leaves the node where it is.
     *
     * Like [rotation], Y is the middle angle and stays within ±90°: a yaw past that reads as an
     * equivalent triple (a 120° yaw reads `(180, 60, 180)`). Until #3745 the getter returned
     * kotlin-math's `Mat4.rotation` instead — YXZ with the yaw sign negated, Y within ±180°. Code
     * that read a heading from `worldRotation.y` should read it from [worldQuaternion].
     *
     * @see worldTransform
     */
    open var worldRotation: Rotation
        get() = world.rotation
        set(value) {
            worldQuaternion = Quaternion.fromEuler(value)
        }

    /**
     * Scale on each axis.
     *
     * Reduce (`scale < 1.0f`) / Increase (`scale > 1.0f`).
     *
     * @see transform
     */
    open var scale: Scale
        get() {
            ensureLocalTransform()
            return _scale
        }
        set(value) {
            ensureLocalTransform()
            _scale = value
            applyCachedTransform()
        }

    /**
     * World-space scale.
     *
     * The world scale of this component (i.e. relative to the scene root).
     * This is the composition of this component's local scale with its parent's world scale.
     *
     * Setting it solves for the local [scale] that makes the getter read the value back. The
     * getter reports the lengths of the world matrix's basis columns, and those columns are the
     * columns of `parent.worldTransform * rotation(quaternion)` each multiplied by one local scale
     * component. So the setter divides the target by those lengths, measured in this node's own
     * rotated basis: dividing by the parent's world scale alone is wrong as soon as this node is
     * rotated under a non-uniformly scaled parent, and the parent's position and rotation never
     * enter the result.
     *
     * An axis the parent collapses to zero length has no solution (every local scale gives a
     * world scale of `0`), so the local scale keeps its current value on that axis instead of
     * becoming infinite or `NaN`.
     *
     * @see worldTransform
     */
    open var worldScale: Scale
        get() = world.scale
        set(value) {
            val parentNode = parent
            if (parentNode == null) {
                scale = value
                return
            }
            // Live parent matrix, like the other world-space setters (#2392).
            val basisLengths = (parentNode.refreshWorldCache().transform * Transform(quaternion = quaternion)).scale
            scale = divideScale(value, basisLengths, fallback = scale)
        }

    /**
     * Local transform of the transform component (i.e. relative to the parent).
     *
     * On a glTF part, [position], [quaternion] and [scale] start with the pose in the file
     * and follow the model's animation. Setting just one keeps the other two.
     *
     * A matrix with a negative determinant is read with the reflection on the X scale.
     * Changing [position] preserves shear. Changing rotation or scale drops shear, using
     * the closest rotation and the lengths of the basis columns.
     *
     * @see TransformManager.getTransform
     * @see TransformManager.setTransform
     */
    open var transform: Transform
        get() {
            ensureLocalTransform()
            return _transform ?: readLocalTransform().also { _transform = it }
        }
        set(value) {
            transformManager.setTransform(transformInstance, withOriginShift(value))
            // Populate the local-matrix cache (#2405): Filament round-trips the matrix unchanged, so
            // the cached matrix is byte-identical to a subsequent `getTransform()` read. This keeps
            // the per-frame `node.transform` read free even while a smooth animation writes every tick.
            // Cache a COPY: `Transform` is a `Mat4`, mutable in place, and a caller that reuses one
            // scratch matrix per frame would otherwise keep mutating the cache after the write —
            // serving reads that Filament never received and, worse, letting the redundant-write
            // guard in `applyCachedTransform()` compare against a matrix that was never pushed.
            if (value != _transform) localTransformRevision++
            cacheLocalTransform(Transform(value))
            localTransformDirty = false
            onTransformChanged()
        }

    /**
     * World transform of a transform component (i.e. relative to the root).
     *
     * @see TransformManager.getWorldTransform
     */
    var worldTransform: Transform
        get() = world.transform
        set(value) {
            transform = withoutOriginShift(parent?.getLocalTransform(value) ?: value)
        }

    // ---- Parent / children ----

    // Parent-entity (#2403) / parent-instance (#2404) caches. A validity FLAG is required — not a
    // null sentinel — because `null` is a legitimate cached value (a detached / root node has no
    // parent). Without the cache, `parentEntity` paid a `getParentOrNull()` JNI round-trip and
    // `parentInstance` paid that PLUS a `getInstance()` on every read. The single Filament write
    // path for the parent is the `parentInstance` setter (`setParent`); it invalidates both caches,
    // so the first read after a reparent re-fetches the fresh value once and every read after that
    // is served without JNI.
    //
    // `_parentEntity` is an `Entity` id, stable across TransformManager reindexing, so a reparent
    // is the only thing that invalidates it. `_parentInstance` is an `EntityInstance` handle from
    // the SAME packed array as `transformInstance` above, and it feeds a WRITE path
    // (`transformManager.setParent(transformInstance, value ?: 0)`) — a stale handle here doesn't
    // just misread a transform, it can reparent the wrong entity. It needs the same generation
    // check as `transformInstance` (#2978 review gap 1).
    private var _parentEntityValid = false
    private var _parentEntity: Entity? = null
    private var _parentInstance: EntityInstance? = null
    private var _parentInstanceGeneration = -1

    var parentEntity: Entity?
        get() {
            if (!_parentEntityValid) {
                _parentEntity = transformManager.getParentOrNull(transformInstance)
                _parentEntityValid = true
            }
            return _parentEntity
        }
        set(value) {
            if (parentEntity != value) {
                parentInstance = value?.let { transformManager.getInstance(it) }
            }
        }

    var parentInstance: EntityInstance?
        get() {
            val state = engine.transformState()
            // Unsorted: the next transaction commit may reindex it, never keep it (Engine.kt).
            if (state.unsorted) return parentEntity?.let { transformManager.getInstance(it) }
            val currentGeneration = state.generation
            if (_parentInstanceGeneration != currentGeneration) {
                _parentInstance = parentEntity?.let { transformManager.getInstance(it) }
                _parentInstanceGeneration = currentGeneration
            }
            return _parentInstance
        }
        set(value) {
            if (parentInstance != value) {
                transformManager.setParent(transformInstance, value ?: 0)
                // setParent() does not reorder the array: the child may now sit before its new
                // parent, and the next transaction commit will move it (see Engine.kt).
                engine.markTransformOrderUnsorted()
                // The reparent changed both parent caches; invalidate so the next read re-fetches
                // the fresh entity/instance from Filament (#2403 / #2404).
                _parentEntityValid = false
                _parentInstanceGeneration = -1
                // Reparenting changes this node's (and its descendants') world transform
                // even though `transform` (local) is unchanged. Invalidate the world-space
                // cache so subsequent reads re-fetch from Filament (#2264).
                onWorldTransformChanged()
            }
        }

    /**
     * Changes the parent node.
     *
     * If set to null, this node will be detached.
     *
     * The local position, rotation, and scale of this node will remain the same.
     * Therefore, the world position, rotation, and scale of this node may be different after the
     * parent changes.
     *
     * In addition to setting this field, it will also do the following things:
     * - Remove this node from its previous parent's children.
     * - Add this node to its new parent's children.
     * - Recursively update the node's transformation to reflect the change in parent.
     * - Recursively update the scene field to match the new parent's scene field.
     */
    open var parent: Node? = null
        set(value) {
            if (field != value) {
                val oldParent = field
                field = value
                // Skip a write that would leave the set as it is: each one copies it, and a
                // parent that set this node through `childNodes` already holds it.
                oldParent?.let {
                    if (this in it.childNodes) {
                        if (it.isDestroyed) it.releaseChild(this) else it.childNodes = it.childNodes - this
                    }
                }
                value?.let { if (this !in it.childNodes) it.childNodes = it.childNodes + this }
                parentEntity = value?.entity
                // `isVisible` is a COMPUTED property that walks up the parent chain, but the
                // Filament layer mask that actually decides rendering is only pushed from
                // `updateVisibility()`. Re-parenting changes the computed answer without
                // touching either backing field, so before #3569 a child attached to an
                // already-hidden parent kept the default `0xff` mask and rendered anyway —
                // which is how PlacementScene's reticle disc showed up flat and un-rotated at
                // the world origin before ARCore had produced a single hit. Refresh the whole
                // subtree on every re-parent so a hidden parent can never leak a visible child.
                updateVisibility()
            }
        }

    var childNodes: Set<Node>
        get() = currentChildNodes
        set(value) {
            val current = currentChildNodes
            if (current != value) {
                currentChildNodes = value
                onChildNodesChanged(removedNodes = current - value, addedNodes = value - current)
            }
        }

    private var currentChildNodes = setOf<Node>()

    /** The set [releaseChild] removes from, once this node is being destroyed. */
    private var releasingChildNodes: MutableSet<Node>? = null

    /**
     * Drops [child] while this node is being destroyed, in constant time.
     *
     * Each child's destroy() detaches it, and a write to [childNodes] copies the whole set: for a
     * node with thousands of children, that alone held the main thread long enough for an ANR. The
     * set is copied once here, then edited in place.
     */
    private fun releaseChild(child: Node) {
        val remaining = releasingChildNodes?.takeIf { it === currentChildNodes }
            ?: LinkedHashSet(currentChildNodes).also {
                releasingChildNodes = it
                currentChildNodes = it
            }
        if (remaining.remove(child)) {
            onChildNodesChanged(removedNodes = setOf(child), addedNodes = emptySet())
        }
    }

    private fun onChildNodesChanged(removedNodes: Set<Node>, addedNodes: Set<Node>) {
        // First, and before any hook below can throw: the trackers mirror this field
        // (#3724), so they hear about every write to it, whatever happens afterwards.
        // Same for the per-frame plan (#4451): it was built by walking this field.
        FrameDispatchEpoch.bump()
        frameActivityTrackers.forEach {
            it.onChildrenChanged(this, removedNodes, addedNodes)
        }
        removedNodes.forEach { child ->
            if (child.parent == this@Node) {
                child.parent = null
            }
            onChildRemoved.forEach { it(child) }
        }
        addedNodes.forEach { child ->
            if (child.parent != this@Node) {
                child.parent = this@Node
            }
            onChildAdded.forEach { it(child) }
        }
        // A node being destroyed loses its children one by one (each child's destroy()
        // detaches it). Its own transform did not change, and re-walking the children it
        // still holds after every detach made a destroy quadratic in the subtree size: an
        // ANR when a model with many nodes left the composition. A frame request is all
        // the picture needs.
        if (isDestroyed) requestRender() else onTransformChanged()
    }

    // ---- Collision ----

    var collisionSystem: CollisionSystem? = null
        set(value) {
            if (field != value) {
                field = value
                collider?.setAttachedCollisionSystem(value)
            }
        }

    var collider: Collider? = null
        set(value) {
            if (field != value) {
                field?.let { collisionSystem?.removeCollider(it) }
                field = value
                value?.let { collisionSystem?.addCollider(it) }
            }
        }

    /**
     * `true` once [collisionShape] has been assigned from outside the geometry-derived path.
     *
     * A renderable node re-derives its collider from the Filament AABB whenever its geometry
     * changes (`RenderableNode.setGeometry`, reached by every `updateGeometry` overload), so a
     * resized node picks at the size it renders at (#3194). That auto-refresh must not silently
     * overwrite a collider the app chose itself — assigning [collisionShape] is a documented
     * capability, and `null` is a meaningful choice too ("this node has no collider"), which a
     * blind refresh would resurrect.
     *
     * So the public [collisionShape] setter latches this flag and the auto-refresh backs off.
     * `RenderableNode.updateCollisionShape()` clears it again: calling it is an explicit request
     * to go back to the derived shape, and it is also how the two construction paths seed the
     * collider without latching.
     */
    internal var hasCustomCollisionShape = false

    /**
     * The shape to used to detect collisions for this [Node].
     *
     * If the shape is not set and renderable is set, then [Collider.setShape] is used to detect
     * collisions for this [Node].
     *
     * [CollisionShape] represents a geometric shape, i.e. sphere, box, convex hull.
     * If null, this node's current collision shape will be removed.
     *
     * Assigning this **opts the node out** of the automatic collider refresh a renderable node
     * performs on every geometry change (#3194): the value set here survives any later
     * `updateGeometry`. Call `RenderableNode.updateCollisionShape()` to opt back in.
     */
    var collisionShape: CollisionShape?
        get() = collider?.getShape()
        set(value) {
            hasCustomCollisionShape = true
            if (value != null) {
                val collider = collider ?: Collider(this).also { collider = it }
                collider.setShape(value)
            } else {
                collider = null
            }
            // Refresh the collider to ensure it is using the correct collision shape now
            // that the renderable has changed.
            onTransformChanged()
        }

    // ---- Gesture callback aliases (backward compatibility) ----
    // These delegate to gestureDelegate so existing code like `node.onTouch = { ... }` still works.

    var onTouch
        get() = gestureDelegate.onTouch
        set(value) { gestureDelegate.onTouch = value }
    var onDown
        get() = gestureDelegate.onDown
        set(value) { gestureDelegate.onDown = value }
    var onShowPress
        get() = gestureDelegate.onShowPress
        set(value) { gestureDelegate.onShowPress = value }
    var onSingleTapUp
        get() = gestureDelegate.onSingleTapUp
        set(value) { gestureDelegate.onSingleTapUp = value }
    var onScroll
        get() = gestureDelegate.onScroll
        set(value) { gestureDelegate.onScroll = value }
    var onLongPress
        get() = gestureDelegate.onLongPress
        set(value) { gestureDelegate.onLongPress = value }
    var onFling
        get() = gestureDelegate.onFling
        set(value) { gestureDelegate.onFling = value }
    var onSingleTapConfirmed
        get() = gestureDelegate.onSingleTapConfirmed
        set(value) { gestureDelegate.onSingleTapConfirmed = value }
    var onDoubleTap
        get() = gestureDelegate.onDoubleTap
        set(value) { gestureDelegate.onDoubleTap = value }
    var onDoubleTapEvent
        get() = gestureDelegate.onDoubleTapEvent
        set(value) { gestureDelegate.onDoubleTapEvent = value }
    var onContextClick
        get() = gestureDelegate.onContextClick
        set(value) { gestureDelegate.onContextClick = value }
    var onMoveBegin
        get() = gestureDelegate.onMoveBegin
        set(value) { gestureDelegate.onMoveBegin = value }
    var onMove
        get() = gestureDelegate.onMove
        set(value) { gestureDelegate.onMove = value }
    var onMoveEnd
        get() = gestureDelegate.onMoveEnd
        set(value) { gestureDelegate.onMoveEnd = value }
    var onRotateBegin
        get() = gestureDelegate.onRotateBegin
        set(value) { gestureDelegate.onRotateBegin = value }
    var onRotate
        get() = gestureDelegate.onRotate
        set(value) { gestureDelegate.onRotate = value }
    var onRotateEnd
        get() = gestureDelegate.onRotateEnd
        set(value) { gestureDelegate.onRotateEnd = value }
    var onScaleBegin
        get() = gestureDelegate.onScaleBegin
        set(value) { gestureDelegate.onScaleBegin = value }
    var onScale
        get() = gestureDelegate.onScale
        set(value) { gestureDelegate.onScale = value }
    var onScaleEnd
        get() = gestureDelegate.onScaleEnd
        set(value) { gestureDelegate.onScaleEnd = value }
    var onEditingChanged
        get() = gestureDelegate.onEditingChanged
        set(value) { gestureDelegate.onEditingChanged = value }
    var editingTransforms
        get() = gestureDelegate.editingTransforms
        set(value) { gestureDelegate.editingTransforms = value }

    /**
     * Registers a multi-consumer observer of editing gestures on this node.
     *
     * Unlike the single-slot `onMove`/`onRotate`/`onScale` lambdas, any number of
     * [io.github.sceneview.gesture.NodeEditingListener]s can be attached without
     * clobbering each other — this is the hook behind the opt-in gesture feedback UI
     * (`rememberNodeEditingFeedback` / `NodeEditingOverlay`).
     */
    fun addEditingListener(listener: io.github.sceneview.gesture.NodeEditingListener) {
        gestureDelegate.editingListeners += listener
    }

    /** Removes a listener previously registered with [addEditingListener]. */
    fun removeEditingListener(listener: io.github.sceneview.gesture.NodeEditingListener) {
        gestureDelegate.editingListeners -= listener
    }

    var onSmoothEnd
        get() = animationDelegate.onSmoothEnd
        set(value) { animationDelegate.onSmoothEnd = value }

    // ---- Scene lifecycle callbacks ----

    /**
     * Called once per frame, **before** the frame is drawn, to drive this node.
     *
     * Setting it means "keep rendering": [isFrameActive] reads a non-null `onFrame` as a standing
     * request for a frame every tick, so under [io.github.sceneview.FrameRatePolicy.OnDemand] the
     * scene holding this node will not park while it is set. Clear it (`node.onFrame = null`) to
     * stop asking. That is the right default for a driver — a callback that only runs when a frame
     * happens cannot be what makes one happen, so it has to be able to say so up front.
     *
     * **This is the opposite of `SceneView(onFrame = …)`, which does not hold the loop open.** That
     * one is an observer, handed each frame right *after* it was presented. The two share a name
     * and nothing else; if you are reaching for one to animate something, it is this one.
     *
     * Runs inside `SceneView`'s update block, ahead of the GPU submit, so a transform written here
     * is on screen in the same frame — no one-frame lag.
     */
    var onFrame: ((frameTimeNanos: Long) -> Unit)? = null
        set(value) {
            val changed = (field == null) != (value == null)
            field = value
            if (changed) {
                frameActivityChanged()
                // Whether this node has a step in the per-frame plan just changed (#4451).
                FrameDispatchEpoch.bump()
            }
        }
    var onAddedToScene: ((scene: Scene) -> Unit)? = null
    var onRemovedFromScene: ((scene: Scene) -> Unit)? = null

    /**
     * The library's own per-frame hook, kept apart from the public [onFrame] for one reason: it
     * does **not** mean "keep rendering".
     *
     * [onFrame] is a public single slot, and setting it says "I drive this node from the frame
     * loop" — so [isFrameActive] treats it as a standing request for frames. That default is the
     * right one for callers (a node wrongly reported idle freezes), but it is the wrong one for the
     * library's own use, and the library used it in three places: [BillboardNode] re-orients in
     * `init`, `SceneScope.PhysicsNode` steps a body, `rememberModelAnimationState` merely *reads*.
     * Every one of them silently cost its whole scene the idle saving — a screen with two
     * `TextNode`s held 842 frames per 15 s on a picture that changed 0.001 % (#3718).
     *
     * A component that installs this hook must answer for its own activity, either by overriding
     * [isFrameActive] or by registering a [frameActivityProvider]. Taking the hook and saying
     * nothing means "I never need a frame of my own".
     */
    internal var internalOnFrame: ((frameTimeNanos: Long) -> Unit)? = null
        set(value) {
            val changed = (field == null) != (value == null)
            field = value
            // Whether this node has a step in the per-frame plan just changed (#4451).
            if (changed) FrameDispatchEpoch.bump()
        }

    /**
     * True while this node's **type** has per-frame work of its own: [onOwnFrame] is then called
     * once per frame, after [internalOnFrame] and the public [onFrame] callback.
     *
     * It is what a library node type uses instead of overriding the public `onFrame` (#4451). An
     * override is opaque — the scene has to call it on every frame, and it ticks its whole subtree
     * itself — whereas this says *when* there is something to do: `ModelNode` raises it while an
     * animation plays, lowers it once the model is at rest, and a scene of static models then has
     * nothing to hand a frame to. Like [internalOnFrame] it does **not** mean "keep rendering":
     * a type that needs frames of its own says so with [addFrameActivityProvider].
     *
     * Not a slot: [internalOnFrame] is one, and components attached from outside take it
     * (`SceneScope.PhysicsNode`, `rememberModelAnimationState`). A node type's own work cannot
     * live where another component's assignment would discard it.
     */
    internal var hasOwnFrameWork: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            // Whether this node has a step in the per-frame plan just changed (#4451).
            FrameDispatchEpoch.bump()
        }

    /** The node type's own per-frame work. Called only while [hasOwnFrameWork] is true. */
    internal open fun onOwnFrame(frameTimeNanos: Long) = Unit

    /**
     * Extra activity terms OR-ed into [isFrameActive]: the one way the library adds a term to a
     * node, whether it owns the node type or not.
     *
     * A node type registers its own from `init` — `ModelNode` for a playing animation, `VideoNode`
     * for a frame landing on its surface. A component attached to a node it does not own does the
     * same from outside: `SceneScope.PhysicsNode` drives an arbitrary caller-supplied node, needs
     * frames while its body is in flight, and stops asking once the body has settled.
     *
     * One mechanism on purpose (#3724): a node holding a provider is asked on every tick, so a term
     * added this way cannot be left out of the set the render loop asks. There is no second
     * member to remember.
     */
    private val frameActivityProviders = mutableListOf<() -> Boolean>()

    /** Registers [provider] as an extra [isFrameActive] term. Returns a handle that removes it. */
    internal fun addFrameActivityProvider(provider: () -> Boolean): () -> Unit {
        frameActivityProviders += provider
        frameActivityChanged()
        return {
            frameActivityProviders -= provider
            frameActivityChanged()
        }
    }

    /**
     * The scenes currently counting this node, so the render loop can find the frame-active nodes
     * without walking the tree (#3724). Empty for a node in no scene; one entry otherwise.
     * Maintained by [FrameActivityTracker] alone.
     */
    internal var frameActivityTrackers: List<FrameActivityTracker<Node>> = emptyList()

    /**
     * Tells the tracking scenes that [mayBeSelfFrameActive] may have changed.
     *
     * Called from the three places a term appears or disappears: the [onFrame] slot, the
     * smooth-transform target, and the [frameActivityProviders] list. It moves the node in or out
     * of the set the loop asks; it never decides the answer — what a provider returns is read on
     * every tick, by nobody's leave.
     *
     * A parked loop has no tick and asks nobody, so a node that starts moving also requests the
     * frame on which it will be asked. The scene is checked first: node types register their
     * providers from `init`, before the fields those providers read exist. A smooth-transform
     * target asks for itself: it may be where the node already is.
     */
    internal fun frameActivityChanged() {
        frameActivityTrackers.forEach { it.update(this) }
        if (attachedScene != null && (onFrame != null || frameActivityProviders.any { it() })) {
            requestRender()
        }
    }

    // ---- Derived transforms ----

    /** Transform from the world coordinate system to the coordinate system of this node. */
    val worldToLocal: Transform get() = inverse(worldTransform)

    val transformManager get() = engine.transformManager

    /**
     * Cached [TransformManager] instance handle for this entity.
     *
     * `0` means "not yet looked up". The handle is stable for the lifetime of the
     * entity in the [TransformManager], so we only pay the JNI thunk once instead of
     * on every transform getter/setter — read by every `transform` / `worldTransform`
     * / `worldPosition` / smooth-animation tick at 60–120 Hz (#2269).
     *
     * That stability assumption only holds *between* other entities' transform-component
     * destructions: [TransformManager] is a packed-array store that compacts on removal by
     * swapping the last live entity into the removed slot, which silently reindexes that one
     * other live entity's handle (creation only appends/copies in place and never reindexes
     * an existing entity). [Engine.transformGeneration] is bumped every time any transform
     * component is destroyed anywhere on this [engine] — including glTF asset teardown via
     * [io.github.sceneview.loaders.ModelLoader.destroyModel], which bypasses [destroy] entirely
     * — so comparing the snapshotted generation against the current one on every read detects a
     * stale handle in O(1) and forces a fresh, correct lookup.
     *
     * The other reindexing path is a transaction commit (gltfio's animator commits one on every
     * `applyAnimation`), which re-sorts the array whenever a destroy or a reparent left a child
     * ahead of its parent. Until the frame loop sorts it
     * ([io.github.sceneview.sortTransformsIfUnsorted]), this getter does not cache at all.
     */
    private var _transformInstance: EntityInstance = 0
    private var _transformInstanceGeneration = -1
    val transformInstance: EntityInstance
        get() {
            val state = engine.transformState()
            // While a child may sit before its parent, any transaction commit — gltfio's animator
            // commits one per applyAnimation(), wherever it is called from — can reindex this
            // entity: resolve fresh on every read until the frame loop sorts (Engine.kt).
            if (state.unsorted) return transformManager.getInstance(entity)
            val currentGeneration = state.generation
            if (_transformInstance == 0 || _transformInstanceGeneration != currentGeneration) {
                _transformInstance = transformManager.getInstance(entity)
                _transformInstanceGeneration = currentGeneration
            }
            return _transformInstance
        }

    internal open val sceneEntities = listOf(entity)
    internal val onChildAdded = mutableListOf<(child: Node) -> Unit>()
    internal val onChildRemoved = mutableListOf<(child: Node) -> Unit>()

    init {
        if (transformManager.hasComponent(entity)) {
            localTransformDirty = true
        } else {
            transformManager.create(entity)
        }
    }

    // ---- Coordinate conversion ----

    /**
     * The world-to-local matrix derived from this node's **live** Filament world transform.
     *
     * Unlike [worldToLocal] (which inverts the cached [worldTransform]), this forces a
     * [refreshWorldCache] first so a world→local conversion never trusts a stale cache.
     * Used by the public conversion helpers below — they back the world-space setters
     * ([worldPosition] / [worldScale] / [worldTransform] on a child), which must convert
     * against the parent's live world transform to round-trip (#2392). Same live-matrix
     * read 4.15.2 did; the cached [worldTransform] getter stays the hot-path reader.
     */
    private val freshWorldToLocal: Transform get() = inverse(refreshWorldCache().transform)

    /**
     * Converts a position in the world-space to a local-space of this node.
     *
     * Reflects this node's **live** world transform (forces a [refreshWorldCache]) so the
     * world-space position setter round-trips even when the cache is stale (#2392).
     *
     * @param worldPosition the position in world-space to convert.
     * @return a new position that represents the world position in local-space.
     */
    fun getLocalPosition(worldPosition: Position) = freshWorldToLocal * worldPosition

    /**
     * Converts a position in the local-space of this node to world-space.
     *
     * @param localPosition the position in local-space to convert.
     * @return a new position that represents the local position in world-space.
     */
    fun getWorldPosition(localPosition: Position) = refreshWorldCache().transform * localPosition

    /**
     * Converts a quaternion in the world-space to a local-space of this node.
     *
     * The conversion is rotation-only: it uses this node's world quaternion directly and skips
     * the Mat4 polar decomposition that `worldToLocal.toQuaternion()` paid on every call (#2267).
     *
     * Until #3738 a scaled node took a separate `inverse(M).toQuaternion()` branch, on the
     * premise that it was the exact path the quaternion shortcut diverged from. It was the
     * opposite: `toQuaternion()` mis-extracts any scaled basis, so that branch was the *wrong*
     * one, and a `worldQuaternion` set/get round trip under a parent scaled 2 came back
     * `|dot| = 0.98` instead of 1. With [worldQuaternion] itself now scale-correct the two
     * branches agree exactly for a uniform scale. The quaternion path also recovers the exact
     * composed rotation with one non-uniformly scaled ancestor, so there is a single path again.
     *
     * This conversion is the parent-side of the world-space setters
     * ([worldQuaternion] / [worldRotation] on a child), so it MUST reflect this node's
     * **live** Filament world transform — not a possibly-stale cache. It therefore
     * forces a [refreshWorldCache] first: an ancestor (or an engine-driven write) can
     * change this node's world transform without going through the [Node] setters that
     * fire [onWorldTransformChanged], leaving the cached quaternion decomposed from an
     * out-of-date matrix. Trusting that stale cache here broke `set worldQuaternion`
     * round-trips on parented nodes (#2392). Refreshing on this (write-time) path is
     * the same live-matrix read 4.15.2 did, and keeps the per-frame world-quaternion
     * *getter* — the actual 60–120 Hz hot path — fully cache-served.
     *
     * @param worldQuaternion the quaternion in world-space to convert.
     * @return a new quaternion that represents the world quaternion in local-space.
     */
    fun getLocalQuaternion(worldQuaternion: Quaternion): Quaternion {
        // Re-read the live world transform so the conversion never trusts a stale cache (#2392).
        return worldToLocalQuaternion(
            worldQuaternion = worldQuaternion,
            parentWorldQuaternion = refreshWorldCache().quaternion
        )
    }

    /**
     * Converts a quaternion in the local-space of this node to world-space.
     *
     * Uses this node's world quaternion directly — a rotation-only conversion never
     * needs the 4×4 matrix, so this skips the Mat4 polar decomposition that
     * `worldTransform.toQuaternion()` paid on every call (#2267).
     *
     * Like [getLocalQuaternion], this forces a [refreshWorldCache] first so the
     * conversion reflects this node's **live** Filament world transform rather than a
     * possibly-stale cache (#2392).
     *
     * @param quaternion the quaternion in local-space to convert.
     * @return a new quaternion that represents the local quaternion in world-space.
     */
    fun getWorldQuaternion(quaternion: Quaternion): Quaternion {
        // Re-read the live world transform so the conversion never trusts a stale cache (#2392).
        return localToWorldQuaternion(
            localQuaternion = quaternion,
            parentWorldQuaternion = refreshWorldCache().quaternion
        )
    }

    /**
     * Converts a rotation in the world-space to a local-space of this node.
     *
     * @param worldRotation the rotation in world-space to convert.
     * @return a new rotation that represents the world rotation in local-space.
     */
    fun getLocalRotation(worldRotation: Rotation) =
        getLocalQuaternion(Quaternion.fromEuler(worldRotation)).toEulerAngles()

    /**
     * Converts a rotation in the local-space of this node to world-space.
     *
     * @param rotation the rotation in local-space to convert.
     * @return a new rotation that represents the local rotation in world-space.
     */
    fun getWorldRotation(rotation: Rotation) =
        getWorldQuaternion(Quaternion.fromEuler(rotation)).toEulerAngles()

    /**
     * Converts a scale in world-space to the local-space of this node.
     *
     * A scale is not a point: it is divided, component by component, by this node's **live**
     * world scale. This node's position and rotation do not enter the result. The conversion
     * knows nothing about the rotation of whatever the scale applies to, so it is exact for a
     * child that is not rotated relative to this node, or when this node's world scale is
     * uniform. [worldScale]'s setter handles the rotated case.
     *
     * An axis on which this node's world scale is zero has no solution: the component is
     * returned unchanged rather than as infinity or `NaN`.
     *
     * @param worldScale the scale in world-space to convert.
     * @return a new scale that represents the world scale in local-space.
     */
    fun getLocalScale(worldScale: Scale): Scale =
        divideScale(worldScale, refreshWorldCache().scale, fallback = worldScale)

    /**
     * Converts a scale in the local-space of this node to world-space.
     *
     * The component-wise product with this node's **live** world scale: the inverse of
     * [getLocalScale], with the same limits.
     *
     * @param scale the scale in local-space to convert.
     * @return a new scale that represents the local scale in world-space.
     */
    fun getWorldScale(scale: Scale): Scale = scale * refreshWorldCache().scale

    fun getLocalTransform(node: Node) = getLocalTransform(node.worldTransform)
    fun getLocalTransform(worldTransform: Transform) = freshWorldToLocal * worldTransform
    fun getWorldTransform(node: Node) = getWorldTransform(node.contentTransform)
    fun getWorldTransform(localTransform: Transform) = refreshWorldCache().transform * localTransform

    // ---- Transform mutation ----

    /**
     * The node scale.
     *
     * - reduce size: scale < 1.0f
     * - same size: scale = 1.0f
     * - increase size: scale > 1.0f
     */
    fun setScale(scale: Float) {
        this.scale = Scale(scale)
    }

    /**
     * Change the node transform.
     */
    open fun transform(
        transform: Transform,
        smooth: Boolean = isSmoothTransformEnabled,
        smoothSpeed: Float = smoothTransformSpeed
    ) = apply {
        if (smooth) {
            this.smoothTransformSpeed = smoothSpeed
            this.smoothTransform = transform
        } else {
            this.smoothTransform = null
            this.transform = transform
        }
    }

    /**
     * Change the node transform.
     *
     * @see position
     * @see quaternion
     * @see scale
     */
    fun transform(
        position: Position = this.position,
        quaternion: Quaternion = this.quaternion,
        scale: Scale = this.scale,
        smooth: Boolean = isSmoothTransformEnabled,
        smoothSpeed: Float = smoothTransformSpeed
    ) = transform(Transform(position, quaternion, scale), smooth, smoothSpeed)

    /**
     * Change the node transform.
     *
     * @see position
     * @see rotation
     * @see scale
     */
    fun transform(
        position: Position = this.position,
        rotation: Rotation,
        scale: Scale = this.scale,
        smooth: Boolean = isSmoothTransformEnabled,
        smoothSpeed: Float = smoothTransformSpeed
    ) = transform(position, rotation.toQuaternion(), scale, smooth, smoothSpeed)

    /**
     * Change the node world transform.
     */
    open fun worldTransform(
        worldTransform: Transform,
        smooth: Boolean = isSmoothTransformEnabled,
        smoothSpeed: Float = smoothTransformSpeed
    ) = transform(withoutOriginShift(parent?.getLocalTransform(worldTransform) ?: worldTransform), smooth, smoothSpeed)

    /**
     * Change the node world transform.
     *
     * @see position
     * @see quaternion
     * @see scale
     */
    fun worldTransform(
        position: Position = this.worldPosition,
        quaternion: Quaternion = this.worldQuaternion,
        scale: Scale = this.worldScale,
        smooth: Boolean = isSmoothTransformEnabled,
        smoothSpeed: Float = smoothTransformSpeed
    ) = worldTransform(withOriginShift(Transform(position, quaternion, scale)), smooth, smoothSpeed)

    /**
     * Change the node world transform.
     *
     * @see position
     * @see rotation
     * @see scale
     */
    fun worldTransform(
        position: Position = this.worldPosition,
        rotation: Rotation,
        scale: Scale = this.worldScale,
        smooth: Boolean = isSmoothTransformEnabled,
        smoothSpeed: Float = smoothTransformSpeed
    ) = worldTransform(withOriginShift(Transform(position, rotation.toQuaternion(), scale)), smooth, smoothSpeed)

    /**
     * Rotates the node to face another node.
     *
     * @param targetNode The target node to look at
     * @param upDirection The up direction will determine the orientation of the node around the direction
     * @param smooth Whether the rotation should happen smoothly
     */
    fun lookAt(
        targetNode: Node,
        upDirection: Direction = Direction(y = 1.0f),
        smooth: Boolean = isSmoothTransformEnabled,
        smoothSpeed: Float = smoothTransformSpeed
    ) = lookAt(
        targetWorldPosition = targetNode.worldPosition,
        upDirection = upDirection,
        smooth = smooth,
        smoothSpeed = smoothSpeed
    )

    /**
     * Rotates the node to face a point in world-space.
     *
     * @param targetWorldPosition The target position to look at in world space
     * @param upDirection The up direction will determine the orientation of the node around the direction
     * @param smooth Whether the rotation should happen smoothly
     */
    fun lookAt(
        targetWorldPosition: Position,
        upDirection: Direction = Direction(y = 1.0f),
        smooth: Boolean = isSmoothTransformEnabled,
        smoothSpeed: Float = smoothTransformSpeed
    ) = worldTransform(
        quaternion = lookAt(
            eye = worldPosition,
            target = targetWorldPosition,
            up = upDirection
        ).toQuaternion(),
        smooth = smooth,
        smoothSpeed = smoothSpeed
    )

    /**
     * Rotates the node to face a direction in world-space.
     *
     * The look direction and up direction cannot be coincident (parallel) or the orientation will
     * be invalid.
     *
     * @param lookDirection The desired look direction in world-space.
     * @param upDirection The up direction will determine the orientation of the node around the
     * look direction.
     * @param smooth Whether the rotation should happen smoothly.
     */
    fun lookTowards(
        lookDirection: Direction,
        upDirection: Direction = Direction(y = 1.0f),
        smooth: Boolean = isSmoothTransformEnabled,
        smoothSpeed: Float = smoothTransformSpeed
    ) = worldTransform(
        quaternion = lookTowards(
            eye = worldPosition,
            forward = lookDirection,
            up = upDirection
        ).toQuaternion(),
        smooth = smooth,
        smoothSpeed = smoothSpeed
    )

    // ---- Children management ----

    fun addChildNode(node: Node) = apply { childNodes += node }
    fun addChildNodes(nodes: Set<Node>) = apply { childNodes += nodes }
    fun removeChildNode(node: Node) = apply { childNodes -= node }
    fun removeChildNodes(nodes: Set<Node>) = apply { childNodes = childNodes - nodes }
    fun clearChildNodes() = apply { childNodes = setOf() }

    // ---- ObjectAnimator helpers ----

    fun animatePositions(vararg positions: Position): ObjectAnimator =
        NodeAnimator.ofPosition(this, *positions)

    fun animateQuaternions(vararg quaternions: Quaternion): ObjectAnimator =
        NodeAnimator.ofQuaternion(this, *quaternions)

    fun animateRotations(vararg rotations: Rotation): ObjectAnimator =
        NodeAnimator.ofRotation(this, *rotations)

    fun animateScales(vararg scales: Scale): ObjectAnimator =
        NodeAnimator.ofScale(this, *scales)

    fun animateTransforms(vararg transforms: Transform): AnimatorSet =
        NodeAnimator.ofTransform(this, *transforms)

    // ---- Collision tests ----

    /**
     * Tests to see if this node collision shape overlaps the collision shape of any other nodes in
     * the scene using [Node.collisionShape].
     *
     * @return A node that is overlapping the test node. If no node is overlapping the test node,
     * then this is null. If multiple nodes are overlapping the test node, then this could be any of
     * them.
     */
    fun overlapTest(): Node? {
        val cs = collisionSystem ?: return null
        val c = collider ?: return null
        return cs.intersects(c)?.node
    }

    /**
     * Tests to see if a node is overlapping any other nodes within the scene using
     * [Node.collisionShape].
     *
     * @return A list of all nodes that are overlapping this node. If no node is overlapping the
     * test node, then the list is empty.
     */
    fun overlapTestAll(): List<Node> {
        val cs = collisionSystem ?: return emptyList()
        val c = collider ?: return emptyList()
        return buildList {
            cs.intersectsAll(c) {
                add(it.node)
            }
        }
    }

    // ---- Render-on-demand ----

    /**
     * Asks the [io.github.sceneview.SceneView] rendering this node to draw another frame.
     *
     * Only needed under [io.github.sceneview.FrameRatePolicy.OnDemand] — the default — and only for
     * changes the library cannot observe: a parameter written with Filament's own
     * `MaterialInstance.setParameter`, a pose written through a Filament `Animator`, a light
     * property written through `LightManager`. Everything routed through this class (transforms,
     * animations, attach / detach) already invalidates on its own.
     *
     * A no-op while the node is not attached to a scene, and safe to call from any of them.
     */
    fun requestRender() {
        attachedScene?.let { SceneRenderInvalidators.requestRender(it) }
    }

    /**
     * Whether this node (or any descendant) is still changing the picture on its own, and therefore
     * needs a frame every tick without anyone asking for one.
     *
     * This is the *pull* half of render-on-demand: it is read once per frame and keeps the settle
     * budget topped up for as long as it reads `true`. The base implementation covers a smooth
     * transform still converging and a user [onFrame] callback. Subclasses that animate by other
     * means override it.
     *
     * The loop does not reach this getter by walking the tree (#3724): it asks each node for its
     * own terms, and skips the nodes that have none. A node type that overrides this getter is the
     * exception — nothing can be assumed about an override, so that node is asked here, in full,
     * on every tick. Keep an override cheap.
     *
     * **`Node.onFrame` pins the loop; `SceneView(onFrame = …)` does not.** The asymmetry is
     * deliberate and it is the one thing to remember about the two callbacks that share a name.
     * `SceneView`'s is an observer, handed each frame *after* it was presented. This one is a
     * **driver**: `PhysicsNode` steps its simulation here, and a driver that only runs when a frame
     * happens cannot be what makes one happen. So setting it is read as a standing request for
     * frames, and clearing it (`node.onFrame = null`) is how you stop asking.
     *
     * The library's own per-frame work does not go through it — see [internalOnFrame] — precisely
     * because "some component is watching frames" must not mean "this scene can never park".
     *
     * Err on the side of `true`: a node wrongly reported idle freezes the scene, while one wrongly
     * reported busy only costs frames.
     */
    open val isFrameActive: Boolean
        get() = isSelfFrameActive || childNodes.any { it.isFrameActive }

    /**
     * [isFrameActive] without the descent into [childNodes]: this node's own terms only.
     *
     * Final, and so is [mayBeSelfFrameActive] right below: the two are one definition read two
     * ways, and they only stay in step if nobody can change one of them. The library's node types
     * add their term with [addFrameActivityProvider] rather than by overriding anything, which
     * keeps the shape of [isFrameActive] known — "own terms, or any child" — and lets the render
     * loop ask each node for itself instead of re-walking the tree every tick (#3724).
     */
    internal val isSelfFrameActive: Boolean
        get() = animationDelegate.smoothTransform != null ||
                onFrame != null ||
                frameActivityProviders.any { it() }

    /**
     * False only when [isSelfFrameActive] is false **and** cannot turn true without a call to
     * [frameActivityChanged] — the test for leaving this node out of the set the loop asks.
     *
     * Term for term the same three as [isSelfFrameActive], each read as "is there one" instead of
     * "is it true now": a transform target and an [onFrame] slot are set through setters that
     * report, and a provider is registered through a function that does. What a provider *returns*
     * is reported by nobody, so a node holding one stays in the set for as long as it holds it.
     */
    internal val mayBeSelfFrameActive: Boolean
        get() = animationDelegate.smoothTransform != null ||
                onFrame != null ||
                frameActivityProviders.isNotEmpty()

    // ---- Per-frame lifecycle ----

    /**
     * One frame for this node and everything under it: its smooth transform, then its children,
     * then its own hooks.
     *
     * A scene does not call this on every node any more (#4451). A node whose class inherits this
     * method is handed its two halves — [advanceSmoothTransform] and [invokeFrameCallbacks] — by
     * [io.github.sceneview.SceneFrameDispatch], in the same order, and only when it has one; a
     * node with neither is not visited. A class that **overrides** this method is still called on
     * every frame, in full, and reaches its children through `super.onFrame` as it always has.
     * The library's own node types do not: `ModelNode` and `SplatNode` declare their work with
     * `hasOwnFrameWork` instead.
     */
    open fun onFrame(frameTimeNanos: Long) {
        // Smooth transform interpolation
        advanceSmoothTransform(frameTimeNanos)

        // Propagate to children
        childNodes.forEach { it.onFrame(frameTimeNanos) }

        invokeFrameCallbacks(frameTimeNanos)
    }

    /** First half of [onFrame], before the children: the smooth-transform glide. */
    internal fun advanceSmoothTransform(frameTimeNanos: Long) {
        animationDelegate.onFrame(frameTimeNanos)
    }

    /**
     * Second half of [onFrame], after the children: the library's hook, then the app's, then the
     * node type's own work.
     */
    internal fun invokeFrameCallbacks(frameTimeNanos: Long) {
        // Library hook first, so a user callback observing this node sees the library's write-back
        // of the same frame rather than the previous one.
        internalOnFrame?.invoke(frameTimeNanos)

        // User callback
        onFrame?.invoke(frameTimeNanos)

        // The node type's own work, last: a `ModelNode` updates its bone matrices after a callback
        // that posed the skeleton, as it did when this was the tail of its `onFrame` override.
        if (hasOwnFrameWork) onOwnFrame(frameTimeNanos)
    }

    /** True while [advanceSmoothTransform] has something to advance. */
    internal val hasSmoothTransform: Boolean get() = animationDelegate.smoothTransform != null

    /** True while [invokeFrameCallbacks] has something to call. */
    internal val hasFrameCallbacks: Boolean
        get() = internalOnFrame != null || onFrame != null || hasOwnFrameWork

    /** True when this node's class overrides [onFrame]. Fixed per class, read by reflection once. */
    internal val overridesOnFrame: Boolean get() = overridesOnFrameCached(javaClass)

    // ---- Transform change notifications ----

    /**
     * The transformation (position, rotation or scale) of the [Node] has changed.
     *
     * If node's position is changed, then that will trigger [onWorldTransformChanged] to be called
     * for all of it's descendants.
     */
    open fun onTransformChanged() {
        // Push source for render-on-demand: this is the funnel every transform setter goes through,
        // so one hook here covers manipulator writes, physics steps, smooth transforms, glTF
        // animation write-back and plain `node.position = …`. Only the node that actually moved
        // requests a frame — `onWorldTransformChanged` below recurses into descendants to
        // invalidate their caches, and asking again per descendant would cost a registry lookup per
        // node of a moved subtree for no extra effect.
        requestRender()
        onWorldTransformChanged()
    }

    /**
     * The transformation (position, rotation or scale) of the [Node] has changed.
     *
     * If node's position is changed, then that will trigger [onWorldTransformChanged] to be called
     * for all of it's descendants.
     */
    open fun onWorldTransformChanged() {
        // Invalidate the world-space TRS cache (#2264). The next read of
        // worldTransform / worldPosition / worldQuaternion / worldScale /
        // worldRotation will re-fetch from Filament and refresh the caches.
        _world = null
        collider?.markWorldShapeDirty()
        childNodes.forEach { it.onWorldTransformChanged() }
    }

    // ---- Scene lifecycle ----

    open fun onAddedToScene(scene: Scene) {
        onAddedToScene?.invoke(scene)
    }

    open fun onRemovedFromScene(scene: Scene) {
        onRemovedFromScene?.invoke(scene)
    }

    // ---- Gesture interface implementations (delegate to gestureDelegate) ----

    open fun onTouchEvent(e: MotionEvent, hitResult: HitResult) =
        gestureDelegate.onTouchEvent(e, hitResult)

    /**
     * Continuation of a touch stream **this node captured** by returning `true` from
     * [onTouchEvent] on `ACTION_DOWN`, delivered for the events whose picking ray no longer hits
     * the node — the pointer left it, or another node moved in front of it.
     *
     * This is Android's touch-target rule applied to picked 3D nodes: a stream belongs to whoever
     * consumed its `DOWN`, so a node can end its own gesture (release a press, cancel a drag)
     * instead of never hearing about the `UP` (#2845). There is no [HitResult] to pass: by
     * definition this event does not hit the node.
     *
     * The default implementation returns `false`, which routes the event to the scene gesture and
     * camera detectors exactly as before capture existed. Override it to keep owning the stream
     * (see [ViewNode]) and return `true` for as long as the node consumes it.
     *
     * @return true when the node still owns the stream and the event must not be routed elsewhere.
     */
    open fun onCapturedTouchEvent(e: MotionEvent): Boolean = false

    /**
     * Whether this node, having captured a touch stream on its `ACTION_DOWN`, has just handed the
     * rest of that stream back to the scene. Reading it clears it.
     *
     * The scene's gesture and camera detectors never saw the `DOWN` of a stream a node captured,
     * so a node that gives the gesture up mid-way — [ViewNode] does, once a drag that started on
     * it passes the touch slop (#4033) — needs that `DOWN` replayed before the rest arrives, or
     * the camera would receive a drag with no start. The scene's touch dispatcher asks the node
     * that owns the current stream and, on `true`, replays one `DOWN` at the current pointer
     * position so the camera picks the gesture up from there, without a jump.
     *
     * The default implementation returns `false`: a node that never hands a stream back needs
     * nothing replayed.
     *
     * Library-internal plumbing between [ViewNode] and the scene dispatchers, not an extension
     * point: an app never overrides or calls it.
     */
    @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP_PREFIX)
    open fun takeTouchStreamHandBack(): Boolean = false

    override fun onDown(e: MotionEvent) = gestureDelegate.onDown(e)
    override fun onShowPress(e: MotionEvent) = gestureDelegate.onShowPress(e)
    override fun onSingleTapUp(e: MotionEvent) = gestureDelegate.onSingleTapUp(e)
    override fun onScroll(
        e1: MotionEvent?,
        e2: MotionEvent,
        distanceX: Float,
        distanceY: Float
    ) = gestureDelegate.onScroll(e1, e2, distanceX, distanceY)

    override fun onLongPress(e: MotionEvent) = gestureDelegate.onLongPress(e)
    override fun onFling(
        e1: MotionEvent?,
        e2: MotionEvent,
        velocityX: Float,
        velocityY: Float
    ) = gestureDelegate.onFling(e1, e2, velocityX, velocityY)

    override fun onSingleTapConfirmed(e: MotionEvent) = gestureDelegate.onSingleTapConfirmed(e)
    override fun onDoubleTap(e: MotionEvent) = gestureDelegate.onDoubleTap(e)
    override fun onDoubleTapEvent(e: MotionEvent) = gestureDelegate.onDoubleTapEvent(e)
    override fun onContextClick(e: MotionEvent) = gestureDelegate.onContextClick(e)

    override fun onMoveBegin(detector: MoveGestureDetector, e: MotionEvent) =
        gestureDelegate.onMoveBegin(detector, e)

    override fun onMove(detector: MoveGestureDetector, e: MotionEvent) =
        gestureDelegate.onMove(detector, e)

    open fun onMove(
        detector: MoveGestureDetector,
        e: MotionEvent,
        worldPosition: Position
    ) = gestureDelegate.onMove(detector, e, worldPosition)

    override fun onMoveEnd(detector: MoveGestureDetector, e: MotionEvent) =
        gestureDelegate.onMoveEnd(detector, e)

    override fun onRotateBegin(detector: RotateGestureDetector, e: MotionEvent) =
        gestureDelegate.onRotateBegin(detector, e)

    override fun onRotate(detector: RotateGestureDetector, e: MotionEvent) =
        gestureDelegate.onRotate(detector, e)

    open fun onRotate(
        detector: RotateGestureDetector,
        e: MotionEvent,
        rotationDelta: Quaternion
    ) = gestureDelegate.onRotate(detector, e, rotationDelta)

    override fun onRotateEnd(detector: RotateGestureDetector, e: MotionEvent) =
        gestureDelegate.onRotateEnd(detector, e)

    override fun onScaleBegin(detector: ScaleGestureDetector, e: MotionEvent) =
        gestureDelegate.onScaleBegin(detector, e)

    override fun onScale(detector: ScaleGestureDetector, e: MotionEvent) =
        gestureDelegate.onScale(detector, e)

    open fun onScale(detector: ScaleGestureDetector, e: MotionEvent, scaleFactor: Float) =
        gestureDelegate.onScale(detector, e, scaleFactor)

    override fun onScaleEnd(detector: ScaleGestureDetector, e: MotionEvent) =
        gestureDelegate.onScaleEnd(detector, e)

    // ---- Visibility ----

    /**
     * Updates the children visibility.
     *
     * @see RenderableNode.updateVisibility
     */
    internal open fun onVisibilityUpdated() = Unit

    protected open fun updateVisibility() {
        // Push source for render-on-demand, and the second funnel after [onTransformChanged]:
        // showing or hiding a node changes the picture without moving anything, so no transform
        // notification fires and nothing else would report it. Placed here rather than in the
        // `isVisible` setter because several subclasses override that property (`AnchorNode`,
        // `PoseNode`, `TrackableNode`, the plane renderers) and all of them funnel here.
        //
        // The recursion below asks again per descendant, unlike [onTransformChanged] which asks
        // once: a visibility toggle is a user action, not a per-frame event, so the extra registry
        // lookups are paid once and buy correctness for overrides that re-enter the recursion.
        requestRender()
        onVisibilityUpdated()
        childNodes.forEach { childNode ->
            childNode.updateVisibility()
        }
    }

    // ---- Collision bridge ----

    // Bridge for legacy collision system; returns world transform as a collision Matrix.
    override fun getTransformationMatrix(): Matrix {
        return worldTransform.toMatrix()
    }

    // ---- Destroy ----

    /**
     * `true` once [destroy] has run. Guards [destroy] against re-entrancy, and lets
     * observers that outlive the node by a frame (e.g. the gesture-feedback overlay's
     * projection loop) skip touching released Filament components.
     */
    var isDestroyed = false
        private set

    // gltfio owns a model's components as well as its entity ids. Disposing a wrapper must
    // leave both intact so another placement can wrap the same caller-owned instance.
    internal val preserveModelComponents: Boolean
        get() = this is ModelNode || this is ModelNode.ChildNode

    /**
     * Detach and destroy the node and all its children.
     *
     * Every descendant's [destroy] is invoked first (post-order), so an entire
     * imperatively-built node tree is released by a single call on the root.
     * Compose-declared children are disposed independently by `rememberNode`;
     * destroying them again here is a safe no-op.
     *
     * Releases the entity's components, then returns its id to the [EntityManager] — but only
     * for a self-allocated entity, never a borrowed one (see the `ownsEntity` constructor
     * parameter and #2859).
     * Model wrappers also leave their glTF components and hierarchy to the asset's owner.
     */
    open fun destroy() {
        if (isDestroyed) return
        isDestroyed = true
        // Keep the authored glTF hierarchy, but never keep a placement's external pivot.
        val modelParent = (this as? ModelNode.ChildNode)?.let { child ->
            parent?.takeIf {
                child.modelInstance === when (it) {
                    is ModelNode -> it.modelInstance
                    is ModelNode.ChildNode -> it.modelInstance
                    else -> null
                }
            }?.entity
        }
        // Snapshot the children before iterating: each child's destroy() mutates
        // childNodes (via `parent = null`), so iterating the live set would throw
        // ConcurrentModificationException.
        childNodes.toList().forEach { it.destroy() }
        runCatching { parent = null }
        if (modelParent != null) runCatching { parentEntity = modelParent }
        // Un-register before the id is recycled: a Scene holding a reissued id would render
        // whatever renderable is built on it next (see [attachedScene]). No-op on the
        // composable path, where SceneScope.detach() already removed the node.
        attachedScene?.let { scene ->
            runCatching { scene.removeEntities(sceneEntities.toIntArray()) }
            attachedScene = null
        }
        // safeDestroyTransformable bumps the engine-wide transform generation counter (see
        // Engine.kt), so every other live Node's cached transformInstance/parentInstance
        // re-resolves on next read instead of silently operating on a stale/reassigned slot.
        if (!preserveModelComponents) {
            engine.safeDestroyTransformable(entity)
            engine.safeDestroyEntity(entity)
        }
        // Components are gone; the id itself is only ours to give back when we allocated it.
        if (ownsEntity) {
            engine.safeRecycleEntity(entity)
        }
    }
}

interface OnNodeGestureListener : GestureDetector.OnGestureListener,
    OnDoubleTapListener,
    OnContextClickListener,
    MoveGestureDetector.OnMoveListener,
    RotateGestureDetector.OnRotateListener,
    ScaleGestureDetector.OnScaleListener

open class SimpleOnNodeGestureListener : GestureDetector.SimpleOnGestureListener(),
    MoveGestureDetector.SimpleOnMoveListener,
    RotateGestureDetector.SimpleOnRotateListener,
    ScaleGestureDetector.SimpleOnScaleListener,
    OnNodeGestureListener
