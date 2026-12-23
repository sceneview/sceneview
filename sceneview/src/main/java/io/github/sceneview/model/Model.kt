package io.github.sceneview.model

import com.google.android.filament.Box
import com.google.android.filament.gltfio.Animator
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.isReleased
import io.github.sceneview.Entity
import io.github.sceneview.math.toVector3Box
import java.util.WeakHashMap

/**
 * Type alias mapping Filament's [FilamentAsset] to the SceneView domain name [Model].
 *
 * A [Model] represents a loaded glTF/GLB asset containing meshes, materials,
 * animations, lights, and cameras.
 */
typealias Model = FilamentAsset

/**
 * `true` once this model was destroyed — by `ModelLoader.destroyModel`, `clear` or `destroy`, or
 * by `rememberModelInstance` leaving the composition.
 *
 * gltfio frees a destroyed model's instances and animator without clearing their handles, so any
 * Filament call on them afterwards reads freed memory: a native crash no `try` catches. Check this
 * before using a model, or a [ModelInstance] of it, that something else may have destroyed.
 */
val Model.isDestroyed: Boolean get() = isReleased

/**
 * Returns the debug names of all renderable entities in this model.
 * Useful for finding sub-meshes by name (e.g. for selective material overrides).
 */
val Model.renderableNames get() = renderableEntities.map { getName(it) }

/**
 * Computes an axis-aligned collision shape from the model's [rest-pose bounding box][restPoseBoundingBox].
 * Used by the [CollisionSystem][io.github.sceneview.collision.CollisionSystem] for hit testing.
 */
val Model.collisionShape get() = restPoseBoundingBox.toVector3Box()

/**
 * The model's bounds in its rest pose, skinning included (#4949): the box its vertices fill once
 * moved by their nodes and joints. gltfio's [Model.getBoundingBox] is the same for a model without
 * skins whose parts all follow the axes, and stands for one that has morph targets. It is larger
 * once a part is turned (it moves the corners of the part's box), a hundred times too large for a
 * rig exported in centimetres under an armature scaled by 0.01, and thousands of times for
 * normalised positions, whose stored integers it takes for metres.
 *
 * Computed once at load by `ModelLoader`, from the glTF itself: `FilamentInstance
 * .recomputeBoundingBoxes()` is not in gltfio's Java API, and needs the source data SceneView
 * releases once a model is loaded. Animation and morph targets are not followed.
 *
 * The rest pose is the one a model shows with no animation playing. Some exports leave their parts
 * anywhere in it: read [startPoseBoundingBox] for the size an animated model has on screen.
 *
 * When a primitive's vertices or weights cannot be read (Draco, meshopt or sparse data) the box is
 * the accessors' min / max moved by its node, or by every joint of the skin: still enclosing, but
 * looser. A `.gltf` whose buffers are embedded `data:` URIs keeps gltfio's box.
 *
 * Read it instead of [Model.getBoundingBox] wherever a model is framed, scaled or placed from its
 * size: `ModelNode.boundingBox`, `scaleToUnits` and the collision shape already do.
 */
val Model.restPoseBoundingBox: Box get() = RestPoseBounds[this] ?: boundingBox

/**
 * The model's bounds at time 0 of its animations, all applied in order as
 * `ModelNode(autoAnimate = true)` does: the size to show or to compare with a room for a model
 * that plays. [restPoseBoundingBox] when no animation moves a node, when a skinned mesh's vertices
 * cannot be read (Draco, meshopt or sparse data), for a model without skins that has morph targets,
 * or when the model has no size at time 0 (one that grows in from a scale of 0).
 *
 * ```kotlin
 * val halfExtent = modelInstance.model.startPoseBoundingBox.halfExtent // metres, before any scale
 * ```
 *
 * `ModelNode.boundingBox`, `scaleToUnits` and the collision shape stay on the rest pose. Bounds of
 * the whole clip: [animationEnvelope].
 */
val Model.startPoseBoundingBox: Box get() = RestPoseBounds.start(this) ?: restPoseBoundingBox

/** The [restPoseBoundingBox] and [startPoseBoundingBox] `ModelLoader` measured, by identity. */
internal object RestPoseBounds {
    // Weak: a model dropped without destroyModel still frees its entry.
    private val bounds = WeakHashMap<FilamentAsset, FloatArray>()
    private val startBounds = WeakHashMap<FilamentAsset, FloatArray>()

    /** Records each `[minX, minY, minZ, maxX, maxY, maxZ]` for [model], or forgets it when `null`. */
    @Synchronized
    fun record(model: Model, rest: FloatArray?, start: FloatArray? = null) {
        if (rest?.size == 6) bounds[model] = rest.copyOf() else bounds.remove(model)
        if (start?.size == 6) startBounds[model] = start.copyOf() else startBounds.remove(model)
    }

    @Synchronized
    fun forget(model: Model) {
        bounds.remove(model)
        startBounds.remove(model)
    }

    /** A fresh [Box] each call, as gltfio's own: a caller may change it. */
    @Synchronized
    operator fun get(model: Model): Box? = bounds[model]?.toBox()

    @Synchronized
    fun start(model: Model): Box? = startBounds[model]?.toBox()

    private fun FloatArray.toBox() = Box(
        (this[0] + this[3]) / 2, (this[1] + this[4]) / 2, (this[2] + this[5]) / 2,
        (this[3] - this[0]) / 2, (this[4] - this[1]) / 2, (this[5] - this[2]) / 2,
    )
}

/**
 * Finds a renderable entity by its glTF node name.
 *
 * @param name the glTF node name to search for.
 * @return the entity ID, or `null` if no entity with that name exists.
 */
fun Model.getRenderableByName(name: String): Entity? =
    getFirstEntityByName(name).takeIf { it != 0 }

/**
 * Finds the index of an animation by its name.
 *
 * @param animationName the name assigned to the animation in the glTF file.
 * @return the zero-based animation index, or `null` if no animation matches.
 */
fun Animator.getAnimationIndex(animationName: String) =
    (0 until animationCount).firstOrNull { getAnimationName(it) == animationName }