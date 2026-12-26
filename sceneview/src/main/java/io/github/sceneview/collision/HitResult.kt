package io.github.sceneview.collision

import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.ModelPart
import io.github.sceneview.node.Node

/**
 * Stores the results of calls to Scene.hitTest and Scene.hitTestAll. Contains a node that was hit
 * by the hit test, and associated information.
 */
class HitResult(
    /**
     * The node that was hit by the hit test. Null when there is no hit.
     */
    node: Node? = null
) : RayHit() {

    /**
     * The node that was hit.
     *
     * @throws IllegalStateException if accessed after [reset] or when constructed without a node.
     * @see nodeOrNull for a safe alternative that returns `null` instead of throwing.
     */
    var node
        get() = _node ?: throw IllegalStateException("HitResult has been reset")
        internal set(value) {
            _node = value
        }

    /**
     * The node that was hit, or `null` if this result has been [reset] or was constructed empty.
     *
     * Prefer this over [node] when you cannot guarantee the result is still valid (e.g. after
     * pooling or when iterating over a reusable results list).
     */
    val nodeOrNull: Node? get() = _node

    private var _node: Node? = node

    /** The ray of the hit test, which [part] is picked with. */
    internal var ray: PickRay? = null

    /**
     * The part of the model that was hit, when [node] is a [ModelNode]: found on its triangles,
     * where the node and its animation have them now. `null` when the ray goes through the box of the
     * model beside all of its parts, and for any other node.
     *
     * Each read picks it again. For a tap, `ModelNode(onPartTap = { })` is all it takes.
     *
     * ```kotlin
     * val part = collisionSystem.hitTest(motionEvent).firstNotNullOfOrNull { it.part }
     * ```
     *
     * @see ModelPart
     */
    val part: ModelPart?
        get() = ray?.let { (nodeOrNull as? ModelNode)?.pickPart(it)?.part }

    internal fun set(other: HitResult) {
        super.set(other)
        _node = other.nodeOrNull
        ray = other.ray
    }

    override fun reset() {
        super.reset()
        _node = null
        ray = null
    }
}