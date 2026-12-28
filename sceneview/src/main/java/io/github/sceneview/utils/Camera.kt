package io.github.sceneview.utils

import com.google.android.filament.Camera
import com.google.android.filament.Camera.Projection
import kotlin.math.pow
import dev.romainguy.kotlin.math.Float2
import dev.romainguy.kotlin.math.Float4
import dev.romainguy.kotlin.math.Ray
import dev.romainguy.kotlin.math.inverse
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.Transform
import io.github.sceneview.math.copyColumnsInto
import io.github.sceneview.math.quaternion
import io.github.sceneview.math.toColumnsDoubleArray
import io.github.sceneview.math.toDirection
import io.github.sceneview.math.toFloat4
import io.github.sceneview.math.toTransform
import io.github.sceneview.math.viewToRay as coreViewToRay
import io.github.sceneview.math.viewToWorld as coreViewToWorld
import io.github.sceneview.math.worldToView as coreWorldToView
import io.github.sceneview.ClippedViewports
import io.github.sceneview.postProjectionTransform
import kotlin.math.abs
import kotlin.math.log2

/**
 * Main-thread scratch buffer reused by the [Camera.modelTransform] setter to
 * avoid allocating a `FloatArray(16)` on every camera-pose write (per frame).
 *
 * Safe because Filament JNI calls run exclusively on the main thread and
 * `Camera.setModelMatrix(FloatArray)` copies the array into native memory
 * synchronously before returning.
 */
private val modelMatrixScratch = FloatArray(16)

/**
 * Computes the camera's EV100 from exposure settings.
 *
 * Exposure value (EV) is a number that represents a combination of a camera's shutter speed and
 * f-number, such that all combinations that yield the same exposure have the same EV  (for any
 * fixed scene luminance)
 *
 * Reference: https://en.wikipedia.org/wiki/Exposure_value
 */
val Camera.ev100: Float
    get() = log2((aperture * aperture) / shutterSpeed * 100.0f / sensitivity)

/**
 * Computes the exposure normalization factor from the camera's EV100.
 *
 * Calculate a unit-less intensity scale from the actual Filament camera settings.
 *
 * This method is useful when trying to match the lighting of other engines or tools.
 * Many engines/tools use unit-less light intensities, which can be matched by setting the exposure
 * manually.
 *
 * Filament uses a physically based camera model, with aperture, shutter speed, and sensitivity
 * (ISO).
 * This plays nicely with physical light units (for instance if you measure the sun outside on a
 * sunny day in California you'll get ~110,000 lux and if you set your camera settings to
 * ƒ/16 1/125s ISO 100, exposure will be correct). However many engines use "relative exposure"
 * instead, where exposure is just a float and set to 1.0 by default.
 *
 * ARCore's light estimation was designed to work with those engines.
 * So we scale light intensities estimations by multiplying the values provided by ARCore
 * by 1.0 / log2((aperture * aperture) / shutterSpeed * 100.0f / sensitivity).
 * This should raise ARCore's values to something that's physically plausible for the chosen
 * exposure.
 *
 * **Sources:**
 *  - [https://github.com/ThomasGorisse/SceneformMaintained/pull/156#issuecomment-911873565]
 *  - [https://github.com/google/filament/blob/main/filament/src/Exposure.cpp#L46]
 */
val Camera.exposureFactor get() = 1.0f / ev100

val Camera.illuminance get() = illuminance(ev100)
fun Camera.illuminance(ev100: Float) = 2.5f * 2.0f.pow(ev100)

val Camera.luminance get() = luminance(ev100)
fun Camera.luminance(ev100: Float) = 2.0f.pow(ev100 - 3.0f)

/**
 * Sets a custom projection matrix.
 *
 * The projection matrices must define an NDC system that must match the OpenGL convention, that
 * is all 3 axis are mapped to [-1, 1].
 *
 * @param inProjection custom projection matrix for rendering.
 * @param inProjectionForCulling custom projection matrix for culling.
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
fun Camera.setCustomProjection(
    inProjection: Transform,
    near: Double = getNear().toDouble(),
    far: Double = cullingFar.toDouble(),
    inProjectionForCulling: Transform = inProjection
) = if (inProjection != inProjectionForCulling) {
    setCustomProjection(
        inProjection.toColumnsDoubleArray(),
        inProjectionForCulling.toColumnsDoubleArray(),
        near,
        far
    )
} else {
    setCustomProjection(inProjection.toColumnsDoubleArray(), near, far)
}

/**
 * Sets an additional matrix that scales the projection matrix.
 *
 * This is useful to adjust the aspect ratio of the camera independent from its projection.
 * First, pass an aspect of 1.0 to setProjection. Then set the scaling with the desired aspect
 * ratio:
 *
 * ```
 * double aspect = width / height;
 *
 * // with Fov.HORIZONTAL passed to setProjection:
 * camera.setScaling(1.0, aspect);
 *
 * // with Fov.VERTICAL passed to setProjection:
 * camera.setScaling(1.0 / aspect, 1.0);
 * ```
 *
 * By default, this is an identity matrix.
 *
 * @param scaling  horizontal and vertical scaling to be applied after the projection matrix.
 *
 * @see Camera.setProjection
 * @see Camera.setLensProjection
 * @see Camera.setCustomProjection
 */
fun Camera.setScaling(scaling: Float2) = setScaling(scaling.x.toDouble(), scaling.y.toDouble())

/**
 * The shift applied after the projection, as set by `Camera.setShift`: `1` is one whole viewport
 * (two NDC units), positive is right / up.
 */
val Camera.shift: Float2
    get() = DoubleArray(2).apply { getShift(this) }.let { Float2(it[0].toFloat(), it[1].toFloat()) }

/**
 * The matrix Filament multiplies this camera's projection by at render time: its scaling
 * (`Camera.setScaling`) and its shift (`Camera.setShift`).
 *
 * The identity unless one of them was set — which is what
 * [io.github.sceneview.node.CameraNode.contentPadding] does.
 */
val Camera.postProjectionTransform: Transform
    get() {
        val scaling = DoubleArray(4).apply { getScaling(this) }
        val shift = DoubleArray(2).apply { getShift(this) }
        return postProjectionTransform(scaling[0], scaling[1], shift[0], shift[1])
    }

/**
 * The projection this camera is actually **drawn** with: [projectionTransform] with the scaling
 * and the shift applied.
 *
 * `Camera.getProjectionMatrix()` — and so [projectionTransform] — returns the projection *without*
 * them. Use this one to relate a pixel to the world.
 */
val Camera.renderedProjectionTransform: Transform
    get() = postProjectionTransform * projectionTransform

/**
 * The culling projection this camera is actually drawn with: [cullingProjectionTransform] with the
 * scaling and the shift applied. It is what [viewToWorld], [worldToView] and [viewToRay] use, so
 * picking stays under the finger when the projection is offset by a content padding.
 */
val Camera.renderedCullingProjectionTransform: Transform
    get() = postProjectionTransform * cullingProjectionTransform

/**
 * Sets the camera's model matrix.
 *
 * @param eye position of the camera in world space
 * @param center position of the point in world space the camera is looking at
 * @param up unit vector denoting the camera's "up" direction
 */
fun Camera.lookAt(eye: Position, center: Position, up: Direction) = lookAt(
    eye.x.toDouble(),
    eye.y.toDouble(),
    eye.z.toDouble(),
    center.x.toDouble(),
    center.y.toDouble(),
    center.z.toDouble(),
    up.x.toDouble(),
    up.y.toDouble(),
    up.z.toDouble()
)

/**
 * Retrieves the camera's projection matrix. The projection matrix used for rendering always has
 * its far plane set to infinity. This is why it may differ from the matrix set through
 * setProjection() or setLensProjection().
 *
 * Transform containing the camera's projection as a column-major matrix.
 */
var Camera.projectionTransform: Transform
    get() = DoubleArray(16).apply { getProjectionMatrix(this) }.toTransform()
    set(value) {
        setCustomProjection(value)
    }

/**
 * Retrieves the camera's culling matrix. The culling matrix is the same as the projection
 * matrix, except the far plane is finite.
 *
 * Transform containing the camera's projection as a column-major matrix.
 */
val Camera.cullingProjectionTransform: Transform
    get() = DoubleArray(16).apply {
        getCullingProjectionMatrix(this)
    }.toTransform()

/**
 * Returns the scaling amount used to scale the projection matrix.
 *
 * The diagonal of the scaling matrix applied after the projection matrix.
 *
 * @see setScaling
 */
val Camera.scaling: Float4 get() = DoubleArray(4).apply { getScaling(this) }.toFloat4()

/**
 * The camera's model matrix.
 *
 * Helper method to set the camera's entity transform component.
 *
 * The model matrix encodes the camera position and orientation, or pose.
 *
 * Remember that the Camera "looks" towards its -z axis.
 *
 * This has the same effect as calling:
 * ```
 * engine.getTransformManager().setTransform(
 * engine.getTransformManager().getInstance(camera->getEntity()), viewMatrix);
 * ```
 *
 * Transform containing the camera's pose as a column-major matrix.
 * The camera position and orientation provided as a **rigid transform** matrix.
 */
var Camera.modelTransform: Transform
    get() = DoubleArray(16).apply { getModelMatrix(this) }.toTransform()
    set(value) {
        setModelMatrix(value.copyColumnsInto(modelMatrixScratch))
    }

/**
 * The view SceneView draws, in column-major order. Scale affects the camera's world position
 * but is left out of its orientation. Use Filament's `getViewMatrix` for the raw inverse.
 */
val Camera.viewTransform: Transform
    get() {
        val view = DoubleArray(16)
        val pose = readUnscaledPose(view) ?: return view.toTransform()
        return inverse(pose)
    }

internal fun Camera.renderedViewMatrix(out: DoubleArray): DoubleArray {
    val pose = readUnscaledPose(out) ?: return out
    return inverse(pose).toColumnsDoubleArray().copyInto(out)
}

/**
 * Reads the raw inverse into [view] and returns the replacement world pose only if needed.
 * Drawing and projecting must agree even before the first frame and after the renderer has
 * restored the local transform. An ordinary camera takes one JNI read and no allocation.
 */
internal fun Camera.readUnscaledPose(view: DoubleArray): Transform? {
    getViewMatrix(view)
    var scaled = false
    for (row in 0..2) {
        val x = view[row]
        val y = view[row + 4]
        val z = view[row + 8]
        val lengthSquared = x * x + y * y + z * z
        if (!lengthSquared.isFinite() || lengthSquared == 0.0) return null
        if (abs(lengthSquared - 1.0) > 2e-3) scaled = true
        // A rotation under nonuniform scale can leave unit rows that are no longer perpendicular.
        for (i in 0 until row) {
            if (abs(x * view[i] + y * view[i + 4] + z * view[i + 8]) > 2e-3) scaled = true
        }
    }
    if (!scaled) return null
    val world = modelTransform
    return Transform(world.position, world.quaternion)
}

/**
 * Retrieves the camera left unit vector in world space, that is a unit vector that points to
 * the left of the camera.
 *
 * Float3 Direction containing the camera's left vector in world units.
 */
val Camera.leftDirection: Direction
    get() = FloatArray(3).apply { getLeftVector(this) }.toDirection()

/**
 * Retrieves the camera up unit vector in world space, that is a unit vector that points up with
 * respect to the camera.
 *
 * Float3 Direction containing the camera's up vector in world units.
 */
val Camera.upDirection: Direction
    get() = FloatArray(3).apply { getUpVector(this) }.toDirection()

/**
 * Retrieves the camera forward unit vector in world space, that is a unit vector that points
 * in the direction the camera is looking at.
 *
 * Float3 Direction containing the camera's forward vector in world units.
 */
val Camera.forwardDirection: Direction
    get() = FloatArray(3).apply { getForwardVector(this) }.toDirection()

/**
 * Get a world space position from a view space position.
 *
 * @param viewPosition normalized view coordinate
 * x = (0 = left, 0.5 = center, 1 = right)
 * y = (0 = bottom, 0.5 = center, 1 = top)
 * @param z Z is used for the depth between 1 and 0
 * (1 = near, 0 = infinity).
 *
 * The coordinate spans the **whole SceneView surface**, including when its viewport is clipped.
 * It keeps the existing normalized, bottom-left convention. The viewport offset and the
 * projection's scaling/shift are taken into account, so `(0.5, 0.5)` is the centre
 * of the surface, not the optical centre.
 *
 * @return The world position of the point.
 */
fun Camera.viewToWorld(viewPosition: Float2, z: Float = 1.0f): Position = coreViewToWorld(
    toViewportNormalized(viewPosition), z, renderedCullingProjectionTransform, viewTransform
)

/** [point], normalized over the whole surface, as normalized over this camera's viewport. */
private fun Camera.toViewportNormalized(point: Float2): Float2 =
    ClippedViewports.get(this)?.toViewportNormalized(point) ?: point

/**
 * Get a view space position from a world position.
 *
 * The device coordinate space is unaffected by the orientation of the device.
 *
 * Returns `null` when [worldPosition] is **behind the camera** (at or behind the camera's eye plane). Such a
 * point has no on-screen location: its clip-space `w` is `<= 0`, and dividing by a non-positive
 * `w` yields a *finite, mirrored* coordinate on the wrong side of the view — a plausible-but-wrong
 * value that no `isFinite` check downstream would reject. Reporting `null` instead lets callers
 * (e.g. an overlay projecting the corners of a bounding box) skip the point rather than draw it at
 * a mirrored pixel. A point exactly on the camera (`w == 0`) is also reported as `null`.
 *
 * @param worldPosition The world position to convert.
 *
 * @return normalized view coordinate, or `null` if [worldPosition] is at or behind the camera's eye plane.
 * x = (0 = left, 0.5 = center, 1 = right)
 * y = (0 = bottom, 0.5 = center, 1 = top)
 */
fun Camera.worldToView(worldPosition: Position): Float2? =
    coreWorldToView(worldPosition, renderedCullingProjectionTransform, viewTransform)?.let {
        ClippedViewports.get(this)?.toViewNormalized(it) ?: it
    }

/**
 * Calculates a ray in world space going from the near-plane of the camera and through a point in
 * view space.
 *
 * @param viewPosition normalized view coordinate
 * x = (0 = left, 0.5 = center, 1 = right)
 * y = (0 = bottom, 0.5 = center, 1 = top)
 *
 *  @return A Ray from the camera near to far / infinity
 */
fun Camera.viewToRay(viewPosition: Float2): Ray = coreViewToRay(
    toViewportNormalized(viewPosition), renderedCullingProjectionTransform, viewTransform
)
