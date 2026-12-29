package io.github.sceneview.collision

import dev.romainguy.kotlin.math.Ray
import dev.romainguy.kotlin.math.normalize
import io.github.sceneview.isValid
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
 * @param reach how far the ray goes before something other than a model stops it.
 */
internal class PartAim(private val ray: Ray, private val models: List<ModelNode>, private val reach: Double) {

    // Counts distances in meters, like the colliders, whatever the length of the direction.
    private val direction = normalize(ray.direction)
    private val pickRay = PickRay(
        ray.origin.x.toDouble(), ray.origin.y.toDouble(), ray.origin.z.toDouble(),
        direction.x.toDouble(), direction.y.toDouble(), direction.z.toDouble(),
    )

    init {
        models.filter { PickGeometries.isUnread(it.model) && it.canBeMet(reach) }
            .forEach { PickGeometries.request(it.model) }
    }

    /** The part met first, with what is known of the models now. */
    fun hit(): ModelPartHit? = nearest(models, reach)

    /**
     * Holds the models as they are now until the triangles that matter are read: the answer is for a
     * finger that landed at this moment, and a model that moves has moved on since.
     */
    fun hold(): HeldAim {
        val reading = models.any { PickGeometries.isReading(it.model) && it.canBeMet(reach) }
        val candidates = models.filter { if (reading) it.canBeMet(reach) else it.alive() }
        val (listening, others) = candidates.partition { it.partTapRegistration != null }
        if (listening.isEmpty()) return HeldAim {}
        if (!reading) {
            val hit = resolve(listening, others, emptyMap())
            val registration = hit?.part?.node?.partTapRegistration
            return HeldAim { action -> hit?.deliver(registration, action) }
        }

        // Only a deferred pick needs the world matrices and visible meshes. Losing a possible
        // obstruction invalidates the pick. Dropping it could pass the tap to another model.
        val registrations = listening.associateWith { it.partTapRegistration }
        val poses = candidates.associateWith { it.partPose() }

        fun undecided(): List<Model> {
            if (candidates.any { !it.alive() }) return emptyList()
            val (waiting, known) = candidates.partition { PickGeometries.isReading(it.model) }
            if (waiting.isEmpty()) return emptyList()
            val limit = closestTriangle(known, poses) ?: reach
            val nearer = waiting.filter { it.canBeMet(limit, poses[it]) }
            val mayHit = nearer.any { it in registrations } || resolve(listening, others, poses) != null
            return if (mayHit) nearer.map { it.model } else emptyList()
        }
        return HeldAim { action ->
            PickGeometries.whenRead(::undecided) {
                if (candidates.any { !it.alive() }) return@whenRead
                val hit = resolve(listening, others, poses) ?: return@whenRead
                hit.deliver(registrations[hit.part.node], action)
            }
        }
    }

    private fun ModelNode.alive() = !isDestroyed && engine.isValid && !isModelDestroyed

    private fun ModelPartHit.deliver(registration: Any?, action: (ModelPartHit) -> Unit) {
        val node = part.node
        if (registration != null && node.partTapRegistration === registration && node.alive() &&
            node.isVisible && node.isHittable && node.isTouchable &&
            !part.renderableNode.isDestroyed && part.renderableNode.isVisible
        ) action(this)
    }

    // A model nobody listens to blocks a tap only on a triangle, never on a box.
    private fun resolve(listening: List<ModelNode>, others: List<ModelNode>, poses: Poses) =
        nearest(listening, closestTriangle(others, poses) ?: reach, poses)

    private fun closestTriangle(models: List<ModelNode>, poses: Poses) =
        models.mapNotNull { it.pickPart(pickRay, reach, poses[it]).takeIf { hit -> hit.isExact }?.distance }.minOrNull()

    /** Whether the ray may meet this unread model before [maxDistance]. The joints of a skin can take it out of its box. */
    private fun ModelNode.canBeMet(maxDistance: Double, pose: ModelPartPicking.Pose? = null) =
        alive() && (hasSkins || pickPart(pickRay, maxDistance, pose).part != null)

    private fun nearest(models: List<ModelNode>, reach: Double, poses: Poses = emptyMap()): ModelPartHit? {
        var nearest: PartPicker<ModelPart>? = null
        for (model in models) {
            val picked = model.pickPart(pickRay, nearest?.distance ?: reach, poses[model])
            if (picked.part != null) nearest = picked
        }
        val part = nearest?.part ?: return null
        return ModelPartHit(part, ray.origin + direction * nearest.distance.toFloat(), nearest.isExact)
    }
}

/** Where the entities of each model were. */
private typealias Poses = Map<ModelNode, ModelPartPicking.Pose>

/** What a finger landed on. */
internal fun interface HeldAim {
    /** Runs the action with the part it landed on, if any: at once, or as soon as it can be told. */
    fun whenKnown(action: (ModelPartHit) -> Unit)
}
