package io.github.sceneview.collision

import dev.romainguy.kotlin.math.Ray
import dev.romainguy.kotlin.math.normalize
import io.github.sceneview.isValid
import io.github.sceneview.math.toCollisionRay
import io.github.sceneview.model.Model
import io.github.sceneview.model.PickGeometries
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.ModelPart
import io.github.sceneview.node.ModelPartHit
import io.github.sceneview.node.ModelPartPicking

/**
 * A ray and what it can pick a part of. The triangles of those of [models] it can meet are asked for as
 * soon as it is made.
 *
 * [poses] belongs to the displayed image. A direct ray query uses live transforms instead.
 */
internal class PartAim(
    private val ray: Ray,
    models: Collection<ModelNode>,
    blockers: List<CollisionShape> = emptyList(),
    private var poses: Map<ModelNode, ModelPartPicking.Pose> = emptyMap(),
) {

    // Counts distances in meters, like the colliders, whatever the length of the direction.
    private val direction = normalize(ray.direction)
    private val pickRay = PickRay(
        ray.origin.x.toDouble(), ray.origin.y.toDouble(), ray.origin.z.toDouble(),
        direction.x.toDouble(), direction.y.toDouble(), direction.z.toDouble(),
    )

    // How far the ray goes before a non-model collider or a dead model from the displayed frame stops it.
    private val reach: Double
    private val models: List<ModelNode>

    init {
        var limit = if (blockers.isEmpty()) PickMesh.MISS else {
            val collisionRay = ray.toCollisionRay()
            val hit = RayHit()
            blockers.minOf { if (it.rayIntersection(collisionRay, hit)) hit.getDistance().toDouble() else PickMesh.MISS }
        }
        val alive = ArrayList<ModelNode>(models.size)
        for (model in models) {
            if (model.alive()) {
                alive.add(model)
            } else {
                limit = if (model.hasSkins) 0.0 else poses[model]?.boxDistance(pickRay, limit) ?: 0.0
            }
        }
        reach = limit
        this.models = alive
        if (reach > 0.0) {
            for (model in alive) {
                if (PickGeometries.isUnread(model.model) && model.canBeMet(reach)) {
                    PickGeometries.request(model.model)
                }
            }
        }
    }

    /** The part met first, with what is known of the models now. */
    fun hit(): ModelPartHit? = if (reach <= 0.0) null else nearest(models, reach)

    /**
     * Holds the models as they are now until the triangles that matter are read: the answer is for a
     * finger that landed at this moment, and a model that moves has moved on since.
     */
    fun hold(): HeldAim {
        if (reach <= 0.0) return HeldAim {}
        val reading = models.any { PickGeometries.isReading(it.model) && it.canBeMet(reach) }
        val candidates = models.filter { if (reading) it.canBeMet(reach) else it.alive() }
        val (listening, others) = candidates.partition { it.partTapRegistration != null }
        if (listening.isEmpty()) return HeldAim {}
        if (!reading) {
            val hit = resolve(listening, others)
            val registration = hit?.part?.node?.partTapRegistration
            return HeldAim { action -> hit?.deliver(registration, action) }
        }

        // A standalone detector has no renderer to supply a pose. Freeze it at DOWN in that case.
        // Losing a possible obstruction must never pass the tap to another model.
        val registrations = listening.associateWith { it.partTapRegistration }
        if (poses.isEmpty()) poses = candidates.associateWith { it.partPose() }

        fun undecided(): List<Model> {
            if (candidates.any { !it.alive() }) return emptyList()
            val (waiting, known) = candidates.partition { PickGeometries.isReading(it.model) }
            if (waiting.isEmpty()) return emptyList()
            val limit = closestTriangle(known) ?: reach
            val nearer = waiting.filter { it.canBeMet(limit) }
            val mayHit = nearer.any { it in registrations } || resolve(listening, others) != null
            return if (mayHit) nearer.map { it.model } else emptyList()
        }
        return HeldAim { action ->
            PickGeometries.whenRead(::undecided) {
                if (candidates.any { !it.alive() }) return@whenRead
                val hit = resolve(listening, others) ?: return@whenRead
                hit.deliver(registrations[hit.part.node], action)
            }
        }
    }

    private fun ModelPartHit.deliver(registration: Any?, action: (ModelPartHit) -> Unit) {
        val node = part.node
        if (registration != null && node.partTapRegistration === registration && node.alive() &&
            node.isVisible && node.isHittable && node.isTouchable &&
            !part.renderableNode.isDestroyed && part.renderableNode.isVisible
        ) action(this)
    }

    // A model nobody listens to blocks a tap only on a triangle, never on a box.
    private fun resolve(listening: List<ModelNode>, others: List<ModelNode>) =
        nearest(listening, closestTriangle(others) ?: reach)

    private fun closestTriangle(models: List<ModelNode>) =
        models.mapNotNull { it.pickPart(pickRay, reach, poses[it]).takeIf { hit -> hit.isExact }?.distance }.minOrNull()

    /** Whether the ray may meet this unread model before [maxDistance]. The joints of a skin can take it out of its box. */
    private fun ModelNode.canBeMet(maxDistance: Double) =
        alive() && (hasSkins || pickPart(pickRay, maxDistance, poses[this]).part != null)

    private fun nearest(models: Collection<ModelNode>, reach: Double): ModelPartHit? {
        var nearest: PartPicker<ModelPart>? = null
        for (model in models) {
            val picked = model.pickPart(pickRay, nearest?.distance ?: reach, poses[model])
            if (picked.part != null) nearest = picked
        }
        val part = nearest?.part ?: return null
        return ModelPartHit(part, ray.origin + direction * nearest.distance.toFloat(), nearest.isExact)
    }
}

internal fun ModelNode.alive() = !isDestroyed && engine.isValid && !isModelDestroyed

/** What a finger landed on. */
internal fun interface HeldAim {
    /** Runs the action with the part it landed on, if any: at once, or as soon as it can be told. */
    fun whenKnown(action: (ModelPartHit) -> Unit)
}
