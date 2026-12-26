package io.github.sceneview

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
import com.google.android.filament.View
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
import io.github.sceneview.node.ShadowGroundNode
import java.util.Collections
import java.util.WeakHashMap
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * What [SceneView] sets up for a scene that says nothing about its background, its lights or its
 * camera — the look of `SceneView { ModelNode(…) }`.
 *
 * [Studio], the default, places the model in the app instead of on a black rectangle:
 * - the view is see-through, so the colour, gradient or card behind it shows;
 * - a soft shadow falls on an invisible ground under the content;
 * - the camera stands three-quarters above the content and frames all of it with air around,
 *   closer in a thumbnail than on a full screen. Orbit, pan and pinch start from there.
 *
 * The stage steps aside as soon as the scene is yours: pass `environment`, `isOpaque`, a light or
 * a camera (node or manipulator) and that call renders exactly as it did without a stage. Its
 * parts are available one by one — `isOpaque = false`, `ShadowGround()`, `autoFitContent`.
 *
 * ```kotlin
 * SceneView { ModelNode(instance) }                              // staged
 * SceneView(stage = SceneStage.None) { ModelNode(instance) }     // the black, front-on view
 * SceneView(stage = SceneStage(groundShadow = false)) { … }      // staged, no shadow
 * ```
 *
 * A see-through view is a `TextureView` ([SurfaceType.TextureSurface]): it blends, clips and
 * scrolls like any other composable, at the price of one more composition pass while the scene
 * moves — none at rest, where nothing is drawn. Pass `surfaceType = SurfaceType.Surface` to keep
 * the direct surface; the background is then opaque.
 *
 * @param transparentBackground The app shows behind the content.
 * @param groundShadow A soft shadow under the content, lit from the upper left.
 * @param framing A three-quarter view that fits the content, with margins.
 */
@Immutable
class SceneStage(
    val transparentBackground: Boolean = true,
    val groundShadow: Boolean = true,
    val framing: Boolean = true,
) {
    override fun equals(other: Any?): Boolean = other is SceneStage &&
        transparentBackground == other.transparentBackground &&
        groundShadow == other.groundShadow && framing == other.framing

    override fun hashCode(): Int =
        (if (transparentBackground) 1 else 0) + (if (groundShadow) 2 else 0) + (if (framing) 4 else 0)

    override fun toString(): String = "SceneStage(transparentBackground=$transparentBackground, " +
        "groundShadow=$groundShadow, framing=$framing)"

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

/** The numbers of [SceneStage.Studio]. Variables so a render test can try another value. */
internal object StageLook {
    /** Camera to the right of the content's front, and above its centre. */
    var cameraAzimuthDegrees = 28f
    var cameraElevationDegrees = 18f

    /** A short telephoto (36° vertical): the default 28 mm stretches a product seen from close. */
    var focalLengthMillimeters = 37.0

    /** Key light from the upper left, so the shadow falls on the side the camera looks at. */
    var keyAzimuthDegrees = -28f
    var keyElevationDegrees = 70f

    /** Shadow penumbra, as a fraction of the content's diagonal (Filament wants world units). */
    var shadowSoftness = 0.3f

    /** Black is weaker on a dark app, so the shadow is laid on thicker there. */
    var shadowIntensityOnLight = 0.25f
    var shadowIntensityOnDark = 0.5f

    /** Margin left around the content when it is orbited to its widest side. */
    var orbitPadding = 0.05f

    /**
     * Share of the distance that holds every side which the camera keeps: under 1, a long object
     * orbited to its widest side grazes the edge instead of standing small from the front.
     */
    var orbitSlack = 0.85f

    /** Filter of the ground shadow while the view still has the one it was created with. */
    var shadowType: View.ShadowType? = View.ShadowType.PCSS
    var penumbraScale = 1f
    var vsmBlurWidth = 0f
    var shadowMapSize = 0
}

/**
 * The share of the view the content fills: a full screen wants air, a thumbnail has none to give.
 * [smallestSideDp] is the shorter side of the view.
 */
internal fun stageFill(smallestSideDp: Float): Float = when {
    smallestSideDp < 160f -> 0.88f
    smallestSideDp < 360f -> 0.82f
    else -> 0.76f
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
 * Side of the square ground that catches the whole shadow of [bounds] under a light
 * [keyElevationDegrees] above the horizon: the footprint, the throw of the tallest point and the
 * penumbra.
 */
internal fun stageGroundSide(bounds: Aabb, keyElevationDegrees: Float, softness: Float): Float {
    val half = bounds.halfExtent
    val footprint = sqrt(half.x * half.x + half.z * half.z)
    val elevation = Math.toRadians(keyElevationDegrees.coerceIn(10f, 90f).toDouble())
    val shadowThrow = (2f * half.y / tan(elevation)).toFloat()
    return 2f * (footprint + shadowThrow) + (0.5f + 4f * softness) * bounds.diagonal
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
internal fun rememberStageEnvironment(environmentLoader: EnvironmentLoader): Environment =
    rememberEnvironment(environmentLoader).also { StageDefaults.mark(it) }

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
    var keyLight: LightNode? = null

    var ground: ShadowGroundNode? = null
        set(value) {
            field = value
            placeGround()
        }

    private var framedBounds: Aabb? = null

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
     * @param canGlide A frame was already shown: a later framing of the same content is reached
     * by a glide, the first one is cut to.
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
        canGlide: Boolean,
        viewportWidth: Int,
        viewportHeight: Int,
    ): Boolean {
        val first = fitState.lastFit == null
        if (first && framedBounds != null) {
            // The content was replaced: its shadow goes with it until the new one is framed.
            framedBounds = null
            placeGround()
        }
        val padding = if (framingPadding == DEFAULT_FRAMING_PADDING) {
            stagePadding(min(viewportWidth, viewportHeight) / density)
        } else {
            framingPadding
        }
        val direction = stageViewDirection(
            StageLook.cameraAzimuthDegrees, StageLook.cameraElevationDegrees
        )
        val shown = cameraNode.transform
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

        // The tight fit is for this side of the content. An orbit must not push a long object out
        // of the view, so the camera stands no closer than the distance that holds every side.
        val orbitSafe = fitDistanceForBounds(
            bounds = bounds,
            verticalFovDegrees = framingVerticalFovDegrees(cameraNode.focalLength),
            aspect = cameraNode.getViewPortAspect(),
            padding = StageLook.orbitPadding,
            elevationDegrees = StageLook.cameraElevationDegrees.toDouble(),
        )
        val distance = max(tight.distance, orbitSafe * StageLook.orbitSlack)
        val fit = CameraFit(eye = tight.target - direction * distance, target = tight.target)

        // Clip planes follow the subject: a few millimetres or a hundred metres both stay inside,
        // through the whole pinch range of the orbit.
        val diagonal = bounds.diagonal
        cameraNode.near = max(distance * 0.01f, 1e-4f)
        cameraNode.far = distance * 8f + diagonal * 4f
        val glide = !first && canGlide
        // A glide starts from the pose on screen, which the fit above has just overwritten.
        if (glide) cameraNode.transform = shown else cameraNode.frame(fit)

        keyLight?.updateShadowOptions {
            shadowBulbRadius = StageLook.shadowSoftness * diagonal
            if (StageLook.shadowMapSize > 0) mapSize = StageLook.shadowMapSize
            if (StageLook.penumbraScale != 1f) penumbraScale = StageLook.penumbraScale
            if (StageLook.vsmBlurWidth > 0f) vsm.blurWidth = StageLook.vsmBlurWidth
        }
        framedBounds = bounds
        placeGround()

        val orbit = CameraGestureDetector.DefaultCameraManipulator(
            eyePosition = fit.eye,
            targetPosition = fit.target,
        ).apply { modelBoundingRadius = diagonal / 2f }
        if (!glide) swapContinuity.cutTo(orbit)
        manipulator = orbit
        return true
    }

    private fun placeGround() {
        val ground = ground ?: return
        val bounds = framedBounds
        if (bounds == null || !plan.groundShadow) {
            ground.isVisible = false
            return
        }
        val side = stageGroundSide(bounds, StageLook.keyElevationDegrees, StageLook.shadowSoftness)
        val height = max(bounds.extents.y, side * 0.01f)
        // A hair under the lowest point: a floor the scene brings itself covers this one.
        ground.position = Position(
            bounds.center.x, bounds.min.y - bounds.diagonal * 0.001f, bounds.center.z
        )
        ground.scale = Scale(side, height, side)
        ground.shadowIntensity =
            if (isDark) StageLook.shadowIntensityOnDark else StageLook.shadowIntensityOnLight
        ground.isVisible = true
    }

    fun clear() {
        manipulator = null
        framedBounds = null
        placeGround()
    }
}

/**
 * Resolves the stage of this `SceneView` call and keeps its ground and key light in step.
 *
 * The ground's material is built two frames after the first composition, not in it: nothing of the
 * stage stands between the call and its first frame.
 */
@Composable
internal fun rememberStageState(
    stage: SceneStage,
    surfaceType: SurfaceType?,
    isOpaque: Boolean?,
    engine: Engine,
    view: View,
    materialLoader: MaterialLoader,
    environment: Environment,
    mainLightNode: LightNode?,
    fillLightNode: LightNode?,
    cameraNode: CameraNode,
    cameraManipulator: CameraGestureDetector.CameraManipulator?,
    addNode: (Node) -> Unit,
    removeNode: (Node) -> Unit,
    requestRender: () -> Unit,
): StageState {
    val state = remember { StageState() }
    val plan = resolveStage(
        stage = stage,
        surfaceType = surfaceType,
        isOpaque = isOpaque,
        defaultEnvironment = StageDefaults.isDefault(environment),
        defaultLights = StageDefaults.isDefault(mainLightNode) &&
            (fillLightNode == null || StageDefaults.isDefault(fillLightNode)),
        defaultCamera = StageDefaults.isDefault(cameraNode) &&
            StageDefaults.isDefault(cameraManipulator),
    )
    state.plan = plan
    state.isDark = isSystemInDarkTheme()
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

    DisposableEffect(state, view, mainLightNode, plan.groundShadow) {
        val light = mainLightNode
        val previousDirection = light?.lightDirection
        // The filter belongs to whoever set it: the stage only replaces the one the view was
        // created with, and puts it back.
        val filter = StageLook.shadowType?.takeIf {
            plan.groundShadow && light != null && view.shadowType == CREATION_SHADOW_TYPE
        }
        if (filter != null) {
            view.shadowType = filter
        }
        if (plan.groundShadow && light != null) {
            light.lightDirection = stageViewDirection(
                StageLook.keyAzimuthDegrees, StageLook.keyElevationDegrees
            )
            state.keyLight = light
            requestRender()
        }
        onDispose {
            if (filter != null && view.shadowType == filter) view.shadowType = CREATION_SHADOW_TYPE
            if (plan.groundShadow && light != null && previousDirection != null) {
                light.lightDirection = previousDirection
                state.keyLight = null
                requestRender()
            }
        }
    }

    if (plan.groundShadow) {
        LaunchedEffect(state, engine, materialLoader) {
            withFrameNanos { }
            withFrameNanos { }
            val ground = ShadowGroundNode(engine, materialLoader, Size(1f, 0f, 1f))
            ground.isVisible = false
            addNode(ground)
            state.ground = ground
            requestRender()
        }
        DisposableEffect(state, engine, materialLoader) {
            onDispose {
                state.ground?.let { ground ->
                    state.ground = null
                    removeNode(ground)
                    ground.destroy()
                }
                requestRender()
            }
        }
    }
    return state
}
