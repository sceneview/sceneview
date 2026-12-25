package io.github.sceneview.node

import android.os.Handler
import android.os.Looper
import androidx.annotation.MainThread
import androidx.annotation.RestrictTo
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import com.google.android.filament.Engine
import com.google.android.filament.Material
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Texture
import com.google.android.filament.TextureSampler
import dev.romainguy.kotlin.math.length
import io.github.sceneview.EngineDestroyQueue
import io.github.sceneview.geometries.Plane
import io.github.sceneview.isValid
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Size
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import java.nio.ByteBuffer

/**
 * The kind of real-world surface a [ContactShadowNode] grounds an object against (#2740).
 *
 * A contact shadow is not one shape: a lamp on a table casts a tight, crisp patch, while a TV
 * hanging on a wall reads as a soft haze pushed *below* the panel, because indoor light comes
 * from above and grazes the wall. Each context carries the gradient parameters that sell its
 * situation — the procedural equivalent of the per-context shadow textures Amazon "AR View"
 * bakes into its APK (`furnitureSpotlightTexture`, `tvWallSpotlightTexture`,
 * `tableTopSpotlightTexture`; see the teardown in #2740).
 *
 * All values are in the quad's normalised UV space, where `0.5` reaches the quad's edge.
 *
 * @property intensity Peak opacity at the darkest point of the pool, in `0..1`.
 * @property centerU   Horizontal offset of the pool centre, in `-0.5..0.5`.
 * @property centerV   Vertical offset of the pool centre, in `-0.5..0.5`. Negative pushes the
 *                     pool *down* the quad (see [ContactShadowNode] for the UV axis convention).
 * @property radiusU   Half-width of the fully-dark ellipse.
 * @property radiusV   Half-height of the fully-dark ellipse.
 * @property softness  Width of the fade beyond the ellipse. Small = a hard contact patch,
 *                     large = a diffuse ambient-occlusion haze.
 */
enum class ContactShadowContext(
    val intensity: Float,
    val centerU: Float,
    val centerV: Float,
    val radiusU: Float,
    val radiusV: Float,
    val softness: Float
) {
    /**
     * An object resting on the floor. Ceiling light puts the shadow directly underneath, so the
     * pool is centred and isotropic, and fairly dense — the object occludes most of the light
     * reaching the patch it covers.
     */
    Floor(
        intensity = 0.55f,
        centerU = 0.0f,
        centerV = 0.0f,
        radiusU = 0.30f,
        radiusV = 0.30f,
        softness = 0.55f
    ),

    /**
     * An object mounted flat against a wall (TV, framed art, mirror). Ceiling light grazes the
     * wall rather than facing it, so the shadow is *weaker*, *wider than it is tall*, and sits
     * **below** the object rather than behind its centre — hence the negative [centerV]. This is
     * the case a real shadow map cannot serve: a light coming from above is nearly parallel to
     * the wall, so it casts almost nothing onto it.
     */
    Wall(
        intensity = 0.38f,
        centerU = 0.0f,
        centerV = -0.10f,
        radiusU = 0.34f,
        radiusV = 0.20f,
        softness = 0.85f
    ),

    /**
     * A small object on a table or shelf. Closer to its surface and usually better lit from
     * several directions, so the patch is tighter and crisper than the [Floor] case.
     */
    TableTop(
        intensity = 0.60f,
        centerU = 0.0f,
        centerV = 0.0f,
        radiusU = 0.26f,
        radiusV = 0.26f,
        softness = 0.35f
    );
}

/**
 * A rounded-rectangle shape for a [ContactShadowNode], set through
 * [ContactShadowNode.footprint] in place of its context's ellipse.
 *
 * The pool is the node's full [ContactShadowNode.intensity] inside the rectangle and fades to
 * nothing across [fade] beyond its outline. The fade is the same width on every side: a 2.2 m
 * sofa gets the same band on its short sides as on its long ones, and the rectangle's corners
 * are covered, which an ellipse fitted to the same footprint leaves bare. Set the rectangle to
 * the object's footprint: the object hides the inside, and the band around it is the shadow a
 * viewer sees. A [cornerRadius] up to the smaller half-extent rounds it towards a disc, for
 * objects whose footprint is not a box.
 *
 * All four values are in the node's own units — metres at scale 1 — so they scale with the node
 * like its [size][ContactShadowNode]. The rectangle is centred on the quad (the context's centre
 * offset does not apply) and its half-extents run along the quad's `u` and `v` axes (see
 * [ContactShadowNode]'s UV table): X and Z for a floor quad, X and Y for a wall quad. `u` always
 * runs along X, so there is no YZ quad: a `size` with `x = 0` builds a degenerate plane. Make the
 * quad at least `2 × (half-extent + fade)` on each axis, or the band is cut at its border.
 *
 * @property halfU        Half-extent of the rectangle along `u`.
 * @property halfV        Half-extent of the rectangle along `v`.
 * @property fade         Width of the fade beyond the outline. Must be > 0, or the node keeps
 *                        the ellipse.
 * @property cornerRadius Corner radius of the rectangle, clamped to the smaller half-extent.
 */
class ContactShadowFootprint(
    val halfU: Float,
    val halfV: Float,
    val fade: Float,
    val cornerRadius: Float = 0.0f,
) {
    override fun equals(other: Any?): Boolean = this === other || other is ContactShadowFootprint &&
        halfU == other.halfU && halfV == other.halfV && fade == other.fade &&
        cornerRadius == other.cornerRadius

    override fun hashCode(): Int =
        ((halfU.hashCode() * 31 + halfV.hashCode()) * 31 + fade.hashCode()) * 31 + cornerRadius.hashCode()

    override fun toString(): String =
        "ContactShadowFootprint(halfU=$halfU, halfV=$halfV, fade=$fade, cornerRadius=$cornerRadius)"
}

/**
 * A procedural contact shadow — the soft dark pool that makes an object read as *touching* a
 * surface instead of floating above it (#2740 sub-task C).
 *
 * Unlike [io.github.sceneview.ar.node.ShadowReceiverPlaneNode], this node does not depend on
 * Filament's shadow map. It renders its own elliptical gradient, so it works at any light angle,
 * on any surface orientation, for a fixed cost. That independence is the point: indoors, ARCore's
 * `ENVIRONMENTAL_HDR` estimate resolves to a light coming from the ceiling, which is nearly
 * parallel to a wall — a TV mounted flat against that wall casts essentially nothing onto it and
 * reads as floating. A real shadow map serves the floor case and fails the wall case; a
 * procedural pool serves both.
 *
 * Pick the [ContactShadowContext] that matches the surface and the node configures its gradient
 * accordingly. To fit the pool to a rectangular object instead, set [footprint].
 *
 * ### UV axis convention
 *
 * The gradient is positioned in the quad's UV space, whose orientation follows from how
 * [Plane] builds its vertices — the geometry is **not** rotated to match its `normal` parameter:
 *
 * | Quad built as | `size` | Plane | `u` grows with | `v` grows with |
 * |---|---|---|---|---|
 * | Floor / tabletop | `Size(x, 0f, z)` | XZ | local +X | local **−Z** |
 * | Wall | `Size(x, y, 0f)` | XY | local +X | local +Y |
 *
 * So on a wall quad a negative `centerV` moves the pool down, which is what
 * [ContactShadowContext.Wall] wants. On a floor quad `v` runs against local Z — irrelevant for
 * the centred floor presets, but worth knowing before offsetting one by hand.
 *
 * Declarative usage (inside a `SceneView { }` or `ARSceneView { }` content block):
 * ```kotlin
 * ContactShadow(
 *     size = Size(1.6f, 1.0f, 0f),               // XY quad → wall
 *     context = ContactShadowContext.Wall,
 *     normal = Direction(z = 1f),
 * )
 * ```
 *
 * @param engine         The Filament [Engine] shared with the parent scene.
 * @param materialLoader [MaterialLoader] used to load `contact_shadow.filamat`, and
 *                       `contact_shadow_map.filamat` once a model footprint is captured.
 * @param size           Quad size in metres. Make it generously larger than the object —
 *                       the gradient fades out well before the edge.
 * @param context        Which surface this shadow grounds against; sets the gradient shape.
 * @param normal         Facing direction of the quad, which also drives the surface lift.
 *                       Must match how [size] was built (`Direction(y = 1f)` for an XZ quad,
 *                       `Direction(z = 1f)` for an XY quad).
 * @param intensity      Overrides the context's peak opacity. Defaults to the context value.
 *
 * @see ContactShadowContext
 * @see io.github.sceneview.SceneScope.ContactShadow
 */
open class ContactShadowNode private constructor(
    engine: Engine,
    private val materialLoader: MaterialLoader,
    private val material: Material,
    size: Size,
    normal: Direction,
    context: ContactShadowContext,
    intensity: Float,
    private val shadowMaterialInstance: MaterialInstance = materialLoader.createInstance(material)
) : PlaneNode(
    engine = engine,
    size = size,
    normal = normal,
    materialInstance = shadowMaterialInstance,
    builderApply = {
        // A contact shadow is a decal: it neither casts nor receives. Skipping the shadow path
        // entirely also sidesteps the degenerate-AABB crash a flat receiver hits (#2620) — that
        // failure lives in the cascaded-shadow-map code this node never enters.
        castShadows(false)
        receiveShadows(false)
        // A flat quad is never worth frustum-culling, and culling one feeds a zero-thickness
        // volume into Filament's culling math — the same reasoning as ShadowReceiverPlaneNode.
        culling(false)
    }
) {
    constructor(
        engine: Engine,
        materialLoader: MaterialLoader,
        size: Size = DEFAULT_SIZE,
        context: ContactShadowContext = ContactShadowContext.Floor,
        normal: Direction = Direction(y = 1.0f),
        intensity: Float = context.intensity
    ) : this(
        engine = engine,
        materialLoader = materialLoader,
        material = materialLoader.createMaterial(MATERIAL_FILE_LOCATION),
        size = size,
        normal = normal,
        context = context,
        intensity = intensity
    )

    private var mapMaterial: Material? = null
    private var mapInstance: MaterialInstance? = null
    private var mapTexture: Texture? = null
    private var footprintGeneration = 0L

    /** Peak opacity of the pool, in `0..1`. Updating it takes effect on the next frame. */
    var intensity: Float = intensity.coerceIn(0.0f, 1.0f)
        set(value) {
            val coerced = value.coerceIn(0.0f, 1.0f)
            if (field != coerced) {
                field = coerced
                shadowMaterialInstance.setParameter(MATERIAL_INTENSITY, coerced)
                mapInstance?.setParameter(MATERIAL_INTENSITY, coerced)
            }
        }

    /**
     * A rounded-rectangle pool with an absolute fade, in place of the [context]'s ellipse, or
     * `null` (the default) for the ellipse. The rectangle is centred on the quad; the context's
     * centre offset does not apply to it. Updating it takes effect on the next frame, and the
     * shader measures the quad itself, so resizing it with `updateGeometry` keeps the rectangle
     * true.
     */
    var footprint: ContactShadowFootprint? = null
        set(value) {
            if (field != value) {
                field = value
                applyFootprint(value)
            }
        }

    /** The surface context driving the gradient shape. Changing it re-applies every parameter. */
    var context: ContactShadowContext = context
        set(value) {
            if (field != value) {
                field = value
                applyContext(value)
            }
        }

    init {
        applyContext(context)
        // An invisible-by-design decal must never win touch resolution: SceneView routes gestures
        // to the first touchable hit, so a touchable shadow silently swallows every tap that
        // starts on the surface it covers — the #2630 regression, avoided here by construction.
        isTouchable = false
    }

    private fun applyContext(context: ContactShadowContext) {
        // The inherited material binding is caller-replaceable. Always update our own instance,
        // never an unrelated material read back from the renderable's first primitive.
        val instance = shadowMaterialInstance
        instance.setParameter(MATERIAL_INTENSITY, intensity.coerceIn(0.0f, 1.0f))
        instance.setParameter(MATERIAL_CENTER, context.centerU, context.centerV)
        instance.setParameter(MATERIAL_RADIUS, context.radiusU, context.radiusV)
        instance.setParameter(MATERIAL_SOFTNESS, context.softness)
        val offset = surfaceOffsetFor(geometry.normal)
        instance.setParameter(MATERIAL_SURFACE_OFFSET, offset.x, offset.y, offset.z)
        applyFootprint(footprint)
    }

    private fun applyFootprint(footprint: ContactShadowFootprint?) {
        val instance = shadowMaterialInstance
        val params = footprintParameters(footprint)
        instance.setParameter(MATERIAL_FOOTPRINT, params[0], params[1], params[2], params[3])
        mapInstance?.setParameter(MATERIAL_FOOTPRINT, params[0], params[1], params[2], params[3])
    }

    /**
     * Capture the lowest visible surfaces of a grounded [model] once and use them as a soft
     * contact shadow. The floor quad must be centered on the model's bounds in its parent's
     * frame. [modelLoader] lets the capture wait for its model resources. [scaleFactor] is the
     * observable uniform scale above that frame (such as an AR pinch).
     * Set [footprint] first: it is the shadow shown until the capture is ready, and the shape the
     * capture blends from.
     * Run on the main thread in a composition-owned coroutine (it needs a frame clock), keyed by
     * the model and this node. It keeps following [scaleFactor] and does not return until it is
     * cancelled. Cancelling restores the procedural shadow. Unsupported or empty captures keep
     * that shadow, and so does a model whose file holds an animation, a skin or a morph target.
     */
    @MainThread
    @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP_PREFIX)
    suspend fun followModelFootprint(model: ModelNode, modelLoader: ModelLoader, scaleFactor: () -> Float) {
        if (isDestroyed || !engine.isValid) return
        val generation = ++footprintGeneration
        clearModelMask()
        try {
            fun isCurrent() = generation == footprintGeneration && !isDestroyed && engine.isValid &&
                !model.isDestroyed && !model.isModelDestroyed
            // The object grows into place first: nobody looks at its feet yet, and any work here
            // would show in that animation.
            if (!awaitShown(model, modelLoader, ENTRANCE_MS, ::isCurrent)) return
            val decoder = mapMaterial
                ?: materialLoader.createMaterial(ContactShadowCapture.MATERIAL).also { mapMaterial = it }
            awake { ContactShadowCapture.compileShaders(model, decoder) }
            // Tracking may have been lost meanwhile: a hidden model has no surface to capture.
            if (!awaitShown(model, modelLoader, 0, ::isCurrent)) return
            val captured = awake { ContactShadowCapture.capture(model, materialLoader, decoder) } ?: return
            val pixels = ByteBuffer.allocateDirect(ContactShadowHeightMap.MASK_SIZE * ContactShadowHeightMap.MASK_SIZE)
            // Many models leave out the faces nobody sees: seen from below, a sofa may show its feet
            // alone. Little surface found, so keep some of the procedural pool under the rest.
            val poolFloor = if (captured.coverage < 0.2f) 0.35f else 0f
            var first = true
            snapshotFlow { ContactShadowHeightMap.quantizedScale(scaleFactor()) }.takeWhile { isCurrent() }.collect { scale ->
                val mask = withContext(Dispatchers.Default) { captured.mask(scale) } ?: return@collect
                if (!isCurrent()) return@collect
                applyModelMask(mask, pixels, first, poolFloor, generation)
                if (!isCurrent()) return@collect
                if (first) {
                    // Start with the exact procedural pool, then blend to the captured shape.
                    val start = withFrameNanos { it }
                    var fraction = 0f
                    while (fraction < 1f && generation == footprintGeneration && !isDestroyed && engine.isValid) {
                        fraction = withFrameNanos { ((it - start) / 260_000_000f).coerceIn(0f, 1f) }
                        if (generation != footprintGeneration || isDestroyed || !engine.isValid) break
                        mapInstance?.setParameter("mapMix", fraction)
                        requestRender()
                    }
                    first = false
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            android.util.Log.w("ContactShadowNode", "Could not capture model footprint", failure)
        } finally {
            if (generation == footprintGeneration && !isDestroyed && engine.isValid) clearModelMask()
        }
    }

    /** Keeps an on-demand render loop drawing during [block], whose answer needs frames to arrive. */
    private suspend fun <T> awake(block: suspend () -> T): T = coroutineScope {
        val wake = launch {
            while (isActive) {
                requestRender()
                withFrameNanos { }
            }
        }
        try {
            block()
        } finally {
            wake.cancel()
        }
    }

    /**
     * Waits until [model] has been on screen, with its textures, for [forMillis] in a row, at a low
     * cadence: tracking may come back much later. `false` when there is nothing left to wait for.
     */
    private suspend fun awaitShown(
        model: ModelNode, modelLoader: ModelLoader, forMillis: Long, isCurrent: () -> Boolean,
    ): Boolean {
        var needed = forMillis
        var shownMillis = 0L
        while (isCurrent()) {
            if (model.animationCount > 0 || model.skinCount > 0) {
                ContactShadowCapture.unavailable("the model is animated or skinned")
                return false
            }
            val shown = model.parent != null && model.isVisible && modelLoader.textureProgress(model.model) >= 1f
            if (shown && shownMillis >= needed) return true
            // It comes back with its entrance: let that play first.
            if (!shown) needed = maxOf(forMillis, ENTRANCE_MS)
            delay(POLL_MS)
            shownMillis = if (shown) shownMillis + POLL_MS else 0L
        }
        return false
    }

    private suspend fun applyModelMask(
        mask: ContactShadowHeightMap.Mask, pixels: ByteBuffer, first: Boolean, poolFloor: Float,
        generation: Long,
    ) {
        val texture = mapTexture ?: Texture.Builder()
            .width(ContactShadowHeightMap.MASK_SIZE).height(ContactShadowHeightMap.MASK_SIZE)
            .levels(1).format(Texture.InternalFormat.R8).build(engine).also { mapTexture = it }
        // Filament owns the upload buffer until its callback; never overwrite it in flight.
        pixels.clear()
        pixels.put(mask.pixels)
        pixels.flip()
        suspendCancellableCoroutine { continuation ->
            texture.setImage(engine, 0, Texture.PixelBufferDescriptor(
                pixels, Texture.Format.R, Texture.Type.UBYTE, 1, 0, 0, 0,
                Handler(Looper.getMainLooper()), Runnable {
                    if (continuation.isActive) continuation.resume(Unit)
                }
            ))
            requestRender()
            engine.flush()
        }
        if (generation != footprintGeneration || isDestroyed || !engine.isValid) return
        val material = mapMaterial ?: materialLoader.createMaterial(ContactShadowCapture.MATERIAL).also { mapMaterial = it }
        val instance = mapInstance ?: materialLoader.createInstance(material).also { mapInstance = it }
        instance.setParameter("map", texture, TextureSampler(TextureSampler.MagFilter.LINEAR))
        instance.setParameter("decodeDepth", false)
        instance.setParameter(MATERIAL_INTENSITY, intensity)
        instance.setParameter("mapSize", mask.width, mask.depth)
        instance.setParameter("mapMix", if (first) 0f else 1f)
        instance.setParameter("poolFloor", poolFloor)
        val params = footprintParameters(footprint)
        instance.setParameter(MATERIAL_FOOTPRINT, params[0], params[1], params[2], params[3])
        materialInstance = instance
        requestRender()
    }

    private fun clearModelMask() {
        mapInstance?.let { instance ->
            // Restore the original binding before destroying the mapped instance.
            if (!isDestroyed && materialLoader.tracks(instance) && materialLoader.tracks(shadowMaterialInstance) &&
                materialInstance.nativeObject == instance.nativeObject) {
                materialInstance = shadowMaterialInstance
            }
            materialLoader.destroyMaterialInstance(instance)
        }
        mapInstance = null
        mapMaterial?.let(materialLoader::destroyMaterial)
        mapMaterial = null
        mapTexture?.let { EngineDestroyQueue.of(engine).enqueueTexture(it) }
        mapTexture = null
        if (!isDestroyed) requestRender()
    }

    override fun destroy() {
        // Once only (#4259): a second call would free handles, material instances and an
        // entity id that may already belong to another node.
        if (isDestroyed) return
        // Children and the renderable first — never destroy a Material while an instance of it is
        // still bound to a live renderable.
        super.destroy()
        clearModelMask()
        materialLoader.destroyMaterialInstance(shadowMaterialInstance)
        materialLoader.destroyMaterial(material)
    }

    companion object {
        /** Longer than the entrance of a placed object (260 ms). */
        private const val ENTRANCE_MS = 400L
        private const val POLL_MS = 100L

        /** Asset location of the compiled contact-shadow material. */
        const val MATERIAL_FILE_LOCATION = "materials/contact_shadow.filamat"

        /** Name of the material's peak-opacity parameter. */
        const val MATERIAL_INTENSITY = "intensity"

        /** Name of the material's gradient-centre parameter (`float2`, UV space). */
        const val MATERIAL_CENTER = "center"

        /** Name of the material's ellipse half-axes parameter (`float2`, UV space). */
        const val MATERIAL_RADIUS = "radius"

        /** Name of the material's fade-width parameter. */
        const val MATERIAL_SOFTNESS = "softness"

        /** Name of the material's model-space lift parameter (`float3`). */
        const val MATERIAL_SURFACE_OFFSET = "surfaceOffset"

        /**
         * Name of the material's rounded-rectangle parameter (`float4`: half-extents, corner
         * radius, fade, in the node's units). A zero fade keeps the ellipse.
         */
        const val MATERIAL_FOOTPRINT = "footprint"

        /**
         * The `footprint` material parameter for [footprint]: `(halfU, halfV, cornerRadius,
         * fade)`, all zeros (the ellipse) for `null` or a fade that is not a positive finite
         * number. Negative or non-finite extents clamp to zero.
         */
        internal fun footprintParameters(footprint: ContactShadowFootprint?): FloatArray {
            val fade = footprint?.fade ?: 0.0f
            if (footprint == null || !(fade > 0.0f) || !fade.isFinite()) return FloatArray(4)
            fun metres(value: Float) = if (value.isFinite()) value.coerceAtLeast(0.0f) else 0.0f
            val halfU = metres(footprint.halfU)
            val halfV = metres(footprint.halfV)
            val corner = metres(footprint.cornerRadius).coerceAtMost(minOf(halfU, halfV))
            return floatArrayOf(halfU, halfV, corner, fade)
        }

        /** Default quad size — 1 m², comfortably larger than a typical placed object. */
        val DEFAULT_SIZE = Size(x = 1.0f, y = 0.0f, z = 1.0f)

        /**
         * How far (metres) the quad is lifted off the surface it sits on, to avoid z-fighting with
         * the real floor/wall or with a plane visualiser drawn at the same pose. Matches
         * `shadow_receiver.mat`'s proven 5 mm.
         */
        const val SURFACE_OFFSET_METERS = 0.005f

        /**
         * The model-space lift vector for a quad facing [normal] — `normalize(normal) * distance`.
         *
         * This is a vector rather than a scalar because [Plane] does not rotate its geometry to
         * match its `normal`: a floor quad is built in the XZ plane (normal +Y) while a wall quad
         * is built in the XY plane (normal +Z). `shadow_receiver.mat`'s hardcoded `pos.y += 0.005`
         * is therefore correct only for the floor case — on a wall quad it slides the mesh up its
         * own face instead of off the wall, and z-fights. Computing the offset from the actual
         * normal makes one material serve every orientation.
         *
         * A zero-length [normal] yields a zero offset (no lift) rather than `NaN`, so a
         * mis-configured quad degrades to z-fighting instead of vanishing from the scene.
         */
        fun surfaceOffsetFor(
            normal: Direction,
            distance: Float = SURFACE_OFFSET_METERS
        ): Direction {
            val len = length(normal)
            if (len <= 0.0f || !len.isFinite()) return Direction(0.0f, 0.0f, 0.0f)
            val scale = distance / len
            return Direction(normal.x * scale, normal.y * scale, normal.z * scale)
        }
    }
}
