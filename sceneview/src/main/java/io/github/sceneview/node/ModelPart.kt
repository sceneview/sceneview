package io.github.sceneview.node

import androidx.compose.ui.graphics.Color
import com.google.android.filament.Box
import com.google.android.filament.Material
import com.google.android.filament.MaterialInstance
import io.github.sceneview.collision.PartPicker
import io.github.sceneview.collision.PickMesh
import io.github.sceneview.collision.PickRay
import io.github.sceneview.material.PartMaterials
import io.github.sceneview.material.materialOrNull
import io.github.sceneview.material.setBaseColorFactor
import io.github.sceneview.material.setBaseColorIndex
import io.github.sceneview.material.setColor
import io.github.sceneview.math.Position
import io.github.sceneview.math.colorOf
import io.github.sceneview.math.toLinearSpace
import io.github.sceneview.model.ModelInstance
import io.github.sceneview.model.PickGeometries
import io.github.sceneview.model.PickGeometry
import kotlin.math.nextUp
import kotlin.math.sqrt

/**
 * One part of a glTF model: a piece of mesh drawn with one material, such as the seat of a chair or
 * the lens of a pair of glasses. Tell which one was tapped with `onPartTap`, then change it:
 *
 * ```kotlin
 * var selected by remember { mutableStateOf<ModelPart?>(null) }
 *
 * SceneView {
 *     rememberModelInstance(modelLoader, "models/chair.glb")?.let { chair ->
 *         ModelNode(modelInstance = chair, scaleToUnits = 1f, onPartTap = { selected = it.part })
 *     }
 * }
 * Text(selected?.name ?: "Tap a part")
 * Button(onClick = { selected?.setColor(Color.Red) }) { Text("Red") }
 * Button(onClick = { selected?.reset() }) { Text("Undo") }
 * ```
 *
 * A change stays on this part: neither the other parts drawn with the same glTF material nor the
 * other instances of the model move. It lasts until [reset], a material variant, or the model's
 * destruction.
 *
 * A glTF mesh with several materials is several parts, of the same [name]: exporters write one
 * *primitive* per material. To change every part drawn with a material, go through
 * [ModelNode.parts]:
 *
 * ```kotlin
 * part.node.parts.filter { it.materialName == part.materialName }.forEach { it.setColor(Color.Red) }
 * ```
 *
 * Main thread only, like every Filament call.
 *
 * @see ModelNode.onPartTap
 * @see ModelNode.parts
 * @see io.github.sceneview.collision.CollisionSystem.nearestPart
 */
class ModelPart internal constructor(
    /** The model this is a part of. */
    val node: ModelNode,
    /** The renderable of the model that draws this part, with the others of the same mesh. */
    val renderableNode: ModelNode.RenderableNode,
    /** Which primitive of [renderableNode] this part is. */
    val primitiveIndex: Int,
) {
    /** The name of the glTF node, or of its mesh when it has none: `"Seat"`. */
    val name: String? get() = renderableNode.name

    /**
     * The name of the glTF material the model draws this part with, whatever it was changed to
     * since. `null` once the model was destroyed.
     */
    val materialName: String?
        get() = if (node.isModelDestroyed) null else PartMaterials.original(renderableNode, primitiveIndex).name

    /**
     * Draws this part with a copy of its material, and returns the copy to set any parameter of:
     *
     * ```kotlin
     * part.copyMaterialInstance().setRoughnessFactor(0.1f)
     * ```
     *
     * One copy per part: called again, it returns the same one. [reset], [setMaterialInstance] and
     * the destruction of the model destroy it, so draw nothing else with it and ask again rather
     * than keep it.
     *
     * To only read the material, use `part.renderableNode.getMaterialInstanceAt(part.primitiveIndex)`.
     *
     * @throws IllegalStateException once the model was destroyed ([ModelNode.isModelDestroyed]).
     */
    fun copyMaterialInstance(): MaterialInstance = PartMaterials.own(renderableNode, primitiveIndex)

    /**
     * Draws this part with [materialInstance], from a `MaterialLoader`, until [reset]:
     *
     * ```kotlin
     * part.setMaterialInstance(materialLoader.createColorInstance(Color.Gray, metallic = 1f))
     * ```
     *
     * It stays the caller's to destroy, after [reset] or the model's destruction.
     *
     * @throws IllegalStateException once the model was destroyed ([ModelNode.isModelDestroyed]).
     */
    fun setMaterialInstance(materialInstance: MaterialInstance) =
        PartMaterials.assign(renderableNode, primitiveIndex, materialInstance)

    /**
     * Gives this part a color, and leaves the rest of its material: roughness, metalness, relief.
     *
     * The part gets exactly [color] by default, in place of its base color texture. With
     * [keepTexture] the texture stays and is multiplied by [color], as a glTF base color factor
     * does: it keeps its pattern, and only darkens, so it suits a light texture. Where the
     * material is transparent, the alpha of [color] is its opacity.
     *
     * Does nothing once the model was destroyed.
     */
    fun setColor(color: Color, keepTexture: Boolean = false) {
        if (node.isModelDestroyed) return
        val own = PartMaterials.own(renderableNode, primitiveIndex)
        val material = own.materialOrNull
        if (material == null || material.hasParameter("baseColorFactor")) {
            own.setBaseColorFactor(colorOf(color).toLinearSpace())
            if (!keepTexture && material?.hasParameter("baseColorIndex") == true) own.setBaseColorIndex(-1)
        } else if (material.hasParameter("color")) {
            own.setColor(color)
        }
    }

    /** Gives this part the material of the model back. Does nothing once the model was destroyed. */
    fun reset() {
        if (!node.isModelDestroyed) PartMaterials.reset(renderableNode, primitiveIndex)
    }

    override fun toString() = "ModelPart(name=$name, primitiveIndex=$primitiveIndex)"
}

/**
 * The part of a model a finger or a ray met, and where.
 *
 * @see ModelNode.onPartTap
 * @see io.github.sceneview.collision.CollisionSystem.nearestPart
 */
class ModelPartHit internal constructor(
    /** The part that was hit. */
    val part: ModelPart,
    /**
     * The point it was hit at, in world space: on the triangles of the part, or on its box when they are
     * not known.
     */
    val worldPosition: Position,
    /**
     * Whether the part was found on its triangles. `false` when it was on its box, which can hold
     * other parts: while the file of the model is being read, the first time a ray meets it, or for
     * good when its triangles cannot be read (see [ModelNode.onPartTap]).
     */
    val isExact: Boolean,
)

/**
 * Which part of a model a ray meets, from the [PickGeometries] of the model and the transforms its
 * entities have now: moved, animated or posed, a part is met where it is drawn.
 */
internal class ModelPartPicking(private val node: ModelNode) {

    private class Renderable(
        val node: ModelNode.RenderableNode,
        val parts: List<ModelPart>,
        /** Its position among the entities, as in [PickGeometry.nodes]. */
        val position: Int?,
    )

    private val renderables: List<Renderable> = run {
        val positions = node.modelInstance.entities.withIndex().associate { (position, entity) -> entity to position }
        node.renderableNodes.map { renderable ->
            Renderable(
                node = renderable,
                parts = List(renderable.primitiveCount) { ModelPart(node, renderable, it) },
                position = positions[renderable.entity],
            )
        }
    }

    val parts: List<ModelPart> = renderables.flatMap { it.parts }

    // Skin membership is fixed for the instance. Only the joint matrices change between frames.
    private val skins by lazy(LazyThreadSafetyMode.NONE) {
        List(node.modelInstance.skinCount) { node.modelInstance.getJointsAt(it) }
    }
    private val boxScratch = Box()

    /** A hidden mesh can also be a joint, so its matrix alone cannot tell us visibility. */
    inner class Pose(
        val matrices: Map<Int, FloatArray>,
        val visible: Map<Int, Mesh>,
    ) {
        /** Only saved transforms and cached geometry are safe after destruction. */
        fun mayBlock(ray: PickRay, distance: Double): Boolean {
            val geometry = PickGeometries[node.model]
            for (renderable in renderables) {
                val entity = renderable.node.entity
                val mesh = visible[entity] ?: continue
                val shapes = renderable.position?.let { geometry?.nodes?.getOrNull(it)?.shapes }
                if (mesh.original && shapes != null && shapes.all { it.mesh != null }) continue

                // A skin can leave its rest box. A mesh with an empty box can still be drawn.
                val box = mesh.box
                if (node.hasSkins || box.any { !it.isFinite() } ||
                    (0..2).any { box[it] > box[it + 3] } || (0..2).all { box[it] == box[it + 3] }
                ) return true
                val local = ray.into(matrices.getValue(entity)) ?: return true
                if (local.boxEntry(box) <= distance) return true
            }
            return geometry != null && pick(ray, distance.nextUp(), this, anyHit = true).part != null
        }
    }

    class Mesh(val original: Boolean, val box: DoubleArray, val singleSided: BooleanArray)

    fun pose(): Pose {
        val visible = HashMap<Int, Mesh>(renderables.size)
        val matrices = HashMap<Int, FloatArray>(renderables.size)
        for (renderable in renderables) {
            val mesh = renderable.node
            if (mesh.isDestroyed || !mesh.isVisible) continue
            visible[mesh.entity] = Mesh(
                mesh.hasModelGeometry, mesh.box(), BooleanArray(renderable.parts.size) { mesh.isSingleSided(it) },
            )
            matrices[mesh.entity] = worldMatrix(mesh.entity, null)
        }
        for (skin in skins) for (joint in skin) {
            matrices.getOrPut(joint) { worldMatrix(joint, null) }
        }
        return Pose(matrices, visible)
    }

    /** What [ray] picks before [maxDistance]. Occlusion needs any triangle, a tap needs the closest. */
    fun pick(
        ray: PickRay,
        maxDistance: Double,
        pose: Pose? = null,
        anyHit: Boolean = false,
    ): PartPicker<ModelPart> {
        // Asked each time: a part the app keeps must not keep the triangles of a destroyed model.
        val model = PickGeometries[node.model]
        val picker = PartPicker<ModelPart>(maxDistance)
        val skinMatrices = HashMap<Int, FloatArray>()
        for (renderable in renderables) {
            val entity = renderable.node.entity
            val held = pose?.visible?.get(entity)
            if (held == null && (pose != null || !renderable.node.isVisible)) continue
            val world = worldMatrix(entity, pose)
            val geometry = renderable.position?.takeIf { held?.original ?: renderable.node.hasModelGeometry }
                ?.let { model?.nodes?.getOrNull(it) }
            val joints = geometry?.skin?.takeIf { it in skins.indices }
                ?.let { skin -> skinMatrices.getOrPut(skin) { jointMatrices(skin, model?.inverseBinds?.getOrNull(skin), pose) } }
            for (part in renderable.parts) {
                val shape = if (geometry == null) null else geometry.shapes.getOrNull(part.primitiveIndex) ?: continue
                if (shape?.isSurface == false) continue
                val mesh = shape?.mesh
                if (mesh != null) {
                    // A button can query the same model every frame. Reject a rigid primitive
                    // outside the segment before reading its material or walking its triangles.
                    if (anyHit && joints == null && shape.box != null &&
                        (ray.into(world)?.boxEntry(shape.box) ?: PickMesh.MISS) >= maxDistance
                    ) continue
                    val distance = if (joints != null && mesh.isSkinned) {
                        mesh.distanceSkinned(ray, joints, picker.reach)
                    } else {
                        val singleSided = held?.singleSided?.get(part.primitiveIndex)
                            ?: renderable.node.isSingleSided(part.primitiveIndex)
                        mesh.distance(ray, world, singleSided, picker.reach)
                    }
                    picker.addTriangle(part, distance)
                } else if (!anyHit) {
                    // A box is a guess: good enough for a tap, not to hide what is drawn.
                    picker.addBox(part, shape?.box ?: held?.box ?: renderable.node.box(), ray, joints ?: world)
                }
                if (anyHit && picker.part != null) return picker
            }
        }
        return picker
    }

    private fun PartPicker<ModelPart>.addBox(part: ModelPart, box: DoubleArray, ray: PickRay, matrices: FloatArray) {
        val drawn = PickMesh.movedBox(box, matrices)
        val distance = if (matrices.size == 16) ray.into(matrices)?.boxEntry(box) else ray.boxEntry(drawn)
        if (distance == null || distance == PickMesh.MISS) return
        addBox(part, distance, size = sqrt((0 until 3).sumOf { (drawn[it + 3] - drawn[it]) * (drawn[it + 3] - drawn[it]) }))
    }

    /** `false` when its material cannot be read: destroyed by the app, for example. */
    private fun ModelNode.RenderableNode.isSingleSided(primitive: Int) =
        runCatching { getMaterialInstanceAt(primitive).cullingMode == Material.CullingMode.BACK }.getOrDefault(false)

    private fun ModelNode.RenderableNode.box(): DoubleArray =
        renderableManager.getAxisAlignedBoundingBox(renderableInstance, boxScratch).run {
            doubleArrayOf(
                (centerX - halfExtentX).toDouble(), (centerY - halfExtentY).toDouble(), (centerZ - halfExtentZ).toDouble(),
                (centerX + halfExtentX).toDouble(), (centerY + halfExtentY).toDouble(), (centerZ + halfExtentZ).toDouble(),
            )
        }

    private fun worldMatrix(entity: Int, pose: Pose?): FloatArray =
        pose?.matrices?.getValue(entity)
            ?: node.engine.transformManager.let { it.getWorldTransform(it.getInstance(entity), FloatArray(16)) }

    private fun jointMatrices(skin: Int, inverseBinds: FloatArray?, pose: Pose?): FloatArray {
        val joints = skins[skin]
        val worlds = FloatArray(joints.size * 16)
        joints.forEachIndexed { index, joint -> worldMatrix(joint, pose).copyInto(worlds, index * 16) }
        return PickMesh.jointMatrices(worlds, inverseBinds)
    }
}
