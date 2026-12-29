package io.github.sceneview

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import com.google.android.filament.Engine
import dev.romainguy.kotlin.math.dot
import io.github.sceneview.environment.Environment
import io.github.sceneview.gesture.CameraGestureDetector
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.Transform
import io.github.sceneview.model.AnimationEnvelope
import io.github.sceneview.node.CameraNode
import io.github.sceneview.node.Node
import io.github.sceneview.node.TextNode
import io.github.sceneview.node.ViewNode
import kotlinx.coroutines.launch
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
 * - the view is see-through, so the color, gradient or card behind it shows.
 * - a soft shadow follows each object from its first visible frame. On a dark screen, a pool of
 *   light around the shadow helps dark models stand out. A [io.github.sceneview.node.ViewNode]
 *   casts no shadow.
 * - the camera stands three-quarters above the content and frames all of it with air around,
 *   closer in a thumbnail than on a full screen. Orbit, pan and pinch start from there. Once the
 *   person has moved the camera it is theirs: a new size of the view or one more node does not
 *   frame the scene again. [SceneCameraState.recenter] returns to the three-quarter view using
 *   the current content and viewport. Entirely new content frames itself. An activity that is created
 *   again (a rotation without `configChanges`) starts from the framed view, as any scene does.
 *
 * The shadow starts as an ellipse that weakens with distance from the shared floor. A raised
 * marker casts only a faint shadow. Once a rigid object's shape has held for 250 ms and its
 * textures are ready, the stage captures its silhouette from below. Over the next 220 ms, the
 * ellipse blends into the silhouette. Contact appears under each chair leg and the spot in the
 * center of a ring fades away. Dragging, turning about the vertical and uniform scaling carry
 * the silhouette along. Lifting the object weakens its shadow immediately. A theme change in
 * the same scene reuses the captured heights.
 *
 * While the shape changes or the object leans, or if capture fails, a soft ellipse follows the
 * object's box and fades with height. A model playing an animation or one with a skeleton also
 * gets the ellipse, at the rest pose for a skinned character. A [io.github.sceneview.node.SplatNode]
 * given `scaleToUnits` or `centerOrigin` keeps the ellipse; one left as its file has it is not
 * framed and casts none. Up to six objects each have their own shadow; more share one. To follow
 * the content, the shadow reads the boxes of all of it on every frame of a moving scene: something
 * to know for a model of several hundred meshes.
 *
 * [None], the default of `SceneView`, is the opaque black view with the camera where it is put.
 *
 * What you pass to `SceneView` replaces its own part of the stage and leaves the others:
 * - **a light** (`mainLightNode`, `fillLightNode`, `null` included) replaces that light;
 * - **a camera you placed**, or a `cameraManipulator`, replaces the framing. The stage frames
 *   a perspective camera left where `rememberCameraNode(engine)` puts it. Set `focalLength`
 *   to choose the lens (37 mm by default). An explicit projection keeps its own clipping planes.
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
     * The first shadow, also kept under an animated, skinned or changing object. A smooth studio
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

/** Only crossing a size threshold changes the margins or the room for a horizontal turn. */
internal enum class StageSize(val boxFill: Float, val shapePadding: Float, val orbitSlack: Float) {
    Thumbnail(0.78f, 1f / 0.92f - 1f, 0f),
    Card(0.72f, DEFAULT_FRAMING_PADDING, 0.7f),
    Large(0.72f, DEFAULT_FRAMING_PADDING, 0.85f);

    companion object {
        fun forSide(dp: Float) = when {
            dp < 160f -> Thumbnail
            dp < 360f -> Card
            else -> Large
        }
    }
}

internal data class StageFraming(val size: StageSize, val fixedCamera: Boolean)

/** Fit the opening angle and keep the stage's share of the distance needed for a turn. */
internal fun fitStage(
    bounds: Aabb,
    points: List<Position>?,
    verticalFovDegrees: Double,
    aspect: Double,
    padding: Float,
    stage: StageFraming,
    fitMode: FitMode,
    envelope: AnimationEnvelope?,
): CameraFit? {
    val (size, fixedCamera) = stage
    val direction = stageViewDirection(StageLook.cameraAzimuthDegrees, StageLook.cameraElevationDegrees)
    val margin = when {
        padding != DEFAULT_FRAMING_PADDING -> max(0f, padding)
        points == null -> 1f / size.boxFill - 1f
        else -> size.shapePadding
    }
    val fill = 1f / (1f + margin)
    val tight = if (points != null) {
        fitCameraToPoints(bounds, points, direction, verticalFovDegrees, aspect, fill, fill)
    } else {
        fitCameraToBounds(bounds, direction, verticalFovDegrees, aspect, fill, fill, fitMode, envelope)
    } ?: return null
    var target = if (points != null) tight.target
        else tight.target + Position(y = bounds.extents.y * StageLook.targetLift)
    val slack = size.orbitSlack
    if (slack == 0f && !fixedCamera) return CameraFit(target - direction * tight.distance, target)

    val sweep = framingSweep(
        points ?: bounds.framingProbes(FitMode.Corners), bounds.center, verticalFovDegrees,
        aspect, StageLook.cameraElevationDegrees.toDouble(),
    )
    val turn = sweep.centeredDistance * (1f + StageLook.orbitPadding)
    val opening = max(tight.distance, turn * slack)
    // With gestures disabled the model can still turn, and the viewer cannot zoom out.
    val distance = if (fixedCamera) max(opening, sweep.minimumDistance) else opening
    if (distance >= sweep.minimumDistance) {
        // Keep the opening composition within the space left by the turn. Sliding the
        // target up or down balances unequal top and bottom margins without moving back.
        val c = sqrt(1f - direction.y * direction.y)
        val right = Position(-direction.z, 0f, direction.x) / c
        val up = Position(-direction.y * right.z, c, direction.y * right.x)
        val offset = target - bounds.center
        val room = (distance - sweep.side) / sweep.invX
        val x = dot(offset, right).coerceIn(-room, room)
        val low = (sweep.top - distance) / sweep.invY
        val high = (distance - sweep.bottom) / sweep.invY
        val y = dot(offset, up).coerceIn(low, max(low, high))
        target = bounds.center + right * x + up * y
    }
    val padded = if (fixedCamera) max(opening, sweep.minimumDistance * (1f + StageLook.orbitPadding)) else opening
    return CameraFit(target - direction * padded, target)
}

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
 * Side, in pixels, of a picture of the ground. A thin leg is still a few pixels wide.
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

/** One pixel of the initial ellipse at normalized quad radius [radiusFraction] (`0..1`). */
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

    /**
     * The orbit that starts from the framed pose. It replaces the default manipulator, whose home
     * is where the camera stood before there was anything to frame.
     */
    var manipulator by mutableStateOf<CameraGestureDetector.DefaultCameraManipulator?>(null)
        private set

    var density = 1f
    var ground: StageGround? = null

    /** Clip planes to restore when the stage gives the camera back. */
    private var callerClip: ClipPlanes? = null

    /** Where the camera was left by the stage, or found, while nothing of `SceneView` moves it. */
    private var restingPose: Transform? = null

    /** A camera came since the last [frame], and the content that stays is framed for it. */
    private var attached = false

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
    private var framedNodes: Set<Node>? = null
    private var checkedRoots: List<Node>? = null
    private var checkedEpoch = 0

    /** A hidden mesh stays part of the subject. A new one must contribute bounds to join it. */
    private fun subjectNodes(roots: List<Node>, previous: Set<Node> = emptySet()): Set<Node> {
        val nodes = Collections.newSetFromMap(WeakHashMap<Node, Boolean>())
        fun visit(node: Node) {
            if (node in previous || node.isVisible && node.countedBox() != null) nodes.add(node)
            node.childNodes.forEach(::visit)
        }
        roots.forEach(::visit)
        checkedRoots = roots
        checkedEpoch = FrameDispatchEpoch.current
        return nodes
    }

    /** A nested swap leaves the DSL roots alone. Check descendants only after a tree change. */
    private fun subjectReplaced(roots: List<Node>): Boolean {
        val previous = framedNodes ?: return false
        val epoch = FrameDispatchEpoch.current
        if (checkedEpoch == epoch && checkedRoots == roots) return false
        val next = subjectNodes(roots, previous)
        // Compare consecutive subjects, even when the person owns the camera. A+B to C+B
        // to C+D keeps B, then C. An empty loading gap has no replacement to frame yet: look
        // again on the next frame, a product inserted hidden shows without a tree change.
        if (next.isEmpty()) {
            checkedRoots = null
            return false
        }
        framedNodes = next
        // Compose can move a label from one model to the next. It still needs room in
        // the frame. Only count it as a shared subject if either scene is all text.
        val textOnly = previous.all { it is TextNode } || next.all { it is TextNode }
        return next.none { it in previous && (textOnly || it !is TextNode) }
    }

    /** The cameras that left while [cameraTaken]: they come back as the person left them. */
    private val takenCameras = WeakHashMap<CameraNode, TakenCamera>()
    private class TakenCamera(
        val orbit: CameraGestureDetector.DefaultCameraManipulator,
        val clip: ClipPlanes,
        val framedNodes: Set<Node>?,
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
            cameraNode.setStageClipPlanes(taken.clip.near, taken.clip.far)
        }
        framedNodes = taken.framedNodes
        manipulator = taken.orbit
        cameraTaken = true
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
        cameraNode.setStageClipPlanes(min(cameraNode.near, clip.near), max(cameraNode.far, clip.far))
    }

    /** Gives [cameraNode] back as it was, but for where it stands. */
    fun detach(cameraNode: CameraNode) {
        manipulator?.takeIf { cameraTaken }?.let { orbit ->
            val clip = ClipPlanes(cameraNode.near, cameraNode.far)
            takenCameras[cameraNode] = TakenCamera(orbit, clip, framedNodes)
        }
        giveLensBack(cameraNode)
        clear()
    }

    private fun giveLensBack(cameraNode: CameraNode) {
        val clip = callerClip ?: return
        callerClip = null
        cameraNode.stageFocalLength = null
        cameraNode.setStageClipPlanes(clip.near, clip.far)
    }

    private fun setLens(cameraNode: CameraNode) {
        if (callerClip != null) return
        callerClip = ClipPlanes(cameraNode.near, cameraNode.far)
        cameraNode.stageFocalLength = StageLook.focalLengthMillimeters
    }

    /** With no manipulator, a pose the stage did not write is the app's. */
    private fun isScripted(cameraNode: CameraNode): Boolean {
        val pose = cameraNode.transform
        val resting = restingPose
        restingPose = pose
        if (scripted || resting == null || pose == resting) return scripted
        scripted = true
        cameraNode.isFramedByStage = false
        // Whether the first move comes before or after the framing, the camera is the app's whole.
        giveLensBack(cameraNode)
        return true
    }

    /**
     * Frames the content when it arrives or changes — a pass that costs a few comparisons once the
     * framing has settled. Returns whether the camera was moved.
     *
     * The stage adapts the default margin to the size of the view.
     */
    fun frame(
        fitState: SceneAutoFitState,
        cameraNode: CameraNode,
        contentRoots: List<Node>,
        centerState: SceneAutoCenterState?,
        options: FramingOptions,
        gestureInFlight: Boolean,
        gestureDetector: CameraGestureDetector?,
    ): Boolean {
        // Only a new subject can interrupt centering. An explicit return (including a double
        // tap) or a newly attached camera can also arrive under a resting finger.
        val replaced = subjectReplaced(contentRoots)
        val deferForGesture = gestureInFlight && !recenterPending && !attached
        if (!replaced && (deferForGesture || centerState?.isGliding == true)) return false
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
        if (replaced) {
            // A pivot can survive even a complete replacement. Both passes may still be
            // latched, even if the new model has the same size and a different origin.
            homeEye = null
            cameraTaken = false
            fitState.reset()
            if (centerState != null) {
                centerState.reset()
                centerState.maybeCenter(contentRoots.single())
            }
        }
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
                    cameraNode.setStageClipPlanes(clip.near, clip.far)
                }
                returnClip = null
            }
        }
        if (cameraTaken) return false
        val viewport = cameraNode.viewport ?: return false
        val size = StageSize.forSide(min(viewport.width, viewport.height) / density)
        val framed = fitState.maybeFit(
            cameraNode, contentRoots, options, tracksAutomaticCenter = centerState != null,
            stage = StageFraming(size, fixedCamera = !plan.orbit),
        )
        if (!framed) return false
        val fit = fitState.lastFit ?: return false
        val bounds = fitState.lastFitBounds
        val distance = fit.distance

        // A resize during the return can still change its destination. Another subject is framed at
        // once: a touch would stop the glide on its way there.
        val current = manipulator.takeIf { plan.orbit }
        val glide = !replaced && framedNodes != null && (recenter || current?.isRecentering == true)
        val diagonal = bounds.diagonal
        val near = max(distance * 0.01f, 1e-4f)
        val far = distance * 8f + diagonal * 4f
        if (!replaced) framedNodes = subjectNodes(contentRoots)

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
                cameraNode.setStageClipPlanes(near, far)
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
                // Input can arrive before Compose installs the new orbit in its side effect.
                // End the old grab and use the next move as the new landing point.
                gestureDetector?.handOver(orbit)
                homeEye = orbit.getTransform().position
            } else {
                manipulator = null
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
        ground?.follow(contentRoots)
    }

    fun clear() {
        manipulator = null
        recenterPending = false
        returnClip = null
        cameraTaken = false
        scripted = false
        restingPose = null
        callerClip = null
        touched = false
        homeEye = null
        framedNodes = null
        checkedRoots = null
        ground?.hide()
    }
}

/**
 * Resolves the stage of this `SceneView` call and keeps its ground in step.
 *
 * Install the ground before the first frame, even when the content is already loaded.
 */
@Composable
internal fun rememberStageState(
    stage: SceneStage,
    surfaceType: SurfaceType?,
    isOpaque: Boolean?,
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
    )
    state.plan = plan
    state.density = LocalDensity.current.density

    DisposableEffect(state, cameraNode, plan.framing) {
        if (plan.framing) {
            state.attach(cameraNode, firstPose)
            requestRender()
        }
        onDispose {
            if (plan.framing) {
                state.detach(cameraNode)
                requestRender()
            }
        }
    }

    if (plan.groundShadow) {
        val dark = stage.darkBackground ?: when {
            environment.hasSky -> false
            plan.isOpaque -> true
            else -> isSystemInDarkTheme()
        }
        val scope = rememberCoroutineScope()
        // A new scene owns new quads. Changing the background only changes their shading.
        DisposableEffect(state, engine, materialLoader, modelLoader, nodeManager) {
            val ground = StageGround(
                engine, materialLoader, modelLoader::textureProgress, dark,
                nodeManager::addNode, nodeManager::removeNode, requestRender
            )
            state.ground = ground
            requestRender()
            val job = scope.launch { ground.keepSilhouettes() }
            onDispose {
                job.cancel()
                ground.destroy()
                state.ground = null
                requestRender()
            }
        }
        SideEffect { state.ground?.dark = dark }
    }
    return state
}
