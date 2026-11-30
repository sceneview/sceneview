package io.github.sceneview.demo.demos

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Contrast
import io.github.sceneview.demo.recenterDockItem
import io.github.sceneview.demo.theme.SceneViewTokens
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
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
import androidx.compose.ui.unit.dp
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
 * **Contact Shadow Preview** — a *non-AR* SceneView that shows what the procedural contact
 * shadow ([ContactShadowContext], #2740 sub-task C) *buys*, not just what it looks like.
 *
 * ### Why this screen is a side-by-side comparison (redesign rationale)
 *
 * The first version of this demo showed one static room with the shadows ON by default and
 * an on/off switch tucked in the settings sheet. Maintainer feedback: *the feature worked,
 * but the screen never communicated what it was demonstrating.* Root causes:
 *
 * 1. **A successful contact shadow is invisible as an effect.** With shadows on, the scene
 *    just looks "normal" — the value only exists relative to the shadowless state, which the
 *    default screen never showed.
 * 2. **A toggle is a *sequential* comparison.** Flipping one switch swaps the entire scene
 *    in place, and human change-detection across an interruption is poor (change blindness)
 *    — especially when the eye is on the switch, not the scene.
 * 3. **Nothing moved and nothing was named.** A static grey room gives the eye no reason to
 *    look at the floor, and no label says the *shadow* is the subject.
 *
 * The redesign makes the contrast **simultaneous and kinetic** instead of sequential and
 * static:
 *
 * - **Two stools, side by side — same size and material, deliberately DIFFERENT motion.** The
 *   left one bounces and lands, grounded by a [ContactShadowContext.Floor] pool; the right one
 *   hovers high and never touches down, with no shadow. The comparison is spatial, so it needs
 *   no memory and no interaction — one glance settles it.
 * - **The left stool STRIKES the floor** ([DemoMath.bounceHeight], a rectified sine) every 2.6 s,
 *   and its pool *responds to height*: it slides out from under the stool along the key light as
 *   the stool lifts, spreading and fading as it goes, then snaps back dark, tight and centred on
 *   landing (see [DemoMath.groundingShadowOffset] / [DemoMath.groundingSpread] /
 *   [DemoMath.groundingIntensityFactor]). The shadow's **path** is the strongest contact cue the
 *   visual system has — the classic "ball-in-a-box" illusion. **The right stool does the opposite:**
 *   it hovers high and bobs slowly ([DemoMath.floatHoverY], a plain sine well above the floor),
 *   never landing, with no shadow. The floating is carried by the stool's *own motion* — a stool that
 *   visibly stays aloft needs no shadow to read as airborne — so the missing shadow reads as
 *   "it's in the air", not "the shadow is broken" (#2740). The earlier revision hopped BOTH stools
 *   identically, which failed exactly here: a shadowless stool doing the same motion as its grounded
 *   twin conveys "floating" only by the *absence* of a shadow, and an absence does not read.
 * - **Overlay chips name the two states** ("Contact shadow" / "No shadow"), so the one-line
 *   takeaway is on screen without opening anything.
 * - **The camera starts low** (about 22° above the floor, pulled in), so the pool subtends
 *   real screen area instead of degenerating into a sliver — at the original high-and-far
 *   framing the shadow was too small to ever be the subject.
 *
 * ### Real objects, not primitives
 *
 * The comparison used to be staged with two orange primitive cubes and a flat black box for a
 * TV. A contact shadow exists to make *real* content sit in a scene, and a primitive cube
 * never looks like it belongs anywhere, shadow or not — so the demo argued for photorealism
 * with nothing photoreal on screen. The subjects are now real PBR furniture from Poly Haven
 * (CC0, credited in `CREDITS.md`): an industrial metal stool, twice — the same object on both
 * sides, so the shadow stays the only variable — and a modern wall clock on the wall. A clock
 * is also the better wall case: it is the thing people actually hang flush on a wall, and the
 * one a ceiling light grounds least. (2026-11-29: the stool and the clock replaced an antique
 * vase and a gilt-framed oil painting, which read as a museum, not as a home.)
 *
 * ### The wall clock gets its own beat — it is the decisive argument
 *
 * Behind the comparison, a wall clock hangs on the back wall, grounded by a
 * [ContactShadowContext.Wall] pool. This is the case a *real* shadow map cannot serve:
 * indoor light comes from the ceiling, nearly parallel to the wall, so a flat-mounted panel
 * casts essentially nothing onto it.
 *
 * That argument used to be made in a whisper. The clock was scenery, and its preset picker was a
 * settings-sheet row — which failed it twice over: the sheet's scrim dims the scene, so you
 * could never watch the wall pool change *while* changing it, and a control sitting among the
 * global ones read as global while it only ever drove this one pool. [WallShadowBeat] fixes
 * both by anchoring the picker on screen, in the clock's half of the frame, with a one-line
 * verdict per preset — so the A/B is live, and the control's scope is self-evident instead of
 * being patched over by its label.
 *
 * ### Why this exists as a non-AR preview
 *
 * The contact shadow is a pure shader effect — an elliptical gradient drawn from the quad's
 * UVs — so nothing about it depends on ARCore. Like `PlaneGridPreviewDemo` (#2224),
 * reproducing the exact geometry + material in a plain
 * `SceneView` makes it visually reviewable on any emulator, with **no ARCore session and no
 * physical AR device** (#2754).
 *
 * The key light deliberately does NOT cast shadows: a real cast shadow on the floor would
 * sit alongside the procedural pool and muddy the comparison. The only grounding cue on
 * screen is the contact shadow — which is the point.
 *
 * QA mode ([DemoSettings.qaMode]) freezes the clock at t = 0: the grounded stool sits at ground
 * contact (pool at full strength) and the floating stool at its hover rest height, so screenshot
 * suites get a deterministic frame that already shows the full grounded-vs-floating contrast.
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

    // Whether a shadow is actually DRAWN — the toggle being on is not enough, because the
    // intensity slider reaches 0 and makes the pool fully transparent. THE single source for
    // every label that reports the shadow state (peek header + [GroundingLegend]): the first
    // fix of this contradiction updated the legend alone and left the peek header still
    // reading the raw toggle, so at intensity 0 the banner announced "Grounded vs floating"
    // when no shadow was drawn at all. One value means a future label cannot diverge
    // again (#2740).
    //
    // `derivedStateOf`, not a plain expression: reading `intensityFactor` directly in the
    // demo body would drag the scaffold, top bar and settings sheet into every tick of a
    // slider drag. The derived boolean only invalidates when it actually flips — same
    // recomposition-scope discipline as the hop clock read inside the scene lambda below.
    val shadowVisible by remember {
        derivedStateOf { shadowsEnabled && intensityFactor > 0f }
    }

    // Accumulated hop-loop time. Written only from the frame loop / reset callbacks —
    // never during composition.
    var bounceElapsedNanos by demoState::bounceElapsedNanos

    // Drive the hop clock off the Choreographer. Lifecycle-aware so the loop stops burning
    // frames when the app is backgrounded (#936); delta accumulation means the phase resumes
    // where it left off. QA mode and the Motion toggle freeze the clock at t = 0 — ground
    // contact, the deterministic full-strength pose.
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

    // A neutral room: matte off-white wall, slightly darker floor, so the shadow gradient is
    // the only thing carrying the grounding cue.
    val wallMaterial = remember(materialLoader) {
        materialLoader.createColorInstance(Color(0xFFE8E6E1), metallic = 0f, roughness = 0.9f)
    }
    val floorMaterial = remember(materialLoader) {
        materialLoader.createColorInstance(Color(0xFFCFCBC4), metallic = 0f, roughness = 0.85f)
    }
    // The subjects are real, photo-scanned PBR objects (Poly Haven, CC0) — the same object on
    // both sides of the comparison, so the shadow stays the only variable. Each stool is its own
    // instance: one `ModelInstance` can back one node only.
    val modelLoader = rememberModelLoader(engine)
    val groundedStool = rememberModelInstance(modelLoader, CONTACT_STOOL_ASSET)
    val floatingStool = rememberModelInstance(modelLoader, CONTACT_STOOL_ASSET)
    val clock = rememberModelInstance(modelLoader, CONTACT_CLOCK_ASSET)

    // The room's materials are LIT (PBR), so they need an IBL or they render flat and dark — a
    // coloured skybox alone supplies no irradiance. Studio HDR does the ambient lighting; the
    // light-grey skybox below is the fallback while the HDR is still decoding.
    val litEnvironment = rememberHDREnvironment(
        environmentLoader,
        "environments/studio_2k.hdr",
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
        landed = litEnvironment != null && groundedStool != null && floatingStool != null && clock != null,
    )

    val resetAll: () -> Unit = demoState::reset

    // #3802: whether the "Shadow" / "No shadow" labels are shown — see [contactShadowLabelsVisible].
    // Read from the scene's own `onFrame`, which observes each presented frame without asking for
    // the next one. A `Node.onFrame` on the labels did the same job but is a standing request for
    // frames: the scene rendered at 60 fps with nothing moving (#4450). A drag moves the camera
    // through the manipulator's native transform, which recomposition never sees, hence a
    // per-frame read rather than a Compose key; only the flip is state, so only the flip
    // recomposes — and the visibility change it pushes requests its own frame.
    var labelsVisible by remember { mutableStateOf(true) }

    // The orbit is rebuilt at its authored home on every reset (#3728) — a Filament
    // manipulator carries the whole camera pose and has no "go home" call — and the
    // continuity layer eases from wherever the user left the camera to that new home
    // instead of cutting (the Model Viewer's recenter pattern). QA mode keeps it a cut.
    val homeOrbit = remember(demoState.cameraHomeGeneration, homeShot) {
        createDefaultCameraManipulator(eyePosition = homeShot.eye, targetPosition = homeShot.target)
    }
    val cameraManipulator = rememberContinuousCameraManipulator(pivot = CONTACT_CAMERA_TARGET)
        .driving(homeOrbit)
    // The continuity wrapper stays the same when its driven orbit changes, so SceneView cannot
    // observe a reset by identity. Wake the on-demand loop after composition installs the new home.
    // Load-bearing since #4450: with Bounce off nothing holds the loop awake, the scene parks, and
    // this request is the frame that starts the camera on its way home (#4346).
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
        // One reset, offered once: this demo has no settings-only state to restore apart from
        // what `resetAll` already covers, so wiring `onResetSettings` to the same lambda would
        // put the very same action twice in the merged sheet (#3328).
        onReset = resetAll,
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
        // No `bottomOverlayReservesScene`: the room runs under the title and the wall picker, and
        // `contentPadding` (below) keeps the clock and the pairs in the area those leave free. An
        // inset scene left a solid black band behind the title and the picker, a letterbox over a
        // light room (#5378). Labels stay attached to their objects.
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
            // The room is authored for the lens, not for a window: the home shot shows the same
            // slice of it, top to bottom, at every aspect. What the chrome covers goes to the SDK
            // as `contentPadding`, which makes the area left free the lens's whole field — so on
            // a phone held sideways, where the scene runs under the glass (#4310), the clock, the
            // stools and their pools are drawn above the controls instead of behind them (#4326),
            // and follow the settings sheet up.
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
                // Keep the hand-built room where it was authored — auto-centring would reframe the
                // scene and break the deterministic camera below.
                autoCenterContent = false,
                // Low and pulled in: ~22° above the floor at the stools, framing the comparison
                // pair in the lower half and the wall clock in the upper half. Seen high and far
                // (the v1 framing), a floor pool degenerates into a sliver and can never read.
                //
                // Orbit is completely free — no yaw clamp (#3802 reworked: an earlier revision
                // bounded the reachable yaw, which read as a bug, a camera that "bumps" into an
                // invisible wall). The "Shadow" / "No shadow" labels hide instead — see
                // `labelsVisible`.
                cameraManipulator = cameraManipulator,
            ) {
                // Read the hop clock HERE, inside the content lambda, not in the demo body: this
                // lambda is its own recomposition scope, so the per-frame state change re-executes
                // only the scene nodes — never the scaffold, top bar, or settings sheet (the
                // GeometryDemo spin pattern).
                val hopHeight = DemoMath.bounceHeight(bounceElapsedNanos)

                // Directional key light for shape and specular — deliberately NOT a shadow caster.
                // The ONLY grounding cue on screen must be the contact shadow, so a real cast
                // shadow would muddy the with/without comparison.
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
                // 4 m tall: with the scene under the title band, the top of the frame reaches
                // about 3 m up the wall from the home shot.
                PlaneNode(
                    size = Size(x = ROOM_WIDTH_METERS, y = 4f, z = 0f),
                    normal = Direction(z = 1f),
                    position = Position(x = 0f, y = 2f, z = WALL_Z),
                    materialInstance = wallMaterial,
                )

                // ── The hero comparison: a grounded bouncer vs a floating twin ────────────────
                // LEFT — grounded, and it BOUNCES to strike the floor. The pool tracks the hop:
                // full-strength and tight at contact, dimmer and wider at the top (ambient-occlusion
                // physics). That coupling is what makes this stool read as LANDING ON the floor.
                if (shadowsEnabled) {
                    // The pool follows the light's ground projection as the stool lifts (ball-in-a-box):
                    // centred and tight at contact, drifted out from under the stool at the top of the
                    // hop. This slide — not the dim/spread alone — is what sells "landing on" vs
                    // "floating"; the shadowless twin gives the eye nothing equivalent to track.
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
                        position = Position(x = -STOOL_HALF_SPACING + slideX, y = 0f, z = STOOLS_Z + slideZ),
                        scale = Scale(DemoMath.groundingSpread(hopHeight)),
                    )
                }
                groundedStool?.let {
                    ModelNode(
                        modelInstance = it,
                        scaleToUnits = STOOL_SIZE_METERS,
                        // Origin on the base, so `y` is the gap between the stool and the floor.
                        centerOrigin = Position(y = -1f),
                        position = Position(x = -STOOL_HALF_SPACING, y = hopHeight, z = STOOLS_Z),
                        rotation = STOOL_FACING,
                        autoAnimate = false,
                    )
                }
                // RIGHT — the floating twin. It does NOT bounce to the floor: it hovers high and
                // bobs slowly (DemoMath.floatHoverY), clearly aloft, with no contact shadow. The
                // floating is carried by the stool's own MOTION — hovering high, never landing — so the
                // absent shadow reads as "it's in the air", not "the shadow is missing" (#2740). This
                // is the positive, kinetic cue an identically-hopping shadowless stool could never give.
                floatingStool?.let {
                    ModelNode(
                        modelInstance = it,
                        scaleToUnits = STOOL_SIZE_METERS,
                        centerOrigin = Position(y = -1f),
                        // floatHoverY is the hover height of the subject's CENTRE.
                        position = Position(
                            x = STOOL_HALF_SPACING,
                            y = DemoMath.floatHoverY(bounceElapsedNanos) - STOOL_HEIGHT_METERS / 2f,
                            z = STOOLS_Z,
                        ),
                        rotation = STOOL_FACING,
                        autoAnimate = false,
                    )
                }

                // #3802: the room is built and lit for a roughly head-on view, so orbiting toward
                // broadside collapses the two billboards' screen-space projections until "Shadow" /
                // "No shadow" merge into one illegible blob. Orbit stays completely free — a yaw
                // clamp read as a bug and was removed — so instead the labels hide once the camera
                // has turned far enough from front-on to start overlapping, and reappear the
                // moment it comes back. `TextNode` shares its material — `image_texture.filamat` —
                // with every `ImageNode`/`BillboardNode` in the SDK, and that material exposes only
                // a `texture` sampler, no alpha uniform (see the .mat source), so a continuous
                // per-instance fade is not available without widening a material used far outside
                // this demo; visibility is the documented fallback, set once on the parent node.
                Node(isVisible = labelsVisible) {
                    listOf(
                        Position(
                            -STOOL_HALF_SPACING,
                            hopHeight + CONTACT_GROUNDED_LABEL_LIFT_METERS,
                            STOOLS_Z,
                        ) to groundedLabel,
                        Position(
                            STOOL_HALF_SPACING,
                            DemoMath.floatHoverY(bounceElapsedNanos) - STOOL_HEIGHT_METERS / 2f +
                                CONTACT_FLOATING_LABEL_LIFT_METERS,
                            STOOLS_Z,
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
 * The wall clock's own beat: the preset picker for its pool, anchored on screen next to the thing
 * it controls, with a one-line verdict for the preset in force.
 *
 * **Why this is not a settings-sheet row (#2740 follow-up).** The picker used to live in the
 * sheet, which failed the clock twice. The sheet's scrim dims the scene, so the wall pool could
 * never be watched *while* being changed — a sequential, half-blind comparison, the very flaw
 * the stool pair was redesigned to escape. And sitting among the global controls it read as
 * global, while it only ever drove [wallContext] — the clock's pool, never the two stools a viewer
 * takes to be the subject. The previous mitigation was to rename it "TV wall preset": a label
 * patch over a scope mismatch. Anchoring the control in the clock's half of the frame makes the
 * scope self-evident and the A/B live, and it takes the settings sheet from four controls down
 * to three.
 *
 * **Why every preset gets a verdict, not just the wrong ones.** A caption that appeared only
 * for a mis-set preset would communicate by *absence* — and an absence reads as nothing at
 * all. Each preset states what it costs on a wall, so switching to `Floor` teaches ("too dark,
 * too round — a sticker") rather than merely looking different.
 *
 * Like [GroundingLegend], this is anchored to the *frame*, not to the clock's projected position:
 * the camera is an orbit manipulator, so any drag moves the clock under a fixed overlay. It sits
 * in the upper half because the home framing puts the clock there.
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
                    label = { Text(if (context == ContactShadowContext.TableTop) "Table" else context.name) },
                )
            }
        }
        Spacer(modifier = Modifier.height(SceneViewTokens.Space.sm))
        Text(
            text = stringResource(wallContext.wallVerdictRes()),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * The one-line verdict shown under the picker for each preset, phrased as what that preset
 * costs *on a wall* — see [WallShadowBeat] for why all three are covered.
 *
 * Exhaustive `when` on purpose: a new [ContactShadowContext] must fail this compile rather
 * than ship a chip with no verdict under it.
 *
 * **The Wall verdict is worded to the measurement, not to the ambition (#2957).** It used to
 * promise "a faint, wide halo below the panel". Device QA sampled the wall against the
 * detected panel bbox and the pool is real but *narrow*: 18.6/255 darker in the first 70 px
 * under a 314 px-tall panel, 0.4 at 70–130 px, 0.0 beyond — and ~12 levels of the same
 * darkening sits above the panel too. "Wide" therefore described something a viewer looking
 * for it cannot find, and a caption whose cue is not on screen teaches nothing (#2740). The
 * wording now names the cue that *is* visible — the thin band of shade against the panel's
 * lower edge — and states what it buys: the panel reads as pressed against the wall.
 */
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
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = shadowsEnabled,
                onValueChange = onShadowsEnabledChange,
            ),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            stringResource(R.string.contact_shadow_toggle),
            style = MaterialTheme.typography.bodyMedium
        )
        Switch(checked = shadowsEnabled, onCheckedChange = null)
    }
    Spacer(modifier = Modifier.height(SceneViewTokens.Space.sm))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = motionEnabled,
                onValueChange = onMotionEnabledChange,
            ),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            stringResource(R.string.contact_shadow_motion_toggle),
            style = MaterialTheme.typography.bodyMedium
        )
        Switch(checked = motionEnabled, onCheckedChange = null)
    }
    Spacer(modifier = Modifier.height(SceneViewTokens.Space.sm))
    LabeledSlider(
        label = stringResource(R.string.contact_shadow_intensity_label),
        value = intensityFactor,
        onValueChange = onIntensityFactorChange,
        valueRange = SHADOW_INTENSITY_RANGE,
        valueText = formatShadowIntensityFactor(intensityFactor),
    )
}

/**
 * Track bounds of the intensity slider, as a multiplier on each pool's per-context opacity.
 *
 * The top of the track is deliberately above `1f`: the control exists to over- and under-drive
 * the context preset, so it has to reach past the preset's own value. `1f` — the default — is
 * therefore two thirds along the track, not at its end.
 */
internal val SHADOW_INTENSITY_RANGE = 0f..1.5f

/**
 * Renders [factor] as the multiplier it is (`1.00×`), not as a percentage.
 *
 * The readout used to be `"${(factor * 100).toInt()}%"`, which put a flat `100%` on screen while
 * the thumb sat visibly short of the track end — the range runs to `1.5`, so `100%` is two thirds
 * along (#3372). A bare percentage promises that its maximum is `100`, and this quantity's is not:
 * the slider boosts *past* the context preset. Naming the value `×` instead keeps the headroom the
 * control was built for and makes a thumb short of the end self-explanatory rather than broken —
 * the end of the track now reads `1.50×`, which is exactly what it is.
 *
 * [Locale.US] rather than the device locale, for the same reason `LabeledSlider` formats that way:
 * these readouts sit beside API values a reader is meant to copy into code, and a decimal comma
 * would not round-trip through `toFloat()`.
 */
internal fun formatShadowIntensityFactor(factor: Float): String =
    String.format(Locale.US, "%.2f", factor) + MULTIPLIER_SIGN

/** `×` U+00D7, set tight against the number — a multiplier sign is not a unit. */
private const val MULTIPLIER_SIGN = '×'

// ── Scene layout constants ────────────────────────────────────────────────────────────────

/**
 * The comparison subject: Nike Air Jordan 1 pair (makoto, CC-BY 4.0), normalized to +Z front,
 * base at y = 0, real size 30 cm — an iconic product whose grounded vs hovering contact shadow
 * reads at a glance.
 */
internal const val CONTACT_STOOL_ASSET = "models/air_jordan_1.glb"

/**
 * The wall subject: a modern station-style wall clock (Poly Haven, CC0), back at z = 0, facing +Z.
 */
internal const val CONTACT_CLOCK_ASSET = "models/polyhaven_wall_clock.glb"

/**
 * Real size of the Air Jordan 1 pair: 31.0 cm on its longest axis (`scaleToUnits`), 15.0 cm tall.
 */
internal const val STOOL_SIZE_METERS = 0.310f

/** Real height of the sneaker pair, metres: collar top when standing on the floor. */
internal const val STOOL_HEIGHT_METERS = 0.150f

/** Real footprint across, metres (longest horizontal dimension). */
internal const val STOOL_FOOTPRINT_METERS = 0.310f

/** Real depth of the pair, metres: heel to toe of the sneaker set forward, across both. */
internal const val STOOL_DEPTH_METERS = 0.251f

/**
 * Half the centre-to-centre spacing of the comparison pair, metres: 34 cm of floor between the
 * two real-size stools, so each reads as its own object.
 */
internal const val STOOL_HALF_SPACING = 0.28f

/** Z position of the comparison pair — pulled toward the camera, in front of the wall. */
internal const val STOOLS_Z = 0.28f

/** Turns the sneakers' three-quarter profile to the camera so silhouette and sole contact read. */
internal const val STOOL_FACING_DEGREES = 26f
private val STOOL_FACING = io.github.sceneview.math.Rotation(y = STOOL_FACING_DEGREES)

/**
 * Height of the "Shadow" label's centre above the base of the grounded pair, metres.
 *
 * Not the pair's height plus a gap: turned three-quarters, the pair is 25 cm deep, and the camera
 * looks down on it at about 20°. The sneaker set back rises on screen above the collar of the one
 * in front, and a label centred over the pair, 7 cm above its top, sat on that far collar. The
 * lift is what keeps the label's bottom edge a clear degree above every top corner of the pair, at
 * every height of the hop, from the home shot — and still clear from the strip shot.
 */
internal const val CONTACT_GROUNDED_LABEL_LIFT_METERS = 0.32f

/**
 * Height of the "No shadow" label's centre above the base of the floating pair, metres. The pair
 * hovers near the camera's height, so its depth hardly rises on screen and it needs less lift
 * than the grounded one; more would put the label against the clock's pool on the wall behind.
 */
internal const val CONTACT_FLOATING_LABEL_LIFT_METERS = 0.27f

/** Height of the "Shadow" / "No shadow" labels, metres. */
internal const val CONTACT_LABEL_HEIGHT_METERS = 0.09f

/** Z of the back wall, metres. The clock and its pool sit a centimetre or two in front of it. */
internal const val WALL_Z = -1.55f

/**
 * The clock: its outer diameter, both ways — the scan's real 32 cm (it used to be blown up to
 * 60 cm, twice its size, 2026-11-29 review) — and the height of its centre above the floor,
 * metres.
 */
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
 * Width of the back wall and side of the square floor, metres. Wide enough that neither ends
 * inside the frame, so the room never reads as a set standing in the void. The upright shot sees
 * under 4 m of the wall; on a phone held sideways the lens's vertical field is the band above the
 * controls alone, the frame is eight times as wide as that band — 25 m of wall — and wider still
 * while the settings sheet is dragged up and the band shrinks.
 */
private const val ROOM_WIDTH_METERS = 80f

/**
 * Travel direction of the directional key light — also the axis the grounded pool projects
 * along ([DemoMath.groundingShadowOffset]). The light and the shadow's slide are driven from
 * this single value so they can never drift out of agreement.
 */
private val KEY_LIGHT_DIRECTION = Direction(-0.35f, -1f, -0.4f)

/**
 * Side of the grounded stool's square shadow quad, metres. About twice the stool's footprint
 * ([STOOL_FOOTPRINT_METERS]) — the Floor gradient fades out well before the quad
 * edge, so the dark core hugs the base — while keeping the pool clear of the shadowless twin at
 * [STOOL_HALF_SPACING], including at the peak of the hop, where it has slid furthest out from
 * under its own stool. Only the grounded stool has a quad; the comparison depends on the twin's
 * floor staying bare.
 */
internal const val SHADOW_QUAD_METERS = 0.46f

/** Camera eye — see the comment at its `rememberCameraManipulator` call site. */
/**
 * What "Reset demo" in the Contact Shadow Preview restores (#3728), held outside the composable
 * so the reset can be tested without a GPU.
 *
 * [reset] brings the scene back to its entry state — shadows on, intensity 1×, the Wall preset,
 * the hop clock at ground contact — and sends the camera home by bumping [cameraHomeGeneration],
 * which the orbit manipulator is keyed on. It deliberately leaves [motionEnabled] alone: "Bounce
 * motion" is a viewing preference, not demo state, and turning it back on without a word was the
 * other half of the bug.
 */
@Stable
internal class ContactShadowDemoState {
    var shadowsEnabled by mutableStateOf(true)

    /** The "Bounce motion" toggle. Survives [reset]. */
    var motionEnabled by mutableStateOf(true)

    /**
     * Multiplier on each pool's per-context opacity (1.0 = the context's own value). The v1
     * slider was a shared absolute value initialised from the Wall preset, which silently
     * weakened the floor pool (0.38 < 0.55) before the user touched anything.
     */
    var intensityFactor by mutableFloatStateOf(1f)
    var wallContext by mutableStateOf(ContactShadowContext.Wall)

    /**
     * Accumulated hop-loop time. Written only from the frame loop / reset callbacks — never
     * during composition.
     */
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

internal val CONTACT_CAMERA_EYE = Position(x = 0.0f, y = 1.06f, z = 2.55f)

/**
 * Camera orbit target — see the comment at its `rememberCameraManipulator` call site. Also the
 * front-on reference the "Shadow" / "No shadow" labels fade around (#3802): [CONTACT_CAMERA_EYE] sits at
 * `0°` yaw in [CONTACT_CAMERA_EYE]/[CONTACT_CAMERA_TARGET]'s convention, which is why [contactShadowLabelsVisible]
 * passes `referenceYawDegrees = 0f`.
 */
internal val CONTACT_CAMERA_TARGET = Position(x = 0.0f, y = 0.72f, z = -0.35f)

/** Where the home shot stands, what it looks at and through which lens. */
internal class ContactShadowShot(val eye: Position, val target: Position, val focalLengthMm: Double)

/**
 * The home shot: the authored one, or its [strip] version for a phone held sideways (#4326).
 *
 * There the free area is a band above the controls a third of the window tall, and the lens's
 * vertical field is spent on that band alone: at 28 mm from the authored eye the horizontal field
 * passes 135° and the room is a small picture stretched towards the ends of a very wide one. The
 * strip shot stands further back on the same line of sight, behind a longer lens — the same
 * slice of the room top to bottom, from the front of the grounded stool's pool to above the clock,
 * with the far wall larger against the stools in front of it and a field near 100°. Stepping back
 * rather than only zooming in is what keeps the stools in: from the authored eye they sit too far
 * below the clock for a longer lens to hold both.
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
private const val STRIP_CAMERA_PULL_BACK = 1.92f

/** The strip shot's lens: the pool's front edge just inside the bottom of the band. */
private const val STRIP_FOCAL_LENGTH_MM = 72.0
