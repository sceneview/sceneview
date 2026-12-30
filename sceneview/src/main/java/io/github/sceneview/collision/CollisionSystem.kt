// Derived from Google Sceneform (Apache-2.0), modified by the SceneView contributors.
package io.github.sceneview.collision

import android.view.MotionEvent
import com.google.android.filament.Camera
import com.google.android.filament.View
import dev.romainguy.kotlin.math.Float2
import io.github.sceneview.ViewportCoordinates
import io.github.sceneview.frameViewport
import io.github.sceneview.math.toCollisionRay
import io.github.sceneview.math.viewToRay
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.ModelPartHit
import io.github.sceneview.node.ModelPartPicking
import io.github.sceneview.node.Node
import io.github.sceneview.utils.motionEventToRay
import io.github.sceneview.utils.renderedCullingProjectionTransform
import io.github.sceneview.utils.screenToRay
import io.github.sceneview.utils.viewToRay
import io.github.sceneview.utils.viewTransform

/**
 * Manages hit-testing and collision queries against all registered [Collider]s in a scene.
 *
 * Each [Node][io.github.sceneview.node.Node] with a collision shape registers a [Collider] here.
 * The system supports ray-based hit testing from screen coordinates, normalized view coordinates,
 * or arbitrary rays, as well as shape-vs-shape intersection queries.
 *
 * @param view The Filament [View] whose camera projection is used for screen-to-ray conversion.
 */
class CollisionSystem(var view: View) {

    // Shared by the scene's detector and all its models, including ones without a collider.
    internal var lastHotspotClick = Any()

    private val colliders = mutableListOf<Collider>()

    fun addCollider(collider: Collider) {
        colliders.add(collider)
        if (collider.node is ModelNode) partListenersChanged()
    }

    fun removeCollider(collider: Collider) {
        colliders.remove(collider)
        if (collider.node is ModelNode) partListenersChanged()
    }

    /**
     * Tests to see if a ray is hitting any nodes within the scene.
     *
     * @param motionEvent motionEvent The motion event where you want the hit ray to happen from.
     *
     * @return [HitResult] list containing nodes that were hit sorted by distance.
     * Empty if no nodes were hit.
     */
    fun hitTest(motionEvent: MotionEvent) = view.motionEventToRay(motionEvent)?.let { hitTest(it) } ?: emptyList()

    /**
     * Tests to see if a ray starting from the screen/camera position is hitting any nodes within
     * the scene and returns a list of HitResult containing all the nodes that were hit, sorted by
     * distance.
     *
     * Specify the camera/screen/view position where the hit ray will start from in screen
     * coordinates.
     *
     * @param xPx x screen coordinate in pixels
     * @param yPx y screen coordinate in pixels
     *
     * @return [HitResult] list containing nodes that were hit sorted by distance.
     * Empty if no nodes were hit.
     */
    fun hitTest(xPx: Float, yPx: Float) = view.screenToRay(xPx, yPx)?.let { hitTest(it) } ?: emptyList()

    /**
     * Tests to see if a ray starting from the view position is hitting any nodes within the scene
     * and returns a list of HitResult containing all the nodes that were hit, sorted by distance.
     *
     * @param viewPosition normalized view coordinate
     * x = (0 = left, 0.5 = center, 1 = right)
     * y = (0 = bottom, 0.5 = center, 1 = top)
     *
     * @return [HitResult] list containing the nodes that were hit sorted by distance.
     * Empty if no nodes were hit.
     */
    fun hitTest(viewPosition: Float2) = view.camera?.let { hitTest(it.viewToRay(viewPosition)) } ?: emptyList()

    /**
     * Tests to see if a ray starting from the view position is hitting any nodes within the scene
     * and returns a list of HitResult containing all the nodes that were hit, sorted by distance.
     *
     * @param ray The ray to use for the test.
     *
     * @return [HitResult] list containing the nodes that were hit sorted by distance.
     * Empty if no nodes were hit.
     */
    fun hitTest(ray: dev.romainguy.kotlin.math.Ray): List<HitResult> =
        colliders.mapNotNull { collider ->
            HitResult().takeIf {
                collider.getTransformedShape()?.rayIntersection(ray.toCollisionRay(), it) == true
            }?.apply {
                node = collider.node
                // The shape only knows the point it was hit at; which *side* of a surface that is
                // takes the ray. Stamp it here — the one place that still holds the ray once the
                // per-shape intersection has run — so a ViewNode can map a touch onto the right
                // pixel when its quad is picked from behind (#3329).
                setWorldDirection(ray.direction)
            }?.takeIf {
                it.node.isHittable
            }
        }.sortedBy { it.getDistance() }

    /**
     * The part of a model under [motionEvent] and the point touched, from a gesture of your own. For
     * a tap, `ModelNode(onPartTap = { hit -> })` is all it takes.
     *
     * ```kotlin
     * collisionSystem.nearestPart(motionEvent)?.let { hit ->
     *     hit.part.setColor(Color.Red)
     *     label.worldPosition = hit.worldPosition
     * }
     * ```
     *
     * @see nearestPart
     */
    fun nearestPart(motionEvent: MotionEvent): ModelPartHit? =
        view.motionEventToRay(motionEvent)?.let { nearestPart(it) }

    /**
     * The part of a model [ray] meets first and where, or `null` when it meets none, or another node
     * before it.
     *
     * Every [ModelNode] is asked for what it draws, not for its box as [hitTest] does: a ray between
     * the legs of a table reaches the chair behind it, and one on the raised arm of an animated
     * character reaches it outside the box of its rest pose. Any other node hides what is behind
     * its collider. A node that is not [touchable][io.github.sceneview.node.Node.isTouchable] or
     * [visible][io.github.sceneview.node.Node.isVisible] hides nothing and is not picked.
     *
     * The first time a ray may meet a model, its file is read again in the background, for its triangles.
     * This call does not wait for them: until they are there, its parts are told by their boxes and
     * [ModelPartHit.isExact] is `false`. [ModelNode.onPartTap] waits instead, and
     * `ModelLoader.keepPartTriangles` has them ready as soon as the model is loaded.
     */
    fun nearestPart(ray: dev.romainguy.kotlin.math.Ray): ModelPartHit? = aim(ray).hit()

    // Recheck on registration changes only. Scenes without part taps need no per-frame walk.
    private var listening: Boolean? = null
    internal fun partListenersChanged() {
        listening = null
    }

    internal val hasPartListeners: Boolean
        get() = listening ?: colliders.any { (it.node as? ModelNode)?.onPartTap != null }
            .also { listening = it }

    /** A standalone detector has no surface and still picks the live pose at DOWN. */
    internal var partFrames: PartFrames? = null

    internal fun tappedPart(motionEvent: MotionEvent): HeldAim? {
        if (!hasPartListeners) return null
        partFrames?.let { return it.displayed?.tap(motionEvent) }
        return view.motionEventToRay(motionEvent)?.let { aim(it).hold() }
    }

    private inline fun targets(snapshot: Boolean, model: (ModelNode) -> Unit, other: (Collider) -> Unit) {
        for (index in colliders.indices) {
            val collider = colliders[index]
            val node = collider.node
            // A sub-node of a model is part of it, collider or not.
            if (node is ModelNode.ChildNode || !node.isVisible) continue
            if (!snapshot && !node.acceptsTouch) continue
            if (node is ModelNode) {
                if (node.alive()) model(node)
            } else other(collider)
        }
    }

    private fun aim(ray: dev.romainguy.kotlin.math.Ray): PartAim {
        val models = mutableListOf<ModelNode>()
        val blockers = mutableListOf<CollisionShape>()
        targets(snapshot = false, models::add) { it.getTransformedShape()?.let(blockers::add) }
        return PartAim(ray, models, blockers)
    }

    /** Capture only after endFrame. The camera, blockers and models must all belong to one image. */
    internal fun partFrame(time: Long): PartFrame? {
        val camera = view.camera ?: return null
        val frame = PartFrame(time, view.frameViewport, camera)
        targets(snapshot = true, { frame.poses[it] = it.partPose() }) {
            it.partBlocker()?.let(frame.blockers::add)
        }
        return frame
    }

    fun intersects(collider: Collider): Collider? {
        forEachIntersection(collider) { return it }
        return null
    }

    /**
     * Finds all colliders that intersect with [collider] and invokes [onIntersection] for each.
     */
    fun intersectsAll(collider: Collider, onIntersection: (Collider) -> Unit) {
        forEachIntersection(collider, onIntersection)
    }

    private inline fun forEachIntersection(collider: Collider, action: (Collider) -> Unit) {
        val collisionShape = collider.getTransformedShape() ?: return
        for (otherCollider in colliders) {
            if (otherCollider == collider) continue
            val otherCollisionShape = otherCollider.getTransformedShape() ?: continue
            if (collisionShape.shapeIntersection(otherCollisionShape)) {
                action(otherCollider)
            }
        }
    }

    // ── Deprecated compatibility overloads ─────────────────────────────────────────────────────────

    /**
     * @deprecated Use the Kotlin lambda version [intersectsAll] instead.
     */
    @Deprecated("Use the Kotlin lambda version", ReplaceWith("intersectsAll(collider) { processResult.accept(it) }"))
    fun intersectsAll(collider: Collider, processResult: java.util.function.Consumer<Collider>) {
        intersectsAll(collider) { processResult.accept(it) }
    }

    /**
     * @deprecated Use [hitTest] instead.
     */
    @Deprecated("Use hitTest(ray) instead", ReplaceWith("hitTest(ray).firstOrNull()"))
    fun raycast(ray: dev.romainguy.kotlin.math.Ray): HitResult? = hitTest(ray).firstOrNull()

    /**
     * @deprecated Use [hitTest] instead.
     */
    @Deprecated("Use hitTest(ray) instead", ReplaceWith("hitTest(ray)"))
    fun raycastAll(ray: dev.romainguy.kotlin.math.Ray): List<HitResult> = hitTest(ray)

    fun destroy() {
        colliders.clear()
        partFrames?.clear()
        listening = false
    }
}

/** SurfaceView follows submission. TextureView identifies the buffer it actually drew by timestamp. */
internal class PartFrames {
    var displayed: PartFrame? = null
    val pending = ArrayDeque<PartFrame>()

    fun submit(frame: PartFrame?, texture: Boolean) {
        if (frame == null) return clear()
        if (!texture) {
            displayed = frame
            return
        }
        // As with hotspots, the consumer can skip buffers or stop drawing altogether.
        if (pending.size == 4) pending.removeFirst()
        pending.addLast(frame)
    }

    fun shown(time: Long) {
        while (pending.isNotEmpty() && pending.first().time <= time) displayed = pending.removeFirst()
    }

    fun clear() {
        pending.clear()
        displayed = null
    }
}

private val Node.acceptsTouch get() = isHittable && isTouchable

internal class PartBlocker(val node: Node, val shape: CollisionShape)

internal class PartFrame(val time: Long, private val viewport: ViewportCoordinates, camera: Camera) {
    private val projection = camera.renderedCullingProjectionTransform
    private val view = camera.viewTransform
    val poses = mutableMapOf<ModelNode, ModelPartPicking.Pose>()
    val blockers = mutableListOf<PartBlocker>()

    fun tap(event: MotionEvent): HeldAim? {
        if (viewport.width <= 0 || viewport.height <= 0) return null
        val pixel = viewport.toViewportPixels(event.x, event.y)
        val ray = viewToRay(Float2(pixel.x / viewport.width, pixel.y / viewport.height), projection, view)
        // An app can change touch flags without drawing. Freeze them at DOWN against this image.
        val targets = poses.filterKeys { it.acceptsTouch }
        val shapes = blockers.mapNotNull { if (it.node.acceptsTouch) it.shape else null }
        return PartAim(ray, targets.keys.filter { it.alive() }, shapes, targets).hold()
    }
}
