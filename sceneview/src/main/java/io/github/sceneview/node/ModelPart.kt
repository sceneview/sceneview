package io.github.sceneview.node

import androidx.compose.ui.graphics.Color
import com.google.android.filament.Material
import com.google.android.filament.MaterialInstance
import io.github.sceneview.collision.PartPicker
import io.github.sceneview.collision.PickMesh
import io.github.sceneview.collision.PickRay
import io.github.sceneview.loaders.GltfPickGeometry
import io.github.sceneview.material.PartMaterials
import io.github.sceneview.material.materialOrNull
import io.github.sceneview.material.setBaseColorFactor
import io.github.sceneview.material.setBaseColorIndex
import io.github.sceneview.material.setColor
import io.github.sceneview.math.colorOf
import io.github.sceneview.math.toLinearSpace
import io.github.sceneview.model.ModelInstance
import io.github.sceneview.model.PickGeometries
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
 *         ModelNode(modelInstance = chair, scaleToUnits = 1f, onPartTap = { selected = it })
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
 * @see io.github.sceneview.collision.HitResult.part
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
     * The material of this part alone: a copy of the model's, made on the first read, to set any
     * parameter of. Assign another instance, from a `MaterialLoader`, to replace it whole.
     *
     * ```kotlin
     * part.materialInstance.setRoughnessFactor(0.1f)
     * part.materialInstance = materialLoader.createColorInstance(Color.Gray, metallic = 1f)
     * ```
     *
     * The copy is destroyed with the model: draw nothing else with it. An instance assigned here
     * stays the caller's to destroy, after [reset] or the model's destruction.
     *
     * @throws IllegalStateException once the model was destroyed ([ModelNode.isModelDestroyed]).
     */
    var materialInstance: MaterialInstance
        get() = PartMaterials.own(renderableNode, primitiveIndex, handOut = true)
        set(value) = PartMaterials.assign(renderableNode, primitiveIndex, value)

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
        val own = PartMaterials.own(renderableNode, primitiveIndex, handOut = false)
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
 * Which part of a model a ray meets, from the [PickGeometries] of the model and the transforms its
 * entities have now: moved, animated or posed, a part is met where it is drawn.
 */
internal class ModelPartPicking(private val node: ModelNode) {

    private class Renderable(
        val node: ModelNode.RenderableNode,
        val parts: List<ModelPart>,
        val geometry: GltfPickGeometry.Node?,
    )

    private val geometry = PickGeometries[node.model]

    private val renderables: List<Renderable> = run {
        val positions = node.modelInstance.entities.withIndex().associate { (position, entity) -> entity to position }
        node.renderableNodes.map { renderable ->
            Renderable(
                node = renderable,
                parts = List(renderable.primitiveCount) { ModelPart(node, renderable, it) },
                geometry = positions[renderable.entity]?.let { geometry?.nodes?.getOrNull(it) },
            )
        }
    }

    val parts: List<ModelPart> = renderables.flatMap { it.parts }

    /** What [ray] picks, if anything before [maxDistance]. */
    fun pick(ray: PickRay, maxDistance: Double): PartPicker<ModelPart> {
        val picker = PartPicker<ModelPart>(maxDistance)
        val skins = HashMap<Int, FloatArray>()
        for (renderable in renderables) {
            if (!renderable.node.isVisible) continue
            val world = worldMatrix(renderable.node.entity)
            val geometry = renderable.geometry?.takeIf { renderable.node.hasModelGeometry }
            val joints = geometry?.skin?.takeIf { it in 0 until node.modelInstance.skinCount }
                ?.let { skin -> skins.getOrPut(skin) { jointMatrices(skin) } }
            for (part in renderable.parts) {
                val shape = if (geometry == null) null else geometry.shapes.getOrNull(part.primitiveIndex) ?: continue
                val mesh = shape?.mesh
                if (mesh != null) {
                    val distance = if (joints != null && mesh.isSkinned) {
                        mesh.distanceSkinned(ray, joints, picker.reach)
                    } else {
                        mesh.distance(ray, world, renderable.node.isSingleSided(part.primitiveIndex), picker.reach)
                    }
                    picker.addTriangle(part, distance)
                } else {
                    // Points and lines have no box: nothing to aim at.
                    val box = if (shape != null) shape.box ?: continue else renderable.node.box()
                    picker.addBox(part, box, ray, joints ?: world)
                }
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

    private fun ModelNode.RenderableNode.isSingleSided(primitive: Int) =
        getMaterialInstanceAt(primitive).cullingMode == Material.CullingMode.BACK

    private fun ModelNode.RenderableNode.box(): DoubleArray = axisAlignedBoundingBox.let { box ->
        DoubleArray(6) {
            val axis = it % 3
            (box.center[axis] + if (it < 3) -box.halfExtent[axis] else box.halfExtent[axis]).toDouble()
        }
    }

    private fun worldMatrix(entity: Int): FloatArray =
        node.engine.transformManager.let { it.getWorldTransform(it.getInstance(entity), FloatArray(16)) }

    private fun jointMatrices(skin: Int): FloatArray {
        val joints = node.modelInstance.getJointsAt(skin)
        val worlds = FloatArray(joints.size * 16)
        joints.forEachIndexed { index, joint -> worldMatrix(joint).copyInto(worlds, index * 16) }
        return PickMesh.jointMatrices(worlds, geometry?.inverseBinds?.getOrNull(skin))
    }
}
