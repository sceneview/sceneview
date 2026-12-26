package io.github.sceneview.demo.demos

import io.github.sceneview.toAabb
import io.github.sceneview.model.restPoseBoundingBox
import io.github.sceneview.model.model
import io.github.sceneview.demo.demos.internal.DemoSubjects
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Contrast
import io.github.sceneview.demo.recenterDockItem
import io.github.sceneview.demo.theme.SceneViewTokens
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.google.android.filament.LightManager
import com.google.android.filament.Skybox
import io.github.sceneview.SceneView
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demoSceneFrame
import io.github.sceneview.demo.driving
import io.github.sceneview.demo.isDemoCompactHeight
import io.github.sceneview.demo.rememberContinuousCameraManipulator
import io.github.sceneview.demo.demos.internal.DemoMath
import io.github.sceneview.demo.orbitLabelFadeAlpha
import io.github.sceneview.demo.orbitYawDeviationDegrees
import io.github.sceneview.demo.rememberFirstFrameState
import io.github.sceneview.demo.ui.viewer.showroomIsDark
import io.github.sceneview.environment.Environment
import io.github.sceneview.environment.rememberHDREnvironment
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Size
import io.github.sceneview.node.ContactShadowContext
import io.github.sceneview.createDefaultCameraManipulator
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberRenderInvalidator
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.sample.LifecycleAwareLaunchedEffect
import io.github.sceneview.sample.ui.LabeledSlider
import java.util.Locale

/**
 * Contact Shadow Preview: two identical lanterns compare a grounded subject with
 * a shadowless floating twin. Loaded bounds determine their base and top height; a yaw
 * parent turns each subject about its grounded base rather than its authored glTF pivot.
 *
 * Motion starts off so "Grounded vs floating" is visible on entry. The existing Bounce motion
 * control opts into the kinetic comparison: the left subject strikes the floor every 2.6 seconds,
 * and its pool slides, spreads and fades with [DemoMath.bounceHeight]; the right subject hovers
 * without touching down. QA mode freezes both at t = 0, even with motion enabled.
 *
 * The wall clock and both lanterns stay visible in every preset, as in the original comparison.
 * [WallShadowBeat] changes only the clock's [ContactShadowContext], so the wrong Floor/Table
 * presets can be compared live with Wall. It does not select a different scene.
 *
 * The key light casts no shadow: the procedural [ContactShadowContext.Floor] and
 * [ContactShadowContext.Wall] pools are the only grounding cues. This uses the same contact
 * material as AR, in a non-AR scene that needs no ARCore session to inspect.
 */
@Composable
fun ContactShadowPreviewDemo(onBack: () -> Unit) {
    // Everything "Reset demo" touches lives in one holder, so the reset is a unit-tested
    // function rather than a lambda of assignments no test can reach (#3728).
    val demoState = remember { ContactShadowDemoState() }
    var shadowsEnabled by demoState::shadowsEnabled
    var motionEnabled by demoState::motionEnabled
    var intensityFactor by demoState::intensityFactor
    var wallContext by demoState::wallContext

    // Whether a shadow is drawn, for every label that says so: the intensity slider reaches 0 with
    // the toggle still on (#2740). Derived, so a slider drag recomposes only when the answer flips.
    val shadowVisible by remember {
        derivedStateOf { shadowsEnabled && intensityFactor > 0f }
    }

    var bounceElapsedNanos by demoState::bounceElapsedNanos

    // The hop clock. It pauses in the background and resumes where it was. QA mode, or Bounce switched
    // off, holds it at 0, with the subject on the floor.
    LifecycleAwareLaunchedEffect(motionEnabled, DemoSettings.qaMode) {
        if (!motionEnabled || DemoSettings.qaMode) {
            bounceElapsedNanos = 0L
            return@LifecycleAwareLaunchedEffect
        }
        var lastNanos = 0L
        while (true) {
            withFrameNanos { nanos ->
                if (lastNanos != 0L) {
                    bounceElapsedNanos += nanos - lastNanos
                }
                lastNanos = nanos
            }
        }
    }

    val engine = rememberEngine()
    // One shot upright, another on a phone held sideways — see [contactShadowHomeShot].
    val compactHeight = isDemoCompactHeight()
    val homeShot = remember(compactHeight) { contactShadowHomeShot(strip = compactHeight) }
    val renderInvalidator = rememberRenderInvalidator()
    val labelCamera = io.github.sceneview.rememberCameraNode(engine) {
        focalLength = homeShot.focalLengthMm
    }
    LaunchedEffect(labelCamera, homeShot.focalLengthMm) {
        labelCamera.focalLength = homeShot.focalLengthMm
        renderInvalidator.requestRender()
    }
    val groundedLabel = stringResource(R.string.contact_shadow_label_grounded)
    val noShadowLabel = stringResource(R.string.contact_shadow_label_floating)
    val labelsFontSize = with(androidx.compose.ui.platform.LocalDensity.current) {
        SceneViewTokens.Type.card.fontSize.toPx()
    }

    val materialLoader = rememberMaterialLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)

    // Keep the light room; the dark showroom's brighter floor pool preserves shadow contrast.
    val dark = showroomIsDark()
    val wallColor = if (dark) SceneViewTokens.Showroom.Dark.horizon else Color(0xFFE8E6E1)
    val floorColor = if (dark) SceneViewTokens.Showroom.Dark.pool else Color(0xFFCFCBC4)
    val wallMaterial = remember(materialLoader, wallColor) {
        materialLoader.createColorInstance(wallColor, metallic = 0f, roughness = 0.9f)
    }
    val floorMaterial = remember(materialLoader, floorColor) {
        materialLoader.createColorInstance(floorColor, metallic = 0f, roughness = 0.85f)
    }
    // The same subject on both sides; each has its own instance because an instance backs one node.
    val modelLoader = rememberModelLoader(engine)
    val groundedSubject = rememberModelInstance(modelLoader, CONTACT_SUBJECT_ASSET)
    val floatingSubject = rememberModelInstance(modelLoader, CONTACT_SUBJECT_ASSET)
    val clock = rememberModelInstance(modelLoader, CONTACT_CLOCK_ASSET)
    val subjectGrounding = remember(groundedSubject) {
        // Loaded rest-pose bounds include the asset's node transforms and authored pivot.
        val bounds = groundedSubject?.model?.restPoseBoundingBox?.toAabb()
        contactShadowGrounding(
            center = bounds?.center ?: Position(),
            halfExtent = bounds?.halfExtent ?: Size(0.5f),
            sizeMeters = SUBJECT_SIZE_METERS,
        )
    }

    // The room's materials are LIT (PBR), so they need an IBL or they render flat and dark — a
    // coloured skybox alone supplies no irradiance. Studio HDR does the ambient lighting; the
    // light-grey skybox below is the fallback while the HDR is still decoding.
    val litEnvironment = rememberHDREnvironment(
        environmentLoader,
        DemoSubjects.contactShadows.environmentPath(),
        createSkybox = true,
    )
    val fallbackSkybox = remember(engine) {
        Skybox.Builder().color(0.72f, 0.73f, 0.75f, 1.0f).build(engine)
    }
    val fallbackEnvironment = remember(fallbackSkybox) { Environment(skybox = fallbackSkybox) }
    val environment = litEnvironment ?: fallbackEnvironment

    val firstFrame = rememberFirstFrameState(engine)
    // "Scene ready" waits for the HDR: the fallback-lit frames are not the demo's picture (#4174).
    // Nor are the frames before the three models are in: an empty room is not the comparison.
    firstFrame.holdUntil(
        landed = litEnvironment != null && groundedSubject != null && floatingSubject != null && clock != null,
    )

    // Read in the scene's `onFrame`: a drag moves the camera without recomposing anything. Not in a
    // `Node.onFrame`, which keeps the scene rendering while nothing moves (#4450).
    var labelsVisible by remember { mutableStateOf(true) }

    // The SDK's `CameraManipulator` has no "go home" call, so Reset and Recenter build a new orbit at
    // the home shot, and the continuity layer eases the camera to it (a cut in QA mode).
    val homeOrbit = remember(demoState.cameraHomeGeneration, homeShot) {
        createDefaultCameraManipulator(eyePosition = homeShot.eye, targetPosition = homeShot.target)
    }
    val cameraManipulator = rememberContinuousCameraManipulator(pivot = CONTACT_CAMERA_TARGET)
        .driving(homeOrbit)
    // SceneView does not see the driven orbit change, so a parked scene has to be woken to start
    // that move (#4346).
    RequestContactShadowCameraRenderOnHomeChange(
        cameraHomeGeneration = demoState.cameraHomeGeneration,
        homeShot = homeShot,
        requestRender = renderInvalidator::requestRender,
    )

    DemoScaffold(
        title = stringResource(R.string.demo_contact_shadow_preview_title),
        onBack = onBack,
        firstFrameRendered = firstFrame.rendered,
        sceneReady = firstFrame.sceneReady,
        peekHeader = stringResource(
            if (shadowVisible) R.string.contact_shadow_peek_on
            else R.string.contact_shadow_peek_off
        ),
        // No `onResetSettings`: the sheet would offer the same reset twice (#3328).
        onReset = demoState::reset,
        dock = listOf(
            io.github.sceneview.demo.DockItem(
                icon = Icons.Filled.Contrast,
                label = stringResource(R.string.contact_shadow_dock_shadows),
                selected = shadowsEnabled,
                onClick = { shadowsEnabled = !shadowsEnabled },
            ),
            // The camera alone: Reset demo also restores the shadows and the preset, which is not
            // what someone who only dragged the camera away is asking for.
            recenterDockItem(demoState::recenter),
        ),
        // Reserve the selector beneath the stage; labels stay attached to their objects.
        bottomOverlayReservesScene = true,
        bottomOverlay = {
            WallShadowBeat(wallContext = wallContext, onWallContextChange = { wallContext = it })
        },
        controls = {
            ContactShadowControls(
                shadowsEnabled = shadowsEnabled,
                onShadowsEnabledChange = { shadowsEnabled = it },
                motionEnabled = motionEnabled,
                onMotionEnabledChange = { motionEnabled = it },
                intensityFactor = intensityFactor,
                onIntensityFactorChange = { intensityFactor = it },
            )
        }
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            // `contentPadding` tells the SDK what the chrome covers, so the home shot fits the part
            // left free: on a phone held sideways, above the controls and not behind them (#4326).
            val frame = demoSceneFrame()
            SceneView(
                modifier = Modifier.fillMaxSize(),
                contentPadding = frame.contentPadding,
                engine = engine,
                cameraNode = labelCamera,
                renderInvalidator = renderInvalidator,
                onFrame = { frameTimeNanos ->
                    firstFrame.onFrame(frameTimeNanos)
                    labelsVisible = contactShadowLabelsVisible(labelCamera.worldPosition)
                },
                modelLoader = modelLoader,
                materialLoader = materialLoader,
                environment = environment,
                // The room is hand-built around its camera: auto-centring would move it.
                autoCenterContent = false,
                // No yaw clamp: it reads as a camera bumping into a wall. The labels hide instead.
                cameraManipulator = cameraManipulator,
            ) {
                // Read the hop clock here, not in the demo body: each tick then recomposes the scene
                // alone.
                val hopHeight = DemoMath.bounceHeight(bounceElapsedNanos)
                val subjectHeight = subjectGrounding.height
                val floatingCenter = DemoMath.floatHoverY(
                    bounceElapsedNanos, centerY = subjectHeight / 2f + SUBJECT_FLOAT_BASE_METERS,
                )

                // Shape and highlights only: a cast shadow would be a second grounding cue.
                LightNode(
                    type = LightManager.Type.DIRECTIONAL,
                    direction = KEY_LIGHT_DIRECTION,
                    apply = {
                        intensity(60_000f)
                        castShadows(false)
                    },
                )

                // ── The room ──────────────────────────────────────────────────────────────────
                // Floor: an XZ quad (normal +Y).
                PlaneNode(
                    size = Size(x = ROOM_WIDTH_METERS, y = 0f, z = ROOM_WIDTH_METERS),
                    normal = Direction(y = 1f),
                    materialInstance = floorMaterial,
                )
                // Back wall: an XY quad (normal +Z) — note the DIFFERENT size shape. `Plane` does
                // not rotate its geometry to match `normal`, so a vertical quad is built in XY.
                PlaneNode(
                    size = Size(x = ROOM_WIDTH_METERS, y = 3f, z = 0f),
                    normal = Direction(z = 1f),
                    position = Position(x = 0f, y = 1.5f, z = WALL_Z),
                    materialInstance = wallMaterial,
                )

                // ── The hero comparison: a grounded bouncer vs a floating twin ────────────────
                // LEFT — grounded at rest. With Bounce motion enabled, the pool follows the hop:
                // full-strength and tight at contact, dimmer and wider at the top.
                if (shadowsEnabled) {
                    // The pool slides along the light as the subject lifts: that, more than its
                    // fading, is what reads as landing.
                    val (slideX, slideZ) = DemoMath.groundingShadowOffset(
                        hopHeight,
                        KEY_LIGHT_DIRECTION.x, KEY_LIGHT_DIRECTION.y, KEY_LIGHT_DIRECTION.z,
                    )
                    ContactShadow(
                        size = Size(x = SHADOW_QUAD_METERS, y = 0f, z = SHADOW_QUAD_METERS),
                        context = ContactShadowContext.Floor,
                        normal = Direction(y = 1f),
                        intensity = ContactShadowContext.Floor.intensity * intensityFactor *
                            DemoMath.groundingIntensityFactor(hopHeight),
                        position = Position(x = -SUBJECT_HALF_SPACING + slideX, y = 0f, z = SUBJECTS_Z + slideZ),
                        scale = Scale(DemoMath.groundingSpread(hopHeight)),
                    )
                }
                groundedSubject?.let { instance ->
                    Node(
                        position = Position(x = -SUBJECT_HALF_SPACING, y = hopHeight, z = SUBJECTS_Z),
                        rotation = SUBJECT_FACING,
                    ) {
                        ModelNode(
                            modelInstance = instance,
                            scale = Scale(subjectGrounding.scale),
                            position = subjectGrounding.offset,
                            autoAnimate = false,
                        )
                    }
                }
                // RIGHT: the twin hovers and bobs without ever landing, so its bare floor reads as "in
                // the air" and not as a missing shadow (#2740).
                floatingSubject?.let { instance ->
                    Node(
                        position = Position(
                            x = SUBJECT_HALF_SPACING,
                            y = floatingCenter - subjectHeight / 2f,
                            z = SUBJECTS_Z,
                        ),
                        rotation = SUBJECT_FACING,
                    ) {
                        ModelNode(
                            modelInstance = instance,
                            scale = Scale(subjectGrounding.scale),
                            position = subjectGrounding.offset,
                            autoAnimate = false,
                        )
                    }
                }

                // The labels hide once the orbit has turned far enough for them to overlap (#3802).
                // They cannot fade: their material, shared by every image node, has no opacity parameter.
                Node(isVisible = labelsVisible) {
                    listOf(
                        Position(
                            -SUBJECT_HALF_SPACING,
                            subjectHeight + hopHeight + CONTACT_LABEL_GAP_METERS,
                            SUBJECTS_Z,
                        ) to groundedLabel,
                        Position(
                            SUBJECT_HALF_SPACING,
                            floatingCenter + subjectHeight / 2f +
                                CONTACT_LABEL_GAP_METERS,
                            SUBJECTS_Z,
                        ) to noShadowLabel,
                    ).forEach { (position, label) ->
                        TextNode(
                            text = if (!shadowVisible && label == groundedLabel) noShadowLabel else label,
                            fontSize = labelsFontSize,
                            textColor = SceneViewTokens.ArOverlay.onScrim.toArgb(),
                            backgroundColor = SceneViewTokens.ArOverlay.scrimDark.toArgb(),
                            widthMeters = 0.62f,
                            heightMeters = CONTACT_LABEL_HEIGHT_METERS,
                            position = position,
                            // Faces the camera on the frames the scene renders anyway; a camera
                            // that stands still asks for none.
                            cameraPositionProvider = { labelCamera.worldPosition },
                        )
                    }
                }

                // ── Wall-hung clock — the case a real shadow map cannot serve ──────────────
                if (shadowsEnabled) {
                    ContactShadow(
                        size = Size(x = FRAME_SHADOW_WIDTH_METERS, y = FRAME_SHADOW_HEIGHT_METERS, z = 0f),
                        context = wallContext,
                        normal = Direction(z = 1f),
                        intensity = wallContext.intensity * intensityFactor,
                        position = Position(x = 0f, y = FRAME_CENTER_Y_METERS, z = WALL_Z + 0.01f),
                    )
                }
                clock?.let {
                    ModelNode(
                        modelInstance = it,
                        // The clock is round: its widest extent is its diameter.
                        scaleToUnits = FRAME_WIDTH_METERS,
                        // Origin on the centre of its back, so the back sits flat on the wall.
                        centerOrigin = Position(z = -1f),
                        position = Position(x = 0f, y = FRAME_CENTER_Y_METERS, z = WALL_Z + 0.015f),
                        autoAnimate = false,
                    )
                }
            }
        }
    }
}

/**
 * The preset picker for the clock's pool, with a line on what the chosen preset suits.
 *
 * On the stage and not in the settings sheet, so the pool can be watched while it changes. It
 * drives the clock alone, never the two subjects (#2740).
 */
@Composable
internal fun WallShadowBeat(
    wallContext: ContactShadowContext,
    onWallContextChange: (ContactShadowContext) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(SceneViewTokens.Radius.xs))
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
            .padding(horizontal = SceneViewTokens.Space.sm, vertical = SceneViewTokens.Space.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm)) {
            ContactShadowContext.values().forEach { context ->
                FilterChip(
                    selected = context == wallContext,
                    onClick = { onWallContextChange(context) },
                    label = { Text(stringResource(when (context) { ContactShadowContext.TableTop -> R.string.ui_table; ContactShadowContext.Floor -> R.string.ar_placement_floor; ContactShadowContext.Wall -> R.string.ar_placement_wall })) },
                )
            }
        }
        Spacer(modifier = Modifier.height(SceneViewTokens.Space.sm))
        HintText(stringResource(wallContext.wallVerdictRes()))
    }
}

/** The line under the picker. An exhaustive `when`: a new preset cannot ship without its line. */
@StringRes
private fun ContactShadowContext.wallVerdictRes(): Int = when (this) {
    ContactShadowContext.Floor -> R.string.contact_shadow_wall_verdict_floor
    ContactShadowContext.Wall -> R.string.contact_shadow_wall_verdict_wall
    ContactShadowContext.TableTop -> R.string.contact_shadow_wall_verdict_tabletop
}

@Composable
internal fun ContactShadowControls(
    shadowsEnabled: Boolean,
    onShadowsEnabledChange: (Boolean) -> Unit,
    motionEnabled: Boolean,
    onMotionEnabledChange: (Boolean) -> Unit,
    intensityFactor: Float,
    onIntensityFactorChange: (Float) -> Unit,
) {
    SwitchRow(
        label = stringResource(R.string.contact_shadow_toggle),
        checked = shadowsEnabled,
        onCheckedChange = onShadowsEnabledChange,
    )
    Spacer(modifier = Modifier.height(SceneViewTokens.Space.sm))
    SwitchRow(
        label = stringResource(R.string.contact_shadow_motion_toggle),
        checked = motionEnabled,
        onCheckedChange = onMotionEnabledChange,
    )
    Spacer(modifier = Modifier.height(SceneViewTokens.Space.sm))
    LabeledSlider(
        label = stringResource(R.string.contact_shadow_intensity_label),
        value = intensityFactor,
        onValueChange = onIntensityFactorChange,
        valueRange = SHADOW_INTENSITY_RANGE,
        valueText = formatShadowIntensityFactor(intensityFactor),
    )
}

/** The intensity slider's track: a multiplier on each preset, so it runs past `1`, the default. */
internal val SHADOW_INTENSITY_RANGE = 0f..1.5f

/**
 * [factor] as the multiplier it is (`1.00×`), not a percentage: `1` sits two thirds along the track,
 * and "100%" there would look unfinished (#3372). [Locale.US], like every readout beside API values.
 */
internal fun formatShadowIntensityFactor(factor: Float): String =
    String.format(Locale.US, "%.2f", factor) + MULTIPLIER_SIGN

/** `×` U+00D7, set tight against the number — a multiplier sign is not a unit. */
private const val MULTIPLIER_SIGN = '×'

// ── Scene layout constants ────────────────────────────────────────────────────────────────

/**
 * The comparison subject: Lantern in both halves. Its bounds, not its authored pivot,
 * define the ground contact and the label height.
 */
internal val CONTACT_SUBJECT_ASSET = DemoSubjects.contactShadows.assetPath

/** The wall subject: a station-style wall clock (Poly Haven, CC0), back at z = 0, facing +Z. */
internal const val CONTACT_CLOCK_ASSET = "models/polyhaven_wall_clock.glb"

/** Physical longest dimension of the comparison subject. */
internal val SUBJECT_SIZE_METERS = DemoSubjects.contactShadows.realSizeMetres

/** Resting floor clearance of the floating twin, proportional to the subject size. */
internal val SUBJECT_FLOAT_BASE_METERS = SUBJECT_SIZE_METERS / 2f

/** Conservative height for room-framing tests; live labels use the loaded bounds. */
internal val SUBJECT_HEIGHT_METERS = SUBJECT_SIZE_METERS

/**
 * Half the centre-to-centre spacing of the comparison pair, metres: 34 cm of floor between the
 * two real-size subjects, so each reads as its own object.
 */
internal const val SUBJECT_HALF_SPACING = 0.41f

/** Z position of the comparison pair — pulled toward the camera, in front of the room. */
internal const val SUBJECTS_Z = 0.35f

/** Presents the subjects three-quarter to the camera. */
private val SUBJECT_FACING = io.github.sceneview.math.Rotation(y = 30f)

/** Clearance above the loaded subject's top, in metres. */
internal const val CONTACT_LABEL_GAP_METERS = 0.20f

/** Height of the "Shadow" / "No shadow" labels, metres. */
internal const val CONTACT_LABEL_HEIGHT_METERS = 0.16f

/** Z of the back wall, metres. The clock and its pool sit a centimetre or two in front of it. */
internal const val WALL_Z = -2f

/** The clock, metres: its real 32 cm diameter, both ways, and its centre's height above the floor. */
internal const val FRAME_WIDTH_METERS = 0.32f
internal const val FRAME_HEIGHT_METERS = FRAME_WIDTH_METERS
internal const val FRAME_CENTER_Y_METERS = 1.3f

/**
 * The quad the clock's pool is drawn on, flat against the wall and centred on it, metres: twice
 * the clock's diameter, the ratio the pool presets were tuned at.
 */
internal const val FRAME_SHADOW_WIDTH_METERS = 0.64f
internal const val FRAME_SHADOW_HEIGHT_METERS = 0.67f

/**
 * Width of the back wall and side of the square floor, metres. Neither may end inside the frame: a
 * phone held sideways sees over 20 m of wall, and more while the settings sheet is dragged up.
 */
private const val ROOM_WIDTH_METERS = 80f

/**
 * Travel direction of the directional key light — also the axis the grounded pool projects
 * along ([DemoMath.groundingShadowOffset]). The light and the shadow's slide are driven from
 * this single value so they can never drift out of agreement.
 */
private val KEY_LIGHT_DIRECTION = Direction(-0.35f, -1f, -0.4f)

/**
 * Side of the grounded subject's square shadow quad, metres. About twice the subject's size
 * ([SUBJECT_SIZE_METERS]) — the Floor gradient fades out well before the quad
 * edge, so the dark core hugs the base — while keeping the pool clear of the shadowless twin at
 * [SUBJECT_HALF_SPACING], including at the peak of the hop, where it has slid furthest out from
 * under its own subject. Only the grounded subject has a quad; the comparison depends on the twin's
 * floor staying bare.
 */
internal const val SHADOW_QUAD_METERS = 0.9f

/**
 * What "Reset demo" restores, outside the composable so the reset is tested without a GPU (#3728).
 * [reset] leaves [motionEnabled] alone: Bounce motion is how the user watches, not demo state.
 */
@Stable
internal class ContactShadowDemoState {
    var shadowsEnabled by mutableStateOf(true)

    /** Off: the screen opens with the grounded subject at rest on the floor. */
    var motionEnabled by mutableStateOf(false)

    /** Multiplier on each pool's own opacity; 1 is the preset's value. */
    var intensityFactor by mutableFloatStateOf(1f)
    var wallContext by mutableStateOf(ContactShadowContext.Wall)

    /** The hop clock. Written from the frame loop and [reset], never during composition. */
    var bounceElapsedNanos by mutableLongStateOf(0L)

    /** Bumped by [reset] and [recenter]; the orbit manipulator is rebuilt at its home pose on each change. */
    var cameraHomeGeneration by mutableIntStateOf(0)
        private set

    fun reset() {
        shadowsEnabled = true
        intensityFactor = 1f
        wallContext = ContactShadowContext.Wall
        bounceElapsedNanos = 0L
        recenter()
    }

    /** The dock's Recenter: the camera home, every setting left as it is. */
    fun recenter() {
        cameraHomeGeneration++
    }
}

/** Wakes a parked scene after the Contact Shadow camera's home orbit is rebuilt. */
@Composable
internal fun RequestContactShadowCameraRenderOnHomeChange(
    cameraHomeGeneration: Int,
    homeShot: ContactShadowShot,
    requestRender: () -> Unit,
) {
    LaunchedEffect(cameraHomeGeneration, homeShot) { requestRender() }
}

/**
 * Whether the "Shadow" / "No shadow" labels are shown with the camera at [eye]: hidden once the
 * orbit has turned far enough from front-on for the two billboards to overlap (#3802).
 */
internal fun contactShadowLabelsVisible(eye: Position): Boolean =
    orbitLabelFadeAlpha(
        orbitYawDeviationDegrees(eye = eye, target = CONTACT_CAMERA_TARGET, referenceYawDegrees = 0f),
    ) > 0f

/** The home eye: close in, so a floor pool keeps its shape; from further back it is a sliver. */
internal val CONTACT_CAMERA_EYE = Position(x = 0.0f, y = 1.35f, z = 3.3f)

/** The orbit's target. The home eye faces it at the 0° yaw [contactShadowLabelsVisible] expects. */
internal val CONTACT_CAMERA_TARGET = Position(x = 0.0f, y = 0.75f, z = -0.5f)

/** Where the home shot stands, what it looks at and through which lens. */
internal class ContactShadowShot(val eye: Position, val target: Position, val focalLengthMm: Double)

/**
 * The home shot: the authored one, or its [strip] version for a phone held sideways (#4326).
 *
 * There the room has to fit a low, very wide band, and 28 mm would stretch it over some 140°. The strip
 * shot steps back on the same line of sight behind a longer lens. Zooming in alone would lose the
 * subjects, which sit too far below the clock.
 */
internal fun contactShadowHomeShot(strip: Boolean): ContactShadowShot =
    if (strip) {
        ContactShadowShot(
            eye = CONTACT_CAMERA_TARGET + (CONTACT_CAMERA_EYE - CONTACT_CAMERA_TARGET) * STRIP_CAMERA_PULL_BACK,
            target = CONTACT_CAMERA_TARGET,
            focalLengthMm = STRIP_FOCAL_LENGTH_MM,
        )
    } else {
        ContactShadowShot(
            eye = CONTACT_CAMERA_EYE,
            target = CONTACT_CAMERA_TARGET,
            focalLengthMm = AUTHORED_FOCAL_LENGTH_MM,
        )
    }

/** The SDK's default lens, the one the room is authored for. */
internal const val AUTHORED_FOCAL_LENGTH_MM = 28.0

/** How much further from its target the strip shot stands than the authored one. */
private const val STRIP_CAMERA_PULL_BACK = 1.8f

/** The strip shot's lens: the pool's front edge just inside the bottom of the band. */
private const val STRIP_FOCAL_LENGTH_MM = 70.0
