package io.github.sceneview.demo.demos

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.google.android.filament.View
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.FrameRatePolicy
import io.github.sceneview.SceneView
import io.github.sceneview.SurfaceType
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.DockItem
import io.github.sceneview.demo.LoadingScrim
import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.rememberShowcaseModelInstance as rememberModelInstance
import io.github.sceneview.demo.demoSceneFrame
import io.github.sceneview.demo.demos.internal.DemoMath
import io.github.sceneview.demo.driving
import io.github.sceneview.demo.fitOrbitRadius
import io.github.sceneview.demo.isDemoCompactHeight
import io.github.sceneview.demo.recenterDockItem
import io.github.sceneview.demo.rememberCameraRecenter
import io.github.sceneview.demo.rememberContinuousCameraManipulator
import io.github.sceneview.demo.rememberFirstFrameState
import io.github.sceneview.demo.theme.Atelier
import io.github.sceneview.demo.theme.LocalStageChrome
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.ui.overMediaEdge
import io.github.sceneview.environment.rememberHDREnvironment
import io.github.sceneview.gesture.CameraGestureDetector
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.math.Transform
import io.github.sceneview.model.model
import io.github.sceneview.model.restPoseBoundingBox
import io.github.sceneview.node.ModelNode as ModelNodeImpl
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberRenderInvalidator
import io.github.sceneview.rememberView
import io.github.sceneview.sample.LifecyclePausingLaunchedEffect
import io.github.sceneview.sample.ui.LabeledSlider
import io.github.sceneview.toAabb
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Loading completion is a content change even when the selected chip stays the same. */
internal fun animationContentKey(activeModel: Any, modelInstance: Any?): Any = activeModel to modelInstance

/**
 * The camera shots: [HERO] a slow turntable, [REVEAL] a close-up that pulls back to a wide frame,
 * [VERTIGO] a dolly zoom (distance and field of view move in opposite directions), [TRACKING] a
 * straight lateral pass aimed at the subject, [FREE] the user's own gestures.
 */
private enum class CameraMode(@StringRes val labelRes: Int) {
    HERO(R.string.demo_animation_physics_camera_hero),
    REVEAL(R.string.demo_animation_physics_camera_reveal),
    VERTIGO(R.string.demo_animation_physics_camera_vertigo),
    TRACKING(R.string.demo_animation_physics_camera_tracking),
    FREE(R.string.demo_animation_physics_camera_free),
}

/** Authored glTF clips; playback, scrubbing and blending share the same animator. */
private data class AnimationModel(
    @StringRes val nameRes: Int,
    val bundledAssetPath: String,
    val scaleToUnits: Float,
)

private val ANIMATION_MODELS = listOf(
    AnimationModel(R.string.demo_model_phoenix, "models/phoenix_bird.glb", 1f),
    AnimationModel(R.string.demo_model_plant, "models/khronos_diffuse_transmission_plant.glb", 1f),
)

/**
 * Animation demo — the clips of two models, Phoenix and Plant: play, scrub and blend them, set their
 * speed, loop them or play them once, under five camera shots.
 *
 * The id stays `animation-physics`, from when the tray of [RollingBallsDemo] was its second tab:
 * deep links, the home card preview and the render golden resolve through it.
 */
// ShadowGround is currently @ExperimentalSceneViewApi while stage shadow APIs settle.
@OptIn(ExperimentalSceneViewApi::class)
@Composable
fun AnimationPhysicsDemo(onBack: () -> Unit) {
    // Open on Phoenix; every subject is bundled for offline use.
    var selectedModelIndex by remember { mutableIntStateOf(0) }
    var isPlaying by remember { mutableStateOf(true) }
    var speed by remember { mutableFloatStateOf(1f) }
    var loop by remember { mutableStateOf(true) }
    // Animation index inside the *current* model. Reset to the per-model default
    // when the carousel switches.
    var selectedAnim by remember { mutableIntStateOf(0) }
    // Default shot is the slow turntable (#3820): one steady turn, no holds or speed changes, so
    // the eye stays on the animation instead of on the camera.
    var cameraMode by remember { mutableStateOf(CameraMode.HERO) }
    // SceneView's own IBL default. Far below it the model reads as a black silhouette (#1468).
    var iblIntensity by remember { mutableFloatStateOf(10_000f) }

    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    val activeModel = ANIMATION_MODELS[selectedModelIndex]
    val activeFileLocation = activeModel.bundledAssetPath
    // A separate composition owns each load, so switching never animates a destroyed instance.
    val modelInstance = key(activeFileLocation) {
        rememberModelInstance(modelLoader, fileLocation = activeFileLocation)
    }

    // Studio HDR IBL with transparent surface over the Atelier light/dark radial backdrop
    // and a real directional ShadowGround catching the animated wings/foliage cleanly.
    val hdrEnvironment = rememberHDREnvironment(
        environmentLoader,
        "environments/studio_2k.hdr",
        createSkybox = false,
    )
    val fallbackEnvironment = rememberEnvironment(environmentLoader, isOpaque = false)
    val renderInvalidator = rememberRenderInvalidator()
    val view = rememberView(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val recenter = rememberCameraRecenter()
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val compactHeight = isDemoCompactHeight()
    val activeEnvironment = hdrEnvironment ?: fallbackEnvironment

    LaunchedEffect(view) {
        view.setShadowType(View.ShadowType.DPCF)
        renderInvalidator.requestRender()
    }

    LaunchedEffect(activeEnvironment, iblIntensity) {
        activeEnvironment.indirectLight?.intensity = iblIntensity
        // A raw Filament object: the SDK does not see the change, so ask for the frame that shows it.
        renderInvalidator.requestRender()
    }

    // The node in the scene, posed by `onFrame` while playing and by an effect below when paused.
    val modelNodeRef = remember { androidx.compose.runtime.mutableStateOf<ModelNodeImpl?>(null) }

    // Only the node of the instance held right now. A subject switch destroys the old model at
    // once (see `key` above), but the ref is cleared later, when the scene drops the old node:
    // reading or posing that node in between is a native use-after-free (#3801).
    val node = modelNodeRef.value?.takeIf { it.modelInstance === modelInstance }
    val animationNames = remember(node, activeModel) {
        if (node == null) emptyList() else (0 until node.animationCount).map { node.modelInstance.animator.getAnimationName(it) }
    }
    val duration = if (node != null && selectedAnim in animationNames.indices) node.modelInstance.animator.getAnimationDuration(selectedAnim) else 0f
    // In QA mode, freeze on a dramatic mid-flap frame rather than rest pose t = 0.
    var clipTime by remember(node, selectedAnim, DemoSettings.qaMode) {
        mutableFloatStateOf(if (DemoSettings.qaMode && duration > 0f) duration * QA_CLIP_FRACTION else 0f)
    }
    var blendIndex by remember(node, selectedAnim) {
        mutableIntStateOf(animationNames.indices.firstOrNull { it != selectedAnim } ?: selectedAnim)
    }
    var blendWeight by remember(node, selectedAnim) { mutableFloatStateOf(0f) }
    val previousFrame = remember(node, selectedAnim, isPlaying, DemoSettings.qaMode) { longArrayOf(0L) }
    // Each new product starts on its first movement.
    LaunchedEffect(node) {
        node ?: return@LaunchedEffect
        selectedAnim = 0
    }
    // No node yet: the subject is loading, which is not the same as a subject without a clip.
    val clipsLoading = node == null
    val clipName = animationNames.getOrNull(selectedAnim)
        ?: stringResource(
            if (clipsLoading) R.string.demo_animation_physics_clip else R.string.demo_animation_physics_no_clip,
        )

    // Framing (#3820) — measured from the subject, never assumed. The node is grounded
    // (`centerOrigin = (0, -1, 0)`: feet on y = 0, centred on the vertical axis) and scaled so its
    // largest side is `scaleToUnits`, so its world size is the glTF box scaled by that same factor.
    // Every shot below is in multiples of the fit radius and the subject's height.
    val subjectSize = remember(modelInstance, activeModel) {
        val units = activeModel.scaleToUnits
        val fallback = Position(units * 0.6f, units, units * 0.6f)
        val extents = modelInstance?.let { instance ->
            runCatching { instance.model.restPoseBoundingBox.toAabb() }.getOrNull()
                ?.takeUnless { it.isEmpty }?.extents
        } ?: return@remember fallback
        val largest = maxOf(extents.x, extents.y, extents.z)
        if (!(largest > 0f)) fallback
        else Position(extents.x * units / largest, extents.y * units / largest, extents.z * units / largest)
    }
    val configuration = LocalConfiguration.current
    val screenAspect = remember(configuration.screenWidthDp, configuration.screenHeightDp) {
        val width = configuration.screenWidthDp.toFloat()
        val height = configuration.screenHeightDp.toFloat()
        if (width > 0f && height > 0f) width / height else 0.47f
    }
    // Wide winged subjects (Phoenix) frame tight across their wingspan without cylindrical diagonal
    // bloat so they command the portrait viewport; tall upright subjects (Plant) keep a calm margin.
    val isWideSubject = subjectSize.x > subjectSize.y * 1.15f
    val baseRadius = remember(subjectSize, screenAspect, isWideSubject) {
        val tightFit = fitOrbitRadius(
            extentX = subjectSize.x,
            extentY = subjectSize.y,
            extentZ = subjectSize.z,
            aspect = screenAspect,
            elevationDegrees = ANIMATION_ORBIT_ELEVATION_DEGREES,
            fill = 1f,
            azimuthInvariant = false,
        )
        tightFit * if (isWideSubject) ANIMATION_WIDE_DISTANCE_SCALE else ANIMATION_TALL_DISTANCE_SCALE
    }
    // Eye height above the target for the orbit: low enough for a heroic silhouette while still
    // revealing the cast shadow on the floor below.
    val elevationRadians = Math.toRadians(ANIMATION_ORBIT_ELEVATION_DEGREES.toDouble())
    val baseYHeight = baseRadius * kotlin.math.tan(elevationRadians).toFloat()
    val subjectHeight = subjectSize.y
    // Aim slightly lower on wide soaring subjects so the spread wings climb cleanly into the
    // upper-middle frame instead of leaving the top half empty.
    val target = remember(subjectHeight, isWideSubject) {
        Position(0f, subjectHeight * if (isWideSubject) 0.26f else 0.48f, 0f)
    }

    // Vertical field of view of the default lens. VERTIGO animates away from it.
    val defaultFovDegrees = DemoMath.DEFAULT_FOV_DEGREES

    // Animatables that drive the scripted camera. yaw/radius/yHeight are spherical
    // coordinates, eyeOverride lets TRACKING bypass them with an absolute position,
    // and fovAnim is wired straight into cameraNode.setProjection.
    val yawAnim = remember { Animatable(0f) }
    val radiusAnim = remember { Animatable(baseRadius) }
    val yHeightAnim = remember { Animatable(baseYHeight) }
    val fovAnim = remember { Animatable(defaultFovDegrees) }
    // Tracking shot's straight-line eye position — when non-null the manipulator uses
    // it instead of (yaw,radius,yHeight). null means scripted spherical mode is active.
    val trackingEye = remember { androidx.compose.runtime.mutableStateOf<Position?>(null) }

    // The one source of scripted poses, for the life of the screen; `roundTripCamera` below takes over
    // for the user's gestures. Every shot opens with a `snapTo` and a new subject rebuilds the script:
    // this eases from the pose on screen into whatever comes next, where either would be a cut.
    val continuity = rememberContinuousCameraManipulator(pivot = target)
    val subjectShown = rememberUpdatedState(modelInstance != null)

    // A more dramatic S-curve than Material's FastOutSlowInEasing, for the long dolly moves.
    val easeInOutCubic: Easing = remember { CubicBezierEasing(0.65f, 0.0f, 0.35f, 1.0f) }

    // One arm per shot: snap to its start pose, then loop over `animateTo` until another shot is
    // picked and cancels the effect. `LifecyclePausingLaunchedEffect` parks the loop at
    // `awaitResumed()` while the app is in the background and goes on from there.
    // `LifecycleAwareLaunchedEffect` would run the block again from the top on every return, and
    // each arm's `snapTo` would throw the camera back to its start (#936).
    LifecyclePausingLaunchedEffect(cameraMode, DemoSettings.qaMode, activeModel, baseRadius, subjectHeight) { gate ->
        // QA freeze — match the hero-orbit helper so screenshot tests stay stable.
        if (DemoSettings.qaMode) {
            yawAnim.snapTo(ANIMATION_START_YAW_DEGREES)
            radiusAnim.snapTo(baseRadius)
            yHeightAnim.snapTo(baseYHeight)
            fovAnim.snapTo(defaultFovDegrees)
            trackingEye.value = null
            return@LifecyclePausingLaunchedEffect
        }

        // A shot's clock starts when its subject is on screen and frames are being drawn again, not
        // under the loading scrim or during the freeze of the model's first frame.
        var staged = false
        suspend fun awaitStage() {
            gate.awaitResumed()
            if (staged) return
            snapshotFlow { subjectShown.value }.first { it }
            io.github.sceneview.demo.awaitSteadyFrames()
            staged = true
        }

        // Reset overrides on every mode switch so previous mode state doesn't bleed in — as a
        // camera move: the pose eases in from the one on screen, and the lens with it.
        continuity.easeNextCut()
        trackingEye.value = null
        if (cameraMode != CameraMode.VERTIGO) {
            launch { fovAnim.animateTo(defaultFovDegrees, tween(CUT_EASE_MILLIS, easing = FastOutSlowInEasing)) }
        }

        when (cameraMode) {
            CameraMode.HERO -> {
                // Turntable (#3820): the fit radius at a slight look-down, one full turn every
                // ANIMATION_TURN_MILLIS at constant speed, so the eye stays on the subject. The snap
                // back by 360° is the same pose: the loop has no seam.
                radiusAnim.snapTo(baseRadius)
                yHeightAnim.snapTo(baseYHeight)
                yawAnim.snapTo(ANIMATION_START_YAW_DEGREES)
                while (true) {
                    awaitStage()
                    yawAnim.animateTo(
                        ANIMATION_START_YAW_DEGREES + 360f,
                        tween(ANIMATION_TURN_MILLIS, easing = androidx.compose.animation.core.LinearEasing),
                    )
                    yawAnim.snapTo(ANIMATION_START_YAW_DEGREES)
                }
            }

            CameraMode.REVEAL -> {
                // Close-up that pulls back to a wide, slightly high angle, then pushes back in.
                // Distances are multiples of the fit radius and the look-down is a fixed ratio of
                // the distance, so the whole subject and its ground line stay in frame whatever
                // its size. No yaw motion — the dolly IS the shot; 15° keeps it off-axis.
                val close = baseRadius * 0.6f
                val wide = baseRadius * 1.35f
                yawAnim.snapTo(15f)
                radiusAnim.snapTo(close)
                yHeightAnim.snapTo(close * REVEAL_LIFT_RATIO)
                while (true) {
                    awaitStage()
                    val pullBack = tween<Float>(6_000, easing = FastOutSlowInEasing)
                    val sync = launch { radiusAnim.animateTo(wide, pullBack) }
                    yHeightAnim.animateTo(wide * REVEAL_LIFT_RATIO, pullBack)
                    sync.join()
                    // 2 s hold on the wide shot before looping (delay, not animateTo
                    // — the latter returns immediately when target == current).
                    kotlinx.coroutines.delay(2_000)
                    // Back to the close-up as a shot of its own: a 3 s push-in, not a cut.
                    awaitStage()
                    val pushIn = tween<Float>(REVEAL_PUSH_IN_MILLIS, easing = easeInOutCubic)
                    val syncIn = launch { radiusAnim.animateTo(close, pushIn) }
                    yHeightAnim.animateTo(close * REVEAL_LIFT_RATIO, pushIn)
                    syncIn.join()
                }
            }

            CameraMode.VERTIGO -> {
                // Hitchcock dolly-zoom: camera moves AWAY (radius increases) while
                // FOV NARROWS — keeping the subject the same on-screen size while
                // the background appears to compress. Then reverse for the vertigo-out.
                // Radii are fit-radius multiples chosen so r·tan(fov/2) — the subject's screen
                // size — is the same at both ends: 0.7·tan 30° ≈ 1.75·tan 12.5°.
                val near = baseRadius * 0.7f
                val far = baseRadius * 1.75f
                yawAnim.snapTo(20f)
                yHeightAnim.snapTo(0f)
                radiusAnim.snapTo(near)
                // The lens opens to the shot's 60° while the camera eases onto its mark. Every
                // later pass of the loop ends where it starts, so the snaps below are no-ops.
                fovAnim.animateTo(60f, tween(CUT_EASE_MILLIS, easing = FastOutSlowInEasing))
                while (true) {
                    radiusAnim.snapTo(near)
                    fovAnim.snapTo(60f)
                    // Park on the vertigo-start boundary while backgrounded.
                    awaitStage()
                    // In, 10 s: the camera backs off while the lens closes from 60° to 25°.
                    val vIn = tween<Float>(10_000, easing = easeInOutCubic)
                    val syncR = launch { radiusAnim.animateTo(far, vIn) }
                    fovAnim.animateTo(25f, vIn)
                    syncR.join()
                    // Hold at the extreme for 1 s — lets the eye register the warp.
                    kotlinx.coroutines.delay(1_000)
                    // Out, 8 s: the same move backwards.
                    awaitStage()
                    val vOut = tween<Float>(8_000, easing = easeInOutCubic)
                    val syncR2 = launch { radiusAnim.animateTo(near, vOut) }
                    fovAnim.animateTo(60f, vOut)
                    syncR2.join()
                    // Hold close-up for 1 s before looping.
                    kotlinx.coroutines.delay(1_000)
                }
            }

            CameraMode.TRACKING -> {
                // Straight lateral pass along X, aimed at the subject on every frame. Standoff, track
                // length and height scale with the subject. The eye is just above its head, so the
                // shot looks slightly down and keeps the ground in view.
                val zStandoff = baseRadius * 0.9f
                val yLevel = subjectHeight + baseRadius * 0.15f
                val startX = -baseRadius * 1.3f
                val endX = baseRadius * 1.3f
                // Reuse a single Animatable across loop iterations — animateTo will
                // mutate `value` continuously and we publish each step into trackingEye
                // via a child coroutine that observes via snapshotFlow.
                val xAnim = Animatable(startX)
                val publisher = launch {
                    androidx.compose.runtime.snapshotFlow { xAnim.value }.collect { x ->
                        trackingEye.value = Position(x, yLevel, zStandoff)
                    }
                }
                try {
                    // Onto the start of the track: swung round the subject, slowly enough to
                    // read, rather than teleported across it.
                    continuity.easeNextCut(TRACK_ENTRY_MILLIS)
                    xAnim.snapTo(startX)
                    var towards = endX
                    while (true) {
                        // Park on the end of the track while backgrounded.
                        awaitStage()
                        // 8 s lateral sweep, ease-in-out so the pass accelerates
                        // smoothly and decelerates at the end (real dolly track feel).
                        xAnim.animateTo(
                            targetValue = towards,
                            animationSpec = tween(8_000, easing = easeInOutCubic),
                        )
                        // 1 s hold, then the dolly runs back the way it came: no cut, no whip pan.
                        kotlinx.coroutines.delay(1_000)
                        towards = if (towards == endX) startX else endX
                    }
                } finally {
                    publisher.cancel()
                }
            }

            CameraMode.FREE -> {
                // Free hands control to the user-gesture manipulator below; nothing
                // to drive here. The Animatables retain their last values so the
                // initial fallback eye matches where the cinematic motion stopped.
            }
        }
    }

    // Our own camera node, so that VERTIGO can drive its field of view.
    val cameraNode = rememberCameraNode(engine)

    // `setProjection` does nothing until the scene has a view, so this may run before a frame.
    LaunchedEffect(cameraNode) {
        androidx.compose.runtime.snapshotFlow { fovAnim.value }.collect { fov ->
            cameraNode.setProjection(fovInDegrees = fov.toDouble())
        }
    }

    // One manipulator for every scripted shot.
    val scriptedManipulator = remember(activeModel, target) {
        ScriptedCameraManipulator(
            target = target,
            yawProvider = { yawAnim.value },
            radiusProvider = { radiusAnim.value },
            yHeightProvider = { yHeightAnim.value },
            eyeOverrideProvider = { trackingEye.value },
        )
    }
    // `contentShown` keeps its default, true: the stage shows through the loading scrim, so a new
    // subject's camera eases in like any other change. The script itself waits in `awaitStage()`.
    val activeManipulator = continuity.driving(
        source = scriptedManipulator,
    )

    // The fitted starting shot is independent of the current script and the previous model's
    // Animatable values (which may still be easing when this composition measures a new subject).
    val homeYaw = Math.toRadians(ANIMATION_START_YAW_DEGREES.toDouble()).toFloat()
    val freeHomeEye = target + Position(sin(homeYaw) * baseRadius, baseYHeight, cos(homeYaw) * baseRadius)
    val roundTripCamera = io.github.sceneview.demo.ui.viewer.rememberViewerDoubleTap(
        screen = "animation",
        source = activeManipulator,
        homeEye = { freeHomeEye },
        homeTarget = { target },
        key = animationContentKey(activeModel, modelInstance),
        modelPolicy = io.github.sceneview.demo.ui.viewer.ViewerModelPolicy.KeepAngle,
        onInteraction = { cameraMode = CameraMode.FREE },
        onGesture = { cameraMode = CameraMode.FREE },
    )
    val firstFrame = rememberFirstFrameState(engine)
    // "Scene ready" waits for the HDR: the fallback-lit frames are not the demo's picture (#4174).
    firstFrame.holdUntil(landed = hdrEnvironment != null)

    // Continuous frames advance the clock while playing. A paused scrub applies the pose
    // immediately and requests one frame, so it also works with rendering on demand (#3718).
    val playing = isPlaying && !DemoSettings.qaMode
    // A clip picked while the subject plays cross-fades in from the pose on screen (#4624).
    val clipFade = remember(node) { ClipFade() }
    val selectClip: (Int) -> Unit = { index ->
        if (index != selectedAnim) {
            if (playing && selectedAnim in animationNames.indices) clipFade.start(selectedAnim, clipTime)
            selectedAnim = index
        }
    }
    val applyPose: (ModelNodeImpl) -> Unit = { animatedNode ->
        val animator = animatedNode.modelInstance.animator
        animator.applyAnimation(selectedAnim, clipTime)
        when {
            clipFade.active && clipFade.from in animationNames.indices && clipFade.from != selectedAnim ->
                animator.applyCrossFade(clipFade.from, clipFade.fromTime, clipFade.alpha)
            blendWeight > 0f && blendIndex in animationNames.indices && blendIndex != selectedAnim -> {
                animator.applyAnimation(blendIndex, clipTime)
                animator.applyCrossFade(selectedAnim, clipTime, blendWeight)
            }
        }
        animator.updateBoneMatrices()
    }
    // Composed only while paused: a playing clip writes `clipTime` on every frame, and reading it
    // here would recompose the whole screen each time.
    if (!playing) LaunchedEffect(clipTime, selectedAnim, blendIndex, blendWeight, node) {
        val animatedNode = node ?: return@LaunchedEffect
        if (selectedAnim !in animationNames.indices || duration <= 0f) return@LaunchedEffect
        applyPose(animatedNode)
        renderInvalidator.requestRender()
    }

    LaunchedEffect(recenter.generation) {
        if (recenter.generation > 0) {
            cameraMode = CameraMode.HERO
            roundTripCamera.resumeScriptedSource()
            renderInvalidator.requestRender()
        }
    }

    DemoScaffold(
        themedStage = true,
        title = stringResource(R.string.demo_animation_physics_title),
        onBack = onBack,
        firstFrameRendered = firstFrame.rendered,
        sceneReady = firstFrame.sceneReady,
        peekHeader = if (compactHeight) null else clipName,
        dock = listOf(
            DockItem(
                icon = Icons.Rounded.SwapHoriz,
                label = stringResource(R.string.demo_animation_physics_subject),
                onClick = {
                    roundTripCamera.modelChanged(io.github.sceneview.demo.ui.viewer.ViewerModelPolicy.KeepAngle)
                    selectedModelIndex = (selectedModelIndex + 1) % ANIMATION_MODELS.size
                },
            ),
            recenterDockItem(recenter),
        ),
        bottomOverlay = if (compactHeight) null else {
            {
                AnimationTimelinePill(
                    clipTime = if (duration > 0f) clipTime.coerceIn(0f, duration) else 0f,
                    duration = duration,
                    isPlaying = playing,
                    enabled = duration > 0f,
                    onTogglePlay = {
                        if (duration <= 0f) return@AnimationTimelinePill
                        if (!isPlaying && clipTime >= duration) clipTime = 0f
                        isPlaying = !isPlaying
                    },
                    onScrub = {
                        if (duration <= 0f) return@AnimationTimelinePill
                        isPlaying = false
                        clipTime = it
                    },
                )
            }
        },
        controls = {
            // One chip per clip in the GLB. The clips land when the model does, often while the sheet
            // is still opening: these blocks fade in at their final size, because a plain `if` (or an
            // expand/shrink) races the scaffold's `animateContentSize` and draws a slider's thumb away
            // from its track for a frame (#3810).
            AnimatedVisibility(visible = animationNames.isNotEmpty(), enter = fadeIn(), exit = fadeOut()) {
                Column {
                    Text(
                        stringResource(R.string.demo_animation_physics_clip),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Spacer(modifier = Modifier.height(SceneViewTokens.Space.xs))
                    ScrollingRow {
                        animationNames.forEachIndexed { index, name ->
                            FilterChip(
                                selected = selectedAnim == index,
                                onClick = { selectClip(index) },
                                label = { Text(name) }
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(SceneViewTokens.Space.sm))
                }
            }

            AnimatedVisibility(visible = duration > 0f, enter = fadeIn(), exit = fadeOut()) {
                LabeledSlider(
                    label = stringResource(R.string.demo_animation_physics_scrub),
                    value = clipTime.coerceIn(0f, duration),
                    onValueChange = { isPlaying = false; clipTime = it },
                    valueRange = 0f..duration.coerceAtLeast(0.0001f),
                    valueText = stringResource(R.string.demo_animation_physics_time, clipTime, duration),
                )
            }
            AnimatedVisibility(visible = animationNames.size > 1, enter = fadeIn(), exit = fadeOut()) {
                Column {
                    Text(
                        stringResource(R.string.demo_animation_physics_blend_to),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    ScrollingRow {
                        animationNames.forEachIndexed { index, name ->
                            if (index != selectedAnim) FilterChip(
                                selected = blendIndex == index,
                                onClick = { blendIndex = index },
                                label = { Text(name) },
                            )
                        }
                    }
                    LabeledSlider(
                        label = stringResource(
                            R.string.demo_animation_physics_blend,
                            clipName, animationNames.getOrElse(blendIndex) { "" },
                        ),
                        value = blendWeight,
                        onValueChange = { blendWeight = it },
                        valueRange = 0f..1f,
                        valueText = stringResource(R.string.demo_animation_physics_weight, (blendWeight * 100).toInt()),
                    )
                }
            }
            HintText(stringResource(R.string.demo_animation_physics_animation_explainer))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(R.string.demo_animation_physics_playback),
                    style = MaterialTheme.typography.labelLarge,
                )
                IconButton(onClick = {
                    if (!isPlaying && clipTime >= duration) clipTime = 0f
                    isPlaying = !isPlaying
                }) {
                    Icon(
                        if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (isPlaying) {
                            stringResource(R.string.demo_animation_physics_pause)
                        } else {
                            stringResource(R.string.demo_animation_physics_play)
                        },
                    )
                }
            }

            Spacer(modifier = Modifier.height(SceneViewTokens.Space.sm))

            LabeledSlider(
                label = stringResource(R.string.demo_animation_physics_speed),
                value = speed,
                onValueChange = { speed = it },
                valueRange = DemoMath.ANIMATION_SPEED_RANGE,
                valueText = stringResource(R.string.demo_animation_physics_speed_value, speed),
                steps = 10,
            )

            Spacer(modifier = Modifier.height(SceneViewTokens.Space.sm))

            Row(horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm)) {
                FilterChip(
                    selected = loop,
                    onClick = { loop = true },
                    label = { Text(stringResource(R.string.demo_animation_physics_loop)) }
                )
                FilterChip(
                    selected = !loop,
                    onClick = { loop = false },
                    label = { Text(stringResource(R.string.demo_animation_physics_once)) }
                )
            }

            Spacer(modifier = Modifier.height(SceneViewTokens.Space.sm))

            // Each product is available offline, with two motions to compare and blend.
            Text(stringResource(R.string.demo_animation_physics_subject), style = MaterialTheme.typography.labelLarge)
            Spacer(modifier = Modifier.height(SceneViewTokens.Space.xs))
            ScrollingRow {
                ANIMATION_MODELS.forEachIndexed { index, model ->
                    FilterChip(
                        selected = selectedModelIndex == index,
                        onClick = {
                            roundTripCamera.modelChanged(io.github.sceneview.demo.ui.viewer.ViewerModelPolicy.KeepAngle)
                            selectedModelIndex = index
                        },
                        label = { Text(stringResource(model.nameRes)) },
                    )
                }
            }
            Spacer(modifier = Modifier.height(SceneViewTokens.Space.sm))

            Text(stringResource(R.string.demo_animation_physics_camera), style = MaterialTheme.typography.labelLarge)
            Spacer(modifier = Modifier.height(SceneViewTokens.Space.xs))
            ScrollingRow {
                CameraMode.entries.forEach { camMode ->
                    FilterChip(
                        selected = cameraMode == camMode,
                        onClick = {
                            if (camMode != cameraMode && camMode != CameraMode.FREE) roundTripCamera.resumeScriptedSource()
                            cameraMode = camMode
                        },
                        label = { Text(stringResource(camMode.labelRes)) },
                    )
                }
            }
            Spacer(modifier = Modifier.height(SceneViewTokens.Space.sm))

            // IBL intensity of the studio HDR.
            LabeledSlider(
                label = stringResource(R.string.demo_animation_physics_ibl),
                value = iblIntensity,
                onValueChange = { iblIntensity = it },
                valueRange = DemoMath.IBL_INTENSITY_RANGE,
                valueText = stringResource(R.string.demo_animation_physics_lux, iblIntensity.toInt()),
            )
        }
    ) {
        val ground = LocalStageChrome.current.ground
        val studioBackdrop = remember(isDark, ground) {
            Brush.radialGradient(listOf(if (isDark) Atelier.InkSurfaceHigh else Color.White, ground))
        }
        BoxWithConstraints(modifier = Modifier.fillMaxSize().background(studioBackdrop)) {
            SceneView(
                modifier = Modifier.fillMaxSize(),
                contentPadding = demoSceneFrame().contentPadding,
                // The subject stands at the origin and the camera aims at its middle: auto-centring
                // would move it out of that frame (#3820).
                autoCenterContent = false,
                surfaceType = SurfaceType.TextureSurface,
                isOpaque = false,
                onFrame = { nanos ->
                    firstFrame.onFrame(nanos)
                    val animatedNode = node
                    if (animatedNode != null && selectedAnim in animationNames.indices && duration > 0f) {
                        val previous = previousFrame[0]
                        previousFrame[0] = nanos
                        // Advance the clip only while playing. The paused pose is applied by the
                        // `LaunchedEffect` above, not here: `onFrame` runs after the frame it is
                        // named for was already presented.
                        if (playing && previous != 0L) {
                            val step = ((nanos - previous) / 1_000_000_000f).coerceAtMost(0.1f)
                            if (clipFade.active) {
                                val fromDuration = animatedNode.modelInstance.animator.getAnimationDuration(clipFade.from)
                                clipFade.advance(step, step * speed, fromDuration)
                            }
                            val next = clipTime + step * speed
                            clipTime = if (loop) next % duration else next.coerceAtMost(duration)
                            if (!loop && clipTime >= duration) isPlaying = false
                            applyPose(animatedNode)
                        }
                    }
                },
                frameRatePolicy = if (playing) {
                    FrameRatePolicy.Continuous()
                } else {
                    FrameRatePolicy.OnDemand()
                },
                renderInvalidator = renderInvalidator,
                engine = engine,
                view = view,
                modelLoader = modelLoader,
                materialLoader = materialLoader,
                environmentLoader = environmentLoader,
                environment = activeEnvironment,
                cameraNode = cameraNode,
                cameraManipulator = roundTripCamera,
                onTouchEvent = { event, hit ->
                    roundTripCamera.touch(event, hit)
                },
            ) {
                // Transparent directional shadow catcher directly under the animated subject.
                ShadowGround(
                    size = Size(6f, 0f, 6f),
                    position = Position(0f, 0f, 0f),
                    shadowIntensity = if (isDark) SHADOW_INTENSITY_DARK else SHADOW_INTENSITY_LIGHT,
                )
                modelInstance?.let { instance ->
                    ModelNode(
                        modelInstance = instance,
                        scaleToUnits = activeModel.scaleToUnits,
                        // Feet on y = 0, centred on the vertical axis, whatever the asset's pivot.
                        centerOrigin = Position(0f, -1f, 0f),
                        // autoAnimate = false so the ModelNode init doesn't fire-and-forget
                        // embedded animations — the scene frame callback applies the product motion.
                        autoAnimate = false,
                        apply = {
                            isShadowCaster = true
                            modelNodeRef.value = this
                        },
                    )
                    // Clear the ref only while it still holds this instance's node: on a subject
                    // switch the new node's `apply` runs before this `onDispose` (#3801).
                    DisposableEffect(instance) {
                        onDispose {
                            if (modelNodeRef.value?.modelInstance === instance) modelNodeRef.value = null
                        }
                    }
                }
            }
            LoadingScrim(
                loading = modelInstance == null,
                label = stringResource(
                    R.string.demo_animation_physics_loading,
                    stringResource(activeModel.nameRes),
                ),
            )
        }
    }
}

@Composable
private fun AnimationTimelinePill(
    clipTime: Float,
    duration: Float,
    isPlaying: Boolean,
    enabled: Boolean,
    onTogglePlay: () -> Unit,
    onScrub: (Float) -> Unit,
) {
    val chrome = LocalStageChrome.current
    val shape = RoundedCornerShape(SceneViewTokens.Radius.full)
    val scrubLabel = stringResource(R.string.demo_animation_physics_scrub)
    Row(
        modifier = Modifier
            .widthIn(max = TIMELINE_MAX_WIDTH)
            .overMediaEdge(shape, ring = chrome.edgeRing, halo = chrome.edgeHalo)
            .clip(shape)
            .background(chrome.glass)
            .padding(start = SceneViewTokens.Space.xs, end = SceneViewTokens.Space.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs),
    ) {
        IconButton(onClick = onTogglePlay, enabled = enabled) {
            Icon(
                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = stringResource(
                    if (isPlaying) R.string.demo_animation_physics_pause
                    else R.string.demo_animation_physics_play,
                ),
                tint = chrome.onGlass,
            )
        }
        Slider(
            value = clipTime,
            onValueChange = onScrub,
            enabled = enabled,
            valueRange = 0f..duration.coerceAtLeast(1f),
            modifier = Modifier
                .weight(1f)
                .semantics { contentDescription = scrubLabel },
            colors = SliderDefaults.colors(
                thumbColor = chrome.accent,
                activeTrackColor = chrome.accent,
                inactiveTrackColor = chrome.track,
            ),
        )
        Text(
            text = stringResource(R.string.demo_animation_physics_time, clipTime, duration),
            style = MaterialTheme.typography.labelSmall,
            color = chrome.onGlass,
            maxLines = 1,
        )
    }
}

/**
 * Camera manipulator driven by provider lambdas. By default it computes its eye
 * position from spherical coordinates `(yaw, radius, yHeight)` around [target] and
 * looks at the target. The TRACKING shot needs to leave the orbit circle and follow
 * a straight line, so [eyeOverrideProvider] returns a non-null absolute eye when
 * active — when present it bypasses the spherical math entirely.
 *
 * The screen's persistent viewer controller owns gesture hand-off to a native manipulator.
 */
private class ScriptedCameraManipulator(
    private val target: Position,
    private val yawProvider: () -> Float,
    private val radiusProvider: () -> Float,
    private val yHeightProvider: () -> Float,
    private val eyeOverrideProvider: () -> Position? = { null },
) : CameraGestureDetector.CameraManipulator {

    fun currentEye(): Position {
        eyeOverrideProvider()?.let { return it }
        val rad = Math.toRadians(yawProvider().toDouble()).toFloat()
        return Position(
            x = sin(rad) * radiusProvider() + target.x,
            y = target.y + yHeightProvider(),
            z = cos(rad) * radiusProvider() + target.z,
        )
    }

    override fun setViewport(width: Int, height: Int) = Unit

    override fun getTransform(): Transform {
        val mat = dev.romainguy.kotlin.math.lookAt(
            eye = currentEye(),
            target = target,
            up = dev.romainguy.kotlin.math.Float3(0f, 1f, 0f),
        )
        return Transform(mat)
    }

    override fun grabBegin(x: Int, y: Int, strafe: Boolean) = Unit
    @Suppress("EmptyFunctionBlock") // required interface stubs — no-ops are intentional
    override fun grabUpdate(x: Int, y: Int) {}
    @Suppress("EmptyFunctionBlock")
    override fun grabEnd() {}
    override fun scrollBegin(x: Int, y: Int, separation: Float) = Unit
    @Suppress("EmptyFunctionBlock")
    override fun scrollUpdate(x: Int, y: Int, prevSeparation: Float, currSeparation: Float) {}
    @Suppress("EmptyFunctionBlock")
    override fun scrollEnd() {}
    @Suppress("EmptyFunctionBlock")
    override fun update(deltaTime: Float) {}
}

/** Low heroic look-down: shows open wings soaring upward while keeping the ground shadow visible. */
private const val ANIMATION_ORBIT_ELEVATION_DEGREES = 11f

/** Distance multiplier for wide winged subjects so the Phoenix fills ~80 % of portrait width. */
private const val ANIMATION_WIDE_DISTANCE_SCALE = 0.72f

/** Distance multiplier for tall upright subjects (Plant) so foliage clears top and bottom chrome. */
private const val ANIMATION_TALL_DISTANCE_SCALE = 0.96f

/** Dramatic front three-quarter angle showing full wingspan & iridescent plumage. */
private const val ANIMATION_START_YAW_DEGREES = 26f

private const val QA_CLIP_FRACTION = 0.24f
private const val SHADOW_INTENSITY_LIGHT = 0.32f
private const val SHADOW_INTENSITY_DARK = 0.24f
private val TIMELINE_MAX_WIDTH = 340.dp

/**
 * The cross-fade a clip change plays while the subject is moving: the clip being left keeps
 * running for [CLIP_FADE_SECONDS] while the new one takes over on an ease-in-out curve. Main
 * thread only — the chip that starts it and the frame callback that advances it both run there.
 */
private class ClipFade {
    var from = -1
        private set
    var fromTime = 0f
        private set
    private var elapsed = CLIP_FADE_SECONDS

    val active: Boolean get() = from >= 0 && elapsed < CLIP_FADE_SECONDS

    /** Share of the new clip in the pose: 0 when the fade starts, 1 when it is over. */
    val alpha: Float get() {
        val t = (elapsed / CLIP_FADE_SECONDS).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    fun start(clip: Int, time: Float) {
        from = clip
        fromTime = time
        elapsed = 0f
    }

    /** [wall] seconds of fade, [clipStep] seconds of the old clip at the current speed. */
    fun advance(wall: Float, clipStep: Float, fromDuration: Float) {
        elapsed += wall
        fromTime = if (fromDuration > 0f) (fromTime + clipStep) % fromDuration else 0f
    }
}

/** Length of the cross-fade between two clips: long enough to read as a transition, not a lag. */
private const val CLIP_FADE_SECONDS = 0.45f

/** One full turntable revolution — slow enough that the animation, not the camera, leads. */
private const val ANIMATION_TURN_MILLIS = 40_000

/** Eye height over distance for the Reveal shot: a ~19° look-down at both ends of the dolly. */
private const val REVEAL_LIFT_RATIO = 0.35f

/** How long the lens takes to follow the camera into a new shot — the pose's own ease. */
private const val CUT_EASE_MILLIS = 700

/** The swing onto the start of the tracking shot's track: up to most of a half turn. */
private const val TRACK_ENTRY_MILLIS = 1_200L

/** The Reveal shot's way back from the wide frame to its close-up, before the next pull-back. */
private const val REVEAL_PUSH_IN_MILLIS = 3_000
