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
import io.github.sceneview.environment.Environment
import io.github.sceneview.gesture.CameraGestureDetector
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.Transform
import io.github.sceneview.model.AnimationEnvelope
import io.github.sceneview.node.CameraNode
import io.github.sceneview.node.DEFAULT_FOCAL_LENGTH
import io.github.sceneview.node.Node
import io.github.sceneview.node.ViewNode
import java.util.Collections
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A background, a ground and a framing [SceneView] sets up on request:
 * `SceneView(stage = SceneStage.Studio) { ModelNode(…) }`.
 *
 * [Studio] places the model in the app instead of on a black rectangle:
 * - the view is see-through, so the colour, gradient or card behind it shows;
 * - a soft shadow lies under each object, shaped like it: four patches under a chair's legs, a
 *   line under a wire, nothing between two objects set apart. It stays under its object when it
 *   turns, moves or is scaled; on a dark screen a soft studio floor pool accompanies it so dark
 *   models separate from the background and the shadow stays grounded. A
 *   [io.github.sceneview.node.ViewNode] casts none;
 * - the camera stands three-quarters above the content and frames all of it with air around,
 *   closer in a thumbnail than on a full screen. Orbit, pan and pinch start from there. Once the
 *   person has moved the camera it is theirs: a new size of the view or one more node does not
 *   frame the scene again. [SceneCameraState.recenter] returns to the three-quarter view using
 *   the current content and viewport. Entirely new content frames itself. An activity that is created
 *   again (a rotation without `configChanges`) starts from the framed view, as any scene does.
 *
 * The shape is the object's silhouette seen from below, taken once when its shape has held for a
 * quarter of a second, smoothly crossfading over the initial ellipse, and then carried along for
 * nothing while the object is dragged, turned about the vertical or scaled as a whole. An object
 * that turns on a plate without a pause gets it too: seen from the object, nothing changes.
 * Until then, while an object changes shape or leans, and for a model that plays an animation or
 * has a skeleton, the shadow is a soft ellipse under the object's box: under a character animated
 * by its skeleton it stays where the rest pose stands. A [io.github.sceneview.node.SplatNode]
 * given `scaleToUnits` or `centerOrigin` keeps the ellipse; one left as its file has it is not
 * framed and casts none. Up to six objects each have their own shadow; more share one. To follow
 * the content, the shadow reads the boxes of all of it on every frame of a moving scene: something
 * to know for a model of several hundred meshes.
 *
 * [None], the default of `SceneView`, keeps the opaque black background and front view.
 * The default orbit homes on an auto-centred model or sized splat at its first frame.
 * Placing the camera, supplying an orbit or disabling auto-centring keeps your composition.
 *
 * What you pass to `SceneView` replaces its own part of the stage and leaves the others:
 * - **a light** (`mainLightNode`, `fillLightNode`, `null` included) replaces that light;
 * - **a camera you placed**, or a `cameraManipulator`, replaces the framing. A camera left where
 *   `rememberCameraNode(engine)` puts it is framed: pass one to read its pose or to choose its
 *   `focalLength` (37 mm otherwise);
 * - **`cameraManipulator = null`** keeps the framing and takes the gestures away. If the app then
 *   moves the camera, the stage gives it back with its own lens;
 * - **an `environment`** lights the content. If it has a sky, a panorama or a color, that sky is
 *   the background; the built-in black one is not drawn;
 * - **`isOpaque = true`** gives a black background, or the sky.
 *
 * To drop a part and put nothing in its place, turn it off here: a scene with a floor of its own
 * takes `SceneStage(groundShadow = false)`. While the stage frames the content, it stands in for
 * `autoFitContent` and for the default of `framingPadding`.
 *
 * ```kotlin
 * SceneView(stage = SceneStage.Studio) { ModelNode(instance) }   // staged
 * SceneView { ModelNode(instance) }                              // the black, front-on view
 * SceneView(stage = SceneStage.Studio, cameraNode = camera) { … } // your camera, on the stage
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
 * @param darkBackground Whether what shows behind the scene is dark: the ground then pairs a
 * deep contact shadow with a soft studio floor pool so dark models stay grounded. `null`, the
 * default, follows the system theme, a black background counts as dark and a sky as light. An app
 * that forces its own theme, or shows the scene on a surface of the other tone, says it here.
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

        /** Opaque black background, no ground shadow, front view with the default orbit. */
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
     * The fallback shadow under an animated, skinned or still-settling object: a smooth studio
     * bell fading continuously to nothing before the quad's edge. On a dark screen a soft tabletop
     * pool accompanies it so dark models separate from the background and the shadow still carves
     * contact into it.
     */
    val shadowIntensityOnLight = 0.34f
    val shadowIntensityOnDark = 0.56f

    /**
     * On a dark app, a soft studio floor pool out to [glowReach] footprint radii: without it a
     * black object and its shadow melt into the screen.
     */
    val glowOnDark = 0.095f
    val glowReach = 1.9f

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

/** Once empty box corners are gone, leave about 7% per side, or 4% in a thumbnail. */
internal fun shapePadding(smallestSideDp: Float): Float =
    if (smallestSideDp < 160f) 1f / 0.92f - 1f else DEFAULT_FRAMING_PADDING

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
 * Side, in pixels, of a picture of the ground, ellipse or silhouette: one texture takes either,
 * and a thin leg is still a few pixels wide.
 */
internal const val STAGE_GROUND_PIXELS = 192

/**
 * Smooth studio floor pool on a dark screen for a normalized radial coordinate [radiusFraction]
 * (`0` at centre, `1` at the quad's edge): holds gentle warmth across the object's corners and
 * feet before fading smoothly to nothing at the border.
 */
internal fun stageDarkGlow(radiusFraction: Float): Float {
    val r = radiusFraction.coerceAtLeast(0f)
    return exp(-1.7f * r * r) * (1f - smoothstep(0.45f, 1.0f, r))
}

/** One pixel of the fallback/animated ellipse at normalized quad radius [radiusFraction] (`0..1`). */
internal fun stageEllipsePixel(radiusFraction: Float, dark: Boolean): Int {
    val r = radiusFraction.coerceAtLeast(0f)
    val intensity = if (dark) StageLook.shadowIntensityOnDark else StageLook.shadowIntensityOnLight
    val bell = (0.42f * exp(-3.5f * r * r) + 0.58f * (1f - smoothstep(0.10f, 0.84f, r))) *
        (1f - smoothstep(0.60f, 0.85f, r))
    return stageGroundPixel(intensity * bell, r, dark)
}

/**
 * The picture laid under the content, as straight (not premultiplied) ARGB: a round shadow, and
 * on a [dark] app the faint light around it. Its edge is [StageLook.glowReach] footprint radii
 * from the centre and fully transparent.
 */
internal fun stageGroundPixels(side: Int, dark: Boolean): IntArray {
    val pixels = IntArray(side * side)
    val centre = (side - 1) / 2f
    for (y in 0 until side) {
        for (x in 0 until side) {
            val dx = (x - centre) / centre
            val dy = (y - centre) / centre
            pixels[y * side + x] = stageEllipsePixel(sqrt(dx * dx + dy * dy), dark)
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
    /** The stage shows the app behind the content, not only an `isOpaque = false` of the caller's. */
    val seeThrough: Boolean,
    val groundShadow: Boolean,
    val framing: Boolean,
    /** The person can turn the framed scene: `cameraManipulator` was not `null`. */
    val orbit: Boolean = true,
    /** A default orbit can home on a model even without a studio. Keep its own lens and angle. */
    val front: Boolean = false,
)

/**
 * Each argument of the caller's replaces its part of the stage and nothing else. `null` is "not
 * said" for [surfaceType] and [isOpaque]. [leavesCamera] is whether the call leaves it to the stage
 * where the camera stands.
 */
internal fun resolveStage(
    stage: SceneStage,
    surfaceType: SurfaceType?,
    isOpaque: Boolean?,
    leavesCamera: Boolean,
    orbit: Boolean = true,
    autoCenterContent: Boolean = false,
): StagePlan {
    // Filament puts a see-through SurfaceView over the whole window, in front of the buttons the app
    // draws on the scene: it is the caller's choice, never the stage's.
    val opaque = isOpaque ?: (!stage.transparentBackground || surfaceType == SurfaceType.Surface)
    val seeThrough = stage.transparentBackground && !opaque
    return StagePlan(
        surfaceType = surfaceType ?: if (seeThrough) SurfaceType.TextureSurface else SurfaceType.Surface,
        isOpaque = opaque,
        seeThrough = seeThrough,
        groundShadow = stage.groundShadow,
        framing = stage.framing && leavesCamera,
        orbit = orbit,
        front = stage == SceneStage.None && autoCenterContent && leavesCamera && orbit,
    )
}

/**
 * Whether nobody placed this camera: it stands where `rememberCameraNode(engine)` puts it, or where
 * a stage framed it. Passing such a camera is a way to read its pose or to choose its lens.
 */
internal val CameraNode.isUnplaced: Boolean
    get() = isFramedByStage || this is DefaultCameraNode && transform == initialTransform

/** Whether there is a sky to see: a panorama or a color, not the black a default comes with. */
internal val Environment.hasSky: Boolean
    get() = skybox != null && !StageDefaults.isDefault(skybox)

/** Tells the instances the library made for its own defaults from the ones a caller passed. */
internal object StageDefaults {
    private val instances = Collections.synchronizedSet(
        Collections.newSetFromMap(WeakHashMap<Any, Boolean>())
    )

    fun <T : Any> mark(instance: T): T = instance.also { instances.add(it) }

    fun isDefault(instance: Any?): Boolean = instance != null && instance in instances
}

@Composable
internal fun rememberStageCameraManipulator(
    cameraNode: CameraNode
): CameraGestureDetector.CameraManipulator =
    rememberDefaultCameraManipulator(cameraNode)
        .also { StageDefaults.mark(it) }

/**
 * The stage of one `SceneView`: what it decided ([plan]) and what it holds while the scene lives —
 * the orbit homed on the last framing and the ground under the content.
 *
 * Everything here runs on the main thread, as the frame loop that calls it does.
 */
internal class StageState {
    val swapContinuity = CameraSwapContinuity()
    var plan by mutableStateOf(
        StagePlan(SurfaceType.Surface, isOpaque = true, seeThrough = false, groundShadow = false, framing = false)
    )

    private var hasSubject = false

    /** A single framing decision for gestures, recentering and the frame loop. */
    fun applyPlan(base: StagePlan) {
        plan = if (base.front) base.copy(framing = hasSubject) else base
    }

    /** Called with the roots actually entering Filament, before their very first frame. */
    fun contentChanged(nodes: List<Node>) {
        val subject = nodes.any { it.isFramingSubject }
        if (subject == hasSubject) return
        hasSubject = subject
        if (!plan.front) return
        if (!subject) {
            giveLensBack()
            clear()
        }
        applyPlan(plan)
    }

    /**
     * The orbit that starts from the framed pose. It replaces the default manipulator, whose home
     * is where the camera stood before there was anything to frame.
     */
    var manipulator by mutableStateOf<CameraGestureDetector.DefaultCameraManipulator?>(null)
        private set

    var density = 1f
    var isDark = false

    var ground: StageGround? = null

    /** Whether the content was framed, or needs no framing: the ground waits for it. */
    private var settled = false

    /** The lens and the clip planes the camera had before the stage gave it its own. */
    private var callerLens: Lens? = null
    private class Lens(val camera: CameraNode) {
        val millimeters = camera.lensMillimeters
        val clip = ClipPlanes(camera.near, camera.far)
    }

    /** Where the camera was left by the stage, or found, while nothing of `SceneView` moves it. */
    private var restingPose: Transform? = null

    /** A camera came since the last [frame], and the content that stays is framed for it. */
    var attached = false
        private set

    /**
     * The app moves a camera that has no manipulator, from an animation or a button: it is the
     * app's for good, until an explicit return.
     */
    private var scripted = false

    /** Where the last framing put the camera, to tell an orbit the person has moved. */
    private var homeEye: Position? = null
    private var homeDistance = 0f
    private var returnClip: ClipPlanes? = null
    private class ClipPlanes(val near: Float, val far: Float)
    private var framedNodes = weakNodes()
    private fun weakNodes(): MutableSet<Node> = Collections.newSetFromMap(WeakHashMap())

    /** The cameras that left while [cameraTaken]: they come back as the person left them. */
    private val takenCameras = WeakHashMap<CameraNode, TakenCamera>()
    private class TakenCamera(
        val orbit: CameraGestureDetector.DefaultCameraManipulator,
        val clip: ClipPlanes,
        val framedNodes: MutableSet<Node>,
    )

    /**
     * The person has turned, moved or zoomed the scene since it was framed. The camera is theirs:
     * a new size of the view, a keyboard or one more node no longer frames it again. An explicit
     * return or entirely new content hands control back to the stage.
     */
    var cameraTaken = false
        private set

    /** A finger has been on the scene since the last framing, see [onTouch]. */
    private var touched = false

    /** A request waits for the next framing pass, including any content centering in progress. */
    var recenterPending = false
        private set

    fun requestRecenter() {
        // The camera handles a double tap just before the app's listener. Cancel its close-up
        // now so it cannot take a step while we wait for the new bounds.
        val orbit = manipulator
        if (orbit != null && !orbit.isRecentering) orbit.stopInertia()
        recenterPending = true
    }

    /** Called on DOWN, before a double-tap listener can request a return on this same touch. */
    fun onTouch() {
        recenterPending = false
        touched = true
    }

    // A drag can start on the second DOWN of a double tap or continue across a button press.
    // Take ownership before the next fit, even if the finger lifts before that frame is drawn.
    private fun onGestureMove() {
        recenterPending = false
        returnClip = null
        cameraTaken = true
    }

    /** Whether [frame] still has a framing to do. */
    val wantsFraming: Boolean
        get() = plan.framing && (recenterPending || !cameraTaken && !scripted)

    /** The manipulator that drives the camera this frame. */
    fun manipulatorOr(
        other: CameraGestureDetector.CameraManipulator?
    ): CameraGestureDetector.CameraManipulator? =
        if (plan.framing && plan.orbit) manipulator ?: other else other

    /** Starts on a [cameraNode] that stands at [pose] before anything moves it. */
    fun attach(cameraNode: CameraNode, pose: Transform) {
        restingPose = pose
        // The latched fit was for the previous camera.
        attached = true
        val taken = takenCameras.remove(cameraNode) ?: return
        val fromPath = swapContinuity.path?.let(cameraNode::isWhereLeftBy) == true
        if (!plan.orbit || !(fromPath || cameraNode.isWhereLeftBy(taken.orbit))) return
        setLens(cameraNode)
        if (fromPath) {
            coverReturn(cameraNode, taken.clip)
        } else {
            cameraNode.near = taken.clip.near
            cameraNode.far = taken.clip.far
        }
        framedNodes = taken.framedNodes
        manipulator = taken.orbit
        cameraTaken = true
        settled = true
    }

    /** The path can end on the opposite side of the subject. Orbit around it as recenter does. */
    fun resumeOrbit(cameraNode: CameraNode, orbit: CameraGestureDetector.CameraManipulator) {
        if (swapContinuity.path != null && orbit is CameraGestureDetector.DefaultCameraManipulator &&
            orbit.resumeFromPath(cameraNode.worldTransform)
        ) {
            // The orbit itself now glides. Do not start a second, straight-line blend.
            swapContinuity.cutTo(orbit)
        }
    }

    private fun coverReturn(cameraNode: CameraNode, clip: ClipPlanes) {
        returnClip = clip
        cameraNode.near = min(cameraNode.near, clip.near)
        cameraNode.far = max(cameraNode.far, clip.far)
    }

    /** Gives [cameraNode] back as it was, but for where it stands. */
    fun detach(cameraNode: CameraNode) {
        manipulator?.takeIf { cameraTaken }?.let { orbit ->
            val clip = ClipPlanes(cameraNode.near, cameraNode.far)
            takenCameras[cameraNode] = TakenCamera(orbit, clip, framedNodes)
        }
        giveLensBack()
        clear()
    }

    private fun giveLensBack() {
        val lens = callerLens ?: return
        val cameraNode = lens.camera
        callerLens = null
        // A lens assigned since the framing is the app's.
        if (cameraNode.lensMillimeters == StageLook.focalLengthMillimeters) {
            cameraNode.focalLength = lens.millimeters
        }
        cameraNode.near = lens.clip.near
        cameraNode.far = lens.clip.far
    }

    private fun setLens(cameraNode: CameraNode) {
        if (callerLens != null) return
        callerLens = Lens(cameraNode)
        // A lens the caller chose is framed as it is.
        if (!plan.front && cameraNode.lensMillimeters == DEFAULT_FOCAL_LENGTH) {
            cameraNode.focalLength = StageLook.focalLengthMillimeters
        }
    }

    /** With no manipulator, a pose the stage did not write is the app's. */
    private fun isScripted(cameraNode: CameraNode): Boolean {
        val pose = cameraNode.transform
        val resting = restingPose
        restingPose = pose
        if (scripted || resting == null || pose == resting) return scripted
        scripted = true
        settled = true // No framing to wait for: the ground lies under the content as it is.
        cameraNode.isFramedByStage = false
        // Whether the first move comes before or after the framing, the camera is the app's whole.
        giveLensBack()
        return true
    }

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
        viewportWidth: Int,
        viewportHeight: Int,
    ): Boolean {
        if (attached) {
            attached = false
            fitState.reset()
        }
        val recenter = recenterPending
        if (recenter) {
            recenterPending = false
            cameraTaken = false
            scripted = false
            restingPose = null
            touched = false
            // Even a latched fit can be stale. A pan of the subject preserves its diagonal.
            fitState.reset()
        }
        // A path is a temporary driver even with gestures disabled.
        if (plan.orbit || swapContinuity.path != null) restingPose = null
        else if (isScripted(cameraNode)) return false
        setLens(cameraNode)
        val nodes = if (autoCentered) contentRoots.flatMap { it.childNodes } else contentRoots
        val eye = homeEye
        // Both a touch and a camera away from the framed pose: a touch on an editable node
        // moves no camera, and a manipulator settling its own pose is nobody's gesture.
        if (!cameraTaken && touched && eye != null) {
            val moved = cameraNode.worldPosition - eye
            val step = sqrt(moved.x * moved.x + moved.y * moved.y + moved.z * moved.z)
            if (step > homeDistance * 1e-3f) cameraTaken = true
        }
        returnClip?.let { clip ->
            if (manipulator?.isRecentering != true && !recenter &&
                swapContinuity.path == null && !swapContinuity.isBlending
            ) {
                if (!cameraTaken || !touched) {
                    cameraNode.near = clip.near
                    cameraNode.far = clip.far
                }
                returnClip = null
            }
        }
        if (cameraTaken) {
            // Content that shares nothing with what was framed is another subject: it is framed
            // anew. Anything else leaves the camera where the person put it.
            if (nodes.isEmpty() || nodes.any { it in framedNodes }) return false
            cameraTaken = false
            homeEye = null
        }
        if (!recenter && fitState.lastFit == null && settled) {
            // The content was replaced: its shadow goes with it until the new one is framed.
            settled = false
            ground?.hide()
        }
        val smallestSideDp = min(viewportWidth, viewportHeight) / density
        val padding = if (!plan.front && framingPadding == DEFAULT_FRAMING_PADDING) {
            stagePadding(smallestSideDp)
        } else {
            framingPadding
        }
        val modelPadding = if (framingPadding == DEFAULT_FRAMING_PADDING) {
            shapePadding(smallestSideDp)
        } else framingPadding
        val direction = if (plan.front) {
            val y = DefaultCameraNode.DEFAULT_Y
            val z = DefaultCameraNode.DEFAULT_Z
            Direction(0f, -y, -z) * (1f / sqrt(y * y + z * z))
        } else stageViewDirection(
            StageLook.cameraAzimuthDegrees, StageLook.cameraElevationDegrees
        )
        val framed = if (autoCentered) {
            fitState.maybeFitAutoCentered(
                cameraNode, contentRoots.first(), padding, fitMode, animationEnvelope, direction, modelPadding
            )
        } else {
            fitState.maybeFitFrom(
                cameraNode, contentRoots, padding, fitMode, animationEnvelope, direction, modelPadding
            )
        }
        if (!framed) return false
        val tight = fitState.lastFit ?: return false
        val bounds = fitState.lastFitBounds

        // The tight fit is for this side of the content. An orbit must not push a long object far
        // out of the view, so the camera stands no closer than a share of the distance that holds
        // every side.
        // A mesh shape already has its own turning room. Lifting a fitted animation envelope
        // could crop a pose. A requested close-up must also survive here.
        val adjustBox = !fitState.fittedSubject && padding > 0f && !plan.front
        val orbitSafe = if (adjustBox) fitDistanceForBounds(
            bounds = bounds,
            verticalFovDegrees = framingVerticalFovDegrees(cameraNode.focalLength),
            aspect = cameraNode.getViewPortAspect(),
            padding = StageLook.orbitPadding,
            elevationDegrees = StageLook.cameraElevationDegrees.toDouble(),
        ) else 0f
        val distance = max(tight.distance, orbitSafe * stageOrbitSlack(smallestSideDp))
        // Looking a little above the middle: the content sits lower, where its shadow is, and
        // leaves the top of a card to what the app writes there.
        val target = if (adjustBox) tight.target + Position(y = bounds.extents.y * StageLook.targetLift)
            else tight.target
        val fit = CameraFit(eye = target - direction * distance, target = target)

        // A resize during the return can still change its destination. Another subject is framed at
        // once: a touch would stop the glide on its way there.
        val current = manipulator
        val glide = (recenter || current?.isRecentering == true) && nodes.any { it in framedNodes }
        val diagonal = bounds.diagonal
        val near = max(distance * 0.01f, 1e-4f)
        val far = distance * 8f + diagonal * 4f
        settled = true
        framedNodes.clear()
        // What the camera framed, not a light or an empty group: they often outlive the subject.
        nodes.filterTo(framedNodes) { !computeContentBounds(listOf(it)).isEmpty }

        if (glide && current != null) {
            // Keep the orbit under the finger. A transform blend between opposite viewpoints
            // would take the eye through the model instead of orbiting around it.
            current.modelBoundingRadius = diagonal / 2f
            current.recenter(fit)
            homeEye = fit.eye
            // A much smaller subject's far plane can exclude the entire scene at the old
            // distance. Cover both ends of the glide, then tighten the planes on arrival.
            coverReturn(cameraNode, ClipPlanes(near, far))
        } else {
            val fromPath = plan.orbit && swapContinuity.path != null
            if (fromPath) {
                // An intro has no earlier orbit. Keep its final pose until the new orbit takes over.
                coverReturn(cameraNode, ClipPlanes(near, far))
            } else {
                // Initial and automatic fits still cut while the content is arriving.
                returnClip = null
                cameraNode.near = near
                cameraNode.far = far
                cameraNode.frame(fit)
            }
            if (plan.orbit) {
                val orbit = CameraGestureDetector.DefaultCameraManipulator(
                    eyePosition = fit.eye,
                    targetPosition = fit.target,
                ).apply {
                    modelBoundingRadius = diagonal / 2f
                    onGestureMove = this@StageState::onGestureMove
                }
                if (!fromPath) swapContinuity.cutTo(orbit)
                manipulator = orbit
                homeEye = orbit.getTransform().position
            } else {
                homeEye = fit.eye
                restingPose = cameraNode.transform
            }
        }
        cameraNode.isFramedByStage = true
        homeDistance = distance
        touched = false
        return true
    }

    /**
     * Keeps each shadow under its object as it is this frame: a model that turns, is dragged,
     * scaled or joined by another takes its shadow along. A walk of the content's boxes, on
     * rendered frames only.
     */
    fun followGround(contentRoots: Collection<Node>) {
        if (!plan.groundShadow) return
        if (plan.framing && !settled) return
        ground?.follow(contentRoots)
    }

    fun clear() {
        manipulator = null
        recenterPending = false
        returnClip = null
        settled = false
        cameraTaken = false
        scripted = false
        restingPose = null
        callerLens = null
        touched = false
        homeEye = null
        framedNodes = weakNodes()
        ground?.hide()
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
    autoCenterContent: Boolean,
    engine: Engine,
    materialLoader: MaterialLoader,
    modelLoader: ModelLoader,
    environment: Environment,
    cameraNode: CameraNode,
    cameraManipulator: CameraGestureDetector.CameraManipulator?,
    allowFraming: Boolean,
    nodeManager: SceneNodeManager,
    requestRender: () -> Unit,
): StageState {
    val state = remember { StageState() }
    // Read once, before the stage or an orbit moves the camera.
    val unplaced = remember(cameraNode) { cameraNode.isUnplaced }
    val firstPose = remember(cameraNode) { cameraNode.transform }
    val plan = resolveStage(
        stage = stage,
        surfaceType = surfaceType,
        isOpaque = isOpaque,
        leavesCamera = allowFraming && unplaced &&
            (cameraManipulator == null || StageDefaults.isDefault(cameraManipulator)),
        orbit = cameraManipulator != null,
        autoCenterContent = autoCenterContent,
    )
    state.applyPlan(plan)
    state.isDark = stage.darkBackground ?: when {
        // What lies behind the ground is the sky, a black view or the app's screen.
        environment.hasSky -> false
        plan.isOpaque -> true
        else -> isSystemInDarkTheme()
    }
    state.density = LocalDensity.current.density

    DisposableEffect(state, cameraNode, plan.framing, plan.front) {
        if (plan.framing || plan.front) {
            state.attach(cameraNode, firstPose)
            requestRender()
        }
        onDispose {
            if (plan.framing || plan.front) {
                state.detach(cameraNode)
                requestRender()
            }
        }
    }

    if (plan.groundShadow) {
        val dark = state.isDark
        // Keyed on the node manager too: another `scene` gets a ground of its own, and the previous
        // one gives its ground back.
        LaunchedEffect(state, engine, materialLoader, modelLoader, nodeManager, dark) {
            withFrameNanos { }
            withFrameNanos { }
            val ground = StageGround(
                engine, materialLoader, modelLoader, dark, nodeManager::addNode, nodeManager::removeNode,
                requestRender
            )
            state.ground = ground
            requestRender()
            ground.keepSilhouettes()
        }
        DisposableEffect(state, engine, materialLoader, modelLoader, nodeManager, dark) {
            onDispose {
                state.ground?.destroy()
                state.ground = null
                requestRender()
            }
        }
    }
    return state
}
