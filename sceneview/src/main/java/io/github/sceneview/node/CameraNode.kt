package io.github.sceneview.node

import android.view.MotionEvent
import com.google.android.filament.Camera
import com.google.android.filament.Camera.Projection
import com.google.android.filament.Engine
import com.google.android.filament.View
import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.Float4
import dev.romainguy.kotlin.math.Ray as MathRay
import io.github.sceneview.Entity
import io.github.sceneview.NULL_ENTITY
import io.github.sceneview.ViewportPadding
import io.github.sceneview.paddedViewport
import io.github.sceneview.utils.renderedProjectionTransform
import io.github.sceneview.utils.scaling
import io.github.sceneview.collision.HitResult
import io.github.sceneview.collision.MathHelper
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
import io.github.sceneview.math.toMatrix
import java.lang.ref.WeakReference

/** The lens of a camera nobody gave one, in millimetres. */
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
    override fun onComponentChanged() = requestRender()

    // A caller can explicitly choose either default, even while the stage owns the pose.
    private var callerFocalLength: Double? = null
    internal var stageFocalLength: Double? = null
        set(value) {
            field = value
            if (callerFocalLength == null) updateProjection()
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

    /** Reads Filament's focal length in metres. Assign a lens in millimetres, as in [setLensProjection]. */
    override var focalLength: Double
        get() = super.focalLength
        set(value) {
            callerFocalLength = value
            updateProjection(focalLength = value)
        }

    // Near = 5 cm
    private var _near = 0.01f//0.05f
    override var near: Float
        get() = super.near
        set(value) {
            _near = value
            updateProjection(near = value)
        }

    // Far = 1 km
    private var _far = 1000.0f
    override var far: Float
        get() = super.far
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
        val startPoint = Vector3()
        val endPoint = Vector3()
        unproject(Vector3(x, y, 0.0f), startPoint)
        unproject(Vector3(x, y, 1.0f), endPoint)
        val direction = Vector3.subtract(endPoint, startPoint)
        return Ray(startPoint, direction)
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

    private fun unproject(point: Vector3, dest: Vector3): Boolean {
        var x = point.x
        var y = point.y
        var z = point.z
        Preconditions.checkNotNull(dest, "Parameter \"dest\" was null.")
        val m = Matrix()
        Matrix.multiply(camera.renderedProjectionTransform.toMatrix(), viewTransform.toMatrix(), m)
        Matrix.invert(m, m)

        // Invert Y because screen Y points down and Sceneform Y points up.
        val vp = viewport ?: return false
        x -= vp.left
        y = (view?.surfaceHeight ?: vp.height) - vp.bottom - y

        // Normalize between -1 and 1.
        x = x / vp.width * 2.0f - 1.0f
        y = y / vp.height * 2.0f - 1.0f
        z = 2.0f * z - 1.0f
        var w = 1.0f
        dest.x = x * m.data[0] + y * m.data[4] + z * m.data[8] + w * m.data[12]
        dest.y = x * m.data[1] + y * m.data[5] + z * m.data[9] + w * m.data[13]
        dest.z = x * m.data[2] + y * m.data[6] + z * m.data[10] + w * m.data[14]
        w = x * m.data[3] + y * m.data[7] + z * m.data[11] + w * m.data[15]
        if (MathHelper.almostEqualRelativeAndAbs(w, 0.0f)) {
            dest.set(0f, 0f, 0f)
            return false
        }
        w = 1.0f / w
        dest.set(dest.scaled(w))
        return true
    }

    /**
     * Sets the projection matrix from the focal length.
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
        if (view != null) {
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
        super.setProjection(fovInDegrees, aspect, near, far, direction)
        // Built for this camera's own aspect ratio, the default: a new one keeps the field of view.
        val followsViewport = aspect == getViewPortAspect()
        rebuildCallerProjection = {
            if (followsViewport) setProjection(fovInDegrees, getViewPortAspect(), near, far, direction)
        }
    }

    override fun setLensProjection(focalLength: Double, aspect: Double, near: Double, far: Double) {
        super.setLensProjection(focalLength, aspect, near, far)
        rebuildCallerProjection = {}
    }

    override fun setCustomProjection(
        inProjection: Transform,
        near: Double,
        far: Double,
        inProjectionForCulling: Transform
    ) {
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
     * A projection written straight to the Filament [camera] cannot be seen from here and is
     * treated as the default lens.
     *
     * **Kept across a padding, not across a resize.** When the view changes size — the first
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
    internal var fileScaling: Float4? = null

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
        if (view != null) {
            setProjection(fovInDegrees, aspect, near.toDouble(), far.toDouble(), direction)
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
