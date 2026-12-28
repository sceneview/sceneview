package io.github.sceneview.node

import android.view.MotionEvent
import com.google.android.filament.Camera
import com.google.android.filament.Camera.Projection
import com.google.android.filament.Engine
import com.google.android.filament.View
import dev.romainguy.kotlin.math.Float2
import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.Float4
import dev.romainguy.kotlin.math.Ray as MathRay
import io.github.sceneview.Entity
import io.github.sceneview.NULL_ENTITY
import io.github.sceneview.ViewportPadding
import io.github.sceneview.framingVerticalFovDegrees
import io.github.sceneview.paddedViewport
import io.github.sceneview.utils.renderedProjectionTransform
import io.github.sceneview.utils.scaling
import io.github.sceneview.utils.setCustomProjection
import io.github.sceneview.collision.HitResult
import io.github.sceneview.collision.Matrix
import io.github.sceneview.collision.Preconditions
import io.github.sceneview.collision.Ray
import io.github.sceneview.collision.Vector3
import io.github.sceneview.ClippedViewports
import io.github.sceneview.clippedViewport
import io.github.sceneview.surfaceWidth
import io.github.sceneview.surfaceHeight
import io.github.sceneview.components.CameraComponent
import io.github.sceneview.math.Transform
import io.github.sceneview.math.toCollisionRay
import io.github.sceneview.math.toMatrix
import java.lang.ref.WeakReference

/** The lens of a camera nobody gave one, in millimeters. */
internal const val DEFAULT_FOCAL_LENGTH = 28.0

/**
 * Represents a virtual camera, which determines the perspective through which the scene is viewed.
 *
 * All other functionality in Node is supported. You can access the position and rotation of the
 * camera, assign a collision shape to it, or add children to it. Disabling the camera turns off
 * rendering.
 */
open class CameraNode(engine: Engine, entity: Entity) : Node(engine, entity), CameraComponent {

    /**
     * Every mutator inherited from [io.github.sceneview.components.CameraComponent] that changes what is drawn lands here, and asks the
     * scene for the frame that will show it. Under
     * [io.github.sceneview.FrameRatePolicy.OnDemand] — the default — nothing else would: a
     * Filament manager is write-only from here. A no-op while this node is not in a scene.
     */
    override fun onComponentChanged() {
        framingLensDirty = true
        requestRender()
    }

    // Read Filament's effective lens once per change. A settled fit checks it on every tick.
    private var framingLensDirty = true
    internal var framingFovDegrees: Double? = null
        private set
        get() {
            if (!framingLensDirty) return field
            if (!hasCameraComponent) return null
            val meters = focalLength
            field = when {
                // A file camera reports infinity. Filament can report a finite focal length
                // for a parallel projection set directly on an app camera.
                !meters.isFinite() || meters <= 0.0 -> null
                rebuildCallerProjection != null && camera.getProjectionMatrix(null)[15] == 1.0 -> null
                // Read back from a matrix: new clip planes can change the last bit, which is no new lens.
                else -> framingVerticalFovDegrees(meters).toFloat().toDouble()
            }
            framingLensDirty = false
            return field
        }

    /** A fit the app asks for itself also stands its own orthographic camera in front of the content. */
    internal val requestedFovDegrees: Double?
        get() = framingFovDegrees ?: focalLength.takeIf { it.isFinite() && it > 0.0 }?.let(::framingVerticalFovDegrees)

    /**
     * In millimeters. The caller's choice, or the file's for a glTF camera: a stage that owns the
     * pose never replaces either, even when it is the default.
     */
    private var callerFocalLength: Double? = null
    internal var stageFocalLength: Double? = null
        set(value) {
            field = value
            if (callerFocalLength == null && rebuildCallerProjection == null) updateProjection()
        }

    /** A projection supplied by the app includes its own planes. Rebuilding it would lose its lens. */
    internal fun setStageClipPlanes(near: Float, far: Float) {
        if (rebuildCallerProjection != null) return
        this.near = near
        this.far = far
    }

    /** The stage of a `SceneView` framed this camera: where it stands is nobody's choice. */
    internal var isFramedByStage = false

    // Weak: a camera that outlives its scene must not keep it.
    private var lastMover: WeakReference<Any>? = null
    private var lastMoverPose: Transform? = null

    /** Puts this camera at [pose], in the frame of its parent, for the [mover] of a `SceneView`. */
    internal fun moveFor(mover: Any, pose: Transform) {
        transform = pose
        if (lastMover?.get() !== mover) lastMover = WeakReference(mover)
        lastMoverPose = pose
    }

    /** Whether [mover] left this camera where it stands: nothing else has placed it since. */
    internal fun isWhereLeftBy(mover: Any): Boolean = lastMover?.get() === mover && lastMoverPose == transform

    /**
     * Reads the effective vertical focal length in meters, including any adjustment to fit a
     * glTF frame. An orthographic file camera has parallel rays and returns positive infinity.
     * Assign a perspective lens in millimeters, as in [setLensProjection].
     */
    override var focalLength: Double
        get() {
            val fileLens = callerFocalLength.takeIf { modelProjection != null }
            return if (fileLens != null && (view == null || fileLens.isInfinite())) fileLens / 1000.0
            else super.focalLength
        }
        set(value) {
            if (modelProjection != null) {
                return setLensProjection(value, getViewPortAspect(), perspectiveNear(_near, _far), _far.toDouble())
            }
            callerFocalLength = value
            updateProjection(focalLength = value)
        }

    private var _near = 0.01f
    override var near: Float
        get() = if (modelProjection != null && view == null) _near else super.near
        set(value) {
            _near = value
            updateProjection(near = value)
        }

    private var _far = 1000.0f
    override var far: Float
        get() = if (modelProjection != null && view == null) _far else super.far
        set(value) {
            _far = value
            updateProjection(far = value)
        }

    var view: View? = null
        private set
    val viewport get() = view?.viewport

    // A token rather than this node: weak viewport metadata must not retain its own View.
    private val viewportOwner = Any()

    // ARCameraNode always reports zero padding, so it never acquires a clipped viewport.
    internal var clipToContentPadding = false
        set(value) {
            if (field == value) return
            field = value
            refreshContentPadding()
        }

    /** Keeps manipulator sizing in sync with imperative, as well as Compose, padding writes. */
    internal var onViewportChanged: (() -> Unit)? = null

    internal fun resizeViewport(width: Int, height: Int) {
        val view = view ?: return
        // Preserve the original full-viewport resize path when clipping is disabled (also AR).
        if (!clipToContentPadding || contentPadding.isZero || !hasCameraComponent) {
            ClippedViewports.clear(view, viewportOwner)
            view.viewport = com.google.android.filament.Viewport(0, 0, width, height)
        } else {
            applyViewport(width, height)
        }
    }

    private fun applyViewport(
        surfaceWidth: Int = view?.surfaceWidth ?: 0,
        surfaceHeight: Int = view?.surfaceHeight ?: 0,
    ) {
        val view = view ?: return
        if (surfaceWidth <= 0 || surfaceHeight <= 0 || !hasCameraComponent) return
        if ((!clipToContentPadding || contentPadding.isZero) && ClippedViewports.get(view) == null) return
        val clipped = if (clipToContentPadding && !contentPadding.isZero) {
            clippedViewport(surfaceWidth, surfaceHeight, contentPadding)
        } else null
        ClippedViewports.set(view, camera, clipped, viewportOwner)
        val next = clipped?.toViewport()
            ?: com.google.android.filament.Viewport(0, 0, surfaceWidth, surfaceHeight)
        val previous = view.viewport
        if (previous.left != next.left || previous.bottom != next.bottom ||
            previous.width != next.width || previous.height != next.height) {
            view.viewport = next
            onViewportChanged?.invoke()
        }
    }

    private fun releaseViewport() {
        val view = view ?: return
        val coordinates = ClippedViewports.owned(view, viewportOwner) ?: return
        // Camera/model and view teardown have no ordering. Restore while the view is alive,
        // but always release metadata even if Engine.destroyView already invalidated it.
        runCatching {
            view.viewport = com.google.android.filament.Viewport(
                0, 0, coordinates.surfaceWidth, coordinates.surfaceHeight,
            )
            onViewportChanged?.invoke()
        }
        ClippedViewports.clear(view, viewportOwner)
    }

    // No rendered object
    override var isTouchable = false

    // Can receive touchable but not editable child events
    override var isEditable = false

    constructor(engine: Engine, camera: Camera.() -> Unit = {}) : this(
        engine = engine,
        // NULL_ENTITY, not EntityManager.create(): letting Node allocate is what marks the
        // entity as owned, so destroy() recycles its id instead of burning it (#2859).
        entity = NULL_ENTITY
    ) {
        engine.createCamera(entity).apply(camera)
        // The initializer can call Filament's lookAt or setModelMatrix directly.
        invalidateTransformCache()
    }

    /**
     * Tests to see if a ray starting from the screen/camera position is hitting any nodes within
     * the scene and returns a list of HitTestResults containing all of the nodes that were hit,
     * sorted by distance.
     *
     * Specify the camera/screen/view position where the hit ray will start from in screen
     * coordinates.
     *
     * @param xPx x view coordinate in pixels
     * @param yPx y view coordinate in pixels
     *
     * @return PickHitResult list for each nodes that was hit sorted by distance.
     * Empty if no nodes were hit.
     */
    @Deprecated(
        "Use collisionSystem.hitTest(xPx, yPx)",
        replaceWith = ReplaceWith(expression = "collisionSystem.hitTest(xPx, yPx)")
    )
    fun hitTest(xPx: Float, yPx: Float): List<HitResult> = hitTest(screenPointToRay(xPx, yPx))

    /**
     * Tests to see if a ray starting from the screen/camera position is hitting any nodes within
     * the scene and returns a list of HitTestResults containing all of the nodes that were hit,
     * sorted by distance.
     *
     * Specify the camera/screen/view position where the hit ray will start from in screen
     * coordinates.
     *
     * @param xViewPercent x view coordinate in percent (0 = left, 0.5 = center, 1 = right)
     * @param yViewPercent y view coordinate in pixels (0 = top, 0.5 = center, 1 = bottom)
     *
     * @return PickHitResult list for each nodes that was hit sorted by distance.
     * Empty if no nodes were hit.
     */
    @Deprecated(
        "Use view.hitTest(viewPosition)",
        replaceWith = ReplaceWith(expression = "collisionSystem.hitTest(viewPosition)")
    )
    fun hitTestView(xViewPercent: Float = 0.5f, yViewPercent: Float = 0.5f): List<HitResult> {
        val vp = viewport ?: return emptyList()
        return hitTest((view?.surfaceWidth ?: vp.width) * xViewPercent,
            (view?.surfaceHeight ?: vp.height) * yViewPercent)
    }

    /**
     * Tests to see if a ray starting from the screen/camera position is hitting any nodes within
     * the scene and returns a list of HitTestResults containing all of the nodes that were hit,
     * sorted by distance.
     *
     * Specify the camera/screen/view position where the hit ray will start from in screen
     * coordinates.
     *
     * @param motionEvent view motion event
     *
     * @return PickHitResult list for each nodes that was hit sorted by distance.
     * Empty if no nodes were hit.
     */
    @Deprecated(
        "Use view.hitTest(motionEvent)",
        replaceWith = ReplaceWith(expression = "collisionSystem.hitTest(motionEvent)")
    )
    fun hitTest(motionEvent: MotionEvent) = hitTest(motionEvent.x, motionEvent.y)

    /**
     * Tests to see if a ray is hitting any nodes within the scene and returns a list of
     * HitTestResults containing all of the nodes that were hit, sorted by distance.
     *
     * @param ray The ray to use for the test.
     *
     * @return PickHitResult list for each nodes that was hit sorted by distance.
     * Empty if no nodes were hit.
     */
    @Deprecated(
        "Use collisionSystem.hitTest(ray)",
        replaceWith = ReplaceWith(expression = "collisionSystem.hitTest(ray)")
    )
    fun hitTest(ray: Ray): List<HitResult> {
        val cs = collisionSystem ?: return emptyList()
        val o = ray.getOrigin()
        val d = ray.getDirection()
        return cs.hitTest(MathRay(
            origin = Float3(o.x, o.y, o.z),
            direction = Float3(d.x, d.y, d.z)
        ))
    }

    @Deprecated(
        "Use view.motionEventToRay(motionEvent)",
        replaceWith = ReplaceWith(expression = "view.motionEventToRay(motionEvent)")
    )
    fun motionEventToRay(motionEvent: MotionEvent): Ray {
        Preconditions.checkNotNull(motionEvent, "Parameter \"motionEvent\" was null.")
        val index = motionEvent.actionIndex
        return screenPointToRay(motionEvent.getX(index), motionEvent.getY(index))
    }

    /**
     * Calculates a ray in world space going from the near-plane of the camera and going through a
     * point in screen space.
     *
     * Screen space is in Android device screen coordinates: TopLeft = (0, 0),  BottomRight =
     * (Screen Width, Screen Height).
     * The device coordinate space is unaffected by the orientation of the device.
     *
     * @param x X position in device screen coordinates.
     * @param y Y position in device screen coordinates.
     */
    @Deprecated(
        message = "Use view.screenToRay(x,y)",
        replaceWith = ReplaceWith(expression = "view.screenToRay(x,y)")
    )
    fun screenPointToRay(x: Float, y: Float): Ray {
        val view = view ?: return Ray(Vector3(), Vector3())
        return viewToRay(Float2(x / view.surfaceWidth, 1f - y / view.surfaceHeight)).toCollisionRay()
    }

    /**
     * Convert a point from world space into screen space.
     *
     * The X value is negative when the point is left of the viewport, between 0 and the width of
     * the [io.github.sceneview.SceneView] when the point is within the viewport, and greater than
     * the width when the point is to the right of the viewport.
     *
     *
     * The Y value is negative when the point is below the viewport, between 0 and the height of
     * the [io.github.sceneview.SceneView] when the point is within the viewport, and greater than
     * the height when the point is above the viewport.
     *
     * The Z value is always 0 since the return value is a 2D coordinate.
     *
     * @param point the point in world space to convert
     * @return a new vector that represents the point in screen-space.
     */
    @Deprecated(
        "Use view.worldToScreen(point)",
        replaceWith = ReplaceWith(expression = "view.worldToScreen(point)")
    )
    fun worldToScreenPoint(point: Vector3): Vector3 {
        val m = Matrix()
        Matrix.multiply(camera.renderedProjectionTransform.toMatrix(), viewTransform.toMatrix(), m)
        val x = point.x
        val y = point.y
        val z = point.z
        var w = 1.0f

        // Multiply the world point.
        val screenPoint = Vector3()
        screenPoint.x = x * m.data[0] + y * m.data[4] + z * m.data[8] + w * m.data[12]
        screenPoint.y = x * m.data[1] + y * m.data[5] + z * m.data[9] + w * m.data[13]
        w = x * m.data[3] + y * m.data[7] + z * m.data[11] + w * m.data[15]

        // To clipping space.
        screenPoint.x = (screenPoint.x / w + 1.0f) * 0.5f
        screenPoint.y = (screenPoint.y / w + 1.0f) * 0.5f

        // To screen space.
        val vp = viewport ?: return screenPoint
        screenPoint.x = screenPoint.x * vp.width + vp.left
        screenPoint.y = screenPoint.y * vp.height

        // Invert Y because screen Y points down and Sceneform Y points up.
        screenPoint.y = (view?.surfaceHeight ?: vp.height) - vp.bottom - screenPoint.y
        return screenPoint
    }

    /**
     * Updates the projection for a new viewport. A [ModelNode.cameraNodes] camera fits the
     * original frame or reapplies the app's projection unless given a new focal length.
     *
     * @param focalLength lens's focal length in millimeters. `focalLength` > 0
     * @param aspect aspect ratio width/height. `aspect` > 0
     * @param near distance in world units from the camera to the near plane.
     * The near plane's position in view space is z = -`near`.
     * Precondition:
     * `near` > 0 for [Projection.PERSPECTIVE] or
     * `near` != `far` for [Projection.ORTHO].
     * @param far distance in world units from the camera to the far plane.
     * The far plane's position in view space is z = -`far`.
     * Precondition:
     * `far` > `near`
     * for [Projection.PERSPECTIVE] or
     * `far` != `near`
     * for [Projection.ORTHO].
     */
    open fun updateProjection(
        focalLength: Double = callerFocalLength ?: stageFocalLength ?: DEFAULT_FOCAL_LENGTH,
        near: Float = _near,
        far: Float = _far,
        aspect: Double = getViewPortAspect()
    ) {
        val projection = modelProjection
        if (projection != null) {
            if (focalLength != callerFocalLength) {
                return setLensProjection(focalLength, aspect, perspectiveNear(near, far), far.toDouble())
            }
            _near = near
            _far = far
            projection.project(camera, aspect, near.toDouble(), far.toDouble())
            onComponentChanged()
        } else if (view != null) {
            setLensProjection(focalLength, aspect, near.toDouble(), far.toDouble())
        }
        // The lens built this projection, not a caller: a later padding may rebuild it.
        rebuildCallerProjection = null
        applyContentPadding()
    }

    /**
     * Rebuilds, for a new visible area, a projection set through one of the `set…Projection`
     * functions. Does nothing when only the caller can: orthographic, custom matrix, hand-set lens
     * or explicit aspect. `null` while the camera holds the default lens of [updateProjection].
     */
    private var rebuildCallerProjection: (() -> Unit)? = null

    override fun setProjection(
        projection: Camera.Projection,
        left: Double,
        right: Double,
        bottom: Double,
        top: Double,
        near: Double,
        far: Double
    ) {
        if (modelProjection != null) {
            return setModelProjection(near, far, projection == Projection.ORTHO) { lens, _, n, f ->
                // A perspective frustum specifies extents at the original near plane.
                // Preserve each ray, including the offset of an asymmetric frustum.
                val scale = if (projection == Projection.PERSPECTIVE && near > 0.0) n / near else 1.0
                lens.setProjection(projection, left * scale, right * scale, bottom * scale, top * scale, n, f)
            }
        }
        super.setProjection(projection, left, right, bottom, top, near, far)
        rebuildCallerProjection = {}
    }

    override fun setProjection(
        fovInDegrees: Double,
        aspect: Double,
        near: Double,
        far: Double,
        direction: Camera.Fov
    ) {
        if (modelProjection != null) {
            val followsViewport = aspect == getViewPortAspect()
            return setModelProjection(near, far) { lens, viewport, n, f ->
                lens.setProjection(fovInDegrees, if (followsViewport) viewport else aspect, n, f, direction)
            }
        }
        super.setProjection(fovInDegrees, aspect, near, far, direction)
        // Built for this camera's own aspect ratio, the default: a new one keeps the field of view.
        val followsViewport = aspect == getViewPortAspect()
        rebuildCallerProjection = {
            if (followsViewport) setProjection(fovInDegrees, getViewPortAspect(), near, far, direction)
        }
    }

    override fun setLensProjection(focalLength: Double, aspect: Double, near: Double, far: Double) {
        if (modelProjection != null) {
            val followsViewport = aspect == getViewPortAspect()
            return setModelProjection(near, far) { lens, viewport, n, f ->
                lens.setLensProjection(focalLength, if (followsViewport) viewport else aspect, n, f)
            }
        }
        super.setLensProjection(focalLength, aspect, near, far)
        rebuildCallerProjection = {}
    }

    override fun setCustomProjection(
        inProjection: Transform,
        near: Double,
        far: Double,
        inProjectionForCulling: Transform
    ) {
        if (modelProjection != null) {
            return setModelProjection(near, far, inProjection.w.w == 1f) { lens, _, n, f ->
                lens.setCustomProjection(inProjection, n, f, inProjectionForCulling)
            }
        }
        super.setCustomProjection(inProjection, near, far, inProjectionForCulling)
        rebuildCallerProjection = {}
    }

    /**
     * The part of the viewport that something else covers, in pixels from each edge. **What is
     * left is this camera's viewport**: the optical centre moves to the centre of the visible
     * area and the lens's field of view spans it, while the scene keeps drawing on the whole
     * surface, under the padding too by default.
     *
     * To change the visible area, keep SceneView full size and animate `contentPadding`; never
     * resize the composable for an animated bar or a full-screen toggle. Add
     * `SceneView(clipToContentPadding = true)` when opaque UI covers the padded pixels and the
     * GPU should skip them. Then the viewport itself is inset, the lens uses its aspect, and
     * scaling/shift are identity. Outside pixels are undefined. An AR camera ignores both.
     *
     * This offsets the **projection** — Filament's `Camera.setScaling` / `setShift`, which this
     * property owns while it is not [ViewportPadding.Zero]. The camera's pose is never touched, so
     * an orbit the user dragged to survives, and no bounds are needed. Everything that reads this
     * camera follows: [getViewPortAspect] is the visible area's aspect ratio, so
     * [io.github.sceneview.fitCameraToBounds], `frameToBounds` and `autoFitContent` frame inside
     * the visible area, and `viewToRay` / `worldToView` / `View.screenToRay` keep a touch under
     * the finger.
     *
     * Set it every frame to animate it: the mapping is linear, so a padding that follows a panel
     * moves the subject on the panel's own curve. `SceneView(contentPadding = …)` writes it for
     * you.
     *
     * ## Which projection it keeps
     *
     * - The default lens ([focalLength], [updateProjection]) is rebuilt for the visible area.
     * - A field of view set with [setProjection] is kept: when it was built for this camera's own
     *   aspect ratio (the default), it is rebuilt with the same field of view for the new one.
     * - An orthographic, custom or explicit-aspect projection is left exactly as it was set. Only
     *   the scaling and the shift are applied on top, so rebuild it at [getViewPortAspect] when
     *   the padding changes that ratio, or it is drawn stretched.
     *
     * A projection written straight to the Filament [camera] is lost on the next rebuild.
     *
     * **On [ModelNode.cameraNodes]** the file lens or its replacement survives both padding and
     * resize. On other cameras, when the view changes size — the first
     * layout, a rotation, split-screen — `SceneView` calls [updateProjection], which rebuilds the
     * default lens for the new size, as it did before this property existed. A projection you set
     * yourself is gone from there: set it again after a resize.
     *
     * ## Where it does not apply
     *
     * - An AR camera ignores it: its projection is the physical camera's, and shifting it would
     *   pull virtual content away from the real world.
     * - A recording or a mirror of the view (`SurfaceMirrorer`) draws the same camera, so it gets
     *   the padded picture — the subject off-centre in the recorded frame.
     */
    open var contentPadding: ViewportPadding = ViewportPadding.Zero
        set(value) {
            if (field == value) return
            field = value
            refreshContentPadding()
        }

    private fun refreshContentPadding() {
        // A glTF model may destroy the camera component before its view releases the padding.
        if (!hasCameraComponent) {
            releaseViewport()
            return
        }
        applyViewport()
        val rebuild = rebuildCallerProjection ?: return updateProjection()
        if (view != null) rebuild()
        applyContentPadding()
    }

    /**
     * `false` once this node is destroyed or its Filament camera component was destroyed under it.
     * By entity, never through `camera`: that getter throws when the component is absent.
     */
    private val hasCameraComponent: Boolean
        get() = !isDestroyed && engine.getCameraComponent(entity) != null

    /**
     * What gltfio wrote as the scaling of a camera of a glTF file: the aspect ratio of that file. The lens
     * has the one of the view, so [setView] takes it away. Any other scaling is the app's, and stays.
     */
    private var fileScaling: Float4? = null

    // Only a model camera owns a persistent projection. Keep the two clip planes independent
    // so changing either one leaves the current field of view or orthographic bounds alone.
    private var modelProjection: ModelProjection? = null

    internal fun useFileLens(lens: GltfCameraLens) {
        fileScaling = lens.scaling
        _near = lens.near
        _far = lens.far
        callerFocalLength = lens.focalMillimeters
        modelProjection = lens
    }

    private fun setModelProjection(
        near: Double,
        far: Double,
        orthographic: Boolean = false,
        projection: ModelProjection,
    ) {
        val lens = camera
        projection.project(lens, getViewPortAspect(), near, far)
        _near = near.toFloat()
        _far = far.toFloat()
        callerFocalLength = if (orthographic) Double.POSITIVE_INFINITY else lens.focalLength * 1000.0
        modelProjection = projection
        onComponentChanged()
        applyContentPadding()
    }

    // A glTF orthographic camera can start at zero. Perspective requires a positive distance.
    private fun perspectiveNear(near: Float, far: Float): Double =
        if (modelProjection != null && near == 0f) minOf(0.01, far * 0.5) else near.toDouble()

    /** `true` once a non-zero [contentPadding] wrote the camera's scaling and shift. */
    private var ownsPostProjection = false

    /**
     * Pushes [contentPadding] onto the Filament camera for the current viewport. Until a padding is
     * set, the scaling and the shift are never written: a caller that drives `setScaling` /
     * `setShift` itself keeps them.
     */
    private fun applyContentPadding() {
        if (contentPadding.isZero && !ownsPostProjection) return
        val vp = viewport ?: return
        val padded = paddedViewport(vp.width, vp.height,
            if (view?.let(ClippedViewports::get) != null) ViewportPadding.Zero else contentPadding)
        camera.setScaling(padded.scaleX, padded.scaleY)
        camera.setShift(padded.shiftX, padded.shiftY)
        ownsPostProjection = !contentPadding.isZero
        onComponentChanged()
    }

    /**
     * Sets the projection matrix from the field-of-view.
     *
     * @param fovInDegrees full field-of-view in degrees.
     * 0 < `fovInDegrees` < 180
     * @param aspect aspect ratio width/height. `aspect` > 0
     * @param near distance in world units from the camera to the near plane.
     * The near plane's position in view space is z = -`near`.
     * Precondition:
     * `near` > 0 for [Projection.PERSPECTIVE] or
     * `near` != `far` for [Projection.ORTHO].
     * @param far distance in world units from the camera to the far plane.
     * The far plane's position in view space is z = -`far`.
     * Precondition:
     * `far` > `near`
     * for [Projection.PERSPECTIVE] or
     * `far` != `near`
     * for [Projection.ORTHO].
     * @param direction direction of the field-of-view parameter.
     *
     * These parameters are silently modified to meet the preconditions above.
     */
    fun setProjection(
        fovInDegrees: Double,
        near: Float = _near,
        far: Float = _far,
        direction: Camera.Fov = Camera.Fov.VERTICAL,
        aspect: Double = getViewPortAspect(),
    ) {
        if (view != null || modelProjection != null) {
            setProjection(fovInDegrees, aspect, perspectiveNear(near, far), far.toDouble(), direction)
        }
    }

    override fun destroy() {
        if (isDestroyed) return
        // By entity, never through `camera`: that getter throws once the component is gone, and
        // a glTF camera's component (ModelNode.cameraNodes) is torn down by
        // `ModelLoader.destroyModel` — which `rememberModelInstance` may run before this node's
        // own disposal, the two have no ordering (#3937). Filament makes it a no-op when absent.
        releaseViewport()
        onViewportChanged = null
        if (!preserveModelComponents) runCatching { engine.destroyCameraComponent(entity) }

        super.destroy()
    }

    fun setView(view: View) {
        if (this.view !== view) releaseViewport()
        this.view = view
        fileScaling?.let { if (camera.scaling == it) camera.setScaling(1.0, 1.0) }
        fileScaling = null
        applyViewport()
        updateProjection()
    }

    /**
     * Width / height of the visible area: the full viewport minus [contentPadding], or the
     * clipped viewport itself (padding is never subtracted twice).
     * `1` until the surface has a size. An AR camera has no padding, so this is always its
     * viewport's own ratio.
     */
    fun getViewPortAspect() =
        viewport?.let {
            if (view?.let(ClippedViewports::get) != null) it.width.toDouble() / it.height
            else paddedViewport(it.width, it.height, contentPadding).aspect
        }
            ?.takeIf { it.isFinite() && it > 0.0 }
            ?: 1.0
}
