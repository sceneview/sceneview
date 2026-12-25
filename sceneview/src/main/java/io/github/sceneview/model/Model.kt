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
 * The model's bounds in its rest pose, skinning included (#4949). Each primitive contributes
 * the vertices it draws, moved by their nodes and joints. gltfio's [Model.getBoundingBox] can
 * overestimate a rotated part by transforming its box corners, a rig exported in centimetres by
 * ignoring the armature scale, or normalised positions by treating stored integers as metres.
 *
 * Computed once at load by `ModelLoader`, from the glTF itself: `FilamentInstance
 * .recomputeBoundingBoxes()` is not in gltfio's Java API, and needs the source data SceneView
 * releases once a model is loaded. Models with skins include initial position morph weights,
 * with node weights overriding mesh weights. Unskinned models with position morph targets
 * keep Filament's box. Later animation changes do not update this measurement.
 *
 * The rest pose is the one a model shows with no animation playing. Some exports leave their parts
 * anywhere in it: read [startPoseBoundingBox] for the size an animated model has on screen.
 *
 * When vertices, indices or weights are unavailable (Draco, meshopt, sparse or embedded data)
 * or exceed the load's measurement budget, the accessor bounds transformed by the node or each
 * joint give a looser box. Synchronous loads limit optional work but can still process large
 * rest skins in blocks on the calling thread. Prefer [io.github.sceneview.loaders.ModelLoader.loadModel]
 * for large models.
 *
 * Read it instead of [Model.getBoundingBox] wherever a model is framed, scaled or placed from its
 * size. `ModelNode.boundingBox`, `scaleToUnits` and the collision shape already do.
 * Read on the main thread while the model is live. A cache miss calls Filament.
 *
 * @throws IllegalStateException if the native fallback would read a destroyed model.
 */
val Model.restPoseBoundingBox: Box
    get() {
        RestPoseBounds[this]?.let { return it }
        check(!isDestroyed) { "Cannot read the bounds of a destroyed model." }
        return boundingBox
    }

/**
 * The model's bounds at time 0 of its animations, all applied in order as
 * `ModelNode(autoAnimate = true)` does. Falls back to [restPoseBoundingBox] when Filament
 * rejects the clips, key times cannot be validated, no animation moves a node, position morphs
 * are present, a skin cannot be measured, or the model has no size at time 0. Rigid parts can
 * use looser accessor bounds under the same limits as the rest pose. Read on the main thread
 * while the model is live, as the fallback may call Filament.
 *
 * ```kotlin
 * val halfExtent = modelInstance.model.startPoseBoundingBox.halfExtent // metres, before any scale
 * ```
 *
 * `ModelNode.boundingBox`, `scaleToUnits` and the collision shape stay on the rest pose. Bounds of
 * the whole clip are available from [animationEnvelope].
 *
 * @throws IllegalStateException if the native fallback would read a destroyed model.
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
        val restBox = rest?.centerAndHalfExtent()
        val startBox = start?.centerAndHalfExtent()
        if (restBox != null) bounds[model] = restBox else bounds.remove(model)
        if (startBox != null) startBounds[model] = startBox else startBounds.remove(model)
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

    // Both the sum of two positive corners and the distance between opposite corners can
    // overflow Float even when the centre and half extent fit. Cache a detached, checked copy.
    private fun FloatArray.centerAndHalfExtent(): FloatArray? {
        if (size != 6) return null
        val result = FloatArray(6)
        for (axis in 0..2) {
            val min = this[axis].toDouble()
            val max = this[axis + 3].toDouble()
            if (min > max) return null
            result[axis] = ((max + min) * 0.5).toFloat()
            result[axis + 3] = ((max - min) * 0.5).toFloat()
        }
        return result.takeIf { it.all(Float::isFinite) }
    }

    private fun FloatArray.toBox() = Box(this[0], this[1], this[2], this[3], this[4], this[5])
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
