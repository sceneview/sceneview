// Derived from Google Sceneform (Apache-2.0), modified by the SceneView contributors.
package io.github.sceneview.collision

import io.github.sceneview.logging.logWarning
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Mathematical representation of a box. Used to perform intersection and collision tests against
 * oriented boxes.
 */
class Box : CollisionShape {
    private val center = Vector3.zero()
    private val size = Vector3.one()
    private val rotationMatrix = Matrix()

    companion object {
        private const val TAG = "Box"
    }

    /** Create a box with a center of (0,0,0) and a size of (1,1,1). */
    constructor()

    /** Create an axis-aligned box centered at (0,0,0) with the given full [size]. */
    constructor(size: Vector3) : this(size, Vector3.zero())

    /**
     * Create a box with the given [size] and [center].
     *
     * @param size Full extents along each axis (not half-extents).
     * @param center Box center in local space.
     */
    constructor(size: Vector3, center: Vector3) {
        setCenter(center)
        setSize(size)
    }

    /**
     * Sets the box center and notifies listeners that the shape changed.
     *
     * @param center New center in local space. The vector is copied, not retained.
     */
    fun setCenter(center: Vector3) {
        this.center.set(center)
        onChanged()
    }

    /** Returns a copy of the box center. Mutating it does not affect the box. */
    fun getCenter(): Vector3 = Vector3(center)

    /**
     * Sets the full box size and notifies listeners that the shape changed.
     *
     * @param size Full extents along each axis (not half-extents).
     */
    fun setSize(size: Vector3) {
        this.size.set(size)
        onChanged()
    }

    /** Returns a copy of the full box size (extents along each axis). */
    fun getSize(): Vector3 = Vector3(size)

    /** Returns the box half-extents (half the full size along each axis). */
    fun getExtents(): Vector3 = getSize().scaled(0.5f)

    /**
     * Sets the box orientation, turning it into an oriented bounding box.
     *
     * @param rotation Orientation of the box relative to its parent space.
     */
    fun setRotation(rotation: Quaternion) {
        rotationMatrix.makeRotation(rotation)
        onChanged()
    }

    /** Returns the current box orientation as a quaternion. */
    fun getRotation(): Quaternion {
        val result = Quaternion()
        rotationMatrix.extractQuaternion(result)
        return result
    }

    /** Returns an independent copy of this box with the same size, center and rotation. */
    override fun makeCopy(): Box = Box(getSize(), getCenter()).also { it.rotationMatrix.set(rotationMatrix) }

    internal fun getRawRotationMatrix(): Matrix = rotationMatrix

    /**
     * Tests whether [ray] intersects this oriented box and, if so, fills [result] with the hit.
     *
     * Uses the slab method against the box's three local axes. The nearest non-negative
     * intersection is reported; if the ray origin is inside the box, the exit point is used.
     *
     * @param ray Ray in the same space as the box.
     * @param result Mutated in place with the hit distance and point when an intersection occurs.
     * @return `true` if the ray intersects the box, `false` otherwise.
     */
    override fun rayIntersection(ray: Ray, result: RayHit): Boolean {
        // Everything is read as scalars, so a test allocates no Vector3 before it hits.
        val rayDirection = ray.directionRef()
        val rayOrigin = ray.originRef()
        val deltaX = center.x - rayOrigin.x
        val deltaY = center.y - rayOrigin.y
        val deltaZ = center.z - rayOrigin.z
        val axes = rotationMatrix.data

        var tMin = -Float.MAX_VALUE
        var tMax = Float.MAX_VALUE

        for (axis in 0..2) {
            // A local axis of the box is a column of its rotation matrix.
            val ax = axes[axis * 4]
            val ay = axes[axis * 4 + 1]
            val az = axes[axis * 4 + 2]
            val halfExtent = size[axis] * 0.5f
            val e = ax * deltaX + ay * deltaY + az * deltaZ
            val f = rayDirection.x * ax + rayDirection.y * ay + rayDirection.z * az

            if (abs(f) >= 1.0E-6f) {
                var t1 = (e - halfExtent) / f
                var t2 = (e + halfExtent) / f

                if (t1 > t2) {
                    val temp = t1; t1 = t2; t2 = temp
                }

                tMax = min(t2, tMax)
                tMin = max(t1, tMin)

                if (tMax < tMin) {
                    return false
                }
            } else if (-e - halfExtent > 0.0f || -e + halfExtent < 0.0f) {
                return false
            }
        }

        // If tMax < 0, the box is entirely behind the ray origin
        if (tMax < 0f) {
            return false
        }

        // Use tMin if it's non-negative (ray starts outside box), else tMax (ray starts inside box)
        val distance = if (tMin >= 0f) tMin else tMax
        result.setDistance(distance)
        result.setPoint(ray.getPoint(distance))
        return true
    }

    /** Returns `true` if this box overlaps [shape] (dispatches by the shape's concrete type). */
    override fun shapeIntersection(shape: CollisionShape): Boolean {
        return shape.boxIntersection(this)
    }

    /** Returns `true` if this box overlaps [sphere]. */
    override fun sphereIntersection(sphere: Sphere): Boolean =
        Intersections.sphereBoxIntersection(sphere, this)

    /** Returns `true` if this box overlaps [box]. */
    override fun boxIntersection(box: Box): Boolean =
        Intersections.boxBoxIntersection(this, box)

    /**
     * Returns a new box obtained by applying [transformProvider]'s transform to this one.
     *
     * Position, size (scaled per-axis) and rotation are all carried through.
     */
    override fun transform(transformProvider: TransformProvider): CollisionShape {
        val result = Box()
        transform(transformProvider, result)
        return result
    }

    /**
     * Applies [transformProvider]'s transform to this box, writing into [result].
     *
     * @param result Must be a [Box] and must not be this same instance; otherwise the call
     *   is a no-op (wrong type) or throws (self).
     * @throws IllegalArgumentException if [result] is this same box instance.
     */
    override fun transform(transformProvider: TransformProvider, result: CollisionShape) {
        if (result !is Box) {
            logWarning(TAG, "Cannot pass CollisionShape of a type other than Box into Box.transform.")
            return
        }

        if (result === this) {
            throw IllegalArgumentException("Box cannot transform itself.")
        }

        val modelMatrix = transformProvider.getTransformationMatrix()

        result.center.set(modelMatrix.transformPoint(center))

        val worldScale = Vector3()
        modelMatrix.decomposeScale(worldScale)
        result.size.x = size.x * worldScale.x
        result.size.y = size.y * worldScale.y
        result.size.z = size.z * worldScale.z

        modelMatrix.decomposeRotation(worldScale, result.rotationMatrix)
        Matrix.multiply(result.rotationMatrix, rotationMatrix, result.rotationMatrix)
    }
}
