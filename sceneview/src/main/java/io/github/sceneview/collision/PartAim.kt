package io.github.sceneview.collision

import dev.romainguy.kotlin.math.Ray
import dev.romainguy.kotlin.math.normalize
import io.github.sceneview.isValid
import io.github.sceneview.model.Model
import io.github.sceneview.model.PickGeometries
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.ModelPart
import io.github.sceneview.node.ModelPartHit

/**
 * A ray and what it can pick a part of. The triangles of those of [models] it can meet are asked for as
 * soon as it is made.
 *
 * @param reach how far the ray goes before something other than a model stops it.
 */
internal class PartAim(private val ray: Ray, private val models: List<ModelNode>, private val reach: Double) {

    // Counts distances in metres, like the colliders, whatever the length of the direction.
    private val direction = normalize(ray.direction)
    private val pickRay = PickRay(
        ray.origin.x.toDouble(), ray.origin.y.toDouble(), ray.origin.z.toDouble(),
        direction.x.toDouble(), direction.y.toDouble(), direction.z.toDouble(),
    )

    init {
        models.filter { PickGeometries.isUnread(it.model) && it.canBeMet(reach, emptyMap()) }
            .forEach { PickGeometries.request(it.model) }
    }

    /** The part met first, with what is known of the models now. */
    fun hit(): ModelPartHit? = nearest(models, reach, emptyMap())

    /**
     * Holds the models as they are now until the triangles that matter are read: the answer is for a
     * finger that landed at this moment, and a model that moves has moved on since.
     */
    fun hold(): HeldAim {
        if (undecided(emptyMap()).isEmpty()) return tapped(emptyMap()).let { hit -> HeldAim { action -> hit?.let(action) } }
        val poses = models.associateWith { it.partPose() }
        return HeldAim { action -> PickGeometries.whenRead({ undecided(poses) }) { tapped(poses)?.let(action) } }
    }

    // Asked again seconds later: the screen may have closed since.
    private fun alive() = models.filter { it.engine.isValid && !it.isModelDestroyed }

    /**
     * The part to tell a tap to. A model nobody listens to hides the others where it is drawn, and not
     * where only its box is known: the finger would get no answer at all.
     */
    private fun tapped(poses: Poses): ModelPartHit? {
        val (listening, others) = alive().partition { it.onPartTap != null }
        val hidden = others.map { it.pickPart(pickRay, reach, poses[it].orEmpty()) }.filter { it.isExact }.minOfOrNull { it.distance }
        return nearest(listening, hidden ?: reach, poses)
    }

    /** The models still being read that can change what [tapped] returns. */
    private fun undecided(poses: Poses): List<Model> {
        val (reading, read) = alive().partition { PickGeometries.isReading(it.model) }
        if (reading.isEmpty()) return emptyList()
        val known = read.map { it.pickPart(pickRay, reach, poses[it].orEmpty()) }.filter { it.isExact }.minOfOrNull { it.distance }
        val nearer = reading.filter { it.canBeMet(known ?: reach, poses[it].orEmpty()) }
        val isAnyoneListening = nearer.any { it.onPartTap != null } || tapped(poses) != null
        return if (isAnyoneListening) nearer.map { it.model } else emptyList()
    }

    /** Whether the ray may meet this unread model before [maxDistance]. The joints of a skin can take it out of its box. */
    private fun ModelNode.canBeMet(maxDistance: Double, pose: Map<Int, FloatArray>) =
        !isModelDestroyed && (modelInstance.skinCount > 0 || pickPart(pickRay, maxDistance, pose).part != null)

    private fun nearest(models: List<ModelNode>, reach: Double, poses: Poses): ModelPartHit? {
        var nearest: PartPicker<ModelPart>? = null
        for (model in models) {
            val picked = model.pickPart(pickRay, nearest?.distance ?: reach, poses[model].orEmpty())
            if (picked.part != null) nearest = picked
        }
        val part = nearest?.part ?: return null
        return ModelPartHit(part, ray.origin + direction * nearest.distance.toFloat(), nearest.isExact)
    }
}

/** Where the entities of each model were. */
private typealias Poses = Map<ModelNode, Map<Int, FloatArray>>

/** What a finger landed on. */
internal fun interface HeldAim {
    /** Runs the action with the part it landed on, if any: at once, or as soon as it can be told. */
    fun whenKnown(action: (ModelPartHit) -> Unit)
}
