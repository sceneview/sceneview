package io.github.sceneview.collision

import dev.romainguy.kotlin.math.Ray
import dev.romainguy.kotlin.math.normalize
import io.github.sceneview.isValid
import io.github.sceneview.model.PickGeometries
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.ModelPart
import io.github.sceneview.node.ModelPartHit

/**
 * A ray and what it can pick a part of. The triangles of these [models] are asked for as soon as it
 * is made.
 *
 * @param reach how far the ray goes before something other than a model stops it.
 */
internal class PartAim(private val ray: Ray, private val models: List<ModelNode>, private val reach: Double) {

    init {
        models.forEach { PickGeometries.request(it.model) }
    }

    /** The part met first, with what is known of the models: where they are now, or were in [poses]. */
    fun hit(poses: Map<ModelNode, Map<Int, FloatArray>> = emptyMap()): ModelPartHit? {
        // Counts distances in metres, like the colliders, whatever the length of the direction.
        val direction = normalize(ray.direction)
        val pickRay = PickRay(
            ray.origin.x.toDouble(), ray.origin.y.toDouble(), ray.origin.z.toDouble(),
            direction.x.toDouble(), direction.y.toDouble(), direction.z.toDouble(),
        )
        var nearest: PartPicker<ModelPart>? = null
        for (model in models) {
            val picked = model.pickPart(pickRay, nearest?.distance ?: reach, poses[model].orEmpty())
            if (picked.part != null) nearest = picked
        }
        val part = nearest?.part ?: return null
        return ModelPartHit(part, ray.origin + direction * nearest.distance.toFloat(), nearest.isExact)
    }

    /**
     * Holds the models as they are now until their triangles are read: the answer is for a finger that
     * landed at this moment, and a model that moves has moved on since.
     */
    fun hold(): HeldAim {
        val isKnown = models.none { PickGeometries.isReading(it.model) }
        if (isKnown) return hit().let { hit -> HeldAim { action -> hit?.let(action) } }
        val poses = models.associateWith { it.partPose() }
        return HeldAim { action ->
            PickGeometries.whenRead(models.map { it.model }) {
                // The screen may have closed since, and an engine destroyed first leaves its models as they were.
                if (models.all { it.engine.isValid }) hit(poses)?.let(action)
            }
        }
    }
}

/** What a finger landed on. */
internal fun interface HeldAim {
    /** Runs the action with the part it landed on, if any: at once, or as soon as it can be told. */
    fun whenKnown(action: (ModelPartHit) -> Unit)
}
