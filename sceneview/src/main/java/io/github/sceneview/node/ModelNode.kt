package io.github.sceneview.node

import androidx.annotation.IntRange
import com.google.android.filament.IndexBuffer
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
import com.google.android.filament.VertexBuffer
import com.google.android.filament.gltfio.Animator
import com.google.android.filament.gltfio.FilamentAsset
import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.max
import com.google.android.filament.Box
import io.github.sceneview.Entity
import io.github.sceneview.collision.PartPicker
import io.github.sceneview.collision.PickMesh
import io.github.sceneview.collision.PickRay
import io.github.sceneview.collision.alive
import io.github.sceneview.components.RenderableComponent
import io.github.sceneview.geometries.Geometry
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.math.Position
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Size
import io.github.sceneview.math.Transform
import io.github.sceneview.model.Model
import io.github.sceneview.model.ModelInstance
import io.github.sceneview.model.AnimationEnvelope
import io.github.sceneview.model.PickGeometries
import io.github.sceneview.model.animationClipReplaces
import io.github.sceneview.model.animationEnvelope
import io.github.sceneview.model.camerasEntities
import io.github.sceneview.model.collisionShape
import io.github.sceneview.model.emptyNodeEntities
import io.github.sceneview.model.engine
import io.github.sceneview.model.getAnimationIndex
import io.github.sceneview.model.isDestroyed
import io.github.sceneview.model.lightEntities
import io.github.sceneview.model.model
import io.github.sceneview.model.renderableEntities
import io.github.sceneview.model.restPoseBoundingBox
import java.util.Collections
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.nextDown

/**
 * Create the ModelNode from a loaded model instance.
 *
 * Use your own single [ModelLoader] instance to load your GLB, glTF, STL, OBJ, PLY and 3MF files.
 *
 * @see ModelLoader
 */
open class ModelNode(
    /**
     * The [ModelInstance] to add to scene. Usually a renderable 3D model.
     */
    val modelInstance: ModelInstance,
    /**
     * Plays the animations automatically if the model has one.
     */
    autoAnimate: Boolean = true,
    /**
     * Scale the model to fit into a unit (usually meters) cube.
     *
     * Default is `null` to keep model original size.
     */
    scaleToUnits: Float? = null,
    /**
     * Makes this point of the model's bounding box the origin of the node: the model turns and
     * is scaled about it, and [position] says where it goes. See [centerOrigin].
     *
     * - `null` = Keep the original model center point
     * - `Position(x = 0.0f, y = 0.0f, z = 0.0f)` = Center the model horizontally and vertically
     * - `Position(x = 0.0f, y = -1.0f, z = 0.0f)` = center horizontal | bottom aligned
     * - `Position(x = -1.0f, y = 1.0f, z = 0.0f)` = left | top aligned
     * - ...
     */
    centerOrigin: Position? = null
) : Node(engine = modelInstance.engine, entity = modelInstance.liveRoot()) {

    interface ChildNode {
        val entity: Entity
        val modelInstance: ModelInstance
        val model get() = modelInstance.asset

        /**
         * Gets the `NameComponentManager` label for the given node, if it exists.
         *
         * The sub-nodes of a [ModelNode] read it once, when they are built, and keep it.
         *
         * @throws IllegalStateException once the model was destroyed ([isModelDestroyed]).
         */
        val name: String? get() = model.also { checkModelAlive("name") }.getName(entity)

        /**
         * Gets the glTF extras string for the asset or a specific node.
         *
         * @throws IllegalStateException once the model was destroyed ([isModelDestroyed]).
         */
        val extras: String? get() = model.also { checkModelAlive("extras") }.getExtras(entity)

        /**
         * Gets the names of all morph targets in the given entity.
         *
         * @throws IllegalStateException once the model was destroyed ([isModelDestroyed]).
         */
        val morphTargetNames: List<String>
            get() = model.also { checkModelAlive("morphTargetNames") }.getMorphTargetNames(entity).toList()

        private fun checkModelAlive(what: String) = check(!model.isDestroyed) {
            "ModelNode.ChildNode.$what: the model of this node was destroyed (ModelLoader.destroyModel, " +
                "clear or destroy). Stop using the node once its model is destroyed."
        }
    }

    inner class RenderableNode internal constructor(
        override val modelInstance: ModelInstance, entity: Entity
    ) : io.github.sceneview.node.RenderableNode(engine = modelInstance.engine, entity = entity),
        ChildNode {
        override var name = super<ChildNode>.name

        /**
         * @throws IllegalStateException once the model was destroyed ([isModelDestroyed]): gltfio
         * destroyed this entity with it, and its id can already name another renderable.
         */
        override fun getMaterialInstanceAt(@IntRange(from = 0) primitiveIndex: Int): MaterialInstance {
            checkModelAlive("RenderableNode.getMaterialInstanceAt")
            return super.getMaterialInstanceAt(primitiveIndex)
        }

        // The sanitize-once latch ([permanentlyValidEntities]) assumes a static renderable's AABB
        // can never go back to empty once observed valid. Explicitly mutating the geometry or the
        // bounding box of a *latched* renderable is the one out-of-band path that can re-introduce
        // an empty AABB (a degenerate box → Filament "AABB can't be empty" crash). Evicting the
        // entity from the latch on every such mutation makes the next [sanitizeEmptyBoundingBoxes]
        // pass re-scan it and re-detect the empty AABB before Filament can crash on it (#2311).

        /**
         * Takes this renderable out of [permanentlyValidEntities] after its geometry or bounding
         * box was written, and asks for the frame that re-scans it: a model at rest is not ticked
         * (#4451).
         *
         * The frame is asked for on the **model** — `sanitizeEmptyBoundingBoxes` is the model's
         * work. This sub-node has none of its own, and an unqualified `hasOwnFrameWork` here
         * would be this sub-node's: a step that does nothing, on a model that stays asleep.
         */
        private fun unlatchBoundingBox() {
            permanentlyValidEntities -= entity
            this@ModelNode.hasOwnFrameWork = true
        }

        override fun setGeometry(geometry: Geometry) {
            super.setGeometry(geometry)
            unlatchBoundingBox()
        }

        /** Whether it still draws the mesh of the model, the one [ModelPart]s are picked from. */
        internal var hasModelGeometry = true
            private set

        // A bound geometry also changes through `Geometry.update`, which rebinds this renderable
        // — new bounding box included — without going through `setGeometry` (#4344).
        override fun onGeometryApplied() {
            hasModelGeometry = false
            unlatchBoundingBox()
        }

        override fun setGeometryAt(
            primitiveIndex: Int,
            type: RenderableManager.PrimitiveType,
            vertices: VertexBuffer,
            indices: IndexBuffer,
            offset: Int,
            count: Int
        ) {
            super.setGeometryAt(primitiveIndex, type, vertices, indices, offset, count)
            hasModelGeometry = false
            unlatchBoundingBox()
        }

        override var axisAlignedBoundingBox: Box
            get() = super.axisAlignedBoundingBox
            set(value) {
                super.axisAlignedBoundingBox = value
                unlatchBoundingBox()
            }
    }

    inner class LightNode internal constructor(
        override val modelInstance: ModelInstance, entity: Entity
    ) : io.github.sceneview.node.LightNode(engine = modelInstance.engine, entity = entity),
        ChildNode {
        override var name = super<ChildNode>.name
    }

    inner class CameraNode internal constructor(
        override val modelInstance: ModelInstance, entity: Entity
    ) : io.github.sceneview.node.CameraNode(engine = modelInstance.engine, entity = entity),
        ChildNode {
        override var name = super<ChildNode>.name
    }

    inner class EmptyNode internal constructor(
        override val modelInstance: ModelInstance, entity: Entity
    ) : Node(engine = modelInstance.engine, entity = entity),
        ChildNode {
        override var name = super<ChildNode>.name
    }

    /**
     * [startTime] uses the same clock as the frames. A hidden speed change (including a pause)
     * counts time since the last frame only for timestamps within 60 seconds of System.nanoTime().
     * Before the first frame, an older start (e.g. a 90-second offset) is indistinguishable from
     * an app clock. Changing speed then applies the new rate to the offset, and pausing loses it.
     */
    class PlayingAnimation(
        val startTime: Long = System.nanoTime(),
        speed: Float = 1f,
        val loop: Boolean = true
    ) {
        // A clip the app starts itself, even at the same index, belongs to the app.
        internal var startedAutomatically = false
        // Apps can retain the entry after stopping it or disposing the model, and share it.
        internal val owners: MutableSet<ModelNode> = Collections.newSetFromMap(WeakHashMap())
        private fun isPlayedBy(node: ModelNode) = node.playback.any { it.value === this }
        private fun hasHiddenTime(node: ModelNode) = !node.isVisible || node.justShown.any { it === this }

        // Played so far, never wrapped: clips of different lengths can share this entry.
        private var seconds = 0.0
        private var startsAtEnd: Boolean? = null
        private var offsetsByDuration: Map<Float, Double>? = null
        private var lastFrameNanos = if (speed == 0f) Long.MIN_VALUE else startTime

        // Frames carry System.nanoTime(), unless the app calls onFrame with times of its own.
        private var onSystemClock = isSystemTime(startTime)

        var speed: Float = speed
            set(value) {
                if (field.toBits() == value.toBits()) return
                // A hidden scene can sleep through the change. Bank the time up to this
                // edit at the old rate, even if the next frame is already visible.
                if (field != 0f && owners.any { isPlayedBy(it) && hasHiddenTime(it) }) {
                    // Only its frames can move a clock of the app's own.
                    if (onSystemClock) advance(System.nanoTime())
                    if (!loop && field * value <= 0f) trimOvershoot()
                }
                field = value
                // There may be no frame at all between pause and resume.
                if (value == 0f) lastFrameNanos = Long.MIN_VALUE
                owners.forEach { if (isPlayedBy(it)) it.requestRender() }
            }

        // A hidden one-shot can run past its end before a frame removes it. Discard that
        // excess on pause or reversal, separately for each duration sharing this clock.
        private fun trimOvershoot() {
            val offsets = mutableMapOf<Float, Double>()
            for (node in owners) {
                if (!node.alive()) continue
                for ((index, clip) in node.playback) {
                    if (clip !== this || index !in 0 until node.animationCount) continue
                    val duration = node.animator.getAnimationDuration(index)
                    val start = if (startsAtEnd == true) duration.toDouble() else 0.0
                    val offset = timeAt(lastFrameNanos, duration) - (start + seconds)
                    if (offset != 0.0) offsets[duration] = offset
                }
            }
            offsetsByDuration = offsets.takeIf { it.isNotEmpty() }
        }

        // The progress observer runs before the animator. Reading the time must not advance it.
        internal fun timeAt(frameTimeNanos: Long, duration: Float): Double {
            if (duration <= 0f) return 0.0
            val played = playedAt(frameTimeNanos)
            val time = if (startsAtEnd ?: (speed < 0f)) duration + played else played
            if (!loop) return (time + (offsetsByDuration?.get(duration) ?: 0.0)).coerceIn(0.0, duration.toDouble())
            if (played == 0.0) return time
            val wrapped = time % duration
            return if (wrapped < 0.0) wrapped + duration else wrapped
        }

        private fun playedAt(frameTimeNanos: Long) =
            if (lastFrameNanos == Long.MIN_VALUE || frameTimeNanos <= lastFrameNanos) seconds
            else seconds + (frameTimeNanos - lastFrameNanos) / 1_000_000_000.0 * speed

        private fun isSystemTime(nanos: Long) = abs(System.nanoTime() - nanos) < 60_000_000_000L

        internal fun advance(frameTimeNanos: Long) {
            onSystemClock = isSystemTime(frameTimeNanos)
            if (speed == 0f) return
            seconds = playedAt(frameTimeNanos)
            startsAtEnd = startsAtEnd ?: (speed < 0f)
            lastFrameNanos = maxOf(lastFrameNanos, frameTimeNanos)
        }

        // Played again, it leaves from the pose it ended on, however late that frame came.
        internal fun ended(time: Double) {
            if (owners.any(::isPlayedBy)) return
            seconds = time
            offsetsByDuration = null
            startsAtEnd = false
        }

        // Keep the original data class API. Playback state belongs to this play only.
        operator fun component1() = startTime
        operator fun component2() = speed
        operator fun component3() = loop
        fun copy(startTime: Long = this.startTime, speed: Float = this.speed, loop: Boolean = this.loop) =
            PlayingAnimation(startTime, speed, loop)

        override fun equals(other: Any?) = other is PlayingAnimation && startTime == other.startTime &&
            speed.toBits() == other.speed.toBits() && loop == other.loop
        override fun hashCode() = (startTime.hashCode() * 31 + speed.hashCode()) * 31 + loop.hashCode()
        override fun toString() = "PlayingAnimation(startTime=$startTime, speed=$speed, loop=$loop)"
    }

    val renderableNodes = modelInstance.renderableEntities.map {
        RenderableNode(modelInstance, it)
    }
    val lightNodes = modelInstance.lightEntities.map {
        LightNode(modelInstance, it)
    }
    /**
     * Embedded cameras. Pass one as `cameraNode` with `cameraManipulator = null` to follow the file.
     * A resize or [CameraNode.contentPadding] keeps the whole frame without stretching it. A wider
     * view keeps the vertical field of view and shows more on the sides. A narrower one (often a
     * portrait phone) keeps the width and shows more above and below. gltfio supplies a square
     * reference frame when the file omits its aspect ratio. Orthographic cameras stay orthographic.
     *
     * Setting a focal length or field of view on the node replaces the file lens. Setting just
     * `near` or `far` keeps the framing. These choices survive a resize or camera switch.
     */
    val cameraNodes = modelInstance.camerasEntities.map { entity ->
        CameraNode(modelInstance, entity).apply {
            val lenses = fileCameraLenses.getOrPut(modelInstance.asset) { HashMap() }
            useFileLens(lenses.getOrPut(entity) { GltfCameraLens(camera) })
        }
    }
    val emptyNodes = modelInstance.emptyNodeEntities.map {
        EmptyNode(modelInstance, it)
    }

    val nodes: List<Node> =
        (renderableNodes + emptyNodes + lightNodes + cameraNodes)

    /**
     * The source [Model] ([FilamentAsset]) from the [ModelInstance].
     */
    val model get() = modelInstance.model

    private val partPicking by lazy(LazyThreadSafetyMode.NONE) {
        checkModelAlive("parts")
        ModelPartPicking(this)
    }

    /**
     * The parts of the model: one for each glTF mesh primitive, a piece of mesh drawn with one
     * material. The same objects on every read. To change one, see [ModelPart]:
     *
     * ```kotlin
     * node.parts.first { it.name == "Seat" }.setColor(Color.Red)
     * node.parts.forEach { it.reset() }
     * ```
     *
     * @throws IllegalStateException when first read once the model was destroyed.
     */
    val parts: List<ModelPart> get() = partPicking.parts

    /**
     * Called with the part of this model a finger tapped, the seat of a chair and not only the chair,
     * and the point it touched there, in world space: where to pin a label.
     *
     * ```kotlin
     * node.onPartTap = { hit -> hit.part.setColor(Color.Red) }
     * ```
     *
     * The tap uses the camera and mesh poses from the same frame, even when animation has moved
     * ahead. A TextureView identifies the buffer it displayed. A SurfaceView uses the latest frame
     * submitted to it. A tap inside the model's box that misses its triangles, or a tap on another
     * touchable node in front, calls nothing. The call comes with `onSingleTapConfirmed`, which
     * reports the nearest box and can name a different node. A double tap, drag or long press
     * cancels the tap.
     *
     * Setting it has the file of the model read again in the background, for its triangles: they are
     * kept until the model is destroyed, about 1.3 MB of Java heap for 100,000. A finger does the same
     * for the other touchable models it may be on, since one can hide another. A tap that comes first
     * is answered once those under the finger are read, or 2 seconds later with the boxes of those that
     * are not. A new tap takes its place. The visible meshes and listeners at finger down
     * determine the pick. Removing this listener or hiding the picked part cancels its tap.
     * If a model from the displayed frame was destroyed, the tap is cancelled when that model
     * could have covered the part.
     *
     * A part is told by its box instead, and [ModelPartHit.isExact] is `false`, in a model compressed
     * with Draco or meshopt, or of more than a million triangles, or once the models asked about keep
     * 24 MB of triangles. So it is when the file cannot be read again: a model created from a `Buffer`,
     * for example. And so it is when two pieces of the model have the same box and no name of their own:
     * moved, one could pass for the other. The log then says why, and `ModelLoader.keepPartTriangles` is
     * the way out. Such a model hides nothing from this one, unless it has an `onPartTap` too. Morph
     * targets and `EXT_mesh_gpu_instancing` are not followed.
     *
     * While a scene has a part listener, it saves poses on each submitted frame and tests the ray
     * when a finger lands, whatever gesture follows.
     *
     * @see ModelPart
     */
    var onPartTap: ((hit: ModelPartHit) -> Unit)? = null
        set(value) {
            val registrationChanged = (field == null) != (value == null)
            if (value == null) partTapRegistration = null
            else if (field == null) partTapRegistration = Any()
            field = value
            if (value != null) PickGeometries.request(model)
            if (registrationChanged) {
                collisionSystem?.partListenersChanged()
                requestRender()
            }
        }

    // Recomposition may update the lambda. Removing it ends the registration, even if the
    // exact same lambda comes back before Android confirms the tap.
    internal var partTapRegistration: Any? = null
        private set

    /** Where this model is drawn now, for a [pickPart] to come. */
    internal fun partPose() = partPicking.pose()

    /** What [ray] picks of this model, if anything before [maxDistance], where it is now or was in [pose]. */
    internal fun pickPart(
        ray: PickRay,
        maxDistance: Double = PickMesh.MISS,
        pose: ModelPartPicking.Pose? = null,
    ): PartPicker<ModelPart> = if (isModelDestroyed) PartPicker(maxDistance) else partPicking.pick(ray, maxDistance, pose)

    internal fun occludes(ray: PickRay, reach: Double): Boolean =
        !isModelDestroyed && partPicking.pick(ray, reach, anyHit = true).part != null

    /**
     * Called when an exception occurs during the model's frame (e.g. bone matrix update, popRenderable).
     *
     * Set this to handle frame errors programmatically (crash reporting, analytics, UI feedback).
     * When `null` (default), errors are logged via `android.util.Log.e`.
     */
    var onFrameError: ((Exception) -> Unit)? = null

    /**
     * `true` once the model was destroyed under this node, by `ModelLoader.destroyModel`, `clear`
     * or `destroy`. `rememberModelInstance` destroys it when it leaves the composition, possibly
     * before the node detaches. Check it before using a node that may outlive its model.
     *
     * gltfio frees the asset, its instance and its animator without clearing the instance's and
     * the animator's handles, so the node guards each of its members that reaches them:
     * - **do nothing:** the node's frame, [stopAnimation], [ModelPart.setColor], [ModelPart.reset];
     * - **throw [IllegalStateException]:** [boundingBox], [halfExtent], [extents], [center],
     *   [size], [worldSize], [worldBoundingBox], [scaleToUnitCube], [centerOrigin], [parts],
     *   [ModelPart.copyMaterialInstance], [ModelPart.setMaterialInstance],
     *   [animationCount], [playAnimation], [setAnimationSpeed], [skinCount], [skinNames],
     *   [materialVariantNames], [attachSkin], [detachSkin], [getJointCount]; on the sub-nodes, [ChildNode.name] (read once, when the
     *   sub-node is built), [ChildNode.extras], [ChildNode.morphTargetNames] and
     *   `RenderableNode.getMaterialInstanceAt`.
     *
     * Not guarded:
     * - [model] and [animator] are gltfio's own objects, handed out as they are: a call on them
     *   after the destroy is a native crash;
     * - the renderable state — [materialInstances], [setMaterialInstance], [isShadowCaster],
     *   [isShadowReceiver], [setMorphWeights], [setLayerVisible], [setLayerMask], [setPriority],
     *   [setCulling], [setScreenSpaceContactShadows], [setBlendOrder],
     *   [setGlobalBlendOrderEnabled] and the same members on the sub-nodes — goes through the
     *   engine's managers by entity, not through the asset. gltfio destroyed those entities with
     *   it: Filament ignores a write to an entity without a component and answers a read with its
     *   default. An entity id the engine has since given to another object is not detected,
     *   except by the reads that go through `RenderableNode.getMaterialInstanceAt` (the getter of
     *   [materialInstances]), which throw.
     */
    val isModelDestroyed: Boolean get() = model.isDestroyed

    private fun checkModelAlive(what: String) = check(!isModelDestroyed) {
        "ModelNode.$what: the model of this node was destroyed (ModelLoader.destroyModel, clear " +
            "or destroy). Stop using the node once its model is destroyed."
    }

    /**
     * The model's bounds in its rest pose, as loaded: the glTF accessors' min / max for a model
     * without skins and, for a skinned one, the box its vertices fill once moved by their joints
     * (#4949) — so a rig exported in centimetres under an armature scaled by 0.01 measures its
     * real 1.8 m, not 180. Animation and morph targets are not followed.
     *
     * It is not a bounding box over every FilamentInstance, only one determined at load time from
     * the asset data. gltfio's `recomputeBoundingBoxes()` is not reachable from its Java API, and
     * would need the source data SceneView releases once a model is loaded.
     *
     * @throws IllegalStateException once the model was destroyed, as [halfExtent], [extents],
     * [center] and [size] do.
     */
    val boundingBox: Box
        get() {
            checkModelAlive("boundingBox")
            return model.restPoseBoundingBox
        }
    val halfExtent get() = boundingBox.halfExtent.let { v -> Float3(v[0], v[1], v[2]) }
    val extents get() = halfExtent * 2.0f
    val center get() = boundingBox.center.let { v -> Float3(v[0], v[1], v[2]) }
    val size get() = extents * scale

    /**
     * The model's dimensions in world metres — width (X), height (Y) and depth (Z) of the
     * authored bounds multiplied by [worldScale], so parent scales count too. glTF is authored
     * in metres: a 1 m asset loaded without `scaleToUnits` under unscaled parents reports
     * `(1, 1, 1)`. Rotation does not change it; see [worldBoundingBox] for the space the model
     * occupies once rotated.
     *
     * @throws IllegalStateException once the model was destroyed ([isModelDestroyed]), as
     * [boundingBox] does.
     */
    val worldSize: Size
        get() {
            checkModelAlive("worldSize")
            return modelWorldSize(halfExtent, worldScale)
        }

    /**
     * Axis-aligned box enclosing the model's authored bounds after the full [worldTransform]
     * (parents, rotation, scale, translation). Its lowest Y is where the model touches the
     * floor; its X/Z extent is the footprint — what a contact shadow or a fit check needs.
     *
     * Like [boundingBox], it is the rest pose as loaded, skinning included: it does not follow
     * the animation playing.
     *
     * @throws IllegalStateException once the model was destroyed ([isModelDestroyed]), as
     * [boundingBox] does.
     */
    val worldBoundingBox: Box
        get() {
            checkModelAlive("worldBoundingBox")
            val (min, max) = worldAxisAlignedBounds(center, halfExtent, worldTransform)
            return Box(((min + max) * 0.5f).toFloatArray(), ((max - min) * 0.5f).toFloatArray())
        }

    /**
     * Retrieves the [Animator] for this instance.
     */
    var animator = modelInstance.animator

    /**
     * The number of animation definitions in the glTF asset.
     *
     * @throws IllegalStateException once the model was destroyed, as [playAnimation] and
     * [setAnimationSpeed] do.
     */
    val animationCount: Int
        get() {
            checkModelAlive("animationCount")
            return animator.animationCount
        }

    /**
     * Estimates a skinned animation clip's occupied volume in model space.
     *
     * Results are cached per asset, clip and bounded [samples] count. Use [AnimationEnvelope.transformed]
     * with this node's [worldTransform] before passing it to world-space camera framing.
     */
    fun animationEnvelope(clip: Int = 0, samples: Int = 24): AnimationEnvelope {
        checkModelAlive("animationEnvelope")
        return model.animationEnvelope(clip, samples)
    }

    /** Exact-name overload of [animationEnvelope]. Unknown names fall back to the rest-pose box. */
    fun animationEnvelope(clip: String, samples: Int = 24): AnimationEnvelope {
        checkModelAlive("animationEnvelope")
        return model.animationEnvelope(clip, samples)
    }

    // The render loop walks the backing entries directly, without wrapping them for public edits.
    private var animations = mutableMapOf<Int, PlayingAnimation>().observedBy(this, ::onAnimationChanged)
    internal val playback: Map<Int, PlayingAnimation> get() = animations.storage

    /**
     * The animations in flight, by animation index. Filled by [playAnimation], emptied by
     * [stopAnimation] and by a non-looping animation reaching its end; it can also be written
     * directly.
     *
     * A map assigned here is read and written through: the node keeps it as its storage and hands
     * back a view of it. Add an entry through this property (or [playAnimation]) rather than
     * through a reference kept to the assigned map — an entry that appears behind the node's back
     * in a model that was at rest is only picked up once something else gives the node a frame.
     * The same goes for one map assigned to two models: each sees only what is added through its
     * own property. Use [setAnimationSpeed] or edit [PlayingAnimation.speed] to pause or resume.
     *
     * Main thread only, reads and writes alike: the map has never been thread-safe, and the model
     * decides at the end of each of its frames whether it still needs the next one.
     */
    var playingAnimations: MutableMap<Int, PlayingAnimation>
        get() = animations
        set(value) {
            val hadClips = animations.isNotEmpty()
            animations = value.observedBy(this, ::onAnimationChanged)
            for (clip in value.values) clip.owners += this
            if (hadClips || value.isNotEmpty()) onAnimationChanged(null)
        }

    // Between showing the model and its first visible frame, only clips that were
    // moving at that transition can still owe time at the previous speed.
    private var wasHidden = false
    private var justShown = emptyList<PlayingAnimation>()

    override fun updateVisibility() {
        super.updateVisibility()
        val visible = isVisible
        if (wasHidden && visible) justShown = playback.values.filter { it.speed != 0f }
        wasHidden = !visible
    }

    // Removing even a paused clip changes the framing and ground shadow on the next frame.
    private fun onAnimationChanged(added: PlayingAnimation?) {
        added?.owners?.add(this)
        if (justShown.isNotEmpty()) justShown = justShown.filter { clip -> playback.values.any { it === clip } }
        if (playingAnimations.isNotEmpty()) hasOwnFrameWork = true
        requestRender()
    }

    /**
     * The clips whose transforms Filament retains on this instance's entities. Kept per
     * [modelInstance], not per node (#5318): [destroy] leaves the glTF components and their
     * transforms in place, so a node rebuilt around the same live instance — a remount, with
     * `autoAnimate = false` or not — shows the pose the previous node composed and must frame it.
     */
    private val animationComposition =
        animationCompositions.getOrPut(modelInstance) { AnimationCompositionTracker() }

    /** Whether Filament has written a pose composed from multiple animation clips. */
    internal val hasRetainedComposedPose: Boolean
        get() = animationComposition.hasRetainedComposition

    /** Clips whose non-overridden channels still contribute to Filament's retained pose. */
    internal val retainedAnimationClips: List<Int>
        get() = animationComposition.retainedClips

    /** Last clip that wrote transforms retained by Filament, even after playback stops. */
    internal val lastAppliedAnimationClip: Int?
        get() = animationComposition.lastAppliedClip

    /**
     * Tracks renderable entities whose AABB was empty and had culling/shadows disabled.
     * Once the AABB becomes valid, culling and shadows are re-enabled and the entity is
     * removed from this set.
     */
    private val sanitizedEntities = mutableSetOf<Entity>()

    /**
     * Tracks renderable entities whose AABB has been observed valid (non-empty) AND whose
     * shape has no runtime AABB-mutating driver, so they are skipped by
     * [sanitizeEmptyBoundingBoxes] on subsequent frames.
     *
     * Only static renderables are latched here: the whole model must have no skins
     * ([ModelInstance.skinCount] == 0) and the renderable itself must have no morph targets
     * ([RenderableManager.getMorphTargetCount] == 0). Skinning and morphing are the runtime
     * drivers that can take a once-valid AABB back to empty (degenerate bone pose / zeroed
     * morph weight) — missing that `valid→empty` transition crashes Filament ("AABB can't be
     * empty…"), which is why skinned / morph-target renderables are deliberately NEVER latched
     * and keep the full per-frame valid↔empty check (#2273, #2280 revert).
     *
     * Out-of-band mutation (handled, #2311): explicitly mutating a *latched* renderable via
     * [RenderableComponent.setGeometry] / [RenderableComponent.setGeometryAt] / the
     * `axisAlignedBoundingBox` setter with a degenerate box re-introduces an empty AABB that this
     * latch would otherwise never re-scan. The [RenderableNode] inner class overrides those three
     * mutators to remove the entity from this set, so the next [sanitizeEmptyBoundingBoxes] pass
     * re-scans the entity and re-detects the empty AABB before Filament can crash on it.
     */
    private val permanentlyValidEntities = mutableSetOf<Entity>()

    /** Skins are created with the instance; read once rather than over JNI on every frame. */
    internal val hasSkins: Boolean = modelInstance.skinCount > 0

    /**
     * Whether a frame has something to do on this model — what `hasOwnFrameWork` is set to at the
     * end of construction and of every frame it ran on. Any of:
     *
     * - **an animation is in [playingAnimations]** — keep the step even when [isAnimating]
     *   lets the scene sleep. A visibility change can then show the current pose on its first frame;
     * - **the model has a skin**: its bone matrices are recomputed on every visible frame, which
     *   lets a skeleton posed by any means — a joint node moved, [animator] driven directly —
     *   reach the mesh. Nothing reports those writes, so a rigged model is ticked at rest too;
     * - **a renderable's bounding box is still being watched** by [sanitizeEmptyBoundingBoxes]:
     *   one that is empty for now, or one with morph targets, which is never latched.
     *
     * A fully loaded model with no skin, no morph target and nothing playing answers `false`, and
     * the scene then has no step for it. Two writes raise the model's flag again at once, since a
     * model at rest has no frame on which to find them:
     *
     * - an entry added to [playingAnimations] through the property or [playAnimation];
     * - a geometry or bounding-box write on one of [renderableNodes] — `setGeometry`,
     *   `setGeometryAt`, `axisAlignedBoundingBox`, or a `Geometry.update` on a geometry bound to
     *   it — which takes that renderable out of [permanentlyValidEntities].
     *
     * Read on the main thread only, like everything it reads.
     */
    private val needsFrame: Boolean
        get() = playingAnimations.isNotEmpty() || hasSkins ||
            permanentlyValidEntities.size != renderableNodes.size

    /**
     * Gets the skin count of this instance.
     *
     * @throws IllegalStateException once the model was destroyed ([isModelDestroyed]).
     */
    val skinCount: Int
        get() {
            checkModelAlive("skinCount")
            return modelInstance.skinCount
        }

    /**
     * Returns the names of all material variants.
     *
     * @throws IllegalStateException once the model was destroyed ([isModelDestroyed]).
     */
    val materialVariantNames: List<String>
        get() {
            checkModelAlive("materialVariantNames")
            return modelInstance.materialVariantNames.toList()
        }

    /**
     * Gets the skin name at skin index in this instance.
     *
     * @throws IllegalStateException once the model was destroyed ([isModelDestroyed]).
     */
    val skinNames: List<String>
        get() {
            checkModelAlive("skinNames")
            return modelInstance.skinNames.toList()
        }

    /**
     * Changes whether or not the renderable casts shadows.
     *
     * @see RenderableComponent.isShadowCaster
     */
    var isShadowCaster: Boolean
        get() = renderableNodes.all { it.isShadowCaster }
        set(value) = renderableNodes.forEach { it.isShadowCaster = value }

    /**
     * Changes whether or not the renderable can receive shadows.
     *
     * @see RenderableComponent.isShadowReceiver
     */
    var isShadowReceiver: Boolean
        get() = renderableNodes.all { it.isShadowReceiver }
        set(value) = renderableNodes.forEach { it.isShadowReceiver = value }

    init {
        // A replacement wrapper starts from the loaded root, not the last placement's
        // scale/origin correction. Weak keys leave the instance's lifetime with its owner.
        // By asset and root, not by instance: gltfio hands out more than one Java object for
        // the same native instance (`asset.instance` and the first of `createInstancedModel`).
        transform = initialModelTransforms.getOrPut(modelInstance.asset) { HashMap() }
            .getOrPut(modelInstance.root) { Transform(transform) }
        warnIfInstanceShared()
        attachToParents(this, nodes)
        // Sanitize renderable entities with empty AABBs to prevent Filament crash.
        // Filament 1.70+ enforces: "AABB can't be empty, unless culling is disabled
        // and the object is not a shadow caster/receiver".
        sanitizeEmptyBoundingBoxes()

        if (autoAnimate) {
            for (i in 0 until animator.animationCount) {
                playingAnimations[i] = PlayingAnimation().apply { startedAutomatically = true }
            }
        }
        scaleToUnits?.let { scaleToUnitCube(it) }
        centerOrigin?.let { centerOrigin(it) }
        collisionShape = model.collisionShape
    }

    /**
     * Sets up a root transform on the current model to make it fit into a unit cube.
     *
     * @param units the number of units of the cube to scale into.
     */
    fun scaleToUnitCube(units: Float = 1.0f) {
        val halfExtent = boundingBox.halfExtent.let { v -> Float3(v[0], v[1], v[2]) }
        val maxExtent = max(halfExtent) * 2.0f
        // Guard against empty bounding boxes (all-zero extents) which would cause
        // division by zero, producing Infinity/NaN scale values.
        if (maxExtent > 0f) {
            scale = Scale(units / maxExtent)
        }
    }

    /**
     * Makes a point of the model's bounding box the origin of this node, whatever the pivot the
     * file was authored with.
     *
     * The model is moved inside the node, by `-(center + origin * halfExtent)`, and the node
     * stays where it is. From then on:
     * - the model turns ([rotation], a two-finger twist) and is scaled ([scale], a pinch,
     *   [scaleToUnitCube]) about that point;
     * - [position] and [worldPosition] say where that point is;
     * - [transform] is the node's too: `Transform(position, quaternion, scale)`;
     * - [worldTransform] still takes the coordinates of the file to the world, so [boundingBox],
     *   [worldBoundingBox], the collision box and the child nodes you add keep their place on
     *   the model. For such a model it is the parent's `worldTransform`, this node's
     *   [transform], then the move.
     *
     * It can be called again, before or after a rotation or a scale: each call says where the
     * origin is, it does not add to the call before.
     *
     * Until 4.84 it moved the node instead, once, for the rotation and the scale of that moment:
     * a model whose pivot was elsewhere wandered about it when turned.
     *
     * @param origin Point of the model's bounding box to align with the node origin, in
     * normalized AABB coordinates (`0` = bounding-box center, `±1` = bounding-box faces):
     * - defaults to [0, 0, 0]: the bounding-box center lands on the node origin (true centering,
     *   even for models whose authored pivot is off-center)
     * - center horizontal | bottom aligned = [0, -1, 0]: the model sits on the node origin
     * - left | top aligned: [-1, 1, 0]
     */
    fun centerOrigin(origin: Position = Position(x = 0.0f, y = 0.0f, z = 0.0f)) {
        val shift = centerOriginTranslation(center, halfExtent, Scale(1f), origin)
        // A model already on the chosen point is left exactly as it was.
        val moves = (shift.x != 0f || shift.y != 0f || shift.z != 0f) &&
            shift.x.isFinite() && shift.y.isFinite() && shift.z.isFinite()
        shiftOrigin(shift.takeIf { moves })
    }

    /**
     * Applies rotation, translation, and scale to entities that have been targeted by the given
     * animation definition. Uses `TransformManager`.
     *
     * @param animationIndex Zero-based index for the `animation` of interest.
     * @param speed The rate at which the `animation` plays. Reverses the `animation` if negative.
     * Pauses the `animation` if zero.
     * @param loop Specifies if the `animation` should repeat forever.
     *
     * Main thread only, like every write to [playingAnimations].
     *
     * @see Animator.getAnimationCount
     */
    fun playAnimation(animationIndex: Int, speed: Float = 1f, loop: Boolean = true) {
        if (animationIndex in 0 until animationCount) {
            playingAnimations[animationIndex] = PlayingAnimation(speed = speed, loop = loop)
        }
    }

    /**
     * @see playAnimation
     * @see Animator.getAnimationName
     */
    fun playAnimation(animationName: String, speed: Float = 1f, loop: Boolean = true) {
        checkModelAlive("playAnimation")
        animator.getAnimationIndex(animationName)?.let { playAnimation(it, speed, loop) }
    }

    /**
     * Changes the rate or direction from the current pose. Time spent paused does not count.
     *
     * @param animationIndex Zero-based index for the `animation` of interest.
     * @param speed The rate at which the `animation` plays. Reverses the `animation` if negative.
     * Pauses the `animation` if zero.
     * @see playAnimation
     */
    fun setAnimationSpeed(animationIndex: Int, speed: Float) {
        if (animationIndex in 0 until animationCount) {
            playingAnimations[animationIndex]?.speed = speed
        }
    }

    /**
     * @see setAnimationSpeed
     * @see Animator.getAnimationName
     */
    fun setAnimationSpeed(animationName: String, speed: Float) {
        checkModelAlive("setAnimationSpeed")
        animator.getAnimationIndex(animationName)?.let { setAnimationSpeed(it, speed) }
    }

    /** Stops all animations by clearing [playingAnimations]. */
    @Deprecated(
        message = "Never part of a published SceneView API. In 4.x: playingAnimations.clear(), or " +
            "stopAnimation(index) / stopAnimation(name) for a single animation.",
        replaceWith = ReplaceWith("playingAnimations.clear()"),
        level = DeprecationLevel.WARNING,
    )
    fun stopAnimation() {
        playingAnimations.clear()
    }

    /**
     * Stops the animation at [animationIndex], removing it from the set of playing animations.
     *
     * @param animationIndex Zero-based index for the animation to stop.
     */
    fun stopAnimation(animationIndex: Int) {
        // Stopping from composition disposal must stay safe after the model was destroyed.
        if (!isModelDestroyed && animationIndex in 0 until animationCount) {
            playingAnimations.remove(animationIndex)
        }
    }

    /**
     * Stops the named animation, removing it from the set of playing animations.
     *
     * @param animationName The glTF animation name to stop.
     * @see stopAnimation
     * @see Animator.getAnimationName
     */
    fun stopAnimation(animationName: String) {
        // Nothing plays on a destroyed model, and the `ModelNode` composable stops its named
        // animation on dispose, which can come after `rememberModelInstance` destroyed the model.
        if (isModelDestroyed) {
            android.util.Log.d(
                "SceneView",
                "ModelNode.stopAnimation(\"$animationName\"): its model was destroyed, nothing to stop"
            )
            return
        }
        animator.getAnimationIndex(animationName)?.let { stopAnimation(it) }
    }

    /**
     * Attaches the given skin to the given node, which must have an associated mesh with
     * BONE_INDICES and BONE_WEIGHTS attributes.
     *
     * This is a no-op if the given skin index or target is invalid.
     *
     * @throws IllegalStateException once the model was destroyed ([isModelDestroyed]).
     */
    fun attachSkin(target: Node, @IntRange(from = 0) skinIndex: Int = 0) {
        checkModelAlive("attachSkin")
        modelInstance.attachSkin(skinIndex, target.entity)
    }

    /**
     * Attaches the given skin to the given node, which must have an associated mesh with
     * BONE_INDICES and BONE_WEIGHTS attributes.
     *
     * This is a no-op if the given skin index or target is invalid.
     *
     * @throws IllegalStateException once the model was destroyed ([isModelDestroyed]).
     */
    fun detachSkin(target: Node, @IntRange(from = 0) skinIndex: Int = 0) {
        checkModelAlive("detachSkin")
        modelInstance.detachSkin(skinIndex, target.entity)
    }

    /**
     * Gets the joint count at skin index in this instance.
     *
     * @throws IllegalStateException once the model was destroyed ([isModelDestroyed]).
     */
    open fun getJointCount(@IntRange(from = 0) skinIndex: Int = 0): Int {
        checkModelAlive("getJointCount")
        return modelInstance.getJointCountAt(skinIndex)
    }

    /**
     * Changes the material instances binding for the given primitives.
     *
     * @see RenderableComponent.materialInstances
     */
    var materialInstances: List<List<MaterialInstance>>
        get() = renderableNodes.map { it.materialInstances }
        set(value) {
            value.forEachIndexed { index, materialInstances ->
                renderableNodes[index].materialInstances = materialInstances
            }
        }

    /**
     * Changes the material instance binding for all primitives.
     *
     * @see RenderableComponent.setMaterialInstances
     */
    fun setMaterialInstance(materialInstance: MaterialInstance) {
        renderableNodes.forEach { it.setMaterialInstances(materialInstance) }
    }

    /**
     * Updates the vertex morphing weights on a renderable, all zeroes by default.
     *
     * The renderable must be built with morphing enabled. In legacy morphing mode, only the first
     * 4 weights are considered.
     *
     * @see RenderableComponent.setMorphWeights
     */
    fun setMorphWeights(weights: FloatArray, @IntRange(from = 0) offset: Int = 0) =
        renderableNodes.forEach { it.setMorphWeights(weights, offset) }

    /**
     * Changes the visibility.
     *
     * @see RenderableManager.setLayerMask
     */
    fun setLayerVisible(visible: Boolean) = renderableNodes.forEach { it.setLayerVisible(visible) }

    /**
     * Changes the visibility bits.
     *
     * @see RenderableComponent.setLayerMask
     */
    fun setLayerMask(
        @IntRange(from = 0, to = 255) select: Int, @IntRange(from = 0, to = 255) value: Int
    ) = renderableNodes.forEach { it.setLayerMask(select, value) }

    /**
     * Changes the coarse-level draw ordering.
     *
     * @see RenderableComponent.setPriority
     */
    fun setPriority(@IntRange(from = 0, to = 7) priority: Int) =
        renderableNodes.forEach { it.setPriority(priority) }

    /**
     * Changes whether or not frustum culling is on.
     *
     * @see RenderableComponent.setCulling
     */
    fun setCulling(enabled: Boolean) = renderableNodes.forEach { it.setCulling(enabled) }

    /**
     * Changes whether or not the renderable can use screen-space contact shadows.
     *
     * @see RenderableComponent.setScreenSpaceContactShadows
     */
    fun setScreenSpaceContactShadows(enabled: Boolean) =
        renderableNodes.forEach { it.setScreenSpaceContactShadows(enabled) }

    /**
     * Changes the drawing order for blended primitives.
     *
     * The drawing order is either global or local (default) to this Renderable.
     * In either case, the Renderable priority takes precedence.
     *
     * @param blendOrder draw order number (0 by default). Only the lowest 15 bits are used.
     *
     * @see RenderableComponent.setBlendOrder
     */
    fun setBlendOrder(@IntRange(from = 0, to = 65535) blendOrder: Int) {
        renderableNodes.forEach { it.setBlendOrder(blendOrder) }
    }

    /**
     * Changes whether the blend order is global or local to this Renderable (by default).
     *
     * @param enabled true for global, false for local blend ordering.
     *
     * @see RenderableComponent.setGlobalBlendOrderEnabled
     */
    fun setGlobalBlendOrderEnabled(enabled: Boolean) {
        renderableNodes.forEach { it.setGlobalBlendOrderEnabled(enabled) }
    }

    // Hiding the mesh does not switch off glTF lights or stop a view using a file camera.
    // A hidden clip's next sample includes the time spent off screen.
    private val isAnimating: Boolean
        get() = playback.any { it.value.speed != 0f } &&
            (isVisible || lightNodes.isNotEmpty() || cameraNodes.any { it.view?.camera?.entity == it.entity })

    init {
        // A glTF animation in flight keeps the scene rendering under `FrameRatePolicy.OnDemand`:
        // the skinning / morphing write-back happens in `onOwnFrame` below, which no transform setter
        // goes through, so nothing else would invalidate.
        addFrameActivityProvider { isAnimating }
        // `autoAnimate` raised it already when it started something; a rigged or still-loading
        // model raises it here, and a static one leaves it down.
        hasOwnFrameWork = needsFrame
    }

    /**
     * Kept for binary compatibility, and does nothing of its own: the model's per-frame work
     * moved to `onOwnFrame` (#4451), so the scene no longer has to call this on every frame —
     * and walk every node of the glTF under it — to reach that work.
     * `SceneFrameDispatch` relies on this body being `super` alone, and
     * `LibraryOnFrameOverridesContractTest` fails the build the day it is not.
     */
    override fun onFrame(frameTimeNanos: Long) {
        super.onFrame(frameTimeNanos)
    }

    /**
     * The model's frame: renderables that became ready, the playing animations, the bone
     * matrices. Runs after the node's `onFrame` callback, as it did when it was the tail of the
     * `onFrame` override, and only while [needsFrame] says there is a reason to.
     */
    override fun onOwnFrame(frameTimeNanos: Long) {
        justShown = emptyList()
        if (isModelDestroyed) {
            // `rememberModelInstance` destroys the model when it leaves the composition, and the
            // node can detach from a child composition a frame later. The asset, its instance and
            // its animator are freed: nothing left to pop, animate or skin, and no frame to ask for.
            animations.storage.clear()
            hasOwnFrameWork = false
            return
        }
        try {
            // Capture BEFORE applyAnimations(): a non-looping animation removes itself
            // from `playingAnimations` on the same frame it writes its final pose, so a
            // post-call `isNotEmpty()` check would skip invalidation on that stop-frame
            // and leave a stale world cache (#2264 re-review). `wasAnimating` covers it.
            var wasAnimating = false
            try {
                model.popRenderable()
                // Re-sanitize after popRenderable() which may make new entities available
                // for rendering that could have empty AABBs.
                sanitizeEmptyBoundingBoxes()
                wasAnimating = isAnimating
                if (wasAnimating) {
                    animationComposition.record(playback) { covering, covered ->
                        model.animationClipReplaces(covering, covered)
                    }
                    applyAnimations(
                        animator, animations.storage, finishedAnimationIndices, frameTimeNanos
                    )
                } else if (animations.isNotEmpty()) {
                    // Track time without posing the hidden mesh or asking for another frame.
                    playback.forEach { (_, clip) -> clip.advance(frameTimeNanos) }
                }
                // A visible skeleton can also be posed directly by the app in onFrame.
                if ((wasAnimating || hasSkins) && isVisible) animator.updateBoneMatrices()
            } finally {
                // glTF animation (applyAnimations) writes the sub-nodes' transforms straight
                // into the Filament TransformManager, bypassing the Node setters that normally
                // invalidate the caches. Invalidate the sub-nodes explicitly on any frame an
                // animation was active (including the final stop-frame):
                //  - the world cache (#2264), so reads of their worldPosition / worldQuaternion /
                //    etc. never return a stale value;
                //  - the local matrix mirror (#3718), so a later `subNode.position = p` is not
                //    mistaken for a redundant write of the value the node last pushed itself. The
                //    animator has moved the entity since, and skipping that write would leave
                //    Filament on the last keyframe for good.
                //
                // In a `finally` because `applyAnimations()` writes the sub-nodes one by one:
                // if it — or `updateBoneMatrices()` after it — throws part-way, some entities
                // have already moved. Skipping the invalidation there would leave exactly the
                // stale caches this guards against, on a frame the scene is already unhappy.
                // Errors still reach `onFrameError` through the outer `catch`.
                if (wasAnimating) {
                    nodes.forEach {
                        it.invalidateTransformCache()
                        it.onWorldTransformChanged()
                    }
                }
            }
        } catch (e: Exception) {
            onFrameError?.invoke(e)
                ?: android.util.Log.e("SceneView", "ModelNode.onFrame error", e)
        }
        // After the work, so the frame on which a non-looping animation wrote its last pose and
        // left `playingAnimations` is the last one the model asks for.
        hasOwnFrameWork = needsFrame
    }

    /**
     * Propagates world-transform invalidation to the glTF sub-nodes.
     *
     * This override is **redundant but harmless** (kept for clarity and safety, #2303):
     * every node in [nodes] is also parented through [childNodes] (see the `init` block,
     * which assigns each sub-node's [Node.parent]), so the base
     * [Node.onWorldTransformChanged] — which walks [childNodes] — already reaches them.
     * Re-invalidating here is idempotent: [onWorldTransformChanged] only nulls the
     * already-null world cache, so the extra pass costs nothing observable while making
     * the sub-node invalidation explicit at this level should the parenting ever change.
     *
     * The genuinely-needed invalidation for animation is the `wasAnimating` pass in
     * `onOwnFrame`: glTF animation writes sub-node transforms straight into Filament,
     * bypassing the [Node] setters that would otherwise trigger this propagation (#2264).
     */
    override fun onWorldTransformChanged() {
        super.onWorldTransformChanged()
        // `nodes` is null while the base Node constructor runs (before the subclass
        // property initializers); guard against that early invalidation.
        @Suppress("UNNECESSARY_SAFE_CALL")
        nodes?.forEach { it.onWorldTransformChanged() }
    }

    /**
     * Checks renderable entities for empty AABBs and disables culling + shadows on them.
     *
     * Filament 1.70+ crashes with "AABB can't be empty, unless culling is disabled and the
     * object is not a shadow caster/receiver". This can happen when:
     * - glTF sub-entities have no geometry yet (skinned meshes awaiting bone transforms)
     * - Resources are still loading asynchronously (popRenderable makes them available gradually)
     * - The model has auxiliary entities with no mesh data
     *
     * Once the AABB becomes valid (non-empty), culling and shadows are re-enabled.
     *
     * **Per-frame cost (#2273).** This runs from [onOwnFrame] on every frame the model is ticked. To avoid issuing a
     * `getInstance` + `getAxisAlignedBoundingBox` JNI call (plus a `FloatArray(3)` allocation)
     * per renderable on every frame forever, a renderable is latched into
     * [permanentlyValidEntities] and skipped on subsequent frames **once, and only once, it is
     * both observed valid AND statically shaped** — i.e. the model has no skins and the
     * renderable has no morph targets, so its AABB can never collapse back to empty. Skinned /
     * morph-target renderables are never latched and keep the full per-frame check, preserving
     * the `valid→empty` detection that prevents the Filament empty-AABB crash for animated meshes.
     * When every renderable is latched (the steady state for a fully-loaded static model) the
     * method returns immediately with zero JNI work.
     */
    private fun sanitizeEmptyBoundingBoxes() {
        // Fast path: every renderable already permanently validated — nothing left to scan.
        if (permanentlyValidEntities.size == renderableNodes.size) return

        val renderableManager = modelInstance.engine.renderableManager
        // Skinning is a model-level property: if any skin exists, conservatively treat every
        // renderable as runtime-mutable (we can't cheaply map an entity to its skin), so none
        // get latched and the full per-frame check is preserved.
        val modelHasSkins = hasSkins
        val box = Box()
        renderableNodes.forEach { renderableNode ->
            // Already proven valid and static: never needs re-checking, skip the JNI calls.
            if (renderableNode.entity !in permanentlyValidEntities) {
                sanitizeRenderable(renderableNode.entity, renderableManager, box, modelHasSkins)
            }
        }
    }

    /**
     * Sanitizes a single renderable [entity] — see [sanitizeEmptyBoundingBoxes].
     *
     * Disables culling + shadows while the AABB is empty and re-enables them once it becomes
     * valid. A statically-shaped renderable (no model skins, no morph targets) is latched into
     * [permanentlyValidEntities] the first time it is observed valid so it is never re-scanned.
     */
    private fun sanitizeRenderable(
        entity: Entity,
        renderableManager: RenderableManager,
        box: Box,
        modelHasSkins: Boolean
    ) {
        val instance = renderableManager.getInstance(entity)
        if (instance == 0) return

        renderableManager.getAxisAlignedBoundingBox(instance, box)
        val halfExtent = box.halfExtent
        val isEmpty = halfExtent[0] == 0f && halfExtent[1] == 0f && halfExtent[2] == 0f

        if (isEmpty && entity !in sanitizedEntities) {
            // Empty AABB: disable culling and shadows to prevent Filament crash
            renderableManager.setCulling(instance, false)
            renderableManager.setCastShadows(instance, false)
            renderableManager.setReceiveShadows(instance, false)
            sanitizedEntities += entity
        } else if (!isEmpty && entity in sanitizedEntities) {
            // AABB is now valid: re-enable culling and shadows
            renderableManager.setCulling(instance, true)
            renderableManager.setCastShadows(instance, true)
            renderableManager.setReceiveShadows(instance, true)
            sanitizedEntities -= entity
        }

        // Latch only when valid AND no runtime AABB-mutating driver exists: no skins on the
        // model and no morph targets on this renderable. With neither, nothing the render loop
        // does can take the AABB back to empty, so it's safe to skip permanently. (Explicit
        // setGeometry / setGeometryAt / axisAlignedBoundingBox mutation evicts the entity from
        // the latch via RenderableNode — see the permanentlyValidEntities KDoc, #2311.) Animated
        // (skinned/morph) renderables are never latched — they keep the per-frame check that
        // catches a runtime valid→empty collapse.
        if (!isEmpty && !modelHasSkins && renderableManager.getMorphTargetCount(instance) == 0) {
            permanentlyValidEntities += entity
        }
    }

    /**
     * Reusable scratch list of finished (non-looping, completed) animation indices collected
     * during [applyAnimations]. Removals from [playingAnimations] are deferred to after the
     * per-frame walk so the loop never needs an explicit `MutableIterator` + in-place
     * `iterator.remove()`. Reused in place (cleared after draining); only ever touched on the
     * render thread inside [applyAnimations], so there is no race.
     */
    private val finishedAnimationIndices = ArrayList<Int>(0)
}

/** Tracks animation transforms that Filament retains after their clips leave playback. */
internal class AnimationCompositionTracker {
    private val appliedClips = linkedSetOf<Int>()

    val hasRetainedComposition: Boolean
        get() = appliedClips.size > 1
    val retainedClips: List<Int>
        get() = appliedClips.toList()
    var lastAppliedClip: Int? = null
        private set

    fun record(
        playing: Map<Int, ModelNode.PlayingAnimation>,
        replaces: (covering: Int, covered: Int) -> Boolean = { _, _ -> false },
    ) {
        playing.forEach { (clip, animation) ->
            if (animation.speed == 0f) return@forEach
            appliedClips.removeAll { covered -> covered != clip && replaces(clip, covered) }
            // Reinsert to mirror the current map's application order. Later clips have final say.
            appliedClips.remove(clip)
            appliedClips.add(clip)
            lastAppliedClip = clip
        }
    }
}

/**
 * Parents each of [nodes] to the node of [nodes] whose entity is its glTF parent, or to [root].
 *
 * One map lookup per node and one [Node.childNodes] write per parent. A linear search per node
 * and one copy-on-write `Set` per child cost O(n²) on the main thread, inside composition: a
 * Sketchfab model with a few thousand nodes froze it for seconds, an ANR in the field.
 */
internal fun attachToParents(
    root: Node,
    nodes: List<Node>,
    parentEntityOf: (Node) -> Entity? = { it.parentEntity },
) {
    val byEntity = HashMap<Entity, Node>(nodes.size * 2)
    nodes.forEach { byEntity.putIfAbsent(it.entity, it) }
    val childrenOf = LinkedHashMap<Node, MutableList<Node>>()
    nodes.forEach { node ->
        val parentEntity = parentEntityOf(node)
        val parent = if (parentEntity == root.entity) root else byEntity[parentEntity] ?: root
        childrenOf.getOrPut(parent) { ArrayList() } += node
    }
    childrenOf.forEach { (parent, children) -> parent.childNodes = parent.childNodes + children }
}

private val initialModelTransforms = WeakHashMap<FilamentAsset, HashMap<Int, Transform>>()

/** A new wrapper of the same instance must not take its last viewport for the original frame. */
private val fileCameraLenses = WeakHashMap<FilamentAsset, HashMap<Entity, GltfCameraLens>>()

/**
 * Animation history per instance, outliving the nodes that wrap it (#5318). Weak keys, like
 * [initialModelTransforms]: the entry leaves with the instance's owner. Main thread only, as
 * node construction and frames are.
 */
private val animationCompositions = WeakHashMap<ModelInstance, AnimationCompositionTracker>()

private val modelInstanceOwners = ModelInstanceOwners<ModelInstance, ModelNode> { !it.isDestroyed }

/**
 * One [ModelInstance] per [ModelNode] (#5272): logs a warning when another node still in use shows
 * this instance. Checked after the current main-thread message, so a node that replaces another in
 * the same recomposition (created before the old one is destroyed) is not reported.
 */
private fun ModelNode.warnIfInstanceShared() {
    val instance = modelInstance
    modelInstanceOwners.claim(instance, this)
    val node = this
    android.os.Handler(android.os.Looper.getMainLooper()).post {
        if (node.isDestroyed) return@post
        val others = modelInstanceOwners.othersThan(instance, node)
        if (others.isNotEmpty()) {
            android.util.Log.w(
                "SceneView",
                "This ModelInstance is shown by ${others.size + 1} ModelNodes at once. Each node needs " +
                    "its own instance: nodes sharing one move the same entities and draw a ghost. " +
                    "Load one per node (rememberModelInstance per node, or " +
                    "modelLoader.createInstancedModel(..., count) for copies of one model).",
            )
        }
    }
}

/**
 * The root entity of [this], checked before the [ModelNode] super constructor reads it: past
 * `ModelLoader.destroyModel`, the instance's handle points at freed memory.
 */
private fun ModelInstance.liveRoot(): Entity {
    check(!isDestroyed) {
        "Cannot create a ModelNode: its model was destroyed (ModelLoader.destroyModel, clear or " +
            "destroy). Create the node from a model that is still loaded."
    }
    return root
}

/**
 * Applies every animation of [playing] at [frameTimeNanos] through [animator], then drops the
 * non-looping ones that reached their end. [finished] is the caller's scratch list, left empty.
 */
private fun applyAnimations(
    animator: Animator,
    playing: MutableMap<Int, ModelNode.PlayingAnimation>,
    finished: ArrayList<Int>,
    frameTimeNanos: Long
) {
    // `forEach` over the map walks the backing LinkedHashMap.Entry nodes (which are persistent
    // — not boxed per frame; the Int key was boxed once at insert in playAnimation()). Finished
    // non-looping animations are collected into the reusable [finished] scratch and removed
    // after the walk, replacing the prior `iterator.remove()` mutation-during-iteration.
    playing.forEach { (index, animation) ->
        if (animation.speed == 0f) return@forEach

        val duration = animator.getAnimationDuration(index)
        val time = animation.timeAt(frameTimeNanos, duration)
        // Filament wraps at the exact duration, including the first pose in reverse.
        animator.applyAnimation(index, if (duration > 0f) minOf(time.toFloat(), duration.nextDown()) else 0f)
        animation.advance(frameTimeNanos)
        val ended = if (animation.speed > 0f) time >= duration else time <= 0.0
        if (!animation.loop && ended) finished.add(index)
    }
    if (finished.isNotEmpty()) {
        for (i in finished.indices) {
            val index = finished[i]
            val animation = playing.remove(index) ?: continue
            animation.ended(animation.timeAt(frameTimeNanos, animator.getAnimationDuration(index)))
        }
        finished.clear()
    }
}

/** Returns the first child node whose [ModelNode.ChildNode.name] matches [name]. */
inline operator fun <reified T : ModelNode.ChildNode> List<T>.get(name: String): T =
    first { it.name == name }

/** Returns the first child node whose [ModelNode.ChildNode.name] matches [name], or `null`. */
inline fun <reified T : ModelNode.ChildNode> List<T>.getOrNull(name: String): T? =
    firstOrNull { it.name == name }

/** Returns the first [MaterialInstance] whose [MaterialInstance.getName] matches [name]. */
inline operator fun <reified T : MaterialInstance> List<T>.get(name: String): T =
    first { it.name == name }

/** Returns the first [MaterialInstance] whose name matches [name], or `null`. */
inline fun <reified T : MaterialInstance> List<T>.getOrNull(name: String): T? =
    firstOrNull { it.name == name }

/**
 * Computes the [ModelNode.centerOrigin] translation: the offset that moves the point of the
 * model's bounding box selected by [origin] (normalized AABB coordinates, `-1..1` per axis,
 * `0` = AABB center) onto the node's local origin.
 *
 * The anchor point in unscaled model space is `center + origin * halfExtent`; negating it and
 * applying the node [scale] yields the parent-space translation that cancels it out. Using the
 * AABB [center] (not just the extents) makes the alignment correct for assets whose bounding
 * box is not authored centered on their pivot.
 *
 * Delegates to the shared `sceneview-core` [io.github.sceneview.math.centerOriginTranslation] —
 * `sceneview-web`'s `ModelNode.centerOrigin` calls the exact same KMP function (issue #2763), so
 * Android and Web cannot numerically diverge: a formula bug here fails on both platforms'
 * suites at once (`centerOriginGoldenVectors` in `sceneview-core` commonTest, plus this module's
 * own `ModelNodeCenterOriginFormulaTest`, mirroring the `resolveModelNodePosition` precedent).
 */
internal fun centerOriginTranslation(
    center: Float3,
    halfExtent: Float3,
    scale: Scale,
    origin: Position
): Position = io.github.sceneview.math.centerOriginTranslation(center, halfExtent, scale, origin)
