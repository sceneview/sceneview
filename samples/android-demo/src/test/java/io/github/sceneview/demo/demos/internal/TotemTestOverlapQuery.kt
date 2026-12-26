package io.github.sceneview.demo.demos.internal

import dev.romainguy.kotlin.math.Quaternion
import io.github.sceneview.collision.CollisionShape
import io.github.sceneview.collision.TransformProvider
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Transform
import io.github.sceneview.math.toMatrix

/**
 * Test-only evaluator of [TotemColliderLayout] using `sceneview-core`'s [CollisionShape] SAT.
 *
 * Production code uses real collider `Node`s parented to each glTF `RenderableNode` via
 * `Node.overlapTestAll()`, so no duplicate rest-Y table or shadow evaluator ships in the app.
 */
internal object TotemShapeOverlapQuery : TotemOverlapQuery {
    private val restYByPart = mapOf(
        TotemPartId.ObsidianBase to 0.000f,
        TotemPartId.TerracottaVessel to 0.104f,
        TotemPartId.BrassCollar to 0.386f,
        TotemPartId.CobaltArch to 0.478f,
        TotemPartId.EmeraldLens to 0.710f,
        TotemPartId.IvoryFinial to 0.834f,
    )

    fun restYOf(part: TotemPartId): Float = restYByPart.getValue(part)

    private val localShapesByPart: Map<TotemPartId, List<CollisionShape>> =
        TotemColliderLayout.volumes.groupBy({ it.part }, { it.makeShape() })

    override fun overlappingParts(part: TotemPartId, simulation: TotemKineticSimulation): Set<TotemPartId> {
        val partShapes = transformedShapes(part, simulation)
        val hits = mutableSetOf<TotemPartId>()
        for (other in TotemPartId.entries) {
            if (other == part) continue
            val otherShapes = transformedShapes(other, simulation)
            if (partShapes.any { a -> otherShapes.any { b -> a.shapeIntersection(b) } }) {
                hits.add(other)
            }
        }
        return hits
    }

    private fun transformedShapes(part: TotemPartId, sim: TotemKineticSimulation): List<CollisionShape> {
        val p = sim.pieces.getValue(part)
        val matrix = Transform(
            position = Position(p.x, restYByPart.getValue(part) + p.y, p.z),
            quaternion = Quaternion.fromEuler(Rotation(p.pitch, p.yaw, p.roll)),
        ).toMatrix()
        val provider = TransformProvider { matrix }
        return localShapesByPart.getValue(part).map { it.transform(provider) }
    }
}
