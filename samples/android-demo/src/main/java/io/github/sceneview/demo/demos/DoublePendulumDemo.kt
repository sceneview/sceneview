package io.github.sceneview.demo.demos

import android.content.Context
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import com.google.android.filament.LightManager
import com.google.android.filament.MaterialInstance
import com.google.android.filament.View
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.SceneView
import io.github.sceneview.SurfaceType
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.DockItem
import io.github.sceneview.demo.LocalDemoSceneCover
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demoSceneFrame
import io.github.sceneview.demo.demos.internal.formatMeasureLength
import io.github.sceneview.demo.fitOrbitRadius
import io.github.sceneview.demo.pendulumSubject
import io.github.sceneview.demo.pendulumSwingExtent
import io.github.sceneview.demo.recenterDockItem
import io.github.sceneview.demo.rememberCameraRecenter
import io.github.sceneview.demo.rememberFirstFrameState
import io.github.sceneview.demo.theme.Atelier
import io.github.sceneview.demo.theme.LocalStageChrome
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.ui.GlassPill
import io.github.sceneview.environment.rememberHDREnvironment
import io.github.sceneview.gesture.CameraGestureDetector
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.material.setColor
import io.github.sceneview.material.setMetallic
import io.github.sceneview.material.setRoughness
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Size
import io.github.sceneview.node.CubeNode as CubeNodeImpl
import io.github.sceneview.node.SphereNode as SphereNodeImpl
import io.github.sceneview.node.TubeNode as TubeNodeImpl
import io.github.sceneview.physics.DoublePendulum
import io.github.sceneview.physics.DoublePendulumLink
import io.github.sceneview.physics.DoublePendulumState
import io.github.sceneview.physics.HALF_PI
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberCollisionSystem
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberRenderInvalidator
import io.github.sceneview.rememberView
import io.github.sceneview.sample.LifecyclePausingLaunchedEffect
import io.github.sceneview.sample.ui.LabeledSlider
import io.github.sceneview.utils.screenToRay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

/**
 * **Orbital Pendulum** — a chaotic two-link pendulum: two slender arms tipped with weighted bobs,
 * swinging from a hinge on a brushed metallic stand, staged on a transparent
 * `SurfaceType.TextureSurface` (`isOpaque = false`) over the light/dark Atelier studio gradient
 * with a live DPCF `ShadowGround` shadow catcher.
 *
 * The physics is the [DoublePendulum] simulation shared by every platform in `sceneview-core`. Each
 * arm is a thin [CubeNodeImpl] of unit height and each point mass a [SphereNodeImpl] at its link's
 * tip. A [withFrameNanos] loop advances [DoublePendulum] in fixed `1 / 90 s` sub-steps via
 * [advancePendulumWithTrail] so the tip's [TubeNodeImpl] trail stays a smooth curve even on modest
 * phones or low-FPS captures, while the arms and bobs only update transforms — no mesh is rebuilt
 * except the trail's.
 *
 * The camera is fitted to everything the tip can reach, not to a fixed crop, so the whole swing
 * stays in view at every arm length: see [pendulumHomeShot].
 */
// ShadowGround is currently @ExperimentalSceneViewApi while stage shadow APIs settle.
@OptIn(ExperimentalSceneViewApi::class)
@Composable
fun DoublePendulumDemo(onBack: () -> Unit) {
    // --- Tunable simulation parameters (exposed as sliders) ---
    // Distinct, asymmetric default proportions: a long lead arm and a shorter,
    // heavier trailing arm — an original ratio, not a mirrored pair.
    var length1 by remember { mutableFloatStateOf(PENDULUM_DEFAULT_LENGTH_1) }
    var length2 by remember { mutableFloatStateOf(PENDULUM_DEFAULT_LENGTH_2) }
    var gravity by remember { mutableFloatStateOf(PENDULUM_DEFAULT_GRAVITY) }

    // Generation key — bumping it re-seeds the simulation (Restart button).
    var generation by remember { mutableStateOf(0) }

    // Leave a fading trace of the tip's path: the chaos is the path, not the instant.
    var showTrail by remember { mutableStateOf(true) }

    // One short opening hint for this session that disappears on the first touch, drawn over the
    // scene (never inside a band that resizes it) and hidden when TalkBack touch exploration is on.
    var grabHintDismissed by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val touchSlopPx = remember(context) {
        ViewConfiguration.get(context).scaledTouchSlop.toFloat().coerceAtLeast(1f)
    }
    val accessibilityManager = remember(context) {
        context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
    }
    var touchExplorationEnabled by remember(accessibilityManager) {
        mutableStateOf(accessibilityManager?.isTouchExplorationEnabled == true)
    }
    DisposableEffect(accessibilityManager) {
        val manager = accessibilityManager ?: return@DisposableEffect onDispose {}
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { enabled ->
            touchExplorationEnabled = enabled
        }
        manager.addTouchExplorationStateChangeListener(listener)
        onDispose { manager.removeTouchExplorationStateChangeListener(listener) }
    }

    // The scene nodes are built in this pose, before the first frame: built at the world origin and
    // moved by the loop, the tip bob showed as a stray ball on launch (#4650).
    val releaseState = remember(length1, length2, gravity, generation) {
        pendulumReleaseState(length1, length2, gravity)
    }
    val releaseLeadArm = remember(releaseState) { armTransform(releaseState.pivot, releaseState.joint) }
    val releaseTrailArm = remember(releaseState) { armTransform(releaseState.joint, releaseState.tip) }

    val engine = rememberEngine()
    val view = rememberView(engine)
    val collisionSystem = rememberCollisionSystem(view)
    val materialLoader = rememberMaterialLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    val renderInvalidator = rememberRenderInvalidator()
    val recenter = rememberCameraRecenter()
    val qaMode = DemoSettings.qaMode

    // Mutable simulation bridge shared between the physics loop and direct bob-drag gestures
    // without triggering 90 Hz Compose recompositions.
    val sim = remember { PendulumInteractionState(releaseState) }

    // Warm studio HDR IBL over the light/dark Atelier radial backdrop with soft DPCF ShadowGround.
    val hdrEnvironment = rememberHDREnvironment(
        environmentLoader,
        "environments/studio_warm_2k.hdr",
        createSkybox = false,
    )
    val fallbackEnvironment = rememberEnvironment(environmentLoader, isOpaque = false)
    val activeEnvironment = hdrEnvironment ?: fallbackEnvironment
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f

    LaunchedEffect(view) {
        view.setShadowType(View.ShadowType.DPCF)
        renderInvalidator.requestRender()
    }

    val cameraNode = rememberCameraNode(engine)
    val firstFrame = rememberFirstFrameState(engine)
    // "Scene ready" waits for the HDR: the fallback-lit frames are not the demo's picture (#4174).
    firstFrame.holdUntil(landed = hdrEnvironment != null)

    // The swing holds the release pose until the scene is ready — the cover gone and the studio
    // light applied — then a short beat, so that the pose is seen. Only the cold open waits: a
    // Restart or a slider change later lets go at once.
    var letGo by remember { mutableStateOf(false) }
    LaunchedEffect(firstFrame) {
        snapshotFlow { firstFrame.sceneReady.value }.first { it }
        delay(PENDULUM_RELEASE_BEAT_MS)
        letGo = true
    }

    DemoScaffold(
        title = stringResource(R.string.demo_double_pendulum_title),
        onBack = onBack,
        firstFrameRendered = firstFrame.rendered,
        sceneReady = firstFrame.sceneReady,
        themedStage = true,
        // Restart and Trail live cleanly in the dock so the pendulum sculpture claims the full
        // stage without stacking another pill row above the Rolling Balls mode switcher.
        dock = listOf(
            DockItem(
                icon = Icons.Filled.Refresh,
                label = stringResource(R.string.demo_double_pendulum_release),
                onClick = {
                    grabHintDismissed = true
                    generation++
                },
            ),
            DockItem(
                icon = Icons.Rounded.Gesture,
                label = stringResource(R.string.demo_double_pendulum_trail_dock),
                selected = showTrail,
                onClick = { showTrail = !showTrail },
            ),
            recenterDockItem(recenter),
        ),
        controls = {
            LabeledSlider(
                label = stringResource(R.string.demo_double_pendulum_lead_arm),
                value = length1,
                onValueChange = { length1 = it },
                valueRange = PENDULUM_LENGTH_1_RANGE,
                valueText = formatMeasureLength(length1, LocalLocale.current.platformLocale),
            )

            LabeledSlider(
                label = stringResource(R.string.demo_double_pendulum_trailing_arm),
                value = length2,
                onValueChange = { length2 = it },
                valueRange = PENDULUM_LENGTH_2_RANGE,
                valueText = formatMeasureLength(length2, LocalLocale.current.platformLocale),
            )

            LabeledSlider(
                label = stringResource(R.string.demo_double_pendulum_gravity),
                value = gravity,
                onValueChange = { gravity = it },
                valueRange = PENDULUM_GRAVITY_RANGE,
                valueText = "${"%.1f".format(LocalLocale.current.platformLocale, gravity)} m/s²",
            )

            // Toggleable on the whole row so the label is part of the target — the same
            // contract every other demo switch uses.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(value = showTrail, onValueChange = { showTrail = it }),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.demo_double_pendulum_trail),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    HintText(stringResource(R.string.demo_double_pendulum_trail_hint))
                }
                Switch(checked = showTrail, onCheckedChange = null)
            }

            Spacer(modifier = Modifier.height(SceneViewTokens.Space.sm))
            HintText(stringResource(R.string.demo_double_pendulum_explainer))
        },
    ) {
        val ground = LocalStageChrome.current.ground
        val studioBackdrop = remember(isDark, ground) {
            Brush.radialGradient(listOf(if (isDark) Atelier.InkSurfaceHigh else Color.White, ground))
        }
        BoxWithConstraints(modifier = Modifier.fillMaxSize().background(studioBackdrop)) {
            val cover = LocalDemoSceneCover.current
            // The scene may run under the glass (a phone held sideways has no room to
            // inset it, #4310): what covers it goes to the SDK as `contentPadding`, so
            // the hinge is centred in the free area and the swing is drawn there, not
            // behind the dock or the settings sheet (#4326).
            val frame = demoSceneFrame()
            // Fitted for the free area at rest. The sheet then only narrows the band the
            // lens projects into — the same picture, smaller, follows it up — so opening
            // Settings neither rebuilds the orbit nor resets the angle the user set.
            // Rebuilt when an arm length or the resting area changes, so a slider drag
            // reframes live instead of leaving the swing cropped.
            val shot = remember(length1, length2, frame.restingAspect, frame.compactHeight) {
                pendulumHomeShot(length1, length2, frame.restingAspect, strip = frame.compactHeight)
            }
            // And on Recenter, which `SceneView` glides back from the user's orbit.
            val cameraManipulator = remember(shot, recenter.generation) {
                CameraGestureDetector.DefaultCameraManipulator(
                    eyePosition = shot.eye,
                    targetPosition = shot.target,
                )
            }
            var leadArmRef by remember { mutableStateOf<CubeNodeImpl?>(null) }
            var trailArmRef by remember { mutableStateOf<CubeNodeImpl?>(null) }
            var jointBobRef by remember { mutableStateOf<SphereNodeImpl?>(null) }
            var tipBobRef by remember { mutableStateOf<SphereNodeImpl?>(null) }
            var trailRef by remember { mutableStateOf<TubeNodeImpl?>(null) }

            fun applyScenePose(state: DoublePendulumState) {
                leadArmRef?.let { applyArmTransform(it, state.pivot, state.joint) }
                trailArmRef?.let { applyArmTransform(it, state.joint, state.tip) }
                jointBobRef?.position = state.joint
                tipBobRef?.position = state.tip
                trailRef?.updateGeometry(points = sim.trailPoints.toList())
                renderInvalidator.requestRender()
            }

            // Keyed on BOTH `releaseState` AND `generation`: Restart creates an equal
            // `DoublePendulumState`, so keying only on `releaseState` skipped `sim.reset` outside
            // QA mode. Calling `applyScenePose` here also snaps the scene back on the same frame.
            LaunchedEffect(releaseState, generation) {
                if (sim.syncRelease(generation, releaseState)) {
                    applyScenePose(sim.state)
                }
            }

            SceneView(
                modifier = Modifier.fillMaxSize(),
                contentPadding = frame.contentPadding,
                onFrame = firstFrame.onFrame,
                engine = engine,
                view = view,
                collisionSystem = collisionSystem,
                materialLoader = materialLoader,
                environmentLoader = environmentLoader,
                environment = activeEnvironment,
                renderInvalidator = renderInvalidator,
                cameraNode = cameraNode,
                surfaceType = SurfaceType.TextureSurface,
                isOpaque = false,
                // The rig is authored around the hinge; re-centring on the moving
                // arms' bounds is what pushed the pendulum off-centre at open.
                autoCenterContent = false,
                cameraManipulator = cameraManipulator,
                onTouchEvent = { event, _ ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            grabHintDismissed = true
                            val ray = view.screenToRay(event.x, event.y)
                            val planeHit = ray?.let { rayToSwingPlane(it.origin, it.direction) }
                            val hitNodes = collisionSystem.hitTest(event)
                            val hitTip = hitNodes.any { it.node === tipBobRef }
                            val hitJoint = hitNodes.any { it.node === jointBobRef }
                            val candidate = if (planeHit != null) {
                                pickPendulumBob(planeHit, sim.state, hitJointNode = hitJoint, hitTipNode = hitTip)
                            } else {
                                null
                            }
                            if (candidate != null) {
                                // Defer committing the grab past touch slop so a quick tap near a
                                // bob never interrupts the swing or drains its momentum.
                                sim.beginTouchCandidate(candidate, event.x, event.y)
                                true
                            } else {
                                sim.clearPendingGrab()
                                false
                            }
                        }

                        MotionEvent.ACTION_MOVE -> {
                            if (event.pointerCount > 1) {
                                // Second finger landed: let go cleanly and hand off to camera pinch.
                                sim.release(event.eventTime, zeroVelocity = true)
                                return@SceneView false
                            }
                            val grabbed = sim.grabbed ?: run {
                                val pending = sim.pendingGrab ?: return@SceneView false
                                if (!sim.exceedsTouchSlop(event.x, event.y, touchSlopPx)) {
                                    return@SceneView true
                                }
                                val ray = view.screenToRay(event.x, event.y)
                                val planeHit = ray?.let { rayToSwingPlane(it.origin, it.direction) }
                                    ?: return@SceneView true
                                sim.commitPendingGrab(pending, planeHit, event.eventTime)
                                applyScenePose(sim.state)
                                return@SceneView true
                            }
                            val ray = view.screenToRay(event.x, event.y)
                            val planeHit = ray?.let { rayToSwingPlane(it.origin, it.direction) }
                            if (planeHit != null) {
                                sim.dragTo(planeHit, grabbed, event.eventTime)
                                applyScenePose(sim.state)
                            }
                            true
                        }

                        MotionEvent.ACTION_POINTER_DOWN -> {
                            if (sim.grabbed != null || sim.pendingGrab != null) {
                                sim.release(event.eventTime, zeroVelocity = true)
                            }
                            false
                        }

                        MotionEvent.ACTION_UP -> {
                            if (sim.grabbed != null) {
                                sim.release(event.eventTime, zeroVelocity = false)
                                true
                            } else if (sim.pendingGrab != null) {
                                // Quick tap without drag: leave the running swing untouched.
                                sim.clearPendingGrab()
                                false
                            } else {
                                false
                            }
                        }

                        MotionEvent.ACTION_CANCEL -> {
                            if (sim.grabbed != null || sim.pendingGrab != null) {
                                sim.release(event.eventTime, zeroVelocity = true)
                            }
                            false
                        }

                        else -> false
                    }
                },
            ) {
                // Off-axis key light — warm-leaning, rakes across the bobs so the
                // glossy spheres catch a moving highlight as they swing. It also
                // casts the swing's shadow onto the floor: the one cue that ties
                // the arms, high in the air, to the ground under them.
                LightNode(
                    type = LightManager.Type.DIRECTIONAL,
                    direction = Direction(-0.35f, -0.85f, -0.4f),
                    apply = {
                        intensity(9_500f)
                        castShadows(true)
                    },
                )
                // Cool rim light from behind-right separates the arms from the
                // stage sky and adds depth to the staging.
                LightNode(
                    type = LightManager.Type.DIRECTIONAL,
                    direction = Direction(0.6f, 0.25f, 0.5f),
                    apply = { intensity(3_200f) },
                )

                // --- Theme-calibrated kinetic sculpture palette -------------
                // Light mode uses rich brand cobalt & violet; dark mode raises albedo and softens
                // metalness so the slender arms and bobs gleam clearly against dark Atelier slate.
                // Materials stay allocated across theme changes and update uniforms in place so
                // Filament never sees a material destroyed while a node still references it.
                val armMetallic = if (isDark) 0.32f else 0.55f
                val armRoughness = if (isDark) 0.28f else 0.35f
                val bobMetallic = if (isDark) 0.42f else 0.70f
                val bobRoughness = if (isDark) 0.16f else 0.18f
                val leadArmMaterial = rememberDynamicColorMaterial(
                    materialLoader,
                    if (isDark) LEAD_ARM_DARK else LEAD_ARM_LIGHT,
                    metallic = armMetallic,
                    roughness = armRoughness,
                    onUpdated = renderInvalidator::requestRender,
                )
                val leadBobMaterial = rememberDynamicColorMaterial(
                    materialLoader,
                    if (isDark) LEAD_BOB_DARK else LEAD_BOB_LIGHT,
                    metallic = bobMetallic,
                    roughness = bobRoughness,
                    onUpdated = renderInvalidator::requestRender,
                )
                val trailArmMaterial = rememberDynamicColorMaterial(
                    materialLoader,
                    if (isDark) TRAIL_ARM_DARK else TRAIL_ARM_LIGHT,
                    metallic = armMetallic,
                    roughness = armRoughness,
                    onUpdated = renderInvalidator::requestRender,
                )
                val trailBobMaterial = rememberDynamicColorMaterial(
                    materialLoader,
                    if (isDark) TRAIL_BOB_DARK else TRAIL_BOB_LIGHT,
                    metallic = bobMetallic,
                    roughness = bobRoughness,
                    onUpdated = renderInvalidator::requestRender,
                )
                val trailLineMaterial = rememberDynamicColorMaterial(
                    materialLoader,
                    if (isDark) TRAIL_LINE_DARK else TRAIL_LINE_LIGHT,
                    metallic = if (isDark) 0.25f else 0.45f,
                    roughness = 0.22f,
                    onUpdated = renderInvalidator::requestRender,
                )
                val hingeMaterial = rememberDynamicColorMaterial(
                    materialLoader,
                    if (isDark) HINGE_DARK else HINGE_LIGHT,
                    metallic = if (isDark) 0.65f else 0.90f,
                    roughness = if (isDark) 0.25f else 0.30f,
                    onUpdated = renderInvalidator::requestRender,
                )

                // Each arm is a thin unit-tall box; the frame loop below rewrites
                // its transform. Initial Y-size of 1 m means a Y-scale equal to the
                // arm length renders the correct rendered length.
                // (Node refs live above SceneView so onTouchEvent can hit-test and pose them.)

                // --- Transparent studio ShadowGround + sculpted metallic stand ---
                ShadowGround(
                    size = Size(8f, 0f, 8f),
                    position = Position(0f, 0f, 0f),
                    shadowIntensity = if (isDark) SHADOW_INTENSITY_DARK else SHADOW_INTENSITY_LIGHT,
                )
                CylinderNode(
                    radius = STAND_BASE_WIDTH * 0.56f,
                    height = STAND_BASE_HEIGHT,
                    position = Position(y = STAND_BASE_HEIGHT / 2f, z = STAND_POST_Z),
                    materialInstance = hingeMaterial,
                    apply = { isShadowCaster = true },
                )
                CylinderNode(
                    radius = STAND_POST_SIZE * 0.5f,
                    height = PIVOT_HEIGHT,
                    position = Position(y = PIVOT_HEIGHT / 2f, z = STAND_POST_Z),
                    materialInstance = hingeMaterial,
                    apply = { isShadowCaster = true },
                )
                CylinderNode(
                    radius = STAND_AXLE_SIZE * 0.55f,
                    height = -STAND_POST_Z,
                    position = Position(y = PIVOT_HEIGHT, z = STAND_POST_Z / 2f),
                    rotation = Rotation(x = 90f),
                    materialInstance = hingeMaterial,
                    apply = { isShadowCaster = true },
                )

                CubeNode(
                    size = Size(x = 0.032f, y = 1f, z = 0.032f),
                    materialInstance = leadArmMaterial,
                    position = releaseLeadArm.position,
                    rotation = releaseLeadArm.rotation,
                    scale = releaseLeadArm.scale,
                    apply = {
                        isShadowCaster = true
                        leadArmRef = this
                    },
                )
                CubeNode(
                    size = Size(x = 0.046f, y = 1f, z = 0.046f),
                    materialInstance = trailArmMaterial,
                    position = releaseTrailArm.position,
                    rotation = releaseTrailArm.rotation,
                    scale = releaseTrailArm.scale,
                    apply = {
                        isShadowCaster = true
                        trailArmRef = this
                    },
                )
                // Joint bob — the lead link's point mass (also the trailing hinge).
                SphereNode(
                    radius = JOINT_BOB_RADIUS,
                    materialInstance = leadBobMaterial,
                    position = releaseState.joint,
                    apply = {
                        isShadowCaster = true
                        jointBobRef = this
                    },
                )
                // Tip bob — the trailing link's point mass; heavier, so larger.
                SphereNode(
                    radius = TIP_BOB_RADIUS,
                    materialInstance = trailBobMaterial,
                    position = releaseState.tip,
                    apply = {
                        isShadowCaster = true
                        tipBobRef = this
                    },
                )
                // Fixed hinge marker at the pivot — a small brushed sphere.
                SphereNode(
                    radius = 0.05f,
                    materialInstance = hingeMaterial,
                    position = releaseState.pivot,
                    apply = { isShadowCaster = true },
                )
                // The tip's recent path. Seeded from the live tip position (never a stale
                // release pose when re-enabled at rest) and rewritten in place every frame —
                // same point count every time, so the upload reuses its index buffer.
                if (showTrail) {
                    val seed = remember(releaseState, generation) {
                        pendulumTrailSeedForMount(sim.state, sim.trailPoints.toList())
                    }
                    TubeNode(
                        points = seed,
                        radius = TRAIL_RADIUS,
                        radialSegments = TRAIL_RADIAL_SEGMENTS,
                        materialInstance = trailLineMaterial,
                        apply = {
                            isShadowCaster = false
                            isShadowReceiver = false
                            trailRef = this
                        },
                    )
                    // The node is destroyed when the switch turns it off. This clears the
                    // ref in the same composition pass, and the loop re-reads `trailRef`
                    // every frame, so it never writes into a destroyed vertex buffer.
                    DisposableEffect(Unit) { onDispose { trailRef = null } }
                }

                // Per-frame physics loop using LifecyclePausingLaunchedEffect so simulation stops
                // cleanly when the screen is backgrounded (`Lifecycle.State.STARTED`), while
                // running live under Settings. Steps `DoublePendulum` (`PENDULUM_DAMPING = 0.035f`)
                // with energy preservation toward `sim.targetEnergy` (decaying hard-fling excess
                // back to pendulum chaos). In QA mode, advances to a deterministic mid-swing arc
                // and freezes cleanly for reproducible stills.
                LifecyclePausingLaunchedEffect(
                    leadArmRef, trailArmRef, jointBobRef, tipBobRef,
                    generation, length1, length2, gravity, letGo, qaMode,
                ) { gate ->
                    if (!letGo) return@LifecyclePausingLaunchedEffect
                    leadArmRef ?: return@LifecyclePausingLaunchedEffect
                    trailArmRef ?: return@LifecyclePausingLaunchedEffect
                    jointBobRef ?: return@LifecyclePausingLaunchedEffect
                    tipBobRef ?: return@LifecyclePausingLaunchedEffect

                    if (sim.syncRelease(generation, releaseState)) {
                        applyScenePose(sim.state)
                    }

                    if (qaMode) {
                        sim.reset(releaseState)
                        repeat(QA_SWING_SUBSTEPS) {
                            val stepped = advancePendulumWithTrail(
                                initialState = sim.state,
                                dtSeconds = TRAIL_STEP_SECONDS,
                                accumulatorSeconds = 0f,
                                trailPoints = sim.trailPoints,
                                targetEnergy = sim.targetEnergy,
                            )
                            sim.state = stepped.state
                        }
                        applyScenePose(sim.state)
                        return@LifecyclePausingLaunchedEffect
                    }

                    var accumulator = 0f
                    applyScenePose(sim.state)
                    var lastNanos = withFrameNanos { it }
                    while (true) {
                        gate.awaitResumed()
                        // Suspend completely when motionless at bottom equilibrium (zero
                        // Choreographer wakeups or GPU redraws) until touched, slid, or restarted.
                        if (sim.grabbed == null && isPendulumAtRest(sim.state)) {
                            accumulator = 0f
                            val parkedWake = sim.wakeVersion.value
                            sim.wakeVersion.first { it != parkedWake }
                            lastNanos = withFrameNanos { it }
                            continue
                        }
                        val now = withFrameNanos { it }
                        val dt = ((now - lastNanos) / 1_000_000_000.0).toFloat()
                        lastNanos = now

                        if (sim.grabbed != null) {
                            accumulator = 0f
                            continue
                        }

                        val maxSustained = pendulumMaxSustainedEnergy(sim.state)
                        sim.targetEnergy = decayExcessEnergy(
                            targetEnergy = sim.targetEnergy,
                            maxSustainedEnergy = maxSustained,
                            dtSeconds = dt.coerceIn(0f, TRAIL_MAX_FRAME_DT),
                        )

                        val stepResult = advancePendulumWithTrail(
                            initialState = sim.state,
                            dtSeconds = dt,
                            accumulatorSeconds = accumulator,
                            trailPoints = sim.trailPoints,
                            targetEnergy = sim.targetEnergy,
                        )
                        sim.state = stepResult.state
                        accumulator = stepResult.accumulatorSeconds
                        if (stepResult.stepsExecuted > 0) {
                            applyScenePose(sim.state)
                        }
                    }
                }
            }
            // Opening hint drawn over the scene (never in a band that resizes it), dismissed on
            // the first touch and hidden under TalkBack (where dragging a moving bob is not
            // available and Restart in the dock is the accessible action).
            AnimatedVisibility(
                visible = !grabHintDismissed && !frame.compactHeight && !touchExplorationEnabled,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = SceneViewTokens.Space.md)
                    .padding(bottom = cover.calculateBottomPadding() + SceneViewTokens.Space.sm),
                enter = fadeIn(SceneViewTokens.Motion.fade()),
                exit = fadeOut(SceneViewTokens.Motion.fade()),
            ) {
                GlassPill {
                    Text(
                        text = stringResource(R.string.demo_double_pendulum_grab_hint),
                        style = MaterialTheme.typography.labelMedium,
                        color = LocalStageChrome.current.onGlass,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

/**
 * Allocates one PBR color [MaterialInstance] per [materialLoader] and updates its uniforms in
 * place when theme colors or surface parameters change, avoiding destroying a material while a
 * scene node still references it.
 */
@Composable
private fun rememberDynamicColorMaterial(
    materialLoader: MaterialLoader,
    color: Color,
    metallic: Float,
    roughness: Float,
    onUpdated: () -> Unit,
): MaterialInstance {
    val instance = remember(materialLoader) {
        materialLoader.createColorInstance(color, metallic, roughness)
    }
    DisposableEffect(instance, color, metallic, roughness) {
        instance.setColor(color)
        instance.setMetallic(metallic)
        instance.setRoughness(roughness)
        onUpdated()
        onDispose { }
    }
    DisposableEffect(instance) {
        onDispose { materialLoader.destroyMaterialInstance(instance) }
    }
    return instance
}

/** Where the home shot stands and what it looks at. */
internal class PendulumHomeShot(val eye: Position, val target: Position)

/**
 * The home shot for arms of [length1] and [length2] in a free area of [freeAspect] (width over
 * height), a slight look-down that keeps the cast floor shadow under the stand in the lower frame.
 *
 * Upright the width limits. The tip's centre can reach anywhere within `length1 + length2` of the
 * hinge and the bob drawn around it a radius further: the camera looks at the hinge from straight
 * in front and backs off until that disc fills the free area, so the hinge sits dead centre of it
 * and no swing leaves it.
 *
 * In a [strip] — a phone held sideways, where the free area is a band above the dock — the height
 * limits, and it is fitted from the floor up to the full reachable disc (`swingExtent / 2`) so a
 * bob lifted or flung straight above the hinge never crops out the top.
 */
internal fun pendulumHomeShot(
    length1: Float,
    length2: Float,
    freeAspect: Float,
    strip: Boolean,
): PendulumHomeShot {
    val swingExtent = pendulumSwingExtent(length1, length2, TIP_BOB_RADIUS)
    val subject = pendulumSubject(PIVOT_HEIGHT, swingExtent, ceiling = swingExtent / 2f, strip = strip)
    val distance = fitOrbitRadius(
        extentX = swingExtent,
        extentY = subject.extentY,
        extentZ = TIP_BOB_RADIUS * 2f,
        aspect = freeAspect,
        elevationDegrees = PENDULUM_ELEVATION_DEGREES,
        fill = if (strip) PENDULUM_STRIP_FRAME_FILL else PENDULUM_FRAME_FILL,
        azimuthInvariant = false,
    )
    val pitch = Math.toRadians(PENDULUM_ELEVATION_DEGREES.toDouble())
    val target = Position(0f, subject.centerY, 0f)
    return PendulumHomeShot(
        eye = Position(
            target.x,
            target.y + distance * kotlin.math.sin(pitch).toFloat(),
            target.z + distance * kotlin.math.cos(pitch).toFloat(),
        ),
        target = target,
    )
}

/**
 * The release: both arms cocked to one side, past the horizontal, at rest. Angles from the
 * downward vertical. The first frame already shows asymmetric motion, giving the opening chaos its
 * energy before any user drag or fling.
 */
internal const val PENDULUM_RELEASE_ANGLE_1 = HALF_PI * 1.15f
internal const val PENDULUM_RELEASE_ANGLE_2 = HALF_PI * 1.7f

/** The point masses: the tip is the heavier one, and is drawn larger. */
internal const val PENDULUM_JOINT_MASS = 1f
internal const val PENDULUM_TIP_MASS = 1.6f

/**
 * Base damping for raw `DoublePendulum.step` (keeps the stand/ceiling envelope bound in
 * `DoublePendulumHomeShotTest` against symplectic drift), while [advancePendulumWithTrail]
 * gently preserves `targetEnergy` in the live loop so the chaos stays alive as long as the user
 * watches and stops cleanly in background via [LifecyclePausingLaunchedEffect].
 */
internal const val PENDULUM_DAMPING = 0.035f

/**
 * Short beat at the release pose once the scene is ready before releasing into chaos.
 */
internal const val PENDULUM_RELEASE_BEAT_MS = 350L

/** Fixed physics sub-steps advanced in QA mode to capture a dramatic curved trail reproducibly. */
private const val QA_SWING_SUBSTEPS = 54

/** What the demo opens with: the two arm lengths in metres, gravity in m/s². */
internal const val PENDULUM_DEFAULT_LENGTH_1 = 0.52f
internal const val PENDULUM_DEFAULT_LENGTH_2 = 0.34f
internal const val PENDULUM_DEFAULT_GRAVITY = 11.2f

/** The exact state both the first rendered frame and the simulation loop start from. */
internal fun pendulumReleaseState(
    length1: Float,
    length2: Float,
    gravity: Float,
) = DoublePendulumState(
    link1 = DoublePendulumLink(
        length = length1,
        mass = PENDULUM_JOINT_MASS,
        angle = PENDULUM_RELEASE_ANGLE_1,
    ),
    link2 = DoublePendulumLink(
        length = length2,
        mass = PENDULUM_TIP_MASS,
        angle = PENDULUM_RELEASE_ANGLE_2,
    ),
    pivot = Position(0f, PIVOT_HEIGHT, 0f),
    gravity = gravity,
    damping = PENDULUM_DAMPING,
)

/** What the Settings sliders can set them to. */
internal val PENDULUM_LENGTH_1_RANGE = 0.3f..0.65f
internal val PENDULUM_LENGTH_2_RANGE = 0.2f..0.5f
internal val PENDULUM_GRAVITY_RANGE = 1.6f..20f

/** Radius of the joint bob, the lead arm's point mass. */
internal const val JOINT_BOB_RADIUS = 0.062f

/** Radius of the tip bob, included in the full swing envelope. */
internal const val TIP_BOB_RADIUS = 0.085f

/** Share of the free area the swing envelope's bounding square fills. */
private const val PENDULUM_FRAME_FILL = 0.96f

/**
 * The same in a strip, where the fit runs down to the stand's foot: a square has spare corners
 * around the disc inside it, the foot and the shadow it casts forward have none.
 */
internal const val PENDULUM_STRIP_FRAME_FILL = 0.88f

/** Look-down of the home shot: enough to keep the cast floor shadow under the stand in frame. */
internal const val PENDULUM_ELEVATION_DEGREES = 10f

/**
 * Height of the hinge above the floor. The longest reachable hang (0.65 + 0.5 m arms, plus the
 * tip bob) still clears the stand's base plate.
 */
internal const val PIVOT_HEIGHT = 1.4f

/** The stand, behind the swing plane (the bobs reach 8.5 cm either side of it). */
internal const val STAND_POST_Z = -0.18f
internal const val STAND_POST_SIZE = 0.05f
internal const val STAND_AXLE_SIZE = 0.03f
internal const val STAND_BASE_WIDTH = 0.42f
internal const val STAND_BASE_DEPTH = 0.3f
internal const val STAND_BASE_HEIGHT = 0.03f

/** Which pendulum mass the user is currently holding with their finger. */
internal enum class GrabbedBob { Joint, Tip }

private data class DragSample(val timeMillis: Long, val angle1: Float, val angle2: Float)

internal class PendulumInteractionState(initial: DoublePendulumState) {
    var state: DoublePendulumState = initial
    var targetEnergy: Float = initial.totalEnergy
    var grabbed: GrabbedBob? = null
        private set
    var pendingGrab: GrabbedBob? = null
        private set
    val wakeVersion: MutableStateFlow<Int> = MutableStateFlow(0)
    val trailPoints: ArrayDeque<Position> = ArrayDeque(trailSeed(initial.tip))

    private var lastSyncedGeneration: Int = 0
    private var lastSyncedReleaseState: DoublePendulumState = initial
    private var downX: Float = 0f
    private var downY: Float = 0f
    private var lastMoveTimeMillis: Long = 0L
    private val dragHistory: ArrayDeque<DragSample> = ArrayDeque(DRAG_HISTORY_CAPACITY)

    fun reset(newState: DoublePendulumState) {
        state = newState
        targetEnergy = newState.totalEnergy
        grabbed = null
        pendingGrab = null
        dragHistory.clear()
        lastMoveTimeMillis = 0L
        seedTrail(newState.tip)
        wakeVersion.value += 1
    }

    /**
     * Resets the live simulation whenever either [generation] (Restart button) or [newState]
     * (slider change) has advanced since the last sync. Returns `true` if a reset occurred.
     */
    fun syncRelease(generation: Int, newState: DoublePendulumState): Boolean {
        if (generation == lastSyncedGeneration && newState == lastSyncedReleaseState) return false
        lastSyncedGeneration = generation
        lastSyncedReleaseState = newState
        reset(newState)
        return true
    }

    fun beginTouchCandidate(candidate: GrabbedBob, x: Float, y: Float) {
        pendingGrab = candidate
        downX = x
        downY = y
    }

    fun clearPendingGrab() {
        pendingGrab = null
    }

    fun exceedsTouchSlop(x: Float, y: Float, touchSlopPx: Float): Boolean =
        hypot2d(x - downX, y - downY) >= touchSlopPx

    fun commitPendingGrab(candidate: GrabbedBob, planeHit: Position, eventTimeMillis: Long) {
        pendingGrab = null
        grabbed = candidate
        dragHistory.clear()
        state = solvePendulumDrag(state, planeHit, candidate, dtSeconds = 0f)
        recordDragSample(eventTimeMillis, state)
        seedTrail(state.tip)
    }

    fun dragTo(planeHit: Position, candidate: GrabbedBob, eventTimeMillis: Long) {
        val dtSec = ((eventTimeMillis - lastMoveTimeMillis).coerceAtLeast(1L)) / 1000f
        state = solvePendulumDrag(state, planeHit, candidate, dtSeconds = dtSec)
        recordDragSample(eventTimeMillis, state)
        pushTrailPoint(state.tip)
    }

    private fun recordDragSample(timeMillis: Long, current: DoublePendulumState) {
        lastMoveTimeMillis = timeMillis
        if (dragHistory.size >= DRAG_HISTORY_CAPACITY) dragHistory.removeFirst()
        dragHistory.addLast(DragSample(timeMillis, current.link1.angle, current.link2.angle))
    }

    fun seedTrail(at: Position) {
        trailPoints.clear()
        trailPoints.addAll(trailSeed(at))
    }

    fun pushTrailPoint(at: Position) {
        if (trailPoints.isNotEmpty()) trailPoints.removeFirst()
        trailPoints.addLast(at)
    }

    fun release(eventTimeMillis: Long, zeroVelocity: Boolean) {
        val wasGrabbed = grabbed != null
        grabbed = null
        pendingGrab = null
        if (!wasGrabbed) {
            dragHistory.clear()
            return
        }
        val (w1, w2) = if (zeroVelocity) {
            0f to 0f
        } else {
            computeSmoothedReleaseVelocity(dragHistory, eventTimeMillis)
        }
        dragHistory.clear()
        state = state.copy(
            link1 = state.link1.copy(angularVelocity = w1),
            link2 = state.link2.copy(angularVelocity = w2),
        )
        // Adopt the pose + flick energy so a hard throw is rewarded for a few seconds; the live
        // loop then decays any excess above `pendulumMaxSustainedEnergy` back into pendulum chaos.
        targetEnergy = state.totalEnergy
        wakeVersion.value += 1
    }
}

private fun computeSmoothedReleaseVelocity(
    samples: List<DragSample>,
    releaseTimeMillis: Long,
): Pair<Float, Float> {
    if (samples.size < 2) return 0f to 0f
    val latest = samples.last()
    // Holding the bob still for > 80 ms before lifting the finger drops cleanly from rest.
    if (releaseTimeMillis - latest.timeMillis > RELEASE_IDLE_STALE_MS) return 0f to 0f
    val windowStart = latest.timeMillis - RELEASE_VELOCITY_WINDOW_MS
    val oldest = samples.firstOrNull { it.timeMillis >= windowStart } ?: samples.first()
    val dtSeconds = (latest.timeMillis - oldest.timeMillis) / 1000f
    if (dtSeconds <= 0.004f) return 0f to 0f
    val w1 = (shortestAngleDelta(oldest.angle1, latest.angle1) / dtSeconds)
        .coerceIn(-MAX_RELEASE_OMEGA, MAX_RELEASE_OMEGA)
    val w2 = (shortestAngleDelta(oldest.angle2, latest.angle2) / dtSeconds)
        .coerceIn(-MAX_RELEASE_OMEGA, MAX_RELEASE_OMEGA)
    return w1 to w2
}

/**
 * Sustained mechanical-energy ceiling: just below both links balanced straight upright at rest.
 * Hard flings temporarily spin above this energy and decay smoothly back down to it over a few
 * seconds so the pendulum never turns into an eternal propeller.
 */
internal fun pendulumMaxSustainedEnergy(state: DoublePendulumState): Float {
    val bottom = state.copy(
        link1 = state.link1.copy(angle = 0f, angularVelocity = 0f),
        link2 = state.link2.copy(angle = 0f, angularVelocity = 0f),
    ).totalEnergy
    val upright = state.copy(
        link1 = state.link1.copy(angle = PI.toFloat(), angularVelocity = 0f),
        link2 = state.link2.copy(angle = PI.toFloat(), angularVelocity = 0f),
    ).totalEnergy
    return bottom + (upright - bottom) * SUSTAINED_ENERGY_UPRIGHT_FRACTION
}

/**
 * Exponentially decays any fling energy above [maxSustainedEnergy] while leaving normal release
 * energies (`<= maxSustainedEnergy`) untouched.
 */
internal fun decayExcessEnergy(
    targetEnergy: Float,
    maxSustainedEnergy: Float,
    dtSeconds: Float,
): Float {
    if (targetEnergy <= maxSustainedEnergy || dtSeconds <= 0f) return targetEnergy
    val factor = exp((-dtSeconds / FLING_EXCESS_DECAY_TAU_SECONDS).toDouble()).toFloat()
    return maxSustainedEnergy + (targetEnergy - maxSustainedEnergy) * factor
}

/** True when both arms hang nearly motionless at bottom equilibrium (no need to redraw at 60 Hz). */
internal fun isPendulumAtRest(state: DoublePendulumState): Boolean =
    abs(state.link1.angularVelocity) < REST_OMEGA_THRESHOLD &&
        abs(state.link2.angularVelocity) < REST_OMEGA_THRESHOLD &&
        abs(sin(state.link1.angle)) < REST_SIN_ANGLE_THRESHOLD &&
        abs(sin(state.link2.angle)) < REST_SIN_ANGLE_THRESHOLD &&
        cos(state.link1.angle) > 0f &&
        cos(state.link2.angle) > 0f

/** Intersects a touch ray with the pendulum's XY swing plane (`z = planeZ`). */
internal fun rayToSwingPlane(
    origin: Position,
    direction: Direction,
    planeZ: Float = 0f,
): Position? {
    if (abs(direction.z) < 1e-4f) return null
    val t = (planeZ - origin.z) / direction.z
    if (!t.isFinite() || t <= 0f) return null
    return Position(
        x = origin.x + direction.x * t,
        y = origin.y + direction.y * t,
        z = planeZ,
    )
}

/**
 * Picks which bob a finger down grabs, preferring the purple bob (the natural handle) with a
 * generous touch halo so fast-moving chaos is effortless to catch without stealing background orbits.
 */
internal fun pickPendulumBob(
    planeHit: Position,
    state: DoublePendulumState,
    hitJointNode: Boolean = false,
    hitTipNode: Boolean = false,
): GrabbedBob? {
    val tipDist = hypot2d(planeHit.x - state.tip.x, planeHit.y - state.tip.y)
    val jointDist = hypot2d(planeHit.x - state.joint.x, planeHit.y - state.joint.y)
    return when {
        hitTipNode || tipDist <= TIP_GRAB_RADIUS -> GrabbedBob.Tip
        hitJointNode || jointDist <= JOINT_GRAB_RADIUS -> GrabbedBob.Joint
        else -> null
    }
}

/**
 * Pure two-link analytical inverse kinematics for pulling either bob with a finger on the XY swing
 * plane. Freezes both angles inside the inner dead zone around the hinge (guaranteeing finger
 * tremor near the pivot can never whip the arms), preserves the elbow branch closest to [current]
 * outside it, and derives bounded release angular velocities when [dtSeconds] > 0.
 */
internal fun solvePendulumDrag(
    current: DoublePendulumState,
    target: Position,
    grabbed: GrabbedBob,
    dtSeconds: Float = 0f,
): DoublePendulumState {
    val l1 = current.link1.length
    val l2 = current.link2.length
    val dx = target.x - current.pivot.x
    val dy = target.y - current.pivot.y
    val rawDist = hypot2d(dx, dy)
    val (nextAngle1, nextAngle2) = when (grabbed) {
        GrabbedBob.Joint -> {
            if (rawDist <= HINGE_DEAD_ZONE) {
                current.link1.angle to current.link2.angle
            } else {
                val a1 = atan2(dx.toDouble(), (-dy).toDouble()).toFloat()
                a1 to current.link2.angle
            }
        }
        GrabbedBob.Tip -> {
            val minReach = maxOf(abs(l1 - l2) + 0.02f, HINGE_DEAD_ZONE)
            val maxReach = (l1 + l2) - 0.002f
            if (rawDist <= minReach) {
                // Inside the unreachable disc around the hinge, `atan2(dx, -dy)` is ill-conditioned
                // under small finger tremors: freeze the pose by construction until the finger
                // moves back into the reachable annulus.
                current.link1.angle to current.link2.angle
            } else {
                val dist = rawDist.coerceAtMost(maxReach)
                val phi = atan2(dx.toDouble(), (-dy).toDouble()).toFloat()
                val cosAlpha = ((l1 * l1 + dist * dist - l2 * l2) / (2f * l1 * dist)).coerceIn(-1f, 1f)
                val alpha = acos(cosAlpha.toDouble()).toFloat()
                val candidateA = phi - alpha
                val candidateB = phi + alpha
                val a1 = if (abs(shortestAngleDelta(current.link1.angle, candidateA)) <=
                    abs(shortestAngleDelta(current.link1.angle, candidateB))
                ) {
                    candidateA
                } else {
                    candidateB
                }
                val jx = current.pivot.x + l1 * sin(a1)
                val jy = current.pivot.y - l1 * cos(a1)
                val clampedX = current.pivot.x + dx * (dist / rawDist)
                val clampedY = current.pivot.y + dy * (dist / rawDist)
                val a2 = atan2((clampedX - jx).toDouble(), (-(clampedY - jy)).toDouble()).toFloat()
                a1 to a2
            }
        }
    }
    val w1 = if (dtSeconds > 0.002f) {
        (shortestAngleDelta(current.link1.angle, nextAngle1) / dtSeconds)
            .coerceIn(-MAX_RELEASE_OMEGA, MAX_RELEASE_OMEGA)
    } else {
        0f
    }
    val w2 = if (dtSeconds > 0.002f) {
        (shortestAngleDelta(current.link2.angle, nextAngle2) / dtSeconds)
            .coerceIn(-MAX_RELEASE_OMEGA, MAX_RELEASE_OMEGA)
    } else {
        0f
    }
    return current.copy(
        link1 = current.link1.copy(angle = nextAngle1, angularVelocity = w1),
        link2 = current.link2.copy(angle = nextAngle2, angularVelocity = w2),
    )
}

private fun shortestAngleDelta(from: Float, to: Float): Float {
    var diff = (to - from) % (2f * PI.toFloat())
    if (diff > PI.toFloat()) diff -= 2f * PI.toFloat()
    if (diff < -PI.toFloat()) diff += 2f * PI.toFloat()
    return diff
}

private fun hypot2d(x: Float, y: Float): Float = sqrt(x * x + y * y)

private const val TIP_GRAB_RADIUS = 0.24f
private const val JOINT_GRAB_RADIUS = 0.18f
private const val HINGE_DEAD_ZONE = 0.08f
private const val MAX_RELEASE_OMEGA = 10f
private const val DRAG_HISTORY_CAPACITY = 6
private const val RELEASE_IDLE_STALE_MS = 80L
private const val RELEASE_VELOCITY_WINDOW_MS = 80L
private const val FLING_EXCESS_DECAY_TAU_SECONDS = 3.0f
private const val SUSTAINED_ENERGY_UPRIGHT_FRACTION = 0.92f
private const val REST_OMEGA_THRESHOLD = 1e-3f
private const val REST_SIN_ANGLE_THRESHOLD = 5e-3f

/** Result of advancing the pendulum by one display frame at fixed physics sub-steps. */
internal data class PendulumTrailStepResult(
    val state: DoublePendulumState,
    val accumulatorSeconds: Float,
    val stepsExecuted: Int,
)

/**
 * Advances [DoublePendulum] by [dtSeconds] in fixed [stepSeconds] physics sub-steps and appends
 * `state.tip` to [trailPoints] on **every physics sub-step**, not once per display frame. That
 * keeps the trail a smooth curve on modest phones, low-FPS emulators and thumbnails, and keeps its
 * time span (`TRAIL_POINTS * stepSeconds` ≈ 0.8 s) identical at 30 Hz, 60 Hz and 120 Hz.
 *
 * When [targetEnergy] is provided, smoothly scales angular velocities back toward [targetEnergy]
 * after each sub-step so the chaotic motion neither damps out while the user watches nor blows up
 * numerically past the release ceiling.
 */
internal fun advancePendulumWithTrail(
    initialState: DoublePendulumState,
    dtSeconds: Float,
    accumulatorSeconds: Float,
    trailPoints: ArrayDeque<Position>,
    stepSeconds: Float = TRAIL_STEP_SECONDS,
    targetEnergy: Float? = null,
): PendulumTrailStepResult {
    val clampedDt = dtSeconds.coerceIn(0f, TRAIL_MAX_FRAME_DT)
    var state = initialState
    var remaining = accumulatorSeconds + clampedDt
    var steps = 0
    while (remaining >= stepSeconds) {
        state = DoublePendulum.step(state, stepSeconds)
        if (targetEnergy != null) {
            state = conserveEnergy(state, targetEnergy)
        }
        if (trailPoints.isNotEmpty()) trailPoints.removeFirst()
        trailPoints.addLast(state.tip)
        remaining -= stepSeconds
        steps++
    }
    return PendulumTrailStepResult(state = state, accumulatorSeconds = remaining, stepsExecuted = steps)
}

private fun conserveEnergy(state: DoublePendulumState, targetEnergy: Float): DoublePendulumState {
    val potential = state.copy(
        link1 = state.link1.copy(angularVelocity = 0f),
        link2 = state.link2.copy(angularVelocity = 0f),
    ).totalEnergy
    val kinetic = (state.totalEnergy - potential).coerceAtLeast(0f)
    val desiredKinetic = (targetEnergy - potential).coerceAtLeast(0f)
    if (kinetic <= 1e-4f || desiredKinetic <= 1e-4f) return state
    val scale = sqrt(desiredKinetic / kinetic).coerceIn(0.92f, 1.08f)
    return state.copy(
        link1 = state.link1.copy(angularVelocity = state.link1.angularVelocity * scale),
        link2 = state.link2.copy(angularVelocity = state.link2.angularVelocity * scale),
    )
}

/** Trail: the tip's last ~0.8 s sampled at a fixed 90 Hz physics cadence, drawn as a smooth tube. */
internal const val TRAIL_STEP_SECONDS = 1f / 90f
internal const val TRAIL_MAX_FRAME_DT = 0.06f
internal const val TRAIL_POINTS = 72
private const val TRAIL_RADIUS = 0.012f
private const val TRAIL_RADIAL_SEGMENTS = 8
private const val SHADOW_INTENSITY_LIGHT = 0.34f
private const val SHADOW_INTENSITY_DARK = 0.24f

private val LEAD_ARM_LIGHT = Color(0xFF005BC1)
private val LEAD_BOB_LIGHT = Color(0xFF3D7BD6)
private val TRAIL_ARM_LIGHT = Color(0xFF6446CD)
private val TRAIL_BOB_LIGHT = Color(0xFF8A6FE0)
private val TRAIL_LINE_LIGHT = Color(0xFF7B5CE6)
private val HINGE_LIGHT = Color(0xFFB8C0CC)

private val LEAD_ARM_DARK = Color(0xFF56A8FF)
private val LEAD_BOB_DARK = Color(0xFF7CC0FF)
private val TRAIL_ARM_DARK = Color(0xFFB596FF)
private val TRAIL_BOB_DARK = Color(0xFFCBB2FF)
private val TRAIL_LINE_DARK = Color(0xFFD9C4FF)
private val HINGE_DARK = Color(0xFFD6DFEE)

/**
 * Initial points for mounting `TubeNode` when Trail is enabled. When parked at bottom equilibrium
 * (where the frame loop is suspended), seeds a degenerate stub inside the resting tip bob rather
 * than at `releaseState.tip` so toggling Trail back on never leaves a stray purple dot in mid-air.
 */
internal fun pendulumTrailSeedForMount(
    state: DoublePendulumState,
    trailPoints: List<Position>,
): List<Position> = if (isPendulumAtRest(state) || trailPoints.size != TRAIL_POINTS) {
    trailSeed(state.tip)
} else {
    trailPoints
}

/**
 * A degenerate trail parked at [at]: [TRAIL_POINTS] points a tenth of a millimetre apart, so no
 * segment has zero length (a tube's cross-section is oriented by its segment directions).
 */
private fun trailSeed(at: Position): List<Position> =
    List(TRAIL_POINTS) { i -> Position(at.x, at.y + i * 1e-4f, at.z) }

private data class ArmTransform(val position: Position, val rotation: Rotation, val scale: Scale)

/**
 * Position, orient and stretch a unit-tall arm box so its two ends sit at
 * [from] and [to] in world space.
 *
 * The box mesh is 1 m tall along local +Y; we scale Y by the segment length,
 * place the box centre at the segment midpoint, and rotate about Z so local
 * +Y points from [from] toward [to]. (The pendulum swings in the XY plane, so
 * Z rotation alone fully orients the arm.)
 */
private fun armTransform(from: Position, to: Position): ArmTransform {
    val dx = to.x - from.x
    val dy = to.y - from.y
    val length = kotlin.math.sqrt(dx * dx + dy * dy)
    // Angle of the segment from the +Y axis (Filament Z-rotation, degrees).
    // atan2(dx, dy) gives 0° when the arm points straight up (+Y); negate so
    // an arm hanging down-and-to-the-right rotates the expected way.
    val angleDeg = Math.toDegrees(atan2(dx.toDouble(), dy.toDouble())).toFloat()
    return ArmTransform(
        position = Position(
            x = (from.x + to.x) * 0.5f,
            y = (from.y + to.y) * 0.5f,
            z = from.z,
        ),
        rotation = Rotation(x = 0f, y = 0f, z = -angleDeg),
        scale = Scale(x = 1f, y = length.coerceAtLeast(0.001f), z = 1f),
    )
}

private fun applyArmTransform(node: CubeNodeImpl, from: Position, to: Position) {
    val transform = armTransform(from, to)
    node.position = transform.position
    node.rotation = transform.rotation
    node.scale = transform.scale
}
