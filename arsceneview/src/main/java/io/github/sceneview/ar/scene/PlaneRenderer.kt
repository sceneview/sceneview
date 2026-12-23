@file:Suppress("DEPRECATION")

package io.github.sceneview.ar.scene

import android.util.Size
import com.google.android.filament.Engine
import com.google.android.filament.Material.CullingMode
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Scene
import com.google.android.filament.Texture
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import dev.romainguy.kotlin.math.Float3
import io.github.sceneview.ar.PlaneVisualizer
import io.github.sceneview.ar.arcore.fps
import io.github.sceneview.ar.arcore.isTracking
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.material.setParameter
import io.github.sceneview.safeDestroyMaterialInstance
import io.github.sceneview.safeDestroyTexture
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min

/**
 * Draws the surfaces ARCore detects: a field of soft marks lying on each one
 * ([#3507](https://github.com/sceneview/sceneview/issues/3507),
 * [#4307](https://github.com/sceneview/sceneview/issues/4307)).
 *
 * This is the one plane renderer of `ARSceneView`; `ARSceneView(planeRenderer = true)` is all an
 * app needs.
 *
 * - **The mark says what the surface is.** Floors and tables carry round white dots, walls
 *   upright blue dashes on a staggered lattice, ceilings warm hollow rings
 *   ([planeMaterialPresetFor]). The shape differs as well as the colour, so a wall reads as a
 *   wall in a dark room, in daylight and for a colour-blind user.
 * - **Anchored to the world.** The marks stay put while ARCore re-centres and grows a plane, and
 *   fade out at the plane's edges and with distance.
 * - **Reveal.** A new surface is revealed by a bright front sweeping out from its centre, and
 *   each extension ARCore makes is revealed the same way.
 * - **Focus.** The marks under the centre of the screen become brighter, without changing
 *   their size or filling the gaps.
 * - **One floor, one field of marks.** ARCore often tracks one surface as several overlapping
 *   planes a few centimetres apart; they are drawn at one height, so the marks coincide.
 * - **Only real surfaces.** A plane smaller than [isPlaneLargeEnough] allows is not drawn until
 *   it grows: ARCore reports many short-lived slivers on bags, door edges and furniture fronts.
 *
 * Setting [isEnabled] or [isVisible] to `false` fades the planes out instead of cutting them —
 * `ARSceneView(planeRenderer = false)` right after placing an object is the intended tidy exit.
 * Plane *detection* keeps running: hit tests, anchors and gestures on the placed object work
 * exactly as they do while the planes are drawn.
 *
 * @see io.github.sceneview.ar.PlaneVisualizer
 */
class PlaneRenderer(
    val engine: Engine,
    private val materialLoader: MaterialLoader,
    private val scene: Scene
) : PlaneRendererBase {

    /** Which tracked planes [PlaneRenderer] draws. */
    enum class PlaneRendererMode {
        /** Every tracked surface, the one under the centre of the screen highlighted. */
        RENDER_ALL,

        /** Only the surface under the centre of the screen; the others fade out. */
        RENDER_CENTER,
    }

    // Each visualizer together with the two MaterialInstances it was given: they are created
    // together and destroyed together, so live instances are always 2 × live visualizers.
    private fun newVisualizers() = OwnedVisualizers<Plane, PlaneVisualizer, MaterialInstance>(
        destroyVisualizer = { it.destroy() },
        destroyInstance = {
            depthOcclusion.unbind(it)
            engine.safeDestroyMaterialInstance(it)
        },
    )

    private var visualizers = newVisualizers()
    private val depthOcclusion = PlaneDepthOcclusion(engine)
    private val surfaceMerger = PlaneSurfaceMerger<Plane>()

    /**
     * Hide plane marks behind real surfaces when the session already has supported depth.
     * Defaults to true. Does not enable ARCore depth or camera-stream occlusion of app models.
     * `ARSceneView(planeDepthOcclusion = false)` opts out without disabling depth for the app.
     */
    var isDepthOcclusionEnabled = true

    /**
     * The material every plane is drawn with (`plane_renderer.mat`). Each plane gets its own
     * instance; parameters set on [com.google.android.filament.Material.getDefaultInstance]
     * here are the defaults those instances start from.
     */
    val planeMaterial = materialLoader.createMaterial(
        "materials/plane_renderer.filamat"
    ).apply {
        defaultInstance.apply {
            // Marks per metre along both surface axes: 10 → a mark every 10 cm.
            setParameter(MATERIAL_UV_SCALE, PlanePattern.MARKS_PER_METRE, PlanePattern.MARKS_PER_METRE)
            setParameter("dotRadius", PlanePattern.DOT_RADIUS_METRES * PlanePattern.MARKS_PER_METRE)
            setParameter("patternU", 1f, 0f, 0f)
            setParameter("patternV", 0f, 0f, 1f)
            setParameter(MATERIAL_SURFACE_KIND, PlaneSurfaceKind.FLOOR.shaderValue)
            setParameter(MATERIAL_GRID_TINT, DEFAULT_MARK_TINT)
            setParameter(MATERIAL_GRID_ALPHA, DEFAULT_MARK_ALPHA)
            setParameter(MATERIAL_SURFACE_ALPHA, PlaneVisualDefaults.SURFACE_ALPHA)
            setParameter(MATERIAL_CONTRAST, PlaneVisualDefaults.CONTRAST)
            // "Fully revealed, fully visible, not focused" — each plane animates its own
            // instance from there.
            setParameter(MATERIAL_SCAN_PROGRESS, 1.0f)
            setParameter(MATERIAL_SCAN_PLANE_RADIUS, 1.0f)
            setParameter(MATERIAL_OPACITY, 1.0f)
            setParameter(MATERIAL_FOCUS, 0.0f)
            depthOcclusion.bind(this)
        }
    }

    private var shadowMaterial = materialLoader.createMaterial(
        "materials/plane_renderer_shadow.filamat"
    )

    /**
     * Which tracked planes are drawn: every one of them ([PlaneRendererMode.RENDER_ALL], the
     * default) or only the one under the centre of the screen.
     */
    var planeRendererMode = PlaneRendererMode.RENDER_ALL

    /**
     * Maximum number of plane updates per second.
     *
     * Polling ARCore's tracked planes, picking the plane under the centre of the screen and
     * pushing plane geometry to Filament are gated to this rate. The fade, focus and reveal
     * animations are not: they advance every frame. Lower it to spend less of the frame on
     * planes; raise it to follow ARCore's plane growth more closely.
     */
    var maxUpdatesPerSecond: Int = 10

    /** Former name of [maxUpdatesPerSecond]: reads and writes the same value. */
    @Deprecated(
        "Renamed: it bounds plane updates, not hit tests.",
        ReplaceWith("maxUpdatesPerSecond"),
    )
    var maxHitTestPerSecond: Int
        get() = maxUpdatesPerSecond
        set(value) {
            maxUpdatesPerSecond = value
        }

    private val placeholderTexture = LazyOwned(
        create = { createPlaceholderTexture(engine) },
        release = { engine.safeDestroyTexture(it) },
    )

    /**
     * A 1 × 1 transparent texture, kept so that code written against the textured-grid
     * renderer still compiles and never reads `null`. The dots renderer does not sample it:
     * the surface marks are procedural since 4.57.0 (#4307). It is created on the first read
     * and destroyed with the renderer.
     *
     * No `ReplaceWith`: procedural marks expose no replacement texture. Removing a read
     * would also discard the placeholder value the caller may still use.
     */
    @Deprecated("No longer used by the dots renderer: the plane marks are procedural.")
    val planeTexture: Texture get() = placeholderTexture.value

    /**
     * Display size of the surface the renderer draws into, still set by `ARSceneView` on every
     * resize. Nothing reads it: the plane under the centre of the screen is picked from the
     * camera pose (#3339), which needs no viewport size.
     *
     * No `ReplaceWith`: there is no replacement property. Removing an assignment can discard
     * evaluation of its right-hand side, and callers can still read back the stored size.
     */
    @Deprecated("Unused since centre-plane selection stopped hit-testing the screen (#3339).")
    override lateinit var viewSize: Size

    /**
     * ### Enable/disable the plane renderer.
     *
     * Disabling fades the planes out; enabling fades them back in.
     */
    override var isEnabled = true
        set(value) {
            if (field != value) {
                field = value
                visualizers.forEach { _, visualizer -> visualizer.setEnabled(value && isCameraTracking) }
            }
        }

    /**
     * Control visibility of plane visualization.
     *
     * If false - no planes are drawn. Note that shadow visibility is independent of plane
     * visibility.
     */
    override var isVisible = true
        set(value) {
            if (field != value) {
                field = value
                // Hiding is immediate for every plane; showing waits for the next update, which
                // knows the centre plane (RENDER_CENTER shows only that one).
                if (!value) visualizers.forEach { _, visualizer -> visualizer.setVisible(false) }
            }
        }

    /**
     * Control whether Renderables in the scene should cast shadows onto the planes.
     * Defaults to false: discovery marks must not add a dark polygon beneath app content.
     *
     * If false - no planes receive shadows, regardless of the per-plane setting.
     */
    override var isShadowReceiver = PlaneVisualDefaults.SHADOW_RECEIVER
        set(value) {
            if (field != value) {
                field = value
                visualizers.forEach { _, visualizer -> visualizer.setShadowReceiver(value) }
            }
        }

    private var isCameraTracking = false
        set(value) {
            if (field != value) {
                field = value
                visualizers.forEach { _, visualizer -> visualizer.setEnabled(isEnabled && value) }
            }
        }

    private var frame: Frame? = null

    /** Drops every object owned by the outgoing ARCore session, retaining Filament materials. */
    internal fun resetSession() {
        frame = null
        depthOcclusion.reset()
        surfaceMerger.clear()
        val previous = visualizers
        visualizers = newVisualizers()
        isCameraTracking = false
        // The renderer must drop the old planes even if releasing GPU resources throws.
        previous.clear()
    }

    /**
     * Called by `ARSceneView` on every AR frame, on the main thread: refreshes the planes
     * ARCore tracks (at most [maxUpdatesPerSecond] times a second) and advances every plane's
     * animations.
     */
    @Suppress("UNUSED_PARAMETER", "UnusedParameter")
    override fun update(session: Session, frame: Frame) {
        // Tracking and subsumption are validity gates, never animations. Check even while
        // disabled and between geometry updates so stale planes cannot linger through a fade.
        isCameraTracking = frame.camera.isTracking
        cleanupOldPlaneVisualizer()
        if (isEnabled && frame.fps(this.frame) < maxUpdatesPerSecond) {
            this.frame = frame
            try {
                // Updated-trackables belongs to ONE frame. Throttling that stream loses plane
                // discoveries and resumptions between polls, especially short wall updates.
                session.getAllTrackables(Plane::class.java).forEach { ensureVisualizer(it) }
                // A plane ARCore paused or merged into another keeps an outdated height: it must
                // not set the height of the ones still drawn.
                val drawn = visualizers.keys.filter { isPlaneRenderable(it.trackingState, it.subsumedBy != null) }
                val surfaces = surfaceMerger.merge(drawn.associateWith(PlaneSurface::of))
                visualizers.forEach { plane, visualizer ->
                    surfaces[plane]?.let(visualizer::updatePlane) ?: visualizer.updatePlane()
                }
                refreshFocusAndVisibility(frame)
            } catch (e: Exception) {
                android.util.Log.e("SceneView", "PlaneRenderer update error", e)
            }
        }
        // Every frame, enabled or not: planes keep fading out after `isEnabled = false`.
        val now = System.nanoTime()
        val visualizerList = visualizers.visualizerList
        var hasVisibleMarks = false
        for (i in visualizerList.indices) {
            val visualizer = visualizerList[i]
            visualizer.tick(now)
            if (visualizer.hasVisibleMarks) hasVisibleMarks = true
        }
        // Evaluate after discovery and fading: acquire on the first visible frame, then stop
        // as soon as the final mark disappears. Shadow-only meshes do not sample this texture.
        try {
            depthOcclusion.update(
                session, frame,
                isDepthOcclusionEnabled && isCameraTracking && hasVisibleMarks,
            )
        } catch (e: Exception) {
            android.util.Log.e("SceneView", "Plane depth update failed", e)
        }
    }

    /**
     * Highlights the floor under the centre of the screen and, in `RENDER_CENTER`, hides the
     * others. #3339: the centre plane is found analytically by [CenterPlaneFinder] — a
     * `frame.hitTest` here made ARCore's native depth sub-test spam the log on every AR screen.
     */
    private fun refreshFocusAndVisibility(frame: Frame) {
        val centerPlane = if (isVisible) CenterPlaneFinder.find(frame, visualizers.keys) else null
        val renderAll = planeRendererMode == PlaneRendererMode.RENDER_ALL
        visualizers.forEach { plane, visualizer ->
            val isCenter = plane == centerPlane
            visualizer.setFocus(if (isCenter) 1f else 0f)
            visualizer.setVisible(isVisible && (renderAll || isCenter))
        }
    }

    /** Releases every plane visualizer and the two materials. Called by `ARSceneView`. */
    override fun destroy() {
        // Visualizers first: each one takes its entity out of the scene before its two
        // MaterialInstances are destroyed.
        resetSession()
        materialLoader.destroyMaterial(planeMaterial)
        materialLoader.destroyMaterial(shadowMaterial)
        depthOcclusion.destroy()
        placeholderTexture.release()
    }

    /** Creates the [PlaneVisualizer] of a [plane] that has none and is worth drawing. */
    private fun ensureVisualizer(plane: Plane) {
        val exists = visualizers[plane] != null
        val action = planeVisualizerAction(
            trackingState = plane.trackingState,
            isSubsumed = plane.subsumedBy != null,
            hasVisualizer = exists,
            // Only read the extents of a plane that has no visualizer yet.
            isLargeEnough = exists || isPlaneLargeEnough(plane.type, plane.extentX, plane.extentZ),
        )
        if (action == PlaneVisualizerAction.CREATE) createVisualizer(plane)
    }

    private fun createVisualizer(plane: Plane) {
        val planeInstance = planeMaterial.createInstance()
        depthOcclusion.bind(planeInstance)
        val shadowInstance = shadowMaterial.createInstance()
        // Under soft shadows Filament draws every receiver into the shadow map, castShadows(false)
        // or not: a table would lay a dark slab on the floor below it (#6001).
        listOf(planeInstance, shadowInstance).forEach {
            it.setCullingMode(it.cullingMode, CullingMode.FRONT_AND_BACK)
        }
        val visualizer = PlaneVisualizer(engine, scene, plane).apply {
            setPlaneMaterial(planeInstance)
            setShadowMaterial(shadowInstance)
            setShadowReceiver(isShadowReceiver)
            // Shown by refreshFocusAndVisibility once the centre plane is known.
            setVisible(false)
            setEnabled(isEnabled && isCameraTracking)
        }
        visualizers.put(plane, visualizer, listOf(planeInstance, shadowInstance))
    }

    /**
     * ### Remove plane visualizers for old planes that are no longer tracking
     *
     * Update the material parameters for all remaining planes.
     */
    private fun cleanupOldPlaneVisualizer() {
        // If this plane was subsumed by another plane or it has permanently stopped tracking,
        // remove it — the visualizer and its two MaterialInstances together.
        visualizers.removeIf { plane, _ ->
            !isPlaneRenderable(plane.trackingState, plane.subsumedBy != null)
        }
    }

    companion object {
        /**
         * No longer a parameter of the plane material, which has no texture.
         * No `ReplaceWith`: no procedural material parameter represents a texture binding.
         */
        @Deprecated("The plane material has no texture parameter any more (#4307).")
        const val MATERIAL_TEXTURE = "texture"

        /** No longer a parameter of the plane material: tint the marks with [MATERIAL_GRID_TINT]. */
        @Deprecated(
            "The plane material has no colour parameter any more: use MATERIAL_GRID_TINT.",
            ReplaceWith("MATERIAL_GRID_TINT"),
        )
        const val MATERIAL_COLOR = "color"

        /** Float2 — marks per metre along the two surface axes (default 10 × 10). */
        const val MATERIAL_UV_SCALE = "uvScale"

        /**
         * Float — which mark is drawn: `0` round dots (floor), `1` upright dashes on a
         * staggered lattice (wall), `2` hollow rings (ceiling). Set per plane type by the
         * visualizer.
         */
        const val MATERIAL_SURFACE_KIND = "surfaceKind"

        /** Float3 mark colour. Set per plane type by the visualizer. */
        const val MATERIAL_GRID_TINT = "gridTint"

        /** Float peak opacity of a mark. Set per plane type by the visualizer. */
        const val MATERIAL_GRID_ALPHA = "gridAlpha"

        /** Float opacity of the film between the marks. Zero by default (no fill). */
        const val MATERIAL_SURFACE_ALPHA = "surfaceAlpha"

        /**
         * Float in `[0, 1]`: opacity of the soft dark halo around each mark.
         * Defaults to `0` (no dark halo).
         */
        const val MATERIAL_CONTRAST = "contrast"

        /**
         * Float in `[0, 1]`: `1` = the plane is fully revealed; below `1` the reveal front is
         * drawn at [MATERIAL_SCAN_PLANE_RADIUS], `1 - scanProgress` bright. Animated per plane
         * by the visualizer.
         */
        const val MATERIAL_SCAN_PROGRESS = "scanProgress"

        /**
         * Float — plane-local radius, in metres, the reveal front has reached. Animated per
         * plane by the visualizer.
         */
        const val MATERIAL_SCAN_PLANE_RADIUS = "scanPlaneRadius"

        /** Float in `[0, 1]`: whole-plane fade. Animated per plane by the visualizer. */
        const val MATERIAL_OPACITY = "opacity"

        /**
         * Float in `[0, 1]`: emphasis of the plane under the centre of the screen. Animated per
         * plane by the visualizer.
         */
        const val MATERIAL_FOCUS = "focus"

        private val DEFAULT_MARK_TINT = Float3(1.0f, 1.0f, 1.0f)
        private const val DEFAULT_MARK_ALPHA = 0.85f
    }
}

/** What [PlaneRenderer] does with one plane ARCore reports as updated this frame. */
internal enum class PlaneVisualizerAction { SKIP, CREATE, UPDATE }

/**
 * Decides whether an updated plane gets a new visualizer, a refresh, or nothing.
 *
 * Only actively tracked, non-subsumed planes can create or update a visualizer. Every
 * frame, even while rendering is disabled, cleanup releases invalid planes immediately.
 * A resumed plane gets a fresh visualizer on the next geometry poll.
 *
 * [isLargeEnough] only gates the *creation*: a plane that already has a visualizer keeps it
 * when ARCore refines it back under the threshold, so a surface never flickers in and out.
 */
internal fun planeVisualizerAction(
    trackingState: TrackingState,
    isSubsumed: Boolean,
    hasVisualizer: Boolean,
    isLargeEnough: Boolean = true,
): PlaneVisualizerAction = when {
    !isPlaneRenderable(trackingState, isSubsumed) -> PlaneVisualizerAction.SKIP
    hasVisualizer -> PlaneVisualizerAction.UPDATE
    isLargeEnough -> PlaneVisualizerAction.CREATE
    else -> PlaneVisualizerAction.SKIP
}

/** Shared by the renderer and standalone plane visualizers: stale geometry is never drawn. */
internal fun isPlaneRenderable(trackingState: TrackingState, isSubsumed: Boolean): Boolean =
    trackingState == TrackingState.TRACKING && !isSubsumed

/**
 * Whether a plane of [type] whose bounding rectangle measures [extentX] × [extentZ] metres is
 * worth drawing ([#4307](https://github.com/sceneview/sceneview/issues/4307)).
 *
 * ARCore reports a plane as soon as it has a handful of coplanar feature points, so the front
 * of a bag, a speaker or a door edge each become a "wall" a few centimetres wide for a second
 * or two. Drawing them makes the scan look wrong; nobody places anything on them. The floor
 * threshold is deliberately low — a small table top or a stool is a real surface — and the
 * wall threshold higher, because slivers are overwhelmingly vertical.
 *
 * Purely a rendering decision: hit tests and anchors still see every plane.
 */
// `Plane.Type` is exhaustive at this ARCore version; an unknown future type is treated as a
// horizontal surface rather than crashing the render thread.
@Suppress("REDUNDANT_ELSE_IN_WHEN")
internal fun isPlaneLargeEnough(type: Plane.Type, extentX: Float, extentZ: Float): Boolean {
    val longest = max(extentX, extentZ)
    val shortest = min(extentX, extentZ)
    return when (type) {
        Plane.Type.VERTICAL ->
            longest >= MIN_WALL_LONGEST_M && shortest >= MIN_WALL_SHORTEST_M
        else ->
            longest >= MIN_HORIZONTAL_LONGEST_M && shortest >= MIN_HORIZONTAL_SHORTEST_M
    }
}

internal const val MIN_HORIZONTAL_LONGEST_M = 0.20f
internal const val MIN_HORIZONTAL_SHORTEST_M = 0.10f
internal const val MIN_WALL_LONGEST_M = 0.40f
internal const val MIN_WALL_SHORTEST_M = 0.20f

/**
 * Plane → visualizer bookkeeping for [PlaneRenderer], holding the MaterialInstances each
 * visualizer was given. A visualizer and its instances are added together and released
 * together — visualizer first, so its entity leaves the scene before its materials go — so the
 * live instance count is always the instances-per-visualizer times [size].
 *
 * Generic so the ownership rule is unit-tested without a Filament Engine.
 */
internal class OwnedVisualizers<K : Any, V : Any, M : Any>(
    private val destroyVisualizer: (V) -> Unit,
    private val destroyInstance: (M) -> Unit,
) {
    private class Slot<V, M>(val visualizer: V, val instances: List<M>)

    private val slots = LinkedHashMap<K, Slot<V, M>>()

    /** The live visualizers as a list, for the per-frame tick to walk by index. */
    val visualizerList = ArrayList<V>()

    /** The planes that currently have a visualizer. */
    val keys: Set<K> get() = slots.keys

    val size: Int get() = slots.size

    /** MaterialInstances held by live visualizers. */
    val instanceCount: Int get() = slots.values.sumOf { it.instances.size }

    operator fun get(key: K): V? = slots[key]?.visualizer

    fun put(key: K, visualizer: V, instances: List<M>) {
        slots.put(key, Slot(visualizer, instances))?.let { release(it) }
        visualizerList += visualizer
    }

    fun forEach(action: (K, V) -> Unit) {
        for ((key, slot) in slots) action(key, slot.visualizer)
    }

    fun removeIf(predicate: (K, V) -> Boolean) {
        val iterator = slots.entries.iterator()
        while (iterator.hasNext()) {
            val (key, slot) = iterator.next()
            if (predicate(key, slot.visualizer)) {
                iterator.remove()
                release(slot)
            }
        }
    }

    fun clear() {
        slots.values.forEach { release(it) }
        slots.clear()
    }

    private fun release(slot: Slot<V, M>) {
        visualizerList.remove(slot.visualizer)
        destroyVisualizer(slot.visualizer)
        slot.instances.forEach(destroyInstance)
    }
}

/**
 * The mark `plane_renderer.mat` draws on a surface — its `surfaceKind` parameter.
 *
 * @property shaderValue The value written to [PlaneRenderer.MATERIAL_SURFACE_KIND].
 */
internal enum class PlaneSurfaceKind(val shaderValue: Float) {
    /** Round dots on a square lattice. */
    FLOOR(0f),

    /** Upright dashes on a staggered lattice. */
    WALL(1f),

    /** Hollow rings on a square lattice. */
    CEILING(2f),
}

/**
 * Per-`plane.type` style applied by [io.github.sceneview.ar.PlaneVisualizer] on top of
 * [PlaneRenderer.planeMaterial]'s shared defaults: same single `Material`, one
 * [com.google.android.filament.MaterialInstance] per plane.
 *
 * @param kind The mark drawn on the surface.
 * @param gridR Red component of the mark colour, `[0, 1]`.
 * @param gridG Green component of the mark colour, `[0, 1]`.
 * @param gridB Blue component of the mark colour, `[0, 1]`.
 * @param markAlpha Peak opacity of a mark, `[0, 1]`.
 */
internal data class PlaneMaterialPreset(
    val kind: PlaneSurfaceKind,
    val gridR: Float,
    val gridG: Float,
    val gridB: Float,
    val markAlpha: Float,
)

/**
 * Maps a [com.google.ar.core.Plane.Type] to its [PlaneMaterialPreset]
 * ([#4307](https://github.com/sceneview/sceneview/issues/4307)).
 *
 * | `plane.type`                 | role    | mark                                             |
 * |------------------------------|---------|--------------------------------------------------|
 * | `HORIZONTAL_UPWARD_FACING`   | floor   | round dots, white, the strongest                 |
 * | `VERTICAL`                   | wall    | upright dashes, staggered rows, blue             |
 * | `HORIZONTAL_DOWNWARD_FACING` | ceiling | hollow rings, warm, the quietest                 |
 *
 * Shape first, colour second: a tint alone is lost on a coloured wall or under a warm lamp, and
 * the first version of this renderer (a faint blue on the same dots) could not tell a wall from
 * a floor on a device. The floor is the surface people place things on, so it reads first; the
 * other two stay recognisable without competing with it. Unknown future ARCore plane types fall
 * back to the floor style rather than crashing.
 *
 * The wall and ceiling colours are deep on purpose (linear luminance under 0.5): walls and
 * ceilings are white more often than not, a mark cannot be brighter than white paint in
 * daylight, and the view's filmic tone mapper turns any light tint into white up there. So
 * they are darker than the wall, and still bright against a dark room. Floor marks are white.
 * The optional dark halo (`contrast`) is off by default.
 */
// `Plane.Type` is exhaustive at this ARCore version; the `else` arm is future-proofing — a
// render-thread crash on an unknown enum value is strictly worse than a slightly-wrong mark.
@Suppress("REDUNDANT_ELSE_IN_WHEN")
internal fun planeMaterialPresetFor(type: Plane.Type): PlaneMaterialPreset =
    when (type) {
        Plane.Type.HORIZONTAL_UPWARD_FACING -> FLOOR_PRESET
        Plane.Type.HORIZONTAL_DOWNWARD_FACING -> CEILING_PRESET
        Plane.Type.VERTICAL -> WALL_PRESET
        else -> FLOOR_PRESET
    }

private val FLOOR_PRESET = PlaneMaterialPreset(
    kind = PlaneSurfaceKind.FLOOR, gridR = 1.0f, gridG = 1.0f, gridB = 1.0f, markAlpha = 0.85f,
)
private val WALL_PRESET = PlaneMaterialPreset(
    kind = PlaneSurfaceKind.WALL, gridR = 0.04f, gridG = 0.22f, gridB = 0.90f, markAlpha = 0.80f,
)
private val CEILING_PRESET = PlaneMaterialPreset(
    kind = PlaneSurfaceKind.CEILING, gridR = 0.90f, gridG = 0.35f, gridB = 0.04f, markAlpha = 0.70f,
)

/**
 * A value built on its first read and released only if it was built. Holds the deprecated
 * [PlaneRenderer.planeTexture], which almost no caller reads.
 */
internal class LazyOwned<T : Any>(
    private val create: () -> T,
    private val release: (T) -> Unit,
) {
    private var instance: T? = null
    private var released = false

    /** The value, built on the first read. */
    val value: T
        get() {
            check(!released) { "Read after release" }
            return instance ?: create().also { instance = it }
        }

    /** Releases the value if it was ever built. Further calls do nothing. */
    fun release() {
        if (released) return
        released = true
        instance?.let(release)
        instance = null
    }
}

/** A 1 × 1 fully transparent RGBA8 texture. */
private fun createPlaceholderTexture(engine: Engine): Texture {
    val texture = Texture.Builder()
        .width(1)
        .height(1)
        .levels(1)
        .sampler(Texture.Sampler.SAMPLER_2D)
        .format(Texture.InternalFormat.RGBA8)
        .build(engine)
    val pixel = ByteBuffer.allocateDirect(4)
    texture.setImage(
        engine,
        0,
        Texture.PixelBufferDescriptor(pixel, Texture.Format.RGBA, Texture.Type.UBYTE),
    )
    return texture
}
