// ARSceneScope extends SceneScope with AR-specific composables (plane detection, anchors, etc.).
// Kept in the separate `arsceneview` module so that `sceneview` stays ARCore-free.
//  - NodeLifecycle is already reused from SceneScope (no override needed)
//  - AR node imports (AnchorNodeImpl, etc.) would move to a `sceneview/ar/node/` sub-package

package io.github.sceneview.ar

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshots.SnapshotStateList
import com.google.android.filament.Engine
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
import com.google.ar.core.Anchor
import com.google.ar.core.AugmentedFace
import com.google.ar.core.AugmentedImage
import com.google.ar.core.AugmentedImage.TrackingMethod
import com.google.ar.core.Camera
import com.google.ar.core.Frame
import com.google.ar.core.HitResult
import com.google.ar.core.Plane
import com.google.ar.core.Point
import com.google.ar.core.Pose
import com.google.ar.core.StreetscapeGeometry
import com.google.ar.core.Trackable
import com.google.ar.core.TrackingState
import io.github.sceneview.NodeScope
import io.github.sceneview.SceneDsl
import io.github.sceneview.SceneScope
import io.github.sceneview.loaders.EnvironmentLoader
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.node.Node as NodeImpl
import io.github.sceneview.ar.node.AnchorNode as AnchorNodeImpl
import io.github.sceneview.ar.node.AugmentedFaceNode as AugmentedFaceNodeImpl
import io.github.sceneview.ar.node.AugmentedImageNode as AugmentedImageNodeImpl
import io.github.sceneview.ar.node.CloudAnchorNode as CloudAnchorNodeImpl
import io.github.sceneview.ar.node.DepthHitResultNode as DepthHitResultNodeImpl
import io.github.sceneview.ar.node.DepthMeshNode as DepthMeshNodeImpl
import io.github.sceneview.ar.node.DepthMeshSnapshot
import io.github.sceneview.ar.physics.DepthCollider
import io.github.sceneview.ar.depth.GroundContacts
import io.github.sceneview.ar.depth.GroundContact as GroundContactImpl
import io.github.sceneview.ar.node.HitResultNode as HitResultNodeImpl
import io.github.sceneview.ar.node.PlaneNode as PlaneNodeImpl
import io.github.sceneview.ar.node.PointCloudNode as PointCloudNodeImpl
import io.github.sceneview.ar.node.PoseNode as PoseNodeImpl
import io.github.sceneview.ar.node.PlacementReticleNode as PlacementReticleNodeImpl
import io.github.sceneview.ar.node.ReticleNode as ReticleNodeImpl
import io.github.sceneview.ar.node.RooftopAnchorNode as RooftopAnchorNodeImpl
import io.github.sceneview.ar.node.MeshClassification
import io.github.sceneview.ar.node.SceneMeshNode as SceneMeshNodeImpl
import io.github.sceneview.ar.node.ShadowReceiverPlaneNode as ShadowReceiverPlaneNodeImpl
import io.github.sceneview.ar.node.StreetscapeGeometryNode as StreetscapeGeometryNodeImpl
import io.github.sceneview.ar.node.TerrainAnchorNode as TerrainAnchorNodeImpl
import io.github.sceneview.ar.node.TrackableNode as TrackableNodeImpl
import io.github.sceneview.ar.node.declared
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position

/**
 * The composable DSL scope for building AR scenes inside [ARSceneView].
 *
 * `ARSceneScope` extends [SceneScope] with AR-specific node composables that follow ARCore-tracked
 * objects — anchors, images, faces, cloud anchors, hit-test results, and generic trackables.
 * Every node is a `@Composable` function: it enters the scene on first composition and is
 * destroyed automatically when it leaves.
 *
 * Drive AR content with ordinary Compose state. When state changes, the composition reacts and
 * the AR scene updates on the next frame — no imperative add/remove calls needed.
 *
 * ```kotlin
 * ARSceneView(modifier = Modifier.fillMaxSize()) {
 *     // anchor is a mutableStateOf<Anchor?> — null until a plane is detected
 *     anchor?.let { a ->
 *         AnchorNode(anchor = a) {
 *             rememberModelInstance(modelLoader, "models/helmet.glb")?.let { instance ->
 *                 ModelNode(modelInstance = instance, scaleToUnits = 0.5f)
 *             }
 *         }
 *     }
 * }
 * ```
 *
 * AR-specific composables ([AnchorNode], [PoseNode], [HitResultNode], etc.) are only available
 * at the top level of `ARSceneView { }`. Inside a nested [NodeScope] (the `content` block of any
 * node), only the base [SceneScope] composables are in scope.
 *
 * **Naming convention:** Composable functions in this scope (e.g. `AnchorNode`, `TrackableNode`)
 * share their names with the underlying imperative node classes. Import aliases (`AnchorNodeImpl`,
 * etc.) are used internally to disambiguate. The composable is the primary API surface.
 *
 * @param engine            The Filament [Engine] shared with the parent [ARSceneView].
 * @param modelLoader       [ModelLoader] for loading GLB, glTF, STL, OBJ, PLY and 3MF models.
 * @param materialLoader    [MaterialLoader] for creating material instances.
 * @param environmentLoader [EnvironmentLoader] for loading HDR environments.
 * @param _nodes            Internal SnapshotStateList backing the scene's root node list.
 */
@Suppress("FunctionName") // Composable functions follow PascalCase (Compose convention)
@SceneDsl
class ARSceneScope internal constructor(
    engine: Engine,
    modelLoader: ModelLoader,
    materialLoader: MaterialLoader,
    environmentLoader: EnvironmentLoader,
    _nodes: SnapshotStateList<NodeImpl>,
    // Same SIGABRT-prevention contract as the 3D root scope: removes the node
    // from the Filament scene synchronously inside detach() before node.destroy()
    // runs, so a MaterialInstance is never destroyed while its Renderable entity
    // is still registered. Without this the AR scope re-introduces the crash
    // class fixed in PR #851/#852 for any AR demo that disposes nodes.
    nodeRemover: ((NodeImpl) -> Unit)? = null,
    /**
     * Where placed objects register their contact with the surface, so the depth occlusion
     * never cuts their contact shadow or placement ring on the floor's own depth noise
     * (rule 4 in `camera_stream_depth.mat`). Owned by the hosting `ARSceneView`.
     */
    internal val groundContacts: GroundContacts = GroundContacts(),
) : SceneScope(
    engine = engine,
    modelLoader = modelLoader,
    materialLoader = materialLoader,
    environmentLoader = environmentLoader,
    _nodes = _nodes,
    nodeRemover = nodeRemover
) {

    private val rootNodes = _nodes

    internal fun hasAnchorNear(target: Pose, controller: PlacementController): Boolean {
        for (index in rootNodes.indices) {
            val node = rootNodes[index] as? AnchorNodeImpl ?: continue
            // Once attached, follow only the node. Refinement moves it and a drag can
            // replace its anchor, leaving the original tap in the controller's list.
            if (controller.awaitingNode.isNotEmpty()) controller.awaitingNode.remove(node.anchor)
            if (reticleNearPlacement(target, node.pose) && node.isVisible) return true
        }
        // onPlaced may still be loading a model or may render without an AnchorNode.
        return controller.awaitingNode.any { anchor ->
            if (anchor.trackingState != TrackingState.TRACKING) return@any false
            val placement = controller.instantPlacements[anchor]
            val pose = if (placement?.point != null && !isSettledOn(placement.point)) {
                placement.refinement.heldPose
            } else {
                anchor.pose
            }
            reticleNearPlacement(target, pose)
        }
    }

    /**
     * Registers a contact disc that keeps surface depth noise from cutting a placed object's
     * contact shadow, placement ring and feet. Use alongside custom placement in [ARSceneView];
     * [AutoPlacementModel] already registers its own contact.
     *
     * [center] is read on the main thread each rendered frame, after nodes have moved. Return
     * `null` while the object is not placed or no longer valid. The contact is removed when this
     * composable leaves the composition. This draws nothing and does not enable depth occlusion:
     * enable it on the camera stream (or with `SceneUnderstanding`) and enable session depth.
     *
     * All coordinates are in **world space**, including for nodes parented to an anchor.
     * Put the centre on the supporting surface, not at the model's bounding-box centre. For a
     * node whose origin is on the floor:
     * ```kotlin
     * GroundContact(center = { node.takeUnless { it.isDestroyed }?.worldPosition }, radius = ringRadius)
     * ```
     *
     * Only the valid contact nearest the camera is used. Within its disc the existing occlusion
     * material tolerates depth noise up to 10 cm nearer than the surface, fading out beyond the
     * radius; real geometry sufficiently in front still occludes. Custom camera materials must support
     * the `groundContact` and `groundNormal` parameters to use this band.
     *
     * @param center Provider of the disc centre in world metres, or `null` to suspend it.
     * @param radius Disc radius in world metres, covering the contact shadow and ring.
     * @param normal World-space surface normal, normalized internally; defaults to a floor's +Y.
     * Non-finite values, a non-positive radius or a zero-length normal disable this contact.
     */
    @Composable
    fun GroundContact(
        center: () -> Position?,
        radius: Float,
        normal: Direction = Direction(y = 1f),
    ) {
        val currentCenter = rememberUpdatedState(center)
        DisposableEffect(groundContacts, radius, normal) {
            val unregister = groundContacts.register {
                currentCenter.value()?.let { GroundContactImpl(it, normal, radius) }
            }
            onDispose { unregister() }
        }
    }

    // ── AnchorNode ────────────────────────────────────────────────────────────────────────────────

    /**
     * A node that tracks a real-world [Anchor] position and orientation.
     *
     * The node's transform is updated each frame to match the anchor's pose as ARCore refines its
     * understanding of the environment. The node is only visible when the anchor is in
     * [TrackingState.TRACKING].
     * Inside [PlacementScene]'s `onPlaced`, approximate instant-placement anchors hold their
     * physical drop location through an independent world anchor until full tracking, then blend
     * between the anchors' current poses over 300 ms.
     *
     * Typical usage — place a model at a tapped surface:
     * ```kotlin
     * var anchor by remember { mutableStateOf<Anchor?>(null) }
     *
     * ARSceneView(
     *     onSessionUpdated = { _, frame ->
     *         if (anchor == null) {
     *             anchor = frame.hitTest(centerX, centerY)
     *                 .firstOrNull()?.createAnchor()
     *         }
     *     }
     * ) {
     *     anchor?.let { a ->
     *         AnchorNode(anchor = a) {
     *             rememberModelInstance(modelLoader, "helmet.glb")?.let { ModelNode(modelInstance = it) }
     *         }
     *     }
     * }
     * ```
     *
     * Set the state to another anchor and the content moves there: it is not rebuilt, so a model
     * keeps its size, its rotation and its animation. The node itself is a new one, on which
     * [apply] runs again, except when a drag made that anchor: `onAnchorChanged = { anchor = it }`
     * keeps the node.
     *
     * @param anchor                  The ARCore anchor to follow.
     * @param updateAnchorPose        Whether to automatically update the node's pose when the
     *                                anchor pose changes. Default `true`.
     * @param visibleTrackingStates   The set of [TrackingState]s for which the node is rendered.
     *                                Default: only [TrackingState.TRACKING].
     * @param onTrackingStateChanged  Callback invoked when the anchor's tracking state changes.
     * @param onAnchorChanged         Callback invoked when the [Anchor] reference is replaced.
     * @param onUpdated               Callback invoked each frame while the anchor is updated.
     * @param apply                   Additional imperative configuration on the [AnchorNodeImpl].
     * @param content                 Optional child nodes declared in a [NodeScope].
     */
    @Composable
    fun AnchorNode(
        anchor: Anchor,
        updateAnchorPose: Boolean = true,
        visibleTrackingStates: Set<TrackingState> = setOf(TrackingState.TRACKING),
        onTrackingStateChanged: ((TrackingState) -> Unit)? = null,
        onAnchorChanged: ((Anchor) -> Unit)? = null,
        onUpdated: ((Anchor) -> Unit)? = null,
        apply: AnchorNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val instantPlacement = LocalInstantPlacement.current?.takeIf { it.anchor == anchor }
        val ownNodePlacement = LocalOwnNodePlacement.current?.takeIf { it.result.anchor == anchor }
        val current = remember(engine) { arrayOfNulls<AnchorNodeImpl>(1) }
        val node = remember(engine, anchor) {
            // A drag gives the node a new anchor, and `onAnchorChanged` brings it back here: that
            // node is already where it should be, with the size its user gave it.
            current[0]?.takeIf { !it.isDestroyed && it.anchor == anchor } ?: AnchorNodeImpl(
                engine = engine,
                anchor = anchor,
                onTrackingStateChanged = onTrackingStateChanged,
                onAnchorChanged = onAnchorChanged,
                onUpdated = onUpdated
            ).declared().apply {
                this.instantPlacement = instantPlacement
                this.ownNodePlacement = ownNodePlacement
                this.updateAnchorPose = updateAnchorPose
                this.visibleTrackingStates = visibleTrackingStates
                apply()
            }
        }
        SideEffect {
            current[0] = node
            node.updateAnchorPose = updateAnchorPose
            node.visibleTrackingStates = visibleTrackingStates
            node.onTrackingStateChanged = onTrackingStateChanged
            node.onAnchorChanged = onAnchorChanged
            node.onUpdated = onUpdated
        }
        NodeLifecycle(node, content)
    }

    // ── PoseNode ──────────────────────────────────────────────────────────────────────────────────

    /**
     * A node that is positioned at a specific ARCore [Pose] in the real world.
     *
     * Unlike [AnchorNode], a `PoseNode` is not persisted across sessions — it follows the given
     * pose directly. It is useful for placing temporary indicators or hit-test results.
     *
     * @param pose                        The world-space [Pose] to track.
     * @param visibleCameraTrackingStates States in which the node is visible based on camera tracking.
     * @param onPoseChanged               Callback invoked when the pose changes.
     * @param apply                       Additional imperative configuration on the [PoseNodeImpl].
     * @param content                     Optional child nodes declared in a [NodeScope].
     */
    @Composable
    fun PoseNode(
        pose: Pose = Pose.IDENTITY,
        visibleCameraTrackingStates: Set<TrackingState> = setOf(TrackingState.TRACKING),
        onPoseChanged: ((Pose) -> Unit)? = null,
        apply: PoseNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val node = remember(engine) {
            PoseNodeImpl(
                engine = engine,
                pose = pose,
                onPoseChanged = onPoseChanged
            ).apply {
                this.visibleCameraTrackingStates = visibleCameraTrackingStates
                apply()
            }
        }
        // Push the declared pose to the underlying node only when it actually changes — NOT on
        // every successful recomposition. The previous bare `SideEffect { node.pose = pose }`
        // re-applied the declared pose each recomposition, silently clobbering a pose a drag
        // gesture had just written on the runtime node ([PoseNodeImpl.onMove] sets `pose` when
        // `isPositionEditable`) — the exact #2639 defect fixed for `ModelNode`'s transform. This
        // mirrors that fix's component-keyed `DisposableEffect` idiom. The keys are the pose's
        // individual scalar components (translation + rotation quaternion) because
        // `com.google.ar.core.Pose` does not override `equals()` — keying on the instance would
        // never dedupe, so every recomposition would re-trigger the effect and re-clobber the
        // gesture-mutated pose (#2672).
        DisposableEffect(
            node,
            pose.tx(), pose.ty(), pose.tz(),
            pose.qx(), pose.qy(), pose.qz(), pose.qw()
        ) {
            node.pose = pose; onDispose {}
        }
        // Cheap idempotent reference updates — they never overwrite gesture/frame-driver state,
        // and staying unkeyed keeps recomposed lambdas live (see ReticleNode below).
        SideEffect {
            node.visibleCameraTrackingStates = visibleCameraTrackingStates
            node.onPoseChanged = onPoseChanged
        }
        NodeLifecycle(node, content)
    }

    // ── HitResultNode ─────────────────────────────────────────────────────────────────────────────

    /**
     * A node that follows real-time AR hit-test results at the given view coordinates.
     *
     * On each [Frame] update, the node performs a hit test at ([xPx], [yPx]) in view space and
     * moves to the intersection with detected scene geometry. Useful for placement cursors or
     * interactive positioning UIs.
     *
     * ```kotlin
     * BoxWithConstraints {
     *     val centerX = constraints.maxWidth / 2f
     *     val centerY = constraints.maxHeight / 2f
     *     ARSceneView {
     *         HitResultNode(xPx = centerX, yPx = centerY) {
     *             CubeNode(size = Float3(0.05f))
     *         }
     *     }
     * }
     * ```
     *
     * **Defaults are plane-only ([#1891](https://github.com/sceneview/sceneview/issues/1891)).**
     * [point], [depthPoint], and [instantPlacementPoint] all default to `false` because
     * depth / feature-point hits before motion-stereo convergence return positions
     * extremely close to the camera (often <10 cm), which causes a child placement disc
     * to render as a fullscreen overlay that blanks the camera feed on session start. Opt
     * each filter back in explicitly once your scene is tracking-stable.
     *
     * [minCameraDistance] is an additional defensive floor (meters) — hits closer than this
     * are dropped, so even a re-enabled depth/point filter can't snap to the lens. Defaults
     * to `0.3f` (30 cm); pass `null` to disable.
     *
     * @param xPx                       View X coordinate in pixels for the hit test.
     * @param yPx                       View Y coordinate in pixels for the hit test.
     * @param planeTypes                Which plane types to include in results.
     * @param point                     Include [Point] trackable results. Default `false` (#1891).
     * @param depthPoint                Include depth-based hit results. Default `false` (#1891).
     * @param instantPlacementPoint     Include instant placement results. Default `false` (#1891).
     * @param trackingStates            Only accept results where the trackable has these states.
     * @param pointOrientationModes     Filter by point orientation mode.
     * @param planePoseInPolygon        Require the pose to lie inside the plane polygon.
     * @param minCameraDistance         Camera-to-hit floor (meters). Default `0.3f`; `null` to disable.
     * @param minCameraDistanceFromPlane Legacy plane-only distance gate. Prefer [minCameraDistance].
     * @param predicate                 Custom filter applied to each [HitResult].
     * @param refreshIntervalMs         Minimum interval (ms) between two ARCore hit tests. `0`
     *                                  (the default) runs the hit test every updated frame — the
     *                                  original behaviour; a positive value (e.g. `100` = 10 Hz)
     *                                  rate-limits the raycast. Live-updatable on recomposition
     *                                  (#3391).
     * @param apply                     Additional imperative configuration on [HitResultNodeImpl].
     * @param content                   Optional child nodes declared in a [NodeScope].
     */
    @Composable
    fun HitResultNode(
        xPx: Float,
        yPx: Float,
        planeTypes: Set<Plane.Type> = Plane.Type.entries.toSet(),
        point: Boolean = false,
        depthPoint: Boolean = false,
        instantPlacementPoint: Boolean = false,
        trackingStates: Set<TrackingState> = setOf(TrackingState.TRACKING),
        pointOrientationModes: Set<Point.OrientationMode> = setOf(
            Point.OrientationMode.ESTIMATED_SURFACE_NORMAL
        ),
        planePoseInPolygon: Boolean = true,
        minCameraDistance: Float? = 0.3f,
        minCameraDistanceFromPlane: Pair<Camera, Float>? = null,
        predicate: ((HitResult) -> Boolean)? = null,
        refreshIntervalMs: Long = 0L,
        apply: HitResultNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val node = remember(engine, xPx, yPx) {
            HitResultNodeImpl(
                engine = engine,
                xPx = xPx,
                yPx = yPx,
                planeTypes = planeTypes,
                point = point,
                depthPoint = depthPoint,
                instantPlacementPoint = instantPlacementPoint,
                trackingStates = trackingStates,
                pointOrientationModes = pointOrientationModes,
                planePoseInPolygon = planePoseInPolygon,
                minCameraDistance = minCameraDistance,
                minCameraDistanceFromPlane = minCameraDistanceFromPlane,
                predicate = predicate,
                refreshIntervalMs = refreshIntervalMs
            ).apply(apply)
        }
        // Not a `remember` key: the throttle is a live-writable var, so a changed rate must
        // re-rate the existing node, never destroy and re-create it (#3391).
        SideEffect {
            node.refreshIntervalMs = refreshIntervalMs
        }
        NodeLifecycle(node, content)
    }

    /**
     * A node that follows a custom real-time AR hit-test.
     *
     * Provide your own [hitTest] lambda for full control over which [HitResult] the node follows.
     *
     * @param hitTest   Invoked each frame with the current [Frame]; return the [HitResult] to
     *                  follow or `null` to keep the last known pose.
     * @param apply     Additional imperative configuration on [HitResultNodeImpl].
     * @param content   Optional child nodes declared in a [NodeScope].
     */
    @Composable
    fun HitResultNode(
        hitTest: HitResultNodeImpl.(Frame) -> HitResult?,
        apply: HitResultNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val node = remember(engine) {
            HitResultNodeImpl(engine = engine, hitTest = hitTest).apply(apply)
        }
        NodeLifecycle(node, content)
    }

    // ── ReticleNode ───────────────────────────────────────────────────────────────────────────────

    /**
     * Placement reticle — a **thin wrapper** over [HitResultNode] specialised for
     * "tap to place" UX (#1882).
     *
     * [ReticleNode] is a [HitResultNodeImpl] subclass: it delegates the whole
     * screen-coordinate hit test — including
     * [#1891](https://github.com/sceneview/sceneview/issues/1891)'s plane-only
     * defaults and the 30 cm [minCameraDistance] floor — to [HitResultNode]. The
     * only behaviour it adds is the [onHitResultChanged] callback. **Auto-hide on
     * no-hit comes for free** from [HitResultNode]: a `null` hit clears the
     * trackable, dropping `trackingState` out of the visible set, so a child
     * marker stops rendering with no manual visibility juggling.
     *
     * Use [ReticleNode] when you want a one-call callback on every hit change
     * (to drive "aim at a surface" hint text and capture the last-known hit on
     * tap-to-place). Use [HitResultNode] directly when you don't need that
     * callback, or want a fully custom `hitTest` lambda.
     *
     * Provide a visual marker as the [content] block — a small `CylinderNode`
     * disc, a `SphereNode`, or any other geometry — and it will follow the
     * reticle's pose, snapped to the surface normal that ARCore returned. See
     * `samples/android-demo` `ARPlacementDemo` for a reference implementation
     * paired with the corresponding tap-to-place handler.
     *
     * ```kotlin
     * var reticleHit by remember { mutableStateOf<HitResult?>(null) }
     * ARSceneView(
     *     modifier = Modifier.fillMaxSize(),
     *     onGestureListener = rememberOnGestureListener(
     *         onSingleTapConfirmed = { _, _ ->
     *             reticleHit?.createAnchor()?.let { placedAnchors.add(it) }
     *         }
     *     )
     * ) {
     *     ReticleNode(
     *         xPx = centerX, // constraints.maxWidth / 2f, in a BoxWithConstraints
     *         yPx = centerY,
     *         onHitResultChanged = { reticleHit = it }
     *     ) {
     *         CylinderNode(radius = 0.04f, height = 0.002f, materialInstance = reticleMaterial)
     *     }
     * }
     * ```
     *
     * @param xPx                       View X coordinate in pixels for the hit test (screen center
     *                                  on most placement UIs).
     * @param yPx                       View Y coordinate in pixels for the hit test.
     * @param planeTypes                Which plane types to include in results.
     * @param point                     Include [Point] trackable results. Default `false`
     *                                  (#1891 plane-only).
     * @param depthPoint                Include depth-based hit results. Default `false`
     *                                  (#1891 plane-only).
     * @param instantPlacementPoint     Include instant placement results — off by default for the
     *                                  reticle so the visible marker only appears on real geometry.
     * @param trackingStates            Only accept results where the trackable has these states.
     * @param pointOrientationModes     Filter by point orientation mode.
     * @param planePoseInPolygon        Require the pose to lie inside the plane polygon.
     * @param minCameraDistance         Camera-to-hit floor (meters). Default `0.3f`; `null` to disable.
     * @param minCameraDistanceFromPlane Legacy plane-only distance gate. Prefer [minCameraDistance].
     * @param predicate                 Custom filter applied to each candidate [HitResult].
     * @param onHitResultChanged        Invoked whenever the resolved hit changes (including
     *                                  `null` ↔ value transitions).
     * @param refreshIntervalMs         Minimum interval (ms) between two ARCore hit tests. `0`
     *                                  (the default) runs the hit test every updated frame — the
     *                                  original behaviour; a positive value (e.g. `100` = 10 Hz)
     *                                  rate-limits the raycast for the whole placement flow. The
     *                                  marker keeps easing between hits (#3391).
     * @param apply                     Additional imperative configuration on the underlying
     *                                  [ReticleNodeImpl].
     * @param content                   Optional child nodes (the visual marker geometry) declared
     *                                  in a [NodeScope].
     */
    @Composable
    fun ReticleNode(
        xPx: Float,
        yPx: Float,
        planeTypes: Set<Plane.Type> = Plane.Type.entries.toSet(),
        point: Boolean = false,
        depthPoint: Boolean = false,
        instantPlacementPoint: Boolean = false,
        trackingStates: Set<TrackingState> = setOf(TrackingState.TRACKING),
        pointOrientationModes: Set<Point.OrientationMode> = setOf(
            Point.OrientationMode.ESTIMATED_SURFACE_NORMAL
        ),
        planePoseInPolygon: Boolean = true,
        minCameraDistance: Float? = 0.3f,
        minCameraDistanceFromPlane: Pair<Camera, Float>? = null,
        predicate: ((HitResult) -> Boolean)? = null,
        onHitResultChanged: ((HitResult?) -> Unit)? = null,
        refreshIntervalMs: Long = 0L,
        apply: ReticleNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val node = remember(engine, xPx, yPx) {
            ReticleNodeImpl(
                engine = engine,
                xPx = xPx,
                yPx = yPx,
                planeTypes = planeTypes,
                point = point,
                depthPoint = depthPoint,
                instantPlacementPoint = instantPlacementPoint,
                trackingStates = trackingStates,
                pointOrientationModes = pointOrientationModes,
                planePoseInPolygon = planePoseInPolygon,
                minCameraDistance = minCameraDistance,
                minCameraDistanceFromPlane = minCameraDistanceFromPlane,
                predicate = predicate,
                onHitResultChanged = onHitResultChanged,
                refreshIntervalMs = refreshIntervalMs
            ).apply(apply)
        }
        // Keep the live `onHitResultChanged` callback in sync with the latest
        // composition — without this, a recomposed callback (e.g. closing over
        // fresh state) would never get invoked because the node held the
        // original lambda captured at remember time. Same for the hit-test rate:
        // it is a live-writable var, never a `remember` key, so changing it
        // re-rates the existing node instead of destroying it (#3391).
        SideEffect {
            node.onHitResultChanged = onHitResultChanged
            node.refreshIntervalMs = refreshIntervalMs
        }
        NodeLifecycle(node, content)
    }

    // ── PlacementReticle ──────────────────────────────────────────────────────────────────────────

    /**
     * Smoothed AR placement cursor (#2241 Sprint-1) — [ReticleNode] plus the two Depth Lab
     * `OrientedReticle` upgrades: per-frame **orientation smoothing** (slerp 0.75 by default, so
     * the disc doesn't jitter as ARCore refines the surface normal) and optional **depth-hit
     * acceptance** (`depthPoint = true`, lands on arbitrary geometry — requires the session depth
     * mode ≠ `DISABLED`; default off so a no-depth device matches [ReticleNode] exactly).
     *
     * When [content] is `null` the reticle ships its proven default visual: a thin
     * semi-transparent cyan disc (7 cm radius) that lies flush on the detected surface. Pass your
     * own [content] to replace it — the children follow the smoothed reticle pose.
     *
     * Auto-hide is inherited from [ReticleNode]: a `null` hit clears the trackable and the
     * children stop rendering, no visibility juggling needed. A `null` hit also resets the
     * smoothing, so the next surface is acquired verbatim instead of easing across the gap.
     *
     * ```kotlin
     * var reticleHit by remember { mutableStateOf<HitResult?>(null) }
     * PlacementReticle(
     *     xPx = centerX, // constraints.maxWidth / 2f, in a BoxWithConstraints
     *     yPx = centerY,
     *     onHitResultChanged = { reticleHit = it },
     * )
     * // on tap: reticleHit?.createAnchor()
     * ```
     *
     * @param xPx                    View X coordinate in pixels (screen centre on most UIs).
     * @param yPx                    View Y coordinate in pixels.
     * @param snapToPlane            `true` = plane-only (#1891 default); `false` = free
     *                               placement (adds feature-point hits, planes stay
     *                               in-polygon). Route project-specific acceptance
     *                               (e.g. a max-distance cap) through [predicate].
     * @param depthPoint             Also accept depth-based hits (needs depth mode enabled).
     * @param orientationSmoothing   Per-frame slerp fraction in `0..1` toward the hit
     *                               orientation (default 0.75 = Depth Lab; `1.0f` = raw).
     *                               Live-updatable on recomposition.
     * @param predicate              Custom acceptance filter for each candidate hit. When
     *                               set it REPLACES the built-in trackable-type / in-polygon
     *                               / tracking-state checks (only the camera-distance floor
     *                               still applies) — re-check any built-in condition you
     *                               still need inside it. Construction-time only — not
     *                               live-updatable on recomposition.
     * @param onHitResultChanged     Invoked on every hit change (including to/from `null`) —
     *                               drives AIMING/READY host state.
     * @param refreshIntervalMs      Minimum interval (ms) between two ARCore hit tests. `0` (the
     *                               default) runs the hit test every updated frame — the original
     *                               behaviour; a positive value (e.g. `100` = 10 Hz) rate-limits
     *                               the raycast. Independent of [orientationSmoothing], which
     *                               keeps damping every frame, so a throttled cursor still eases
     *                               rather than steps. Live-updatable on recomposition (#3391).
     * @param apply                  Additional imperative configuration on the node.
     * @param content                Custom visual; `null` = the built-in cyan disc.
     */
    @Composable
    fun PlacementReticle(
        xPx: Float,
        yPx: Float,
        snapToPlane: Boolean = true,
        depthPoint: Boolean = false,
        orientationSmoothing: Float = PlacementReticleNodeImpl.DEFAULT_ORIENTATION_SMOOTHING,
        predicate: ((HitResult) -> Boolean)? = null,
        onHitResultChanged: ((HitResult?) -> Unit)? = null,
        refreshIntervalMs: Long = 0L,
        apply: PlacementReticleNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val node = remember(engine, xPx, yPx, snapToPlane, depthPoint) {
            PlacementReticleNodeImpl(
                engine = engine,
                xPx = xPx,
                yPx = yPx,
                snapToPlane = snapToPlane,
                depthPoint = depthPoint,
                orientationSmoothing = orientationSmoothing,
                predicate = predicate,
                onHitResultChanged = onHitResultChanged,
                refreshIntervalMs = refreshIntervalMs
            ).apply(apply)
        }
        // Keep the recomposition-facing knobs live (see ReticleNode above / #2506).
        // `refreshIntervalMs` is deliberately NOT a `remember` key: re-rating an existing
        // reticle must never destroy and re-create it mid-placement (#3391).
        SideEffect {
            node.onHitResultChanged = onHitResultChanged
            node.orientationSmoothing = orientationSmoothing
            node.refreshIntervalMs = refreshIntervalMs
        }
        // ONE NodeLifecycle call site: branching between two NodeLifecycle calls on
        // `content != null` would destroy-and-reattach the remembered node when a host
        // flips between custom and default visuals across recompositions (the leaving
        // branch's dispose destroys the node the entering branch then attaches).
        NodeLifecycle(node, content ?: {
            // Built-in visual — the same disc PlacementScene ships. The material is
            // created once per loader and destroyed with the composable (#2458 class).
            val reticleMaterial = remember(materialLoader) {
                materialLoader.createUnlitColorInstance(DEFAULT_RETICLE_COLOR)
            }
            DisposableEffect(materialLoader, reticleMaterial) {
                onDispose { materialLoader.destroyMaterialInstance(reticleMaterial) }
            }
            // Thin disc — sits flush on the surface; the smoothed pose orients +Y
            // along the surface normal.
            CylinderNode(
                radius = RETICLE_RADIUS,
                height = RETICLE_HEIGHT,
                sideCount = RETICLE_SIDES,
                materialInstance = reticleMaterial
            )
        })
    }

    // ── DepthHitResultNode ────────────────────────────────────────────────────────────────────────

    /**
     * A node that follows real-time **depth-based** AR hit-test results at the given view
     * coordinates — Compose-idiomatic mirror of [HitResultNode] for placement against arbitrary
     * real-world geometry rather than against detected planes / points (#1814).
     *
     * On each [Frame] update, the node performs a depth hit test at ([xPx], [yPx]) in view space
     * via [io.github.sceneview.ar.arcore.hitTestDepth] and moves to the world-space surface point
     * under that pixel. Unlike [HitResultNode], a depth hit test resolves a point on *any* visible
     * geometry the depth camera can see (sofa, slope, cluttered desk) without waiting for ARCore
     * to grow a plane there, and the underlying [io.github.sceneview.ar.arcore.DepthHitResult]
     * carries a real surface normal — read it via [DepthHitResultNodeImpl.depthHitResult] if you
     * want to align the placed object with the surface orientation.
     *
     * Requires the session depth mode set to [com.google.ar.core.Config.DepthMode.AUTOMATIC] or
     * [com.google.ar.core.Config.DepthMode.RAW_DEPTH_ONLY]. When depth is unavailable, the node
     * keeps its last known pose (same fallback contract as [HitResultNode]).
     *
     * ```kotlin
     * ARSceneView(
     *     sessionConfiguration = { _, config ->
     *         config.depthMode = Config.DepthMode.AUTOMATIC
     *     }
     * ) {
     *     // centerX = constraints.maxWidth / 2f, in a BoxWithConstraints
     *     DepthHitResultNode(xPx = centerX, yPx = centerY) {
     *         CubeNode(size = Float3(0.05f))
     *     }
     * }
     * ```
     *
     * @param xPx       View X coordinate in pixels for the depth hit test.
     * @param yPx       View Y coordinate in pixels for the depth hit test.
     * @param apply     Additional imperative configuration on the underlying [DepthHitResultNodeImpl].
     * @param content   Optional child nodes declared in a [NodeScope].
     */
    @Composable
    fun DepthHitResultNode(
        xPx: Float,
        yPx: Float,
        apply: DepthHitResultNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null,
    ) {
        val node = remember(engine, xPx, yPx) {
            DepthHitResultNodeImpl(engine = engine, xPx = xPx, yPx = yPx).apply(apply)
        }
        NodeLifecycle(node, content)
    }

    /**
     * A node that follows depth-based AR hit-test results computed by a caller-supplied
     * [hitTest] lambda — lambda-overload sibling of the screen-pixel composable above
     * (#1844). Mirrors the 2-overload surface that [HitResultNode] already exposes
     * (`xPx/yPx` + custom-lambda) so apps can sample multiple pixels, raycast at a moving
     * reticle, or skip frames cheaply without subclassing [DepthHitResultNodeImpl].
     *
     * The [hitTest] lambda runs on the AR frame thread once per frame (when `update` is true)
     * and is expected to return `null` to keep the previous pose — same fallback semantics as
     * the screen-pixel overload.
     *
     * ```kotlin
     * DepthHitResultNode(
     *     hitTest = { frame ->
     *         // Sample a 3×3 grid and return the closest valid hit
     *         (-1..1).flatMap { dx -> (-1..1).map { dy -> dx to dy } }
     *             .mapNotNull { (dx, dy) -> frame.hitTestDepth(cx + dx * 8f, cy + dy * 8f) }
     *             .minByOrNull { it.distance }
     *     },
     * ) {
     *     CubeNode(size = Float3(0.05f))
     * }
     * ```
     *
     * @param hitTest Selector — receives the live [Frame] and returns a depth hit, or `null`.
     * @param apply   Additional imperative configuration on the underlying node.
     * @param content Optional child nodes declared in a [NodeScope].
     */
    @Composable
    fun DepthHitResultNode(
        hitTest: DepthHitResultNodeImpl.(Frame) -> io.github.sceneview.ar.arcore.DepthHitResult?,
        apply: DepthHitResultNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null,
    ) {
        val node = remember(engine) {
            DepthHitResultNodeImpl(engine = engine, hitTest = hitTest).apply(apply)
        }
        NodeLifecycle(node, content)
    }

    // ── AugmentedImageNode ────────────────────────────────────────────────────────────────────────

    /**
     * A node that tracks a detected [AugmentedImage] in the camera feed.
     *
     * The node's pose is updated to match the image's center pose while it is being tracked.
     * Optionally scales the node to match the physical image's real-world dimensions.
     *
     * Usage — show content over a magazine cover:
     * ```kotlin
     * ARSceneView(
     *     sessionConfiguration = { session, config ->
     *         config.augmentedImageDatabase = AugmentedImageDatabase(session).also { db ->
     *             db.addImage("cover", coverBitmap)
     *         }
     *     },
     *     onSessionUpdated = { session, _ ->
     *         detectedImages = session.getAllTrackables(AugmentedImage::class.java)
     *             .filter { it.trackingState == TrackingState.TRACKING }
     *     }
     * ) {
     *     detectedImages.forEach { image ->
     *         AugmentedImageNode(augmentedImage = image) {
     *             rememberModelInstance(modelLoader, "drone.glb")?.let { ModelNode(modelInstance = it) }
     *         }
     *     }
     * }
     * ```
     *
     * @param augmentedImage            The ARCore [AugmentedImage] to track.
     * @param applyImageScale           If `true`, scales the node to match the image's physical size.
     * @param visibleTrackingMethods    Tracking methods for which the node is visible.
     * @param onTrackingStateChanged    Callback when tracking state changes.
     * @param onTrackingMethodChanged   Callback when the tracking method changes.
     * @param onUpdated                 Callback invoked each frame while the image is updated.
     * @param apply                     Additional imperative configuration.
     * @param content                   Optional child nodes declared in a [NodeScope].
     */
    @Composable
    fun AugmentedImageNode(
        augmentedImage: AugmentedImage,
        applyImageScale: Boolean = false,
        visibleTrackingMethods: Set<TrackingMethod> = setOf(
            TrackingMethod.FULL_TRACKING, TrackingMethod.LAST_KNOWN_POSE
        ),
        onTrackingStateChanged: ((TrackingState) -> Unit)? = null,
        onTrackingMethodChanged: ((TrackingMethod) -> Unit)? = null,
        onUpdated: ((AugmentedImage) -> Unit)? = null,
        apply: AugmentedImageNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val node = remember(engine, augmentedImage) {
            AugmentedImageNodeImpl(
                engine = engine,
                augmentedImage = augmentedImage,
                applyImageScale = applyImageScale,
                visibleTrackingMethods = visibleTrackingMethods,
                onTrackingStateChanged = onTrackingStateChanged,
                onTrackingMethodChanged = onTrackingMethodChanged,
                onUpdated = onUpdated
            ).apply(apply)
        }
        SideEffect {
            node.applyImageScale = applyImageScale
            node.onTrackingStateChanged = onTrackingStateChanged
            node.onUpdated = onUpdated
        }
        NodeLifecycle(node, content)
    }

    // ── AugmentedFaceNode ─────────────────────────────────────────────────────────────────────────

    /**
     * A node that renders a 3D mesh aligned to a detected [AugmentedFace].
     *
     * Automatically updates the face mesh vertices and region poses each frame while
     * [AugmentedFace] tracking is active. Requires the session to be configured with
     * `AugmentedFaceMode.MESH3D` and the front camera.
     *
     * **Both `sessionFeatures` and `sessionCameraConfig` must be set.** `FRONT_CAMERA` only
     * makes the front camera eligible; the session stays on the default BACK camera until
     * `sessionCameraConfig = ::frontCameraConfig` actually selects a FRONT-facing config —
     * without it `AugmentedFaceMode.MESH3D` yields no trackables and no mesh ever appears.
     *
     * ```kotlin
     * ARSceneView(
     *     sessionFeatures = setOf(Session.Feature.FRONT_CAMERA),
     *     sessionCameraConfig = ::frontCameraConfig,
     *     sessionConfiguration = { _, config ->
     *         config.augmentedFaceMode = Config.AugmentedFaceMode.MESH3D
     *     },
     *     onSessionUpdated = { session, _ ->
     *         detectedFaces = session.getAllTrackables(AugmentedFace::class.java)
     *             .filter { it.trackingState == TrackingState.TRACKING }
     *     }
     * ) {
     *     detectedFaces.forEach { face ->
     *         AugmentedFaceNode(augmentedFace = face, meshMaterialInstance = faceMaterial)
     *     }
     * }
     * ```
     *
     * @param augmentedFace         The ARCore [AugmentedFace] to render.
     * @param meshMaterialInstance  Optional face material. Defaults to opaque unlit grey.
     * @param computeTangents       Whether to compute and upload per-vertex tangent
     *                              quaternions every frame. Required by PBR (lit) materials;
     *                              **set `false` when [meshMaterialInstance] is unlit**
     *                              (e.g. `materialLoader.createUnlitColorInstance(...)`)
     *                              to skip ~30 Hz of pure-waste Mikkelsen compute + JNI
     *                              roundtrip + buffer upload. Default `true` (#878 audit).
     * @param onTrackingStateChanged Callback when tracking state changes.
     * @param onUpdated             Callback invoked each frame while the face is updated.
     * @param apply                 Additional imperative configuration.
     * @param content               Optional child nodes declared in a [NodeScope]. They stay at the
     *                              scene's origin: only the mesh, `centerNode` and `regionNodes`
     *                              follow the face. For glasses or a hat, place a `Node` at
     *                              [AugmentedFace.getCenterPose].
     */
    @Composable
    fun AugmentedFaceNode(
        augmentedFace: AugmentedFace,
        meshMaterialInstance: MaterialInstance? = null,
        computeTangents: Boolean = true,
        onTrackingStateChanged: ((TrackingState) -> Unit)? = null,
        onUpdated: ((AugmentedFace) -> Unit)? = null,
        apply: AugmentedFaceNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val node = remember(engine, augmentedFace, computeTangents) {
            AugmentedFaceNodeImpl(
                engine = engine,
                augmentedFace = augmentedFace,
                meshMaterialInstance = meshMaterialInstance,
                computeTangents = computeTangents,
                onTrackingStateChanged = onTrackingStateChanged,
                onUpdated = onUpdated
            ).apply(apply)
        }
        SideEffect {
            node.onTrackingStateChanged = onTrackingStateChanged
            node.onUpdated = onUpdated
        }
        NodeLifecycle(node, content)
    }

    // ── CloudAnchorNode ───────────────────────────────────────────────────────────────────────────

    /**
     * A node that tracks an ARCore Cloud Anchor, enabling persistent AR experiences across devices
     * and sessions.
     *
     * After placing the node, call [CloudAnchorNodeImpl.host] to upload the anchor to the
     * Google Cloud ARCore API and receive a persistent cloud anchor ID.
     * To resolve a previously hosted anchor by ID, use [CloudAnchorNodeImpl.resolve] companion.
     *
     * ```kotlin
     * var resolved: Anchor? by remember { mutableStateOf(null) }
     *
     * ARSceneView(cloudAnchorMode = Config.CloudAnchorMode.ENABLED) {
     *     resolved?.let { CloudAnchorNode(anchor = it) { CubeNode(size = Float3(0.1f)) } }
     * }
     *
     * // Resolve a previously hosted anchor
     * DisposableEffect(session) {
     *     val request = session?.resolveCloudAnchorAsync("ua-...") { anchor, state ->
     *         if (!state.isError) resolved = anchor
     *     }
     *     onDispose { request?.cancel() }
     * }
     * ```
     *
     * @param anchor                  The local [Anchor] to associate with a cloud anchor.
     * @param cloudAnchorId           The cloud anchor ID if already resolved; `null` when hosting.
     * @param onTrackingStateChanged  Callback when tracking state changes.
     * @param onUpdated               Callback invoked each frame while the anchor is updated.
     * @param onHosted                Callback invoked when cloud hosting completes (success or fail).
     * @param apply                   Additional imperative configuration.
     * @param content                 Optional child nodes declared in a [NodeScope].
     */
    @Composable
    fun CloudAnchorNode(
        anchor: Anchor,
        cloudAnchorId: String? = null,
        onTrackingStateChanged: ((TrackingState) -> Unit)? = null,
        onUpdated: ((Anchor?) -> Unit)? = null,
        onHosted: ((cloudAnchorId: String?, state: com.google.ar.core.Anchor.CloudAnchorState) -> Unit)? = null,
        apply: CloudAnchorNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val ownNodePlacement = LocalOwnNodePlacement.current?.takeIf { it.result.anchor == anchor }
        val node = remember(engine, anchor) {
            CloudAnchorNodeImpl(
                engine = engine,
                anchor = anchor,
                cloudAnchorId = cloudAnchorId,
                onTrackingStateChanged = onTrackingStateChanged,
                onUpdated = onUpdated,
                onHosted = onHosted
            ).declared().also { it.ownNodePlacement = ownNodePlacement }.apply(apply)
        }
        SideEffect {
            node.onTrackingStateChanged = onTrackingStateChanged
            node.onUpdated = onUpdated
            node.onHosted = onHosted
        }
        NodeLifecycle(node, content)
    }

    // ── TrackableNode ─────────────────────────────────────────────────────────────────────────────

    /**
     * A generic node that tracks any ARCore [Trackable].
     *
     * The node is only visible while the trackable's state is within [visibleTrackingStates].
     * Useful for custom trackable types or when only the base tracking behavior is needed.
     *
     * @param trackable               The [Trackable] to follow.
     * @param visibleTrackingStates   States in which the node is rendered.
     * @param onTrackingStateChanged  Callback when tracking state changes.
     * @param onUpdated               Callback invoked each frame while the trackable is updated.
     * @param apply                   Additional imperative configuration.
     * @param content                 Optional child nodes declared in a [NodeScope].
     */
    @Composable
    fun <T : Trackable> TrackableNode(
        trackable: T,
        visibleTrackingStates: Set<TrackingState> = setOf(TrackingState.TRACKING),
        onTrackingStateChanged: ((TrackingState) -> Unit)? = null,
        onUpdated: ((T) -> Unit)? = null,
        apply: TrackableNodeImpl<T>.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val node = remember(engine, trackable) {
            TrackableNodeImpl<T>(
                engine = engine,
                visibleTrackingStates = visibleTrackingStates,
                onTrackingStateChanged = onTrackingStateChanged,
                onUpdated = onUpdated
            ).apply {
                this.trackable = trackable
                apply()
            }
        }
        SideEffect {
            // The remember key replaces the node when the trackable changes. Reassigning it
            // here would restore a native handle cleared by releaseSessionNodes on close.
            node.onTrackingStateChanged = onTrackingStateChanged
            node.onUpdated = onUpdated
        }
        NodeLifecycle(node, content)
    }

    // ── PlaneNode ─────────────────────────────────────────────────────────────────────────────────

    /**
     * A node anchored to a detected ARCore [Plane] (#1774).
     *
     * Sceneform + AR Foundation parity: where AR Foundation surfaces detected planes through
     * `ARPlaneManager` + a per-plane `ARPlane`, SceneView exposes one `PlaneNode` per tracked
     * [Plane]. The node follows the plane's [Plane.getCenterPose] every frame, so any child
     * content declared in the `content` block (a label, a snapped model, a debug marker) rides
     * the plane as ARCore refines its extents.
     *
     * Pair this with [rememberDetectedPlanes][io.github.sceneview.ar.arcore.rememberDetectedPlanes]
     * — the SceneView equivalent of `ARPlaneManager.planesChanged` — to declare one node per
     * detected plane reactively, without writing a `frame.getUpdatedTrackables(Plane::class.java)`
     * loop:
     *
     * ```kotlin
     * ARSceneView(onSessionCreated = { arSession = it }) {
     *     val planes by rememberDetectedPlanes(
     *         session = arSession,
     *         onAdded = { added -> detectedCount += added.size }
     *     )
     *     planes.forEach { plane ->
     *         PlaneNode(plane = plane) {
     *             rememberModelInstance(modelLoader, "marker.glb")?.let { ModelNode(modelInstance = it) }
     *         }
     *     }
     * }
     * ```
     *
     * The node is only visible while the plane's state is within [visibleTrackingStates] (default
     * [TrackingState.TRACKING] only), so a subsumed plane — merged into a larger coplanar plane,
     * see [io.github.sceneview.ar.arcore.subsumedBy] — naturally stops rendering.
     *
     * @param plane                   The ARCore [Plane] to follow.
     * @param visibleTrackingStates   States in which the node (and children) are rendered.
     * @param onTrackingStateChanged  Callback when the plane's tracking state changes.
     * @param onUpdated               Callback invoked each frame while the plane is updated.
     * @param apply                   Additional imperative configuration on the [PlaneNodeImpl].
     * @param content                 Optional child nodes declared in a [NodeScope].
     */
    @Composable
    fun PlaneNode(
        plane: Plane,
        visibleTrackingStates: Set<TrackingState> = setOf(TrackingState.TRACKING),
        onTrackingStateChanged: ((TrackingState) -> Unit)? = null,
        onUpdated: ((Plane) -> Unit)? = null,
        apply: PlaneNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val node = remember(engine, plane) {
            PlaneNodeImpl(
                engine = engine,
                plane = plane,
                visibleTrackingStates = visibleTrackingStates,
                onTrackingStateChanged = onTrackingStateChanged,
                onUpdated = onUpdated
            ).apply(apply)
        }
        SideEffect {
            node.onTrackingStateChanged = onTrackingStateChanged
            node.onUpdated = onUpdated
        }
        NodeLifecycle(node, content)
    }

    // ── ShadowReceiverPlane ───────────────────────────────────────────────────────────────────────

    /**
     * An invisible shadow-catcher surface bound to a detected ARCore [Plane] (#2241 Sprint-1).
     *
     * Port of ARCore Depth Lab's `ShadowReceiverMeshShader`: mounts a quad on the tracked plane
     * rendered with the `shadow_receiver` material (Filament `shadowMultiplier` — the idiomatic
     * equivalent of the Unity original's `Blend Zero SrcColor` multiplicative blending). The quad
     * itself is invisible: it only darkens the camera feed where a virtual object casts a shadow
     * onto it, so placed models read as grounded on the real floor. It follows the plane's center
     * pose and refined extents every frame, receives shadows, and never casts them.
     *
     * This is *not* a plane visualisation (no grid, no fill — see [PlaneNode] for that); declare
     * both on the same [Plane] if you want a visible overlay *and* grounded shadows ([PlaneNode]
     * carries no shadow receiver of its own, so the pair is safe).
     *
     * ```kotlin
     * ARSceneView(
     *     planeRenderer = true, // Marks can stay visible alongside a shadow catcher.
     *     onSessionCreated = { arSession = it },
     * ) {
     *     val planes by rememberDetectedPlanes(session = arSession)
     *     planes.forEach { plane ->
     *         ShadowReceiverPlane(plane = plane)
     *     }
     *     // A placed ModelNode casts the shadow (castShadows is on by default).
     * }
     * ```
     *
     * [ARSceneView] draws marks without receiving shadows. Use one [ShadowReceiverPlane]
     * per tracked plane, even while the marks are visible. [PlacementScene] already provides
     * these when `groundShadows` is true. Where the receivers of several planes cover the same
     * pixel, only the one in front darkens it (#6001).
     *
     * Shadows require a shadow-casting directional light — `ARSceneView`'s default
     * `ENVIRONMENTAL_HDR` light estimation provides one.
     *
     * @param plane                   The ARCore [Plane] to catch shadows on.
     * @param shadowIntensity         How much a fully-shadowed texel darkens the background, in
     *                                `0..1` (0 = invisible shadows, 1 = fully black). Default
     *                                [ShadowReceiverPlaneNodeImpl.DEFAULT_SHADOW_INTENSITY]
     *                                (= 0.6, the ARCore Depth Lab default). Recomposing with a
     *                                new value updates the material parameter live.
     * @param visibleTrackingStates   States in which the shadow mesh is rendered.
     * @param onTrackingStateChanged  Callback when the plane's tracking state changes.
     * @param onUpdated               Callback invoked each frame while the plane is updated.
     * @param apply                   Additional imperative configuration on the
     *                                [ShadowReceiverPlaneNodeImpl].
     * @param content                 Optional child nodes declared in a [NodeScope].
     */
    @Composable
    fun ShadowReceiverPlane(
        plane: Plane,
        shadowIntensity: Float = ShadowReceiverPlaneNodeImpl.DEFAULT_SHADOW_INTENSITY,
        visibleTrackingStates: Set<TrackingState> = setOf(TrackingState.TRACKING),
        onTrackingStateChanged: ((TrackingState) -> Unit)? = null,
        onUpdated: ((Plane) -> Unit)? = null,
        apply: ShadowReceiverPlaneNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val node = remember(engine, plane) {
            ShadowReceiverPlaneNodeImpl(
                engine = engine,
                materialLoader = materialLoader,
                plane = plane,
                shadowIntensity = shadowIntensity,
                visibleTrackingStates = visibleTrackingStates,
                onTrackingStateChanged = onTrackingStateChanged,
                onUpdated = onUpdated
            ).apply(apply)
        }
        SideEffect {
            node.shadowIntensity = shadowIntensity
            node.onTrackingStateChanged = onTrackingStateChanged
            node.onUpdated = onUpdated
        }
        NodeLifecycle(node, content)
    }

    // ── StreetscapeGeometryNode ───────────────────────────────────────────────────────────────────

    /**
     * A node that renders a [StreetscapeGeometry] mesh from the ARCore Geospatial Streetscape API.
     *
     * Requires `Config.StreetscapeGeometryMode.ENABLED` and `Config.GeospatialMode.ENABLED` to be
     * set in the ARCore session config. Obtain streetscape geometry from
     * [Frame.getUpdatedTrackables].
     *
     * ```kotlin
     * ARSceneView(
     *     sessionConfiguration = { _, config ->
     *         config.geospatialMode = Config.GeospatialMode.ENABLED
     *         config.streetscapeGeometryMode = Config.StreetscapeGeometryMode.ENABLED
     *     },
     *     onSessionUpdated = { session, _ ->
     *         geometries = session.getAllTrackables(StreetscapeGeometry::class.java)
     *             .filter { it.trackingState == TrackingState.TRACKING }
     *     }
     * ) {
     *     geometries.forEach { geo ->
     *         // Render only buildings, and only the higher-LOD ones:
     *         StreetscapeGeometryNode(
     *             streetscapeGeometry = geo,
     *             types = setOf(StreetscapeGeometry.Type.BUILDING),
     *             minQuality = StreetscapeGeometry.Quality.BUILDING_LOD_2,
     *             meshMaterialInstance = buildingMat
     *         )
     *     }
     * }
     * ```
     *
     * @param streetscapeGeometry     The [StreetscapeGeometry] mesh to render.
     * @param types                   Filter — only geometries whose [StreetscapeGeometry.getType]
     *                                is in this set render (#1772). Defaults to
     *                                `setOf(BUILDING, TERRAIN)` (no filtering). Set to
     *                                `setOf(BUILDING)` to drop the (often noisy) ground terrain
     *                                in dense urban scenes.
     * @param minQuality              Filter — geometries with a [StreetscapeGeometry.getQuality]
     *                                whose ordinal is lower than this enum's ordinal are skipped
     *                                (#1772). Default `Quality.NONE` (no filtering). Set to
     *                                `BUILDING_LOD_2` to render only the higher-LOD buildings and
     *                                save the frame-rate cliff on low-end devices. The ordering
     *                                used here is ARCore's declaration order:
     *                                `NONE < BUILDING_LOD_1 < BUILDING_LOD_2`.
     * @param meshMaterialInstance    Optional mesh material. Defaults to opaque unlit grey.
     * @param onTrackingStateChanged  Callback when tracking state changes.
     * @param onUpdated               Callback invoked each frame while the geometry is updated.
     * @param apply                   Additional imperative configuration.
     * @param content                 Optional child nodes declared in a [NodeScope].
     */
    @Composable
    fun StreetscapeGeometryNode(
        streetscapeGeometry: StreetscapeGeometry,
        types: Set<StreetscapeGeometry.Type> = setOf(
            StreetscapeGeometry.Type.BUILDING,
            StreetscapeGeometry.Type.TERRAIN
        ),
        minQuality: StreetscapeGeometry.Quality = StreetscapeGeometry.Quality.NONE,
        meshMaterialInstance: MaterialInstance? = null,
        onTrackingStateChanged: ((TrackingState) -> Unit)? = null,
        onUpdated: ((StreetscapeGeometry) -> Unit)? = null,
        apply: StreetscapeGeometryNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        // No-op composable when the geometry doesn't pass the filter (#1772). Logic centralised
        // in [streetscapeGeometryPasses] so it's exercised by pure-JVM unit tests.
        if (!streetscapeGeometryPasses(streetscapeGeometry, types, minQuality)) return

        val node = remember(engine, streetscapeGeometry) {
            StreetscapeGeometryNodeImpl(
                engine = engine,
                streetscapeGeometry = streetscapeGeometry,
                meshMaterialInstance = meshMaterialInstance,
                onTrackingStateChanged = onTrackingStateChanged,
                onUpdated = onUpdated
            ).apply(apply)
        }
        SideEffect {
            node.onTrackingStateChanged = onTrackingStateChanged
            node.onUpdated = onUpdated
        }
        NodeLifecycle(node, content)
    }

    // ── SceneMeshNode ─────────────────────────────────────────────────────────────────────────────

    /**
     * A composable scene-mesh node with [MeshClassification] semantics, providing ARKit
     * `ARMeshAnchor` parity on Android.
     *
     * Unlike [StreetscapeGeometryNode], [SceneMeshNode] exposes a [MeshClassification] label for
     * every face of the underlying mesh and lets you drive colour coding, physics layer masks, or
     * audio zones off the surface type. The same [onClassifiedFace] callback signature is used on
     * both Android (ARCore Streetscape Geometry) and iOS (ARKit Scene Reconstruction) so
     * classification-driven logic compiles unchanged on both platforms.
     *
     * ```kotlin
     * ARSceneView(
     *     sessionConfiguration = { _, config ->
     *         config.geospatialMode = Config.GeospatialMode.ENABLED
     *         config.streetscapeGeometryMode = Config.StreetscapeGeometryMode.ENABLED
     *     },
     *     onSessionUpdated = { session, _ ->
     *         geometries = session.getAllTrackables(StreetscapeGeometry::class.java)
     *             .filter { it.trackingState == TrackingState.TRACKING }
     *     }
     * ) {
     *     geometries.forEach { geo ->
     *         SceneMeshNode(
     *             streetscapeGeometry = geo,
     *             meshMaterialInstance = materialByClassification[geo.type.toMeshClassification()]
     *         )
     *     }
     * }
     * ```
     *
     * @param streetscapeGeometry     The [StreetscapeGeometry] mesh to render.
     * @param types                   Filter — only geometries whose [StreetscapeGeometry.getType]
     *                                is in this set are rendered. Defaults to all types.
     * @param minQuality              Filter — geometries whose quality ordinal is below this
     *                                value are skipped. Default [StreetscapeGeometry.Quality.NONE].
     * @param meshMaterialInstance    Optional mesh material. Defaults to opaque unlit grey.
     * @param onTrackingStateChanged  Callback when tracking state changes.
     * @param onUpdated               Callback invoked each frame while the geometry is updated.
     * @param onClassifiedFace        Invoked once per triangle face when the node is first built.
     *                                Receives the zero-based face index and its [MeshClassification].
     * @param apply                   Additional imperative configuration on the underlying node.
     * @param content                 Optional child nodes.
     */
    @Composable
    fun SceneMeshNode(
        streetscapeGeometry: StreetscapeGeometry,
        types: Set<StreetscapeGeometry.Type> = setOf(
            StreetscapeGeometry.Type.BUILDING,
            StreetscapeGeometry.Type.TERRAIN
        ),
        minQuality: StreetscapeGeometry.Quality = StreetscapeGeometry.Quality.NONE,
        meshMaterialInstance: MaterialInstance? = null,
        onTrackingStateChanged: ((TrackingState) -> Unit)? = null,
        onUpdated: ((StreetscapeGeometry) -> Unit)? = null,
        onClassifiedFace: ((faceIndex: Int, classification: MeshClassification) -> Unit)? = null,
        apply: SceneMeshNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        if (!streetscapeGeometryPasses(streetscapeGeometry, types, minQuality)) return

        val node = remember(engine, streetscapeGeometry) {
            SceneMeshNodeImpl(
                engine = engine,
                streetscapeGeometry = streetscapeGeometry,
                meshMaterialInstance = meshMaterialInstance,
                onTrackingStateChanged = onTrackingStateChanged,
                onUpdated = onUpdated,
                onClassifiedFace = onClassifiedFace,
            ).apply(apply)
        }
        SideEffect {
            node.onTrackingStateChanged = onTrackingStateChanged
            node.onUpdated = onUpdated
        }
        NodeLifecycle(node, content)
    }

    // ── TerrainAnchorNode ─────────────────────────────────────────────────────────────────────────

    /**
     * A composable wrapper for an already-resolved [TerrainAnchorNode][TerrainAnchorNodeImpl].
     *
     * **Resolution stays imperative.** `TerrainAnchorNode.resolve(engine, session, …)`
     * (the class in `io.github.sceneview.ar.node`) is async and may take seconds: it calls
     * Google Cloud's Geospatial service, and **every call is a billed request**. Start it
     * once — never once per frame — keep the returned future, cancel it when the screen
     * leaves, then pass the resolved instance to this composable so it lives inside the
     * scene tree like any other node:
     *
     * ```kotlin
     * val engine = rememberEngine()
     * val modelLoader = rememberModelLoader(engine)
     * val signpost = rememberModelInstance(modelLoader, "models/signpost.glb")
     * val mainHandler = remember { Handler(Looper.getMainLooper()) }
     * var anchorNode by remember { mutableStateOf<TerrainAnchorNode?>(null) }
     * // The request state is remembered: it is what stops a second resolve() from starting.
     * var request by remember { mutableStateOf<ResolveAnchorOnTerrainFuture?>(null) }
     * var screenActive by remember { mutableStateOf(true) }
     *
     * DisposableEffect(Unit) {
     *     onDispose {
     *         screenActive = false
     *         request?.cancel() // a pending resolve stops billing
     *     }
     * }
     *
     * ARSceneView(
     *     engine = engine,
     *     modelLoader = modelLoader,
     *     sessionConfiguration = { _, config -> config.geospatialMode = Config.GeospatialMode.ENABLED },
     *     onSessionUpdated = { session, _ ->
     *         val earth = session.earth
     *         if (request == null && earth != null && earth.trackingState == TrackingState.TRACKING) {
     *             request = TerrainAnchorNode.resolve(
     *                 engine = engine,
     *                 session = session,
     *                 latitude = 48.8584, longitude = 2.2945, altitudeAboveTerrain = 1.5,
     *                 // Identity = the model faces north (fine for a signpost). To face the
     *                 // user, pass earth.getGeospatialPose(pose).eastUpSouthQuaternion.
     *                 eusQuaternion = Quaternion(),
     *             ) { state, resolved ->
     *                 // Not guaranteed to run on the main thread: hop before touching state.
     *                 mainHandler.post {
     *                     if (screenActive && state == Anchor.TerrainAnchorState.SUCCESS && resolved != null) {
     *                         anchorNode = resolved
     *                     } else {
     *                         resolved?.destroy() // resolved after the screen was left: never add it
     *                     }
     *                 }
     *             }
     *         }
     *     },
     * ) {
     *     anchorNode?.let { anchor ->
     *         TerrainAnchorNode(node = anchor) {
     *             signpost?.let { ModelNode(modelInstance = it, scaleToUnits = 0.5f) }
     *         }
     *     }
     * }
     * ```
     *
     * Once composed, the node is owned by this composable: it is destroyed — and its anchor
     * detached — when it leaves composition. To resolve again (new coordinates, a "Clear"
     * button), cancel `request`, set it and `anchorNode` back to `null`.
     *
     * Requires `Config.GeospatialMode.ENABLED`, ARCore Cloud API key, ACCESS_FINE_LOCATION,
     * internet, and outdoor VPS coverage. 100-anchor cap (Terrain + Rooftop combined).
     *
     * @param node      The resolved [TerrainAnchorNodeImpl] returned by `TerrainAnchorNode.resolve(...)`.
     * @param apply     Additional imperative configuration applied once on first composition.
     * @param content   Optional child nodes declared in a [NodeScope].
     */
    @Composable
    fun TerrainAnchorNode(
        node: TerrainAnchorNodeImpl,
        apply: TerrainAnchorNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val attached = remember(node) { node.apply(apply) }
        NodeLifecycle(attached, content)
    }

    // ── RooftopAnchorNode ─────────────────────────────────────────────────────────────────────────

    /**
     * A composable wrapper for an already-resolved [RooftopAnchorNode][RooftopAnchorNodeImpl].
     *
     * Same usage pattern as [TerrainAnchorNode] — read its sample first: resolve **once**
     * (every call is a billed request), keep the future in remembered state, cancel it on
     * dispose, hop to the main thread in the callback, and destroy a node that resolves after
     * the screen was left. Only the call differs:
     *
     * ```kotlin
     * var request by remember { mutableStateOf<ResolveAnchorOnRooftopFuture?>(null) }
     * // …inside onSessionUpdated, guarded by `request == null` and Earth TRACKING:
     * request = RooftopAnchorNode.resolve(
     *     engine = engine,
     *     session = session,
     *     latitude = 48.8584, longitude = 2.2945, altitudeAboveRooftop = 1.0,
     *     eusQuaternion = Quaternion(),
     * ) { state, resolved ->
     *     mainHandler.post {
     *         if (screenActive && state == Anchor.RooftopAnchorState.SUCCESS && resolved != null) {
     *             anchorNode = resolved
     *         } else {
     *             resolved?.destroy()
     *         }
     *     }
     * }
     * // …inside the ARSceneView content:
     * anchorNode?.let { anchor ->
     *     RooftopAnchorNode(node = anchor) {
     *         signpost?.let { ModelNode(modelInstance = it, scaleToUnits = 0.5f) }
     *     }
     * }
     * ```
     *
     * The altitude argument is interpreted relative to the rooftop of the building at the
     * given lat/lng, falling back to terrain altitude when no building is detected.
     *
     * Requires `Config.GeospatialMode.ENABLED`, ARCore Cloud API key, ACCESS_FINE_LOCATION,
     * internet, and outdoor VPS coverage. 100-anchor cap (Terrain + Rooftop combined).
     *
     * @param node      The resolved [RooftopAnchorNodeImpl] returned by `RooftopAnchorNode.resolve(...)`.
     * @param apply     Additional imperative configuration applied once on first composition.
     * @param content   Optional child nodes declared in a [NodeScope].
     */
    @Composable
    fun RooftopAnchorNode(
        node: RooftopAnchorNodeImpl,
        apply: RooftopAnchorNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null
    ) {
        val attached = remember(node) { node.apply(apply) }
        NodeLifecycle(attached, content)
    }

    // ── DepthMeshNode ─────────────────────────────────────────────────────────────────────────────

    /**
     * Creates and remembers a [DepthMeshNodeImpl] that reifies the live ARCore environment depth
     * image as a renderable Filament mesh, with edge-discontinuity culling so triangles do not
     * stretch across depth jumps.
     *
     * The returned node is the SceneView equivalent of Google's
     * [arcore-depth-lab](https://github.com/googlesamples/arcore-depth-lab) `ScreenSpaceDepthMesh`.
     * Drop it inside an [ARSceneView] content block to let virtual objects cast shadows onto the
     * real world, to carry a scan/pulse material over real geometry, or to provide the geometry
     * for a depth-driven physics collider ([#1713](https://github.com/sceneview/sceneview/issues/1713)).
     *
     * Requires the session depth mode set to [com.google.ar.core.Config.DepthMode.AUTOMATIC] or
     * [com.google.ar.core.Config.DepthMode.RAW_DEPTH_ONLY] — without it the mesh stays empty.
     *
     * ```kotlin
     * ARSceneView(
     *     sessionConfiguration = { _, config ->
     *         config.depthMode = Config.DepthMode.AUTOMATIC
     *     }
     * ) {
     *     val depthMesh = rememberDepthMesh()                 // 5 Hz refresh
     *     DepthMeshNode(depthMesh)                            // adds it to the scene
     * }
     * ```
     *
     * @param refreshIntervalMs    Minimum interval, in ms, between two mesh rebuilds (default 200 ms).
     * @param stride               Pixel stride between depth samples used as vertices (default 4).
     *                             Higher = coarser mesh, faster rebuild.
     * @param edgeThresholdMeters  Depth-jump threshold above which the spanning triangle is culled
     *                             (default 0.10 m).
     * @param materialInstance     Optional material applied to the mesh. Defaults to an opaque
     *                             unlit grey surface. A transparent shadow receiver is a common choice.
     * @param onMeshRebuilt        Invoked on each rebuild with the freshly-computed
     *                             [DepthMeshSnapshot]. Use this to feed a downstream consumer
     *                             (physics collider, point-cloud exporter, debug overlay).
     */
    @Composable
    fun rememberDepthMesh(
        refreshIntervalMs: Long = DepthMeshNodeImpl.DEFAULT_REFRESH_INTERVAL_MS,
        stride: Int = io.github.sceneview.ar.arcore.DEFAULT_DEPTH_MESH_STRIDE,
        edgeThresholdMeters: Float =
            io.github.sceneview.ar.arcore.DEFAULT_DEPTH_EDGE_THRESHOLD_METERS,
        materialInstance: MaterialInstance? = null,
        builder: RenderableManager.Builder.() -> Unit = {},
        onMeshRebuilt: ((DepthMeshSnapshot) -> Unit)? = null,
    ): DepthMeshNodeImpl {
        val node = remember(engine) {
            DepthMeshNodeImpl(
                engine = engine,
                refreshIntervalMs = refreshIntervalMs,
                stride = stride,
                edgeThresholdMeters = edgeThresholdMeters,
                materialInstance = materialInstance,
                builder = builder,
                onMeshRebuilt = onMeshRebuilt,
            )
        }
        // Keep the live params in sync so a recomposition with new arguments rebinds without
        // recreating the underlying Filament buffers.
        SideEffect {
            node.refreshIntervalMs = refreshIntervalMs
            node.stride = stride
            node.edgeThresholdMeters = edgeThresholdMeters
            node.onMeshRebuilt = onMeshRebuilt
        }
        DisposableEffect(node) {
            onDispose {
                // Detaches the node from its parent and frees the entity + owned buffers. The
                // base ARSceneScope's nodeRemover already removes it from Filament's scene; this
                // covers the case where the caller held the node outside the composition.
                node.destroy()
            }
        }
        return node
    }

    /**
     * Adds a [DepthMeshNodeImpl] returned by [rememberDepthMesh] to the AR scene.
     *
     * Splitting the factory ([rememberDepthMesh]) from the scene-attach composable lets the
     * caller hold the node reference (to read [DepthMeshNodeImpl.latestSnapshot] for downstream
     * consumers like the #1713 physics collider) while still benefiting from the standard
     * lifecycle attach/detach.
     *
     * @param node      The depth mesh node returned by [rememberDepthMesh].
     * @param apply     Imperative configuration applied once on first composition.
     * @param content   Optional child nodes declared in a [NodeScope].
     */
    @Composable
    fun DepthMeshNode(
        node: DepthMeshNodeImpl,
        apply: DepthMeshNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null,
    ) {
        val attached = remember(node) { node.apply(apply) }
        NodeLifecycle(attached, content)
    }

    // ── PointCloudNode ────────────────────────────────────────────────────────────────────────────

    /**
     * Creates and remembers a [PointCloudNodeImpl] that renders ARCore's live tracking feature
     * points as an in-scene Filament point primitive — the SceneView equivalent of AR Foundation's
     * `ARPointCloudManager`.
     *
     * Each frame the node consumes [com.google.ar.core.Frame.acquirePointCloud], filters out
     * points below [confidenceThreshold], and uploads the survivors. The points are already in
     * world space, so the node stays at the scene origin. Use it for debug overlays, "scanning"
     * feedback, procedural-art demos, or to surface tracking quality to the user.
     *
     * ```kotlin
     * val materialLoader = rememberMaterialLoader(engine)
     * ARSceneView {
     *     val pointCloud = rememberPointCloud(
     *         materialInstance = materialLoader.createUnlitColorInstance(Color.Cyan),
     *     )
     *     PointCloudNode(pointCloud)
     * }
     * ```
     *
     * @param confidenceThreshold Minimum ARCore confidence in `[0, 1]` for a feature point to be
     *                            rendered (default
     *                            [PointCloudNodeImpl.DEFAULT_CONFIDENCE_THRESHOLD]).
     * @param refreshIntervalMs   Minimum interval, in ms, between two cloud rebuilds. `0` (the
     *                            default) rebuilds every tracked frame — the original behavior. A
     *                            positive value rate-limits the rebuild (and its per-frame
     *                            allocation), like [rememberDepthCollider] / [rememberDepthMesh].
     * @param materialInstance    Optional material for the points. Defaults to opaque unlit grey.
     *                            Use [MaterialLoader.createUnlitColorInstance] for a custom colour.
     * @param onPointCloudUpdated Invoked on each successful update with the filtered point
     *                            count. Use it to drive a tracking-quality indicator.
     */
    @Composable
    fun rememberPointCloud(
        confidenceThreshold: Float = PointCloudNodeImpl.DEFAULT_CONFIDENCE_THRESHOLD,
        refreshIntervalMs: Long = PointCloudNodeImpl.DEFAULT_REFRESH_INTERVAL_MS,
        materialInstance: MaterialInstance? = null,
        builder: RenderableManager.Builder.() -> Unit = {},
        onPointCloudUpdated: ((pointCount: Int) -> Unit)? = null,
    ): PointCloudNodeImpl {
        val node = remember(engine) {
            PointCloudNodeImpl(
                engine = engine,
                confidenceThreshold = confidenceThreshold,
                refreshIntervalMs = refreshIntervalMs,
                materialInstance = materialInstance,
                builder = builder,
                onPointCloudUpdated = onPointCloudUpdated,
            )
        }
        // Keep the live params in sync so a recomposition with new arguments rebinds without
        // recreating the underlying Filament buffers.
        SideEffect {
            node.confidenceThreshold = confidenceThreshold
            node.refreshIntervalMs = refreshIntervalMs
            node.onPointCloudUpdated = onPointCloudUpdated
        }
        DisposableEffect(node) {
            onDispose { node.destroy() }
        }
        return node
    }

    /**
     * Adds a [PointCloudNodeImpl] returned by [rememberPointCloud] to the AR scene.
     *
     * Splitting the factory ([rememberPointCloud]) from the scene-attach composable lets the
     * caller hold the node reference (to read [PointCloudNodeImpl.pointCount]) while still
     * benefiting from the standard lifecycle attach/detach.
     *
     * @param node    The point cloud node returned by [rememberPointCloud].
     * @param apply   Imperative configuration applied once on first composition.
     * @param content Optional child nodes declared in a [NodeScope].
     */
    @Composable
    fun PointCloudNode(
        node: PointCloudNodeImpl,
        apply: PointCloudNodeImpl.() -> Unit = {},
        content: (@Composable NodeScope.() -> Unit)? = null,
    ) {
        val attached = remember(node) { node.apply(apply) }
        NodeLifecycle(attached, content)
    }

    // ── DepthCollider ─────────────────────────────────────────────────────────────────────────────

    /**
     * Creates and remembers a [DepthCollider] (#1713) — a static physics collider built from the
     * live ARCore environment depth mesh.
     *
     * Virtual rigid bodies driven by [io.github.sceneview.node.PhysicsNode] can pass this collider
     * as their `floorProvider` to bounce off the **real** floor, table or wall instead of the
     * default static `floorY` plane. The collider is the SceneView equivalent of Google's
     * [arcore-depth-lab](https://github.com/googlesamples/arcore-depth-lab) `Collider` scene.
     *
     * Under the hood the collider is a thin wrapper over a hidden [DepthMeshNodeImpl] (same
     * primitive as [rememberDepthMesh]): each rebuild's vertex/index buffers are converted to
     * world-space triangles once, then per-frame, per-body lookups are cheap point-vs-triangle
     * math. Edge-discontinuity culling is inherited from the mesh — the collider does not stretch
     * "curtain" surfaces across depth jumps. The hidden mesh is **not rendered** because its
     * layer mask is empty. Set [renderMesh] to `true` if
     * you also want a visible depth surface (e.g. for debugging or shadow-receiver overlays).
     *
     * Requires the session depth mode set to [com.google.ar.core.Config.DepthMode.AUTOMATIC] or
     * [com.google.ar.core.Config.DepthMode.RAW_DEPTH_ONLY]. Without it the collider stays empty
     * and [io.github.sceneview.node.PhysicsBody] falls back to its static floor.
     *
     * ```kotlin
     * ARSceneView(
     *     sessionConfiguration = { _, config ->
     *         config.depthMode = Config.DepthMode.AUTOMATIC
     *     }
     * ) {
     *     val depthCollider = rememberDepthCollider(refreshIntervalMs = 200L)
     *     io.github.sceneview.node.PhysicsNode(
     *         node = ballNode,
     *         restitution = 0.7f,
     *         radius = 0.05f,
     *         floorProvider = depthCollider,
     *     )
     * }
     * ```
     *
     * @param refreshIntervalMs    Minimum interval, in ms, between two mesh rebuilds (default 200
     *                             ms = 5 Hz). Acceptance from #1713: "rebuild cost measured;
     *                             refresh interval keeps the frame budget green".
     * @param stride               Pixel stride between depth samples used as vertices. Default is
     *                             the same as [rememberDepthMesh].
     * @param edgeThresholdMeters  Depth-jump threshold above which the spanning triangle is culled.
     *                             Default matches the rendered depth mesh.
     * @param renderMesh           When `true`, the underlying [DepthMeshNodeImpl] is also rendered
     *                             (useful when you want to debug the collider visually, or to layer
     *                             a shadow-receiver material on top of the same geometry). When
     *                             `false` (default) the collider operates invisibly.
     */
    @Composable
    fun rememberDepthCollider(
        refreshIntervalMs: Long = DepthMeshNodeImpl.DEFAULT_REFRESH_INTERVAL_MS,
        stride: Int = io.github.sceneview.ar.arcore.DEFAULT_DEPTH_MESH_STRIDE,
        edgeThresholdMeters: Float =
            io.github.sceneview.ar.arcore.DEFAULT_DEPTH_EDGE_THRESHOLD_METERS,
        renderMesh: Boolean = false,
    ): DepthCollider {
        // Reuse rememberDepthMesh so the mesh node is fully lifecycle-managed by the existing
        // path (DisposableEffect destroys it on leave, ARScene's per-frame `update` call already
        // walks `childNodes.filterIsInstance<DepthMeshNode>()`).
        val meshNode = rememberDepthMesh(
            refreshIntervalMs = refreshIntervalMs,
            stride = stride,
            edgeThresholdMeters = edgeThresholdMeters,
        )

        val collider = remember(meshNode) { DepthCollider(meshNode) }

        // Attach the mesh node to the scene so ARScene's per-frame iteration picks it up. When
        // the caller doesn't want a visible mesh (default), apply a no-render layer so Filament
        // skips rasterising it but the AR frame thread still feeds it depth images. With layer
        // 0xFE we keep the renderable in the scene (so update() still fires) but exclude it from
        // both the default and IBL layers — the AR scene view's view layer masks all use the
        // lower nibble.
        DepthMeshNode(
            node = meshNode,
            apply = {
                if (!renderMesh) {
                    // Layer-mask trick: setLayerMask doesn't exist on the node itself but the
                    // underlying RenderableManager does. The next rebuild will overwrite the
                    // bounding box, but the layer mask survives because it's set via the
                    // renderable instance.
                    renderableManager.setLayerMask(renderableInstance, 0xFF, 0x00)
                }
            },
        )

        DisposableEffect(collider) {
            onDispose { collider.destroy() }
        }
        return collider
    }
}

// ── StreetscapeGeometry filter helpers (#1772) ────────────────────────────────────────────────────

/**
 * Pure-logic gate for [ARSceneScope.StreetscapeGeometryNode]'s `types` + `minQuality` filter
 * (#1772). Reads the underlying [StreetscapeGeometry.getType] / [StreetscapeGeometry.getQuality]
 * once and delegates to the JVM-friendly [streetscapeGeometryPasses] overload.
 *
 * Visible at file scope (not a `companion object` member) so it can be exercised without
 * spinning up the `ARSceneScope` constructor under unit tests.
 */
internal fun streetscapeGeometryPasses(
    streetscapeGeometry: StreetscapeGeometry,
    types: Set<StreetscapeGeometry.Type>,
    minQuality: StreetscapeGeometry.Quality
): Boolean = streetscapeGeometryPasses(
    actualType = streetscapeGeometry.type,
    actualQuality = streetscapeGeometry.quality,
    types = types,
    minQuality = minQuality
)

/**
 * JVM-friendly overload of [streetscapeGeometryPasses] taking the type/quality directly. ARCore's
 * `StreetscapeGeometry` is JNI-only — the constructor takes a native handle and is unmockable
 * under pure-JVM tests. This signature lets the test feed enum values without an instance, while
 * the production overload above is the one called from `ARSceneScope`.
 *
 * Rules:
 *  - The geometry's [StreetscapeGeometry.getType] must be in [types]. An empty set means
 *    "nothing matches" — the composable becomes a no-op for every geometry.
 *  - The geometry's [StreetscapeGeometry.getQuality] ordinal must be >= [minQuality].ordinal.
 *    ARCore declares quality in ascending order
 *    (`NONE < BUILDING_LOD_1 < BUILDING_LOD_2`), so the ordinal comparison maps directly to the
 *    documented "must be at least this good" semantics.
 */
internal fun streetscapeGeometryPasses(
    actualType: StreetscapeGeometry.Type,
    actualQuality: StreetscapeGeometry.Quality,
    types: Set<StreetscapeGeometry.Type>,
    minQuality: StreetscapeGeometry.Quality
): Boolean = actualType in types && actualQuality.ordinal >= minQuality.ordinal
