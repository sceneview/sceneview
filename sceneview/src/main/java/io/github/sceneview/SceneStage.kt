package io.github.sceneview

import android.graphics.Bitmap
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalDensity
import com.google.android.filament.Engine
import io.github.sceneview.environment.Environment
import io.github.sceneview.gesture.CameraGestureDetector
import io.github.sceneview.loaders.EnvironmentLoader
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Size
import io.github.sceneview.model.AnimationEnvelope
import io.github.sceneview.node.CameraNode
import io.github.sceneview.node.LightNode
import io.github.sceneview.node.Node
import io.github.sceneview.node.ImageNode
import io.github.sceneview.node.RenderableNode
import io.github.sceneview.node.ViewNode
import java.util.Collections
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A look [SceneView] sets up, on request, for a scene that says nothing about its background, its
 * lights or its camera: `SceneView(stage = SceneStage.Studio) { ModelNode(…) }`.
 *
 * [Studio] places the model in the app instead of on a black rectangle:
 * - the view is see-through, so the colour, gradient or card behind it shows;
 * - a soft shadow lies under the content and stays under it when it turns, moves, is scaled or is
 *   joined by another node; on a dark screen it is fainter and a faint light comes with it. A
 *   [io.github.sceneview.node.ViewNode] casts none;
 * - the camera stands three-quarters above the content and frames all of it with air around,
 *   closer in a thumbnail than on a full screen. Orbit, pan and pinch start from there. Once the
 *   person has moved the camera it is theirs: a new size of the view or one more node does not
 *   frame the scene again. Only content that is entirely new does. An activity that is created
 *   again (a rotation without `configChanges`) starts from the framed view, as any scene does.
 *
 * To follow the content, the shadow reads the boxes of all of it on every frame of a moving scene:
 * something to know for a model of several hundred meshes. It reads boxes, not poses: under a
 * character animated by its skeleton it stays where the rest pose stands.
 *
 * [None], the default of `SceneView`, is the opaque black view with the camera where it is put.
 *
 * The stage dresses a scene nobody dressed. A call that passes `environment`, `isOpaque`,
 * `mainLightNode`, `fillLightNode`, `cameraNode` or `cameraManipulator` — `null` included —
 * renders exactly as it does without a stage. The parts are available one by one for such a
 * scene: `isOpaque = false`, `ShadowGround()`, `autoFitContent`. Other arguments leave the stage
 * on: it then sets the focal length (37 mm) and the view direction, and `autoFitContent` and
 * `framingPadding`'s default give way to its framing.
 *
 * ```kotlin
 * SceneView(stage = SceneStage.Studio) { ModelNode(instance) }   // staged
 * SceneView { ModelNode(instance) }                              // the black, front-on view
 * SceneView(stage = SceneStage(groundShadow = false)) { … }      // staged, no shadow
 * SceneView(stage = SceneStage(darkBackground = true)) { … }     // on a screen the app keeps dark
 * ```
 *
 * A see-through view is a `TextureView` ([SurfaceType.TextureSurface]): it blends, clips and
 * scrolls like any other composable, and what the app draws under it shows through. It costs one
 * more composition pass while the scene moves — none at rest, where nothing is drawn. Pass
 * `surfaceType = SurfaceType.Surface` to keep the direct surface; the background is then opaque.
 * Its silhouettes are multisampled (4×) instead of smoothed by FXAA, which reads the transparent
 * black around the content and not the screen behind it; [RenderQuality.Performance] keeps FXAA
 * alone, and a setting written to the `view` after the preset stays.
 *
 * @param transparentBackground The app shows behind the content.
 * @param groundShadow A soft contact shadow under the content.
 * @param framing A three-quarter view that fits the content, with margins.
 * @param darkBackground Whether what shows behind the scene is dark: the shadow is then fainter
 * and a faint light comes with it. `null`, the default, follows the system theme; an app that
 * forces its own theme, or shows the scene on a surface of the other tone, says it here.
 */
@Immutable
class SceneStage(
    val transparentBackground: Boolean = true,
    val groundShadow: Boolean = true,
    val framing: Boolean = true,
    val darkBackground: Boolean? = null,
) {
    override fun equals(other: Any?): Boolean = other is SceneStage &&
        transparentBackground == other.transparentBackground &&
        groundShadow == other.groundShadow && framing == other.framing &&
        darkBackground == other.darkBackground

    override fun hashCode(): Int =
        (if (transparentBackground) 1 else 0) + (if (groundShadow) 2 else 0) +
            (if (framing) 4 else 0) + 8 * (darkBackground?.let { if (it) 2 else 1 } ?: 0)

    override fun toString(): String = "SceneStage(transparentBackground=$transparentBackground, " +
        "groundShadow=$groundShadow, framing=$framing, darkBackground=$darkBackground)"

    companion object {
        /** See-through background, ground shadow, three-quarter framing. */
        val Studio = SceneStage()

        /** Nothing: an opaque black background and the camera where it is put. */
        val None = SceneStage(
            transparentBackground = false,
            groundShadow = false,
            framing = false,
        )
    }
}

/** The numbers of [SceneStage.Studio]. */
internal object StageLook {
    /** Camera to the right of the content's front, and above its centre. */
    val cameraAzimuthDegrees = 28f
    val cameraElevationDegrees = 18f

    /** A short telephoto (36° vertical): the default 28 mm stretches a product seen from close. */
    val focalLengthMillimeters = 37.0

    /**
     * The shadow under the content: whole up to [shadowCore] of the footprint's radius, gone at
     * [shadowReach]. On a dark app the light around it does the work, and the shadow stays faint:
     * a black pool in the middle of it reads as a stain.
     */
    val shadowIntensityOnLight = 0.30f
    val shadowIntensityOnDark = 0.18f
    val shadowCore = 0.55f
    val shadowReach = 1.45f

    /**
     * On a dark app, a faint light on the ground out to [glowReach] footprint radii: without
     * it a black object and its shadow melt into the screen.
     */
    val glowOnDark = 0.065f
    val glowReach = 1.8f

    /** How far above the middle of the content the camera looks, as a share of its height. */
    val targetLift = 0.04f

    /** Margin left around the content when it is orbited to its widest side. */
    val orbitPadding = 0.05f
}

/**
 * The share of the view the content fills: a full screen wants air, a thumbnail has none to give.
 * [smallestSideDp] is the shorter side of the view.
 */
internal fun stageFill(smallestSideDp: Float): Float = when {
    smallestSideDp < 160f -> 0.78f
    else -> 0.72f
}

/**
 * Share of the distance that holds every side of the content which the camera keeps. Under 1, a
 * long object orbited to its widest side grazes the edge instead of standing small from the
 * front; a thumbnail, which nobody orbits, is framed for the side it shows.
 */
internal fun stageOrbitSlack(smallestSideDp: Float): Float = when {
    smallestSideDp < 160f -> 0f
    smallestSideDp < 360f -> 0.7f
    else -> 0.85f
}

/** [stageFill] as the `padding` the framing functions take (`fill = 1 / (1 + padding)`). */
internal fun stagePadding(smallestSideDp: Float): Float = 1f / stageFill(smallestSideDp) - 1f

/** From the camera to the content, for a camera [azimuthDegrees] right of front and above it. */
internal fun stageViewDirection(azimuthDegrees: Float, elevationDegrees: Float): Direction {
    val azimuth = Math.toRadians(azimuthDegrees.toDouble())
    val elevation = Math.toRadians(elevationDegrees.toDouble())
    return Direction(
        x = -(sin(azimuth) * cos(elevation)).toFloat(),
        y = -sin(elevation).toFloat(),
        z = -(cos(azimuth) * cos(elevation)).toFloat(),
    )
}

/**
 * The box the ground lies under: the content as it stands now, in world space. A panel of the
 * app's own interface ([ViewNode]) has no shadow to cast, and [ground] is not content.
 */
internal fun stageGroundBounds(roots: List<Node>, ground: Node?): Aabb {
    val bounds = BoundsAccumulator()
    fun visit(node: Node) {
        if (!node.isVisible || node === ground || node is ViewNode) return
        if (node is RenderableNode) {
            val box = runCatching { node.axisAlignedBoundingBox }.getOrNull()?.toAabb()
            if (box != null && !box.isEmpty) bounds.add(box, node.worldTransform)
        }
        node.childNodes.forEach { visit(it) }
    }
    roots.forEach { visit(it) }
    return bounds.bounds
}

/** Side, in pixels, of the picture of the ground. Stretched over the footprint, it stays smooth. */
internal const val STAGE_GROUND_PIXELS = 128

/**
 * The picture laid under the content, as straight (not premultiplied) ARGB: a round shadow, and
 * on a [dark] app the faint light around it. Its edge is [StageLook.glowReach] footprint radii
 * from the centre and fully transparent.
 */
internal fun stageGroundPixels(side: Int, dark: Boolean): IntArray {
    val pixels = IntArray(side * side)
    val shadow = if (dark) StageLook.shadowIntensityOnDark else StageLook.shadowIntensityOnLight
    val glow = if (dark) StageLook.glowOnDark else 0f
    val centre = (side - 1) / 2f
    for (y in 0 until side) {
        for (x in 0 until side) {
            val dx = (x - centre) / centre
            val dy = (y - centre) / centre
            val radius = sqrt(dx * dx + dy * dy) * StageLook.glowReach
            val dark0 = shadow * (1f - smoothstep(StageLook.shadowCore, StageLook.shadowReach, radius))
            val light = glow * (1f - smoothstep(0f, StageLook.glowReach, radius))
            // The shadow over the light.
            val lightLeft = light * (1f - dark0)
            val alpha = dark0 + lightLeft
            val grey = if (alpha > 0f) lightLeft / alpha else 0f
            val a = (alpha * 255f + 0.5f).toInt().coerceIn(0, 255)
            val g = (grey * 255f + 0.5f).toInt().coerceIn(0, 255)
            pixels[y * side + x] = (a shl 24) or (g shl 16) or (g shl 8) or g
        }
    }
    return pixels
}

private fun smoothstep(from: Float, to: Float, value: Float): Float {
    val t = ((value - from) / (to - from)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** What the stage does for one `SceneView` call, see [resolveStage]. */
internal data class StagePlan(
    val surfaceType: SurfaceType,
    val isOpaque: Boolean,
    val groundShadow: Boolean,
    val framing: Boolean,
) {
    val isActive: Boolean get() = groundShadow || framing || !isOpaque
}

/**
 * The stage only dresses a scene nobody dressed: one background, light or camera argument and the
 * call keeps the rendering it had before stages. `null` is "not said" for [surfaceType] and
 * [isOpaque].
 */
internal fun resolveStage(
    stage: SceneStage,
    surfaceType: SurfaceType?,
    isOpaque: Boolean?,
    defaultEnvironment: Boolean,
    defaultLights: Boolean,
    defaultCamera: Boolean,
): StagePlan {
    val untouched = isOpaque == null && defaultEnvironment && defaultLights && defaultCamera
    // A see-through SurfaceView is a hole in the window, not a view the app shows through.
    val seeThrough = untouched && stage.transparentBackground && surfaceType != SurfaceType.Surface
    return StagePlan(
        surfaceType = surfaceType
            ?: if (seeThrough) SurfaceType.TextureSurface else SurfaceType.Surface,
        isOpaque = isOpaque ?: !seeThrough,
        groundShadow = untouched && stage.groundShadow,
        framing = untouched && stage.framing,
    )
}

/** Tells the instances `SceneView` made for its own defaults from the ones a caller passed. */
internal object StageDefaults {
    private val instances = Collections.synchronizedSet(
        Collections.newSetFromMap(WeakHashMap<Any, Boolean>())
    )

    fun <T : Any> mark(instance: T): T = instance.also { instances.add(it) }

    fun isDefault(instance: Any?): Boolean = instance != null && instance in instances
}

@Composable
internal fun rememberStageEnvironment(
    environmentLoader: EnvironmentLoader,
    isOpaque: Boolean?,
): Environment = if (isOpaque == null) {
    rememberEnvironment(environmentLoader).also { StageDefaults.mark(it) }
} else {
    // The app chose its background: its environment, unmarked, switches the stage off.
    rememberEnvironment(environmentLoader, isOpaque = isOpaque)
}

@Composable
internal fun rememberStageMainLight(engine: Engine, environment: Environment): LightNode? =
    rememberEnvironmentMainLight(engine, environment)?.also { StageDefaults.mark(it) }

@Composable
internal fun rememberStageFillLight(engine: Engine, environment: Environment): LightNode? =
    rememberEnvironmentFillLight(engine, environment)?.also { StageDefaults.mark(it) }

@Composable
internal fun rememberStageCameraNode(engine: Engine): CameraNode =
    rememberCameraNode(engine).also { StageDefaults.mark(it) }

@Composable
internal fun rememberStageCameraManipulator(
    cameraNode: CameraNode
): CameraGestureDetector.CameraManipulator =
    rememberDefaultCameraManipulator(initialEyePosition = cameraNode.worldPosition)
        .also { StageDefaults.mark(it) }

/**
 * The stage of one `SceneView`: what it decided ([plan]) and what it holds while the scene lives —
 * the orbit homed on the last framing and the ground under the content.
 *
 * Everything here runs on the main thread, as the frame loop that calls it does.
 */
internal class StageState {
    var plan by mutableStateOf(StagePlan(SurfaceType.Surface, true, false, false))

    /**
     * The orbit that starts from the framed pose. It replaces the default manipulator, whose home
     * is where the camera stood before there was anything to frame.
     */
    var manipulator by mutableStateOf<CameraGestureDetector.CameraManipulator?>(null)
        private set

    var density = 1f
    var isDark = false

    var ground: ImageNode? = null
        set(value) {
            field = value
            // Hidden until [followGround] measures the content on the next frame.
            groundBounds = null
            value?.isVisible = false
        }

    /** Whether the content was framed, or needs no framing: the ground waits for it. */
    private var settled = false

    /** What the ground lies under, as last measured. */
    private var groundBounds: Aabb? = null

    /** Where the last framing put the camera, to tell an orbit the person has moved. */
    private var homeEye: Position? = null
    private var homeDistance = 0f
    private val framedNodes: MutableSet<Node> = Collections.newSetFromMap(WeakHashMap())

    /**
     * The person has turned, moved or zoomed the scene since it was framed. The camera is theirs:
     * a new size of the view, a keyboard or one more node no longer frames it again. Only content
     * that is entirely new does.
     */
    var cameraTaken = false
        private set

    /** A finger has been on the scene since the last framing, see [onTouch]. */
    private var touched = false

    /** Called on the frames a gesture is in flight. */
    fun onTouch() {
        touched = true
    }

    /** Whether [frame] still has a framing to do. */
    val wantsFraming: Boolean get() = plan.framing && !cameraTaken

    /** The manipulator that drives the camera this frame. */
    fun manipulatorOr(
        other: CameraGestureDetector.CameraManipulator?
    ): CameraGestureDetector.CameraManipulator? = if (plan.framing) manipulator ?: other else other

    /**
     * Frames the content when it arrives or changes — a pass that costs a few comparisons once the
     * framing has settled. Returns whether the camera was moved.
     *
     * @param framingPadding The caller's `framingPadding`; the container-sized margin replaces
     * its default only.
     */
    fun frame(
        fitState: SceneAutoFitState,
        cameraNode: CameraNode,
        contentRoots: List<Node>,
        autoCentered: Boolean,
        framingPadding: Float,
        fitMode: FitMode?,
        animationEnvelope: AnimationEnvelope?,
        swapContinuity: CameraSwapContinuity,
        viewportWidth: Int,
        viewportHeight: Int,
    ): Boolean {
        val nodes = if (autoCentered) contentRoots.flatMap { it.childNodes } else contentRoots
        val eye = homeEye
        // Both a touch and a camera away from the framed pose: a touch on an editable node
        // moves no camera, and a manipulator settling its own pose is nobody's gesture.
        if (!cameraTaken && touched && eye != null) {
            val moved = cameraNode.worldPosition - eye
            val step = sqrt(moved.x * moved.x + moved.y * moved.y + moved.z * moved.z)
            if (step > homeDistance * 1e-3f) cameraTaken = true
        }
        if (cameraTaken) {
            // Content that shares nothing with what was framed is another subject: it is framed
            // anew. Anything else leaves the camera where the person put it.
            if (nodes.isEmpty() || nodes.any { it in framedNodes }) return false
            cameraTaken = false
            homeEye = null
        }
        if (fitState.lastFit == null && settled) {
            // The content was replaced: its shadow goes with it until the new one is framed.
            settled = false
            placeGround(null)
        }
        val padding = if (framingPadding == DEFAULT_FRAMING_PADDING) {
            stagePadding(min(viewportWidth, viewportHeight) / density)
        } else {
            framingPadding
        }
        val direction = stageViewDirection(
            StageLook.cameraAzimuthDegrees, StageLook.cameraElevationDegrees
        )
        val framed = if (autoCentered) {
            fitState.maybeFitAutoCentered(
                cameraNode, contentRoots.first(), padding, fitMode, animationEnvelope, direction
            )
        } else {
            fitState.maybeFitFrom(
                cameraNode, contentRoots, padding, fitMode, animationEnvelope, direction
            )
        }
        if (!framed) return false
        val tight = fitState.lastFit ?: return false
        val bounds = fitState.lastFitBounds

        // The tight fit is for this side of the content. An orbit must not push a long object far
        // out of the view, so the camera stands no closer than a share of the distance that holds
        // every side.
        val orbitSafe = fitDistanceForBounds(
            bounds = bounds,
            verticalFovDegrees = framingVerticalFovDegrees(cameraNode.focalLength),
            aspect = cameraNode.getViewPortAspect(),
            padding = StageLook.orbitPadding,
            elevationDegrees = StageLook.cameraElevationDegrees.toDouble(),
        )
        val smallestSideDp = min(viewportWidth, viewportHeight) / density
        val distance = max(tight.distance, orbitSafe * stageOrbitSlack(smallestSideDp))
        // Looking a little above the middle: the content sits lower, where its shadow is, and
        // leaves the top of a card to what the app writes there.
        val target = tight.target + Position(y = bounds.extents.y * StageLook.targetLift)
        val fit = CameraFit(eye = target - direction * distance, target = target)

        // Clip planes follow the subject: a few millimetres or a hundred metres both stay inside,
        // through the whole pinch range of the orbit.
        val diagonal = bounds.diagonal
        cameraNode.near = max(distance * 0.01f, 1e-4f)
        cameraNode.far = distance * 8f + diagonal * 4f
        // Cut, never glide: until the framing latches, the content is still arriving — a model
        // decoded, then scaled, then its animation measured — and a camera gliding between two
        // of those states shows the content out of its clip planes on the way.
        cameraNode.frame(fit)

        settled = true
        framedNodes.clear()
        framedNodes.addAll(nodes)

        val orbit = CameraGestureDetector.DefaultCameraManipulator(
            eyePosition = fit.eye,
            targetPosition = fit.target,
        ).apply { modelBoundingRadius = diagonal / 2f }
        swapContinuity.cutTo(orbit)
        manipulator = orbit
        homeEye = orbit.getTransform().position
        homeDistance = distance
        touched = false
        return true
    }

    /**
     * Keeps the ground under the content as it is this frame: a model that turns, is dragged,
     * scaled or joined by another takes its shadow along. A walk of the content's boxes, on
     * rendered frames only.
     */
    fun followGround(contentRoots: List<Node>) {
        if (!plan.groundShadow || ground == null) return
        if (plan.framing && !settled) return
        val bounds = stageGroundBounds(contentRoots, ground).takeUnless { it.isEmpty }
        val last = groundBounds
        if (bounds == last) return
        if (bounds != null && last != null) {
            val tolerance = bounds.diagonal * 1e-4f
            fun near(a: Position, b: Position) = abs(a.x - b.x) <= tolerance &&
                abs(a.y - b.y) <= tolerance && abs(a.z - b.z) <= tolerance
            if (near(bounds.center, last.center) && near(bounds.halfExtent, last.halfExtent)) return
        }
        placeGround(bounds)
    }

    private fun placeGround(bounds: Aabb?) {
        groundBounds = bounds
        val ground = ground ?: return
        if (bounds == null || !plan.groundShadow) {
            ground.isVisible = false
            return
        }
        // The footprint, never thinner than a quarter of its length: a phone standing on its edge
        // still gets a shadow one can see.
        val half = bounds.halfExtent
        val longest = max(abs(half.x), abs(half.z))
        val reach = 2f * StageLook.glowReach
        // A hair under the lowest point: a floor the scene brings itself covers this one.
        ground.position = Position(
            bounds.center.x, bounds.min.y - bounds.diagonal * 0.001f, bounds.center.z
        )
        ground.scale = Scale(
            reach * max(abs(half.x), longest * 0.25f), 1f, reach * max(abs(half.z), longest * 0.25f)
        )
        ground.isVisible = true
    }

    fun clear() {
        manipulator = null
        settled = false
        cameraTaken = false
        touched = false
        homeEye = null
        framedNodes.clear()
        placeGround(null)
    }
}

/**
 * Resolves the stage of this `SceneView` call and keeps its ground in step.
 *
 * The ground's picture is built two frames after the first composition, not in it: nothing of the
 * stage stands between the call and its first frame.
 */
@Composable
internal fun rememberStageState(
    stage: SceneStage,
    surfaceType: SurfaceType?,
    isOpaque: Boolean?,
    engine: Engine,
    materialLoader: MaterialLoader,
    environment: Environment,
    mainLightNode: LightNode?,
    fillLightNode: LightNode?,
    cameraNode: CameraNode,
    cameraManipulator: CameraGestureDetector.CameraManipulator?,
    nodeManager: SceneNodeManager,
    requestRender: () -> Unit,
): StageState {
    val state = remember { StageState() }
    val plan = resolveStage(
        stage = stage,
        surfaceType = surfaceType,
        isOpaque = isOpaque,
        defaultEnvironment = StageDefaults.isDefault(environment),
        defaultLights = StageDefaults.isDefault(mainLightNode) &&
            StageDefaults.isDefault(fillLightNode),
        defaultCamera = StageDefaults.isDefault(cameraNode) &&
            StageDefaults.isDefault(cameraManipulator),
    )
    state.plan = plan
    state.isDark = stage.darkBackground ?: isSystemInDarkTheme()
    state.density = LocalDensity.current.density

    DisposableEffect(state, cameraNode, plan.framing) {
        val previousFocalLength = cameraNode.focalLength
        val previousNear = cameraNode.near
        val previousFar = cameraNode.far
        if (plan.framing) {
            cameraNode.focalLength = StageLook.focalLengthMillimeters
            requestRender()
        }
        onDispose {
            if (plan.framing) {
                // Filament reports metres and takes millimetres.
                cameraNode.focalLength = previousFocalLength * 1000.0
                cameraNode.near = previousNear
                cameraNode.far = previousFar
                state.clear()
                requestRender()
            }
        }
    }

    if (plan.groundShadow) {
        val dark = state.isDark
        // Keyed on the node manager too: another `scene` gets a ground of its own, and the previous
        // one gives its ground back.
        LaunchedEffect(state, engine, materialLoader, nodeManager, dark) {
            withFrameNanos { }
            withFrameNanos { }
            val bitmap = Bitmap.createBitmap(
                STAGE_GROUND_PIXELS, STAGE_GROUND_PIXELS, Bitmap.Config.ARGB_8888
            ).apply {
                // The image material premultiplies: it is handed straight alpha.
                isPremultiplied = false
                setPixels(
                    stageGroundPixels(STAGE_GROUND_PIXELS, dark), 0, STAGE_GROUND_PIXELS,
                    0, 0, STAGE_GROUND_PIXELS, STAGE_GROUND_PIXELS
                )
            }
            val ground = ImageNode(
                materialLoader = materialLoader,
                bitmap = bitmap,
                size = Size(1f, 0f, 1f),
                builderApply = {
                    castShadows(false)
                    receiveShadows(false)
                },
            )
            ground.isTouchable = false
            ground.isVisible = false
            nodeManager.addNode(ground)
            state.ground = ground
            requestRender()
        }
        DisposableEffect(state, engine, materialLoader, nodeManager, dark) {
            onDispose {
                state.ground?.let { ground ->
                    state.ground = null
                    nodeManager.removeNode(ground)
                    ground.destroy()
                }
                requestRender()
            }
        }
    }
    return state
}
