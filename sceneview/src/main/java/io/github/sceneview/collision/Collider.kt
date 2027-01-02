// Derived from Google Sceneform (Apache-2.0), modified by the SceneView contributors.
package io.github.sceneview.collision

import io.github.sceneview.math.toMatrix
import io.github.sceneview.node.Node

/**
 * Represents the collision information associated with a transformation that can be attached to the
 * collision system. Not publicly exposed.
 *
 * @hide
 */
class Collider(
    @JvmField var node: Node
) {
    private var attachedCollisionSystem: CollisionSystem? = null

    private lateinit var localShape: CollisionShape
    private var cachedWorldShape: CollisionShape? = null
    private var blocker: PartBlocker? = null

    private var isWorldShapeDirty = false
    private var shapeId = ChangeId.EMPTY_ID

    /**
     * @hide
     */
    fun setShape(localCollisionShape: CollisionShape) {
        Preconditions.checkNotNull(localCollisionShape, "Parameter \"localCollisionShape\" was null.")

        if (!::localShape.isInitialized || localShape !== localCollisionShape) {
            localShape = localCollisionShape
            cachedWorldShape = null
        }
    }

    /**
     * @hide
     */
    fun getShape(): CollisionShape = localShape

    /**
     * @hide
     */
    fun getTransformedShape(): CollisionShape? {
        if (!::localShape.isInitialized) return null

        val cached = cachedWorldShape
        if (cached == null) {
            cachedWorldShape = localShape.transform(transformProvider)
        } else if (isWorldShapeDirty || localShape.getId().checkChanged(shapeId)) {
            localShape.transform(transformProvider, cached)
        } else {
            return cached
        }
        blocker = null
        shapeId = localShape.getId().get()
        isWorldShapeDirty = false
        return cachedWorldShape
    }

    // The world shape is updated in place. Frames can share its frozen copy until it changes.
    internal fun partBlocker(): PartBlocker? {
        val world = getTransformedShape() ?: return null
        blocker?.let { if (it.node === node) return it }
        return PartBlocker(node, world.makeCopy()).also { blocker = it }
    }

    /**
     * @hide
     */
    fun setAttachedCollisionSystem(collisionSystem: CollisionSystem?) {
        attachedCollisionSystem?.removeCollider(this)

        attachedCollisionSystem = collisionSystem

        attachedCollisionSystem?.addCollider(this)
    }

    /**
     * @hide
     */
    fun markWorldShapeDirty() {
        isWorldShapeDirty = true
    }

    private val transformProvider = TransformProvider {
        node.worldTransform.toMatrix()
    }
}
