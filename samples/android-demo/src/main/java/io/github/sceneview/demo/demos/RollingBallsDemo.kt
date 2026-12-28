@file:OptIn(io.github.sceneview.ExperimentalSceneViewApi::class)

package io.github.sceneview.demo.demos

import android.view.MotionEvent
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.rounded.ScreenRotationAlt
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.google.android.filament.Colors
import com.google.android.filament.LightManager
import com.google.android.filament.MaterialInstance
import com.google.android.filament.View
import io.github.sceneview.Aabb
import io.github.sceneview.CameraFit
import io.github.sceneview.FrameRatePolicy
import io.github.sceneview.SceneScope
import io.github.sceneview.SceneView
import io.github.sceneview.SurfaceType
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.DockItem
import io.github.sceneview.demo.LocalDemoChromeTopInset
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demoFreeAspect
import io.github.sceneview.demo.demoSceneFrame
import io.github.sceneview.demo.demoSideWidth
import io.github.sceneview.demo.demoStudioBackdrop
import io.github.sceneview.demo.demos.internal.TrayBallDrag
import io.github.sceneview.demo.demos.internal.TrayMotion
import io.github.sceneview.demo.demos.internal.TrayMotion.Tilt
import io.github.sceneview.demo.demos.internal.TrayStage
import io.github.sceneview.demo.isDemoShortAndNarrow
import io.github.sceneview.demo.isDemoSideLayout
import io.github.sceneview.demo.recenterDockItem
import io.github.sceneview.demo.rememberCameraRecenter
import io.github.sceneview.demo.rememberFirstFrameState
import io.github.sceneview.demo.theme.LocalStageChrome
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.ui.DemoChoiceChip
import io.github.sceneview.demo.ui.GlassChip
import io.github.sceneview.demo.ui.ScrollingChipRow
import io.github.sceneview.environment.rememberHDREnvironment
import io.github.sceneview.fitCameraToBounds
import io.github.sceneview.gesture.CameraGestureDetector
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Size
import io.github.sceneview.math.Transform
import io.github.sceneview.node.ContactShadowFootprint
import io.github.sceneview.node.CubeNode as CubeNodeImpl
import io.github.sceneview.node.FloorProvider
import io.github.sceneview.node.Node as NodeImpl
import io.github.sceneview.node.PhysicsBody
import io.github.sceneview.node.SphereNode as SphereNodeImpl
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberRenderInvalidator
import io.github.sceneview.rememberView
import io.github.sceneview.utils.screenToRay
import io.github.sceneview.verticalFovDegreesForFocalLength
import io.github.sceneview.sample.ui.LabeledSlider
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

// Rules this screen holds to:
//  - One SceneView for the life of the screen. Reset and every drop change the *bodies*, never the
//    scene, so there is no teardown frame to show black and no camera jump.
//  - Dragging the board tips it, and the balls roll (the first thing anyone tries). The drag
//    writes a target tilt synchronously; each rendered frame eases the board towards it and hands
//    the physics the gravity of the tilt that frame *shows* — see [TrayMotion].
//  - What changes the scene lives on the scene. The ball to drop sits in the bottom band, Tilt,
//    Wood and Reset in the dock, where their effect is visible as it happens; a tap on the board
//    drops a ball right there. The settings sheet — which covers the board — keeps what is read or
//    fine-tuned.
//  - The camera frames the board in the viewport it actually gets, and the orbit cannot go under it.
//    Whatever comes and goes during a gesture is drawn over the scene, never in a band that sizes it.

/** What a ball is made of — three contrasting behaviours, told apart at a glance by their finish. */
private enum class BallKind(
    @StringRes val labelRes: Int,
    val radius: Float,
    /** Bounce kept on the floor and the rails; a contact takes the lower of the pair's two. */
    val restitution: Float,
    /** Rolling resistance, as a share of the ball's weight: how soon a rolling ball comes to rest. */
    val rollingResistance: Float,
    /** Relative mass for ball-to-ball impulses: steel scatters rubber, not the reverse. */
    val mass: Float,
    /** Dot on the material chip. */
    val swatch: Color,
) {
    Rubber(
        R.string.demo_rolling_balls_ball_rubber, 0.075f, 0.82f, 0.03f, 1f,
        TrayStage.ROLLING_RUBBER_COLORS.first(),
    ),
    Steel(R.string.demo_rolling_balls_ball_steel, 0.06f, 0.35f, 0.008f, 4f, TrayStage.STEEL_COLOR),
    Brass(R.string.demo_rolling_balls_ball_brass, 0.062f, 0.52f, 0.009f, 3.2f, TrayStage.BRASS_COLOR),
    Glass(R.string.demo_rolling_balls_ball_glass, 0.065f, 0.5f, 0.012f, 1.6f, TrayStage.GLASS_COLOR),
    // The heaviest ball on the board: a dull thud, and a mirror finish.
    Gold(R.string.demo_rolling_balls_ball_gold, 0.07f, 0.25f, 0.01f, 6f, TrayStage.GOLD_COLOR),
}

/**
 * One ball on the board. [id] is unique for the screen's life, so a Compose key is never reused;
 * [tint] picks a rubber ball's colour from [TrayStage.ROLLING_RUBBER_COLORS].
 */
private data class TrayBall(
    val id: Int,
    val kind: BallKind,
    val start: Position,
    val velocity: Position = Position(0f),
    val tint: Int = 0,
)

/**
 * The tilt the board *shows*, and the node that shows it. Plain fields, not Compose state: they
 * are written once per rendered frame by `onFrame` and read by the touch handler, and neither
 * needs a recomposition.
 */
private class BoardMotion {
    var rendered: Tilt = Tilt.LEVEL
    var timeConstant: Float = TrayMotion.FOLLOW_SECONDS
    var pivot: NodeImpl? = null

    /** Where the camera looks: the drag is turned by the camera's azimuth around it. */
    var aim: Position = Position(0f)
    private var previousFrame = 0L

    /** Seconds since the previous rendered frame, capped so a paused screen does not lurch. */
    fun frameSeconds(nanos: Long): Float {
        val elapsed = if (previousFrame == 0L) 0L else (nanos - previousFrame).coerceIn(0L, 100_000_000L)
        previousFrame = nanos
        return elapsed / 1e9f
    }
}

/**
 * Rolling Balls — a wooden tilt board of balls to drop, tip and knock over (#3820, #4083).
 *
 * The retired `physics` deep link lands here
 * ([io.github.sceneview.demo.DeepLinkRouter.DEMO_ID_ALIASES]).
 *
 * [PhysicsBody] supplies gravity and the floor bounce; this sample adds mass-weighted
 * sphere contacts, per-material bounce and rolling, and the board's rails, because
 * PhysicsNode has no body-to-body collision API.
 */
@Composable
fun RollingBallsDemo(onBack: () -> Unit) {
    val simulation = remember { DemoCollisionReplay() }
    val balls = remember { mutableStateListOf<TrayBall>().apply { addAll(openingBalls(firstId = 0)) } }
    var nextId by remember { mutableIntStateOf(balls.size) }
    var dropCount by remember { mutableIntStateOf(0) }
    var selectedKind by remember { mutableStateOf(BallKind.Rubber) }
    var boardFinish by remember { mutableStateOf(TrayStage.BoardFinish.MapleWalnut) }
    var liveBodyCount by remember { mutableIntStateOf(0) }
    var collisions by remember { mutableIntStateOf(0) }

    // Whether the simulation still has visible work, measured from the bodies (#3718). Every
    // change of population or slope re-arms it, so the screen renders continuously exactly while
    // something moves and parks on demand once the board is still.
    var simulationMoving by remember { mutableStateOf(true) }
    val wake: () -> Unit = {
        simulation.restartSettle()
        simulationMoving = true
    }

    // ── Board tilt: gesture → target → rendered → gravity ──────────────────
    // The drag, the sliders, Level and Reset all write [tiltTarget], synchronously. The board
    // follows it frame by frame in `onFrame`, which rotates the pivot and hands the simulation
    // the gravity of that same rendered tilt — see [TrayMotion] for why each step is there.
    var tiltTarget by remember { mutableStateOf(Tilt.LEVEL) }
    // True while the rendered board has not caught up with the target: keeps frames coming.
    var tiltMoving by remember { mutableStateOf(false) }
    val motion = remember { BoardMotion() }
    val showTilt: (Tilt) -> Unit = { tilt ->
        motion.pivot?.rotation = Rotation(x = tilt.pitch, z = tilt.roll)
        simulation.gravity = trayLocalGravity(tilt.pitch, tilt.roll)
        simulation.restartSettle()
    }
    val setTilt: (Tilt, Float) -> Unit = { tilt, timeConstant ->
        val clamped = TrayMotion.clamp(tilt)
        if (clamped != tiltTarget) {
            tiltTarget = clamped
            motion.timeConstant = timeConstant
            tiltMoving = true
        }
    }

    // `tiltEnabled` swaps what a one-finger drag over the board does: ON (the default) it tips the
    // board, OFF it orbits the camera. A drag that starts on a ball always picks the ball up
    // (#4180) — see `trayTouch` below. The angles survive the toggle.
    var tiltEnabled by remember { mutableStateOf(true) }
    // The gesture hint shows until the first drag of the current mode, and again when Tilt flips.
    var hintDismissed by remember { mutableStateOf(false) }

    // Recenter: the opening shot again, balls and board as they are. The tray manipulator is
    // built again around the current fit; `SceneView` glides to it from the user's orbit.
    val recenter = rememberCameraRecenter()
    // Reset: the opening shot again, camera included, on a level board, with fresh ids so every body
    // is rebuilt from its start pose. Snapped, not eased, so the cue's first roll never runs downhill.
    // The scene itself is untouched — nothing is torn down, so nothing can show black.
    val reset: () -> Unit = {
        recenter.recenter()
        tiltTarget = Tilt.LEVEL
        motion.rendered = Tilt.LEVEL
        tiltMoving = false
        showTilt(Tilt.LEVEL)
        balls.clear()
        simulation.resetCounters()
        val opening = openingBalls(firstId = nextId)
        nextId += opening.size
        balls.addAll(opening)
        dropCount = 0
        wake()
    }
    // Drop: [count] balls of [kind], at [at] (board frame) or on a golden-angle spiral over the
    // board, so consecutive drops never stack on one another. Past the cap the oldest ball makes room.
    val drop: (BallKind, Int, Position?) -> Unit = { kind, count, at ->
        repeat(count) { k ->
            if (balls.size >= PHYSICS_MAX_BODIES) balls.removeAt(0)
            val spot = at ?: dropPosition(dropCount)
            val start = Position(spot.x, spot.y + (k / 5) * PHYSICS_DROP_LAYER, spot.z)
            balls.add(TrayBall(nextId, kind, start, tint = dropCount))
            nextId++
            dropCount++
        }
        wake()
    }

    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    // Studio stage (#3820): the studio HDR lights the board and is what the chrome and the glass
    // mirror, without its photograph competing with the balls (#4089). The scene draws no sky: it
    // is transparent over a Compose gradient, which follows light and dark like the rest of the app.
    val studioLight = rememberHDREnvironment(
        environmentLoader,
        "environments/studio_2k.hdr",
        createSkybox = false,
    ) ?: rememberEnvironment(environmentLoader, isOpaque = false)
    val renderInvalidator = rememberRenderInvalidator()
    val view = rememberView(engine)
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    // Soft shadows (`DPCF`) keep balls grounded on the wood, while an edge-less `ContactShadow`
    // puddle sits below the tilting tray.
    LaunchedEffect(view) {
        view.setShadowType(View.ShadowType.DPCF)
        renderInvalidator.requestRender()
    }
    val cameraNode = rememberCameraNode(engine)
    val firstFrame = rememberFirstFrameState(engine)
    val board = rememberBoardMaterials(materialLoader)
    LaunchedEffect(board, boardFinish) {
        board.applyFinish(boardFinish)
        renderInvalidator.requestRender()
    }

    // ── One finger on the board (#4180) ──────────────────────────────────────
    // Routed through the SceneView's raw touch callback rather than a Compose layer over it, so
    // one gesture can pick its owner on touch-down: a ball under the finger is picked up and
    // follows it across the board, released with the finger's speed; anywhere else the drag tips
    // the board (Tilt on) or falls through to the camera orbit (Tilt off). A touch that neither
    // grabs a ball nor travels past the touch slop is a tap, and drops a ball where it landed.
    val touchSlop = LocalViewConfiguration.current.touchSlop
    val grip = remember { TrayGrip() }
    val dropAt: (Float, Float) -> Unit = dropAt@{ x, y ->
        val tilt = motion.rendered
        val ray = view.screenToRay(x, y) ?: return@dropAt
        val hit = TrayBallDrag.projectOnPlane(
            TrayBallDrag.toTrayFrame(tilt.pitch, tilt.roll, ray.origin),
            TrayBallDrag.toTrayFrame(tilt.pitch, tilt.roll, ray.direction),
            PHYSICS_FLOOR,
        ) ?: return@dropAt
        val bound = PHYSICS_TRAY_SIZE / 2f - PHYSICS_RAIL_THICKNESS / 2f - selectedKind.radius
        if (abs(hit.x) > bound || abs(hit.z) > bound) return@dropAt
        drop(selectedKind, 1, Position(hit.x, PHYSICS_DROP_HEIGHT, hit.z))
        hintDismissed = true
    }
    val trayTouch: (MotionEvent) -> Boolean = trayTouch@{ event ->
        val tilt = motion.rendered
        // Tap tracking runs for every gesture, whoever owns it: the orbit keeps its drags, and a
        // tap in orbit mode still drops a ball.
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> grip.beginTap(event.x, event.y, event.eventTime)
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> grip.tapAlive = false
            MotionEvent.ACTION_MOVE -> if (grip.tapAlive) {
                if (hypot(event.x - grip.downX, event.y - grip.downY) > touchSlop) {
                    // A drag, whoever gets it — the board, a ball or the orbit: the hint is taken.
                    grip.tapAlive = false
                    hintDismissed = true
                }
            }
            MotionEvent.ACTION_UP -> if (
                grip.tapAlive && grip.owner != TrayGrip.Owner.Ball &&
                event.eventTime - grip.downTime <= PHYSICS_TAP_MILLIS
            ) {
                grip.tapAlive = false
                dropAt(event.x, event.y)
            }
        }
        val step = TrayBallDrag.pointerStep(
            event.actionMasked,
            event.getPointerId(event.actionIndex),
            grip.pointerId,
        )
        when (step) {
            TrayBallDrag.PointerStep.Begin -> {
                // A new gesture never inherits a grab: a ball still held from a gesture whose end
                // never arrived is set down first.
                if (simulation.heldId != null) simulation.release(Position(0f, 0f, 0f))
                grip.owner = TrayGrip.Owner.None
                grip.pointerId = null
                val ray = view.screenToRay(event.x, event.y) ?: return@trayTouch false
                val origin = TrayBallDrag.toTrayFrame(tilt.pitch, tilt.roll, ray.origin)
                val direction = TrayBallDrag.toTrayFrame(tilt.pitch, tilt.roll, ray.direction)
                val picked = TrayBallDrag.pickBall(
                    origin,
                    direction,
                    simulation.bodies.map { (id, body) ->
                        TrayBallDrag.Candidate(id, body.node.position, body.radius)
                    },
                )
                val body = picked?.let { simulation.bodies[it] }
                if (picked != null && body != null) {
                    val planeY = PHYSICS_FLOOR + body.radius + TrayBallDrag.HOLD_LIFT
                    val hit = TrayBallDrag.projectOnPlane(origin, direction, planeY)
                    val center = body.node.position
                    grip.owner = TrayGrip.Owner.Ball
                    grip.pointerId = event.getPointerId(0)
                    grip.planeY = planeY
                    grip.offsetX = if (hit != null) center.x - hit.x else 0f
                    grip.offsetZ = if (hit != null) center.z - hit.z else 0f
                    grip.velocity.clear()
                    grip.velocity.add(event.eventTime, center.x, center.z)
                    simulation.hold(picked, Position(center.x, planeY, center.z))
                    hintDismissed = true
                    wake()
                    true
                } else if (tiltEnabled) {
                    grip.owner = TrayGrip.Owner.Tilt
                    grip.pointerId = event.getPointerId(0)
                    grip.lastX = event.x
                    grip.lastY = event.y
                    true
                } else {
                    false
                }
            }
            // The owning finger's own coordinates, never index 0: with a second finger down,
            // index 0 may be the other one.
            TrayBallDrag.PointerStep.Follow -> when (grip.owner) {
                TrayGrip.Owner.Ball -> {
                    val index = grip.pointerId?.let { event.findPointerIndex(it) } ?: -1
                    val ray = if (index >= 0) view.screenToRay(event.getX(index), event.getY(index)) else null
                    val hit = ray?.let {
                        TrayBallDrag.projectOnPlane(
                            TrayBallDrag.toTrayFrame(tilt.pitch, tilt.roll, it.origin),
                            TrayBallDrag.toTrayFrame(tilt.pitch, tilt.roll, it.direction),
                            grip.planeY,
                        )
                    }
                    if (hit != null) {
                        val x = hit.x + grip.offsetX
                        val z = hit.z + grip.offsetZ
                        grip.velocity.add(event.eventTime, x, z)
                        val (vx, vz) = grip.velocity.velocity(event.eventTime)
                        simulation.moveHeld(Position(x, grip.planeY, z), Position(vx, 0f, vz))
                        wake()
                    }
                    true
                }
                TrayGrip.Owner.Tilt -> {
                    val index = grip.pointerId?.let { event.findPointerIndex(it) } ?: -1
                    if (index >= 0) {
                        val x = event.getX(index)
                        val y = event.getY(index)
                        // Within the touch slop the gesture may still be a tap: the board holds
                        // still, and the drag starts from where the slop was crossed.
                        if (!grip.tapAlive) {
                            val eye = cameraNode.worldPosition
                            val aim = motion.aim
                            setTilt(
                                TrayMotion.dragTarget(
                                    tiltTarget,
                                    dxPx = x - grip.lastX,
                                    dyPx = y - grip.lastY,
                                    cameraYawRadians = TrayMotion.cameraYaw(eye.x, eye.z, aim.x, aim.z),
                                ),
                                TrayMotion.FOLLOW_SECONDS,
                            )
                        }
                        grip.lastX = x
                        grip.lastY = y
                    }
                    true
                }
                TrayGrip.Owner.None -> false
            }
            // The owning finger lifted — even with another finger still down — or the system
            // cancelled the gesture: the grab ends there.
            TrayBallDrag.PointerStep.End, TrayBallDrag.PointerStep.Cancel -> {
                val owner = grip.owner
                grip.owner = TrayGrip.Owner.None
                grip.pointerId = null
                if (owner == TrayGrip.Owner.Ball) {
                    // A lift throws with the finger's speed; a cancel sets the ball down in place.
                    val (vx, vz) = if (step == TrayBallDrag.PointerStep.End) {
                        grip.velocity.velocity(event.eventTime)
                    } else {
                        0f to 0f
                    }
                    simulation.release(Position(vx, 0f, vz))
                    wake()
                }
                owner != TrayGrip.Owner.None
            }
            // A second finger while a ball or the tilt owns the gesture is ignored and the gesture
            // stays with its owner; with nothing owned, the orbit gets it.
            TrayBallDrag.PointerStep.Ignore -> grip.owner != TrayGrip.Owner.None
        }
    }

    DemoScaffold(
        title = stringResource(R.string.demo_rolling_balls_title),
        onBack = onBack,
        firstFrameRendered = firstFrame.rendered,
        themedStage = true,
        // The dock's Reset plays the scene again as it is set. This one also puts the settings back.
        onResetSettings = {
            selectedKind = BallKind.Rubber
            boardFinish = TrayStage.BoardFinish.MapleWalnut
            tiltEnabled = true
            hintDismissed = false
            reset()
        },
        // Single scrollable row of ball finishes + burst cascade; Tilt, Wood and Reset live in
        // the dock so portrait screens keep generous vertical breathing room around the tray.
        bottomOverlay = {
            ScrollingChipRow(modifier = Modifier.align(Alignment.CenterHorizontally)) {
                BallKind.entries.forEach { kind ->
                    GlassChip(
                        label = stringResource(kind.labelRes),
                        selected = kind == selectedKind,
                        swatch = kind.swatch,
                        toggle = false,
                        onClick = {
                            selectedKind = kind
                            drop(kind, 1, null)
                        },
                    )
                }
                GlassChip(
                    label = stringResource(R.string.demo_rolling_balls_burst),
                    selected = false,
                    icon = Icons.Outlined.AutoAwesome,
                    toggle = false,
                    onClick = {
                        listOf(
                            BallKind.Brass,
                            BallKind.Glass,
                            BallKind.Rubber,
                            BallKind.Steel,
                            BallKind.Rubber,
                        ).forEach { kind -> drop(kind, 1, null) }
                    },
                )
            }
        },
        dock = listOf(
            DockItem(
                icon = Icons.Rounded.ScreenRotationAlt,
                label = stringResource(R.string.demo_rolling_balls_tilt_drag),
                selected = tiltEnabled,
                toggle = true,
                onClick = {
                    tiltEnabled = !tiltEnabled
                    hintDismissed = false
                },
            ),
            DockItem(
                icon = Icons.Outlined.Palette,
                label = stringResource(R.string.demo_rolling_balls_board_chip),
                onClick = { boardFinish = boardFinish.next },
            ),
            DockItem(
                icon = Icons.AutoMirrored.Outlined.Undo,
                label = stringResource(R.string.demo_rolling_balls_reset),
                onClick = reset,
            ),
            recenterDockItem(recenter),
        ),
        controls = {
            @OptIn(ExperimentalLayoutApi::class)
            Text(
                pluralStringResource(R.plurals.demo_rolling_balls_count_balls, liveBodyCount, liveBodyCount) + " · " +
                    pluralStringResource(R.plurals.demo_rolling_balls_count_bounces, collisions, collisions),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            HintText(
                text = stringResource(R.string.demo_rolling_balls_explainer),
                modifier = Modifier.padding(top = SceneViewTokens.Space.xs),
            )
            Spacer(modifier = Modifier.height(SceneViewTokens.Space.sm))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
                verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs),
            ) {
                OutlinedButton(
                    onClick = { drop(selectedKind, 10, null) },
                    shape = CircleShape,
                ) {
                    Text(
                        stringResource(R.string.demo_rolling_balls_drop_ten),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                OutlinedButton(
                    enabled = !tiltTarget.isLevel,
                    onClick = { setTilt(Tilt.LEVEL, TrayMotion.LEVEL_SECONDS) },
                    shape = CircleShape,
                ) {
                    Text(
                        stringResource(R.string.demo_rolling_balls_tilt_level),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            SettingsSection(stringResource(R.string.demo_rolling_balls_board_label))
            ScrollingRow(Modifier.selectableGroup()) {
                TrayStage.BoardFinish.entries.forEach { finish ->
                    val labelRes = when (finish) {
                        TrayStage.BoardFinish.MapleWalnut -> R.string.demo_rolling_balls_board_maple
                        TrayStage.BoardFinish.SmokedOak -> R.string.demo_rolling_balls_board_smoked
                        TrayStage.BoardFinish.HinokiEbony -> R.string.demo_rolling_balls_board_hinoki
                    }
                    DemoChoiceChip(
                        label = stringResource(labelRes),
                        selected = boardFinish == finish,
                        onClick = { boardFinish = finish },
                    )
                }
            }
            SettingsSection(stringResource(R.string.demo_rolling_balls_tilt_label))
            // The sliders mirror the drag rather than replacing it: they are what a screen reader
            // can operate, and they give the exact angle the drag can only approximate.
            LabeledSlider(
                label = stringResource(R.string.demo_rolling_balls_tilt_pitch),
                value = tiltTarget.pitch,
                onValueChange = { setTilt(tiltTarget.copy(pitch = it), TrayMotion.FOLLOW_SECONDS) },
                valueRange = -TrayMotion.MAX_TILT_DEGREES..TrayMotion.MAX_TILT_DEGREES,
                decimals = 0,
                unit = "°",
            )
            LabeledSlider(
                label = stringResource(R.string.demo_rolling_balls_tilt_roll),
                value = tiltTarget.roll,
                onValueChange = { setTilt(tiltTarget.copy(roll = it), TrayMotion.FOLLOW_SECONDS) },
                valueRange = -TrayMotion.MAX_TILT_DEGREES..TrayMotion.MAX_TILT_DEGREES,
                decimals = 0,
                unit = "°",
            )
        }
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val cover = demoSceneFrame().contentPadding
            val aspect = demoFreeAspect(maxWidth, maxHeight, cover)
            val framing = remember(aspect) { trayFraming(aspect) }
            // One manipulator for the life of the screen: it carries the user's orbit, and a
            // framing that changes under it — the sheet, a window resize — re-fits the board
            // around that orbit instead of snapping back to the opening shot.
            // Recenter is the one rebuild: a new instance at the current fit, the user's orbit
            // dropped, which `SceneView` glides to from the pose on screen.
            val manipulator = remember(recenter.generation) { TrayCameraManipulator(home = framing) }
            // Written once the composition is applied, never while it runs: a composition that
            // is thrown away must not have moved the camera.
            SideEffect {
                manipulator.framing = framing
                motion.aim = framing.target
                renderInvalidator.requestRender()
            }
            SceneView(
                modifier = Modifier.fillMaxSize().demoStudioBackdrop(cover),
                contentPadding = cover,
                engine = engine,
                view = view,
                modelLoader = modelLoader,
                materialLoader = materialLoader,
                environmentLoader = environmentLoader,
                environment = studioLight,
                cameraNode = cameraNode,
                surfaceType = SurfaceType.TextureSurface,
                isOpaque = false,
                // The rig is authored around the origin; re-centring it on its bounds would move
                // the board every time a ball flies up.
                autoCenterContent = false,
                onFrame = { nanos ->
                    firstFrame.onFrame(nanos)
                    // Board first, then physics, in the same frame: the balls always roll down the
                    // slope that is on screen, never the one of a frame ago.
                    val dt = motion.frameSeconds(nanos)
                    val target = tiltTarget
                    if (motion.rendered != target) {
                        motion.rendered = TrayMotion.follow(motion.rendered, target, dt, motion.timeConstant)
                        showTilt(motion.rendered)
                    }
                    tiltMoving = motion.rendered != target
                    // Step only once every ball on the list has registered its body, so a reset's
                    // opening shot always starts from the same complete population.
                    simulation.onFrame(nanos, playing = simulation.bodies.size == balls.size)
                    liveBodyCount = simulation.bodies.size
                    collisions = simulation.collisions
                    simulationMoving = simulation.isMoving
                },
                // The simulation is stepped from `onFrame`, which fires only *after* a frame
                // reached the surface — so it cannot be what keeps the loop awake (#3718). While
                // the board tips or something rolls the screen declares every vsync; a still board
                // hands it back to on-demand, where a drag, a drop or an orbit still repaints.
                frameRatePolicy = if (simulationMoving || tiltMoving) {
                    FrameRatePolicy.Continuous()
                } else {
                    FrameRatePolicy.OnDemand()
                },
                cameraManipulator = manipulator,
                renderInvalidator = renderInvalidator,
                onTouchEvent = { event, _ -> trayTouch(event) },
            ) {
                // Key light: high and to the front-left, so every ball throws a short shadow
                // towards the back-right of the board — the cue that tells a ball resting on the
                // wood from one in the air.
                LightNode(
                    type = LightManager.Type.DIRECTIONAL,
                    direction = io.github.sceneview.math.Direction(-0.35f, -1f, -0.45f),
                    apply = {
                        intensity(PHYSICS_KEY_LIGHT_LUX)
                        castShadows(true)
                    },
                    nodeApply = {
                        updateShadowOptions {
                            mapSize = PHYSICS_SHADOW_MAP_SIZE
                            shadowBulbRadius = PHYSICS_SHADOW_BULB_RADIUS
                            stable = true
                        }
                    },
                )
                // Edge-less procedural puddle far below the tray so the tilted board reads as
                // hovering smoothly above the backdrop without a hard-edged trapezoid.
                ContactShadow(
                    size = Size(PHYSICS_STAGE_SHADOW_QUAD, 0f, PHYSICS_STAGE_SHADOW_QUAD),
                    footprint = ContactShadowFootprint(
                        halfU = PHYSICS_STAGE_SHADOW_CORE_U,
                        halfV = PHYSICS_STAGE_SHADOW_CORE_V,
                        fade = PHYSICS_STAGE_SHADOW_FADE,
                        cornerRadius = PHYSICS_STAGE_SHADOW_CORE_V,
                    ),
                    position = Position(0f, PHYSICS_STAGE_FLOOR_Y, 0f),
                    intensity = if (isDark) SHADOW_INTENSITY_DARK else SHADOW_INTENSITY_LIGHT,
                )

                // Tilt pivot (#3621) — the board and every ball hang off this node, so the board
                // rotates as one rigid rig while the simulation stays in its own flat frame. Its
                // rotation is driven from `onFrame`, never from composition. The light and the
                // floor stay at the scene root: the room does not tip with the board.
                Node(apply = { motion.pivot = this }) {
                    TrayBoard(board)

                    for (ball in balls) {
                        key(ball.id) {
                            var nodeRef by remember { mutableStateOf<SphereNodeImpl?>(null) }
                            SphereNode(
                                radius = ball.kind.radius,
                                materialInstance = when (ball.kind) {
                                    BallKind.Rubber -> board.rubber[ball.tint.mod(board.rubber.size)]
                                    BallKind.Steel -> board.steel
                                    BallKind.Brass -> board.brass
                                    BallKind.Glass -> board.glass
                                    BallKind.Gold -> board.gold
                                },
                                position = ball.start,
                                apply = {
                                    isShadowCaster = true
                                    nodeRef = this
                                },
                            )
                            nodeRef?.let { node ->
                                DisposableEffect(node, simulation) {
                                    simulation.add(
                                        id = ball.id,
                                        kind = ball.kind,
                                        body = PhysicsBody(
                                            node = node,
                                            restitution = ball.kind.restitution,
                                            floorY = PHYSICS_FLOOR,
                                            radius = ball.kind.radius,
                                            initialVelocity = ball.velocity,
                                            // A floor provider keeps resting balls awake, so a
                                            // later impact or a new slope still moves them.
                                            floorProvider = FloorProvider { _, _, _, _ -> PHYSICS_FLOOR },
                                            gravity = simulation.gravity,
                                        ),
                                    )
                                    onDispose { simulation.remove(ball.id) }
                                }
                            }
                        }
                    }
                }
            }

            // Gesture hint, over the scene and not in the scaffold's bottom band (#4073): that band
            // sizes the area the board is framed in, so a hint leaving it on the first drag would
            // shift the board under the finger. It names what a drag does in the current mode and
            // leaves once the user has done it; flipping Tilt brings it back for the new mode.
            val side = isDemoSideLayout()
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (side) Modifier else Modifier.padding(cover)),
            ) {
                AnimatedVisibility(
                    visible = !hintDismissed && !isDemoShortAndNarrow(),
                    modifier = if (side) {
                        Modifier
                            .align(Alignment.TopEnd)
                            .width(demoSideWidth())
                            .padding(
                                top = LocalDemoChromeTopInset.current + SceneViewTokens.Space.xs,
                                start = SceneViewTokens.Space.md,
                                end = SceneViewTokens.Space.md,
                            )
                    } else {
                        Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = SceneViewTokens.Space.md, vertical = SceneViewTokens.Space.sm)
                    },
                    enter = fadeIn(SceneViewTokens.Motion.fade()),
                    exit = fadeOut(SceneViewTokens.Motion.fade()),
                ) {
                    Text(
                        text = stringResource(
                            if (tiltEnabled) R.string.demo_rolling_balls_tilt_hint
                            else R.string.demo_rolling_balls_orbit_hint,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = LocalStageChrome.current.onGlassMuted,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

/**
 * Every material of the board, created once for the life of the screen. The wood is one
 * procedural shader (`tray_wood`) in four instances, one per grain direction: a field cut along
 * X, frame pieces along X and along Z, and the rounded edges, whose cylinders are modelled along Y.
 * The balls and the floor use the demo's own `studio_pbr` / `studio_glass`: SceneView's stock
 * glTF-based material renders procedural spheres black.
 */
private class BoardMaterials(
    val field: MaterialInstance,
    val frameAlongX: MaterialInstance,
    val frameAlongZ: MaterialInstance,
    val frameAlongY: MaterialInstance,
    val steel: MaterialInstance,
    val brass: MaterialInstance,
    val glass: MaterialInstance,
    val gold: MaterialInstance,
    val rubber: List<MaterialInstance>,
) {
    val all: List<MaterialInstance>
        get() = listOf(this.field, frameAlongX, frameAlongZ, frameAlongY, steel, brass, glass, gold) + rubber

    fun applyFinish(finish: TrayStage.BoardFinish) {
        field.setSrgbColor("earlyColor", finish.fieldEarly)
        field.setSrgbColor("lateColor", finish.fieldLate)
        listOf(frameAlongX, frameAlongZ, frameAlongY).forEach { frame ->
            frame.setSrgbColor("earlyColor", finish.frameEarly)
            frame.setSrgbColor("lateColor", finish.frameLate)
        }
    }
}

@Composable
private fun rememberBoardMaterials(materialLoader: MaterialLoader): BoardMaterials {
    val materials = remember(materialLoader) {
        val wood = materialLoader.createMaterial("materials/tray_wood.filamat")
        val pbr = materialLoader.createMaterial("materials/studio_pbr.filamat")
        val glass = materialLoader.createMaterial("materials/studio_glass.filamat")
        fun woodPiece(early: Color, late: Color, rings: Float, axis: Position, offset: Position) =
            materialLoader.createInstance(wood).apply {
                setSrgbColor("earlyColor", early)
                setSrgbColor("lateColor", late)
                setParameter("grainAxis", axis.x, axis.y, axis.z)
                setParameter("grainOffset", offset.x, offset.y, offset.z)
                setParameter("ringDensity", rings)
                setParameter("roughness", TrayStage.WOOD_ROUGHNESS)
                setParameter("clearCoat", TrayStage.LACQUER)
                setParameter("clearCoatRoughness", TrayStage.LACQUER_ROUGHNESS)
            }
        fun walnut(axis: Position, offset: Position) = woodPiece(
            TrayStage.WALNUT_EARLY, TrayStage.WALNUT_LATE, TrayStage.WALNUT_RING_DENSITY, axis, offset,
        )
        fun studio(
            color: Color,
            metallic: Float,
            roughness: Float,
            coat: Float = 0f,
            coatRoughness: Float = 0f,
        ) = materialLoader.createInstance(pbr).apply {
            setSrgbColor(color)
            setParameter("metallic", metallic)
            setParameter("roughness", roughness)
            setParameter("reflectance", PHYSICS_DIELECTRIC_REFLECTANCE)
            // One shader serves several looks: every optional layer is written, an unwritten
            // uniform is not a guaranteed zero.
            setParameter("clearCoat", coat)
            setParameter("clearCoatRoughness", coatRoughness)
            setParameter("sheenColor", 0f, 0f, 0f)
            setParameter("sheenRoughness", 0f)
            setParameter("emissive", 0f, 0f, 0f)
        }
        BoardMaterials(
            field = woodPiece(
                TrayStage.MAPLE_EARLY, TrayStage.MAPLE_LATE, TrayStage.MAPLE_RING_DENSITY,
                axis = Position(1f, 0f, 0f), offset = Position(0f, 0.4f, 0.9f),
            ),
            frameAlongX = walnut(Position(1f, 0f, 0f), Position(0f, 0.3f, 0.25f)),
            frameAlongZ = walnut(Position(0f, 0f, 1f), Position(0.3f, 0.3f, 0f)),
            frameAlongY = walnut(Position(0f, 1f, 0f), Position(0.2f, 0f, 0.35f)),
            steel = studio(TrayStage.STEEL_COLOR, metallic = 1f, roughness = TrayStage.STEEL_ROUGHNESS),
            brass = studio(TrayStage.BRASS_COLOR, metallic = 1f, roughness = TrayStage.BRASS_ROUGHNESS),
            gold = studio(TrayStage.GOLD_COLOR, metallic = 1f, roughness = TrayStage.GOLD_ROUGHNESS),
            glass = materialLoader.createInstance(glass).apply {
                setSrgbColor(TrayStage.GLASS_COLOR)
                setParameter("roughness", TrayStage.GLASS_ROUGHNESS)
                setParameter("reflectance", PHYSICS_GLASS_REFLECTANCE)
                setParameter("transmission", 1f)
                setParameter("ior", TrayStage.GLASS_IOR)
            },
            rubber = TrayStage.ROLLING_RUBBER_COLORS.map { color ->
                studio(
                    color, metallic = 0f, roughness = TrayStage.RUBBER_ROUGHNESS,
                    coat = TrayStage.RUBBER_COAT, coatRoughness = TrayStage.RUBBER_COAT_ROUGHNESS,
                )
            },
        )
    }
    DisposableEffect(materials) {
        onDispose { materials.all.forEach(materialLoader::destroyMaterialInstance) }
    }
    return materials
}

/** Writes [color] (sRGB) to a `float4 color` parameter, linearised as the shader expects. */
private fun MaterialInstance.setSrgbColor(color: Color) =
    setParameter("color", Colors.RgbaType.SRGB, color.red, color.green, color.blue, 1f)

/** Writes [color] (sRGB) to the `float3` parameter [name], linearised as the shader expects. */
private fun MaterialInstance.setSrgbColor(name: String, color: Color) =
    setParameter(name, Colors.RgbType.SRGB, color.red, color.green, color.blue)

/**
 * The board: a maple field whose top face is the simulation floor, inside a walnut frame whose
 * inner face is where the collision rails stop a ball — built in the board's frame, so it tips
 * with the pivot it is composed in.
 *
 * The frame's top edges are rounded: each side is a straight block topped by a flat strip between
 * two cylinders, and the outer corners are a sphere over an upright cylinder, so the lacquer
 * catches one continuous highlight all the way round instead of four hard box edges.
 *
 * The frame casts, the field receives: the frame throws its shadow across the field's edge and the
 * balls throw theirs onto the wood, which is what seats them on it.
 */
@Composable
private fun SceneScope.TrayBoard(board: BoardMaterials) {
    val half = PHYSICS_TRAY_SIZE / 2f
    val r = TrayStage.RIM_EDGE_RADIUS
    // The rails stop a ball's surface half a rail-thickness inside the board edge; the frame's
    // inner face sits exactly there, so a ball comes to rest touching the wood it is seen hitting.
    val inner = half - PHYSICS_RAIL_THICKNESS / 2f
    val outer = inner + TrayStage.RIM_WIDTH
    val mid = (inner + outer) / 2f
    val fieldBottom = PHYSICS_FLOOR - TrayStage.FIELD_THICKNESS
    val bottom = fieldBottom - TrayStage.BODY_HEIGHT
    val top = PHYSICS_FLOOR + TrayStage.RIM_HEIGHT
    // The straight block runs up to where the rounding starts.
    val blockTop = top - r
    val blockHeight = blockTop - bottom
    val blockY = (blockTop + bottom) / 2f
    val caster: CubeNodeImpl.() -> Unit = { isShadowCaster = true }

    // Playing field, and the body under it.
    CubeNode(
        size = Size(2f * inner, TrayStage.FIELD_THICKNESS, 2f * inner),
        position = Position(0f, PHYSICS_FLOOR - TrayStage.FIELD_THICKNESS / 2f, 0f),
        materialInstance = board.field,
    )
    CubeNode(
        size = Size(2f * inner, TrayStage.BODY_HEIGHT, 2f * inner),
        position = Position(0f, fieldBottom - TrayStage.BODY_HEIGHT / 2f, 0f),
        materialInstance = board.frameAlongX,
        apply = caster,
    )
    for (side in listOf(-1f, 1f)) {
        // Blocks: the two along Z stop short of the outer corners, the two along X reach them,
        // and the upright corner cylinders round what is left.
        CubeNode(
            size = Size(TrayStage.RIM_WIDTH, blockHeight, 2f * (outer - r)),
            position = Position(side * mid, blockY, 0f),
            materialInstance = board.frameAlongZ,
            apply = caster,
        )
        CubeNode(
            size = Size(2f * (outer - r), blockHeight, TrayStage.RIM_WIDTH),
            position = Position(0f, blockY, side * mid),
            materialInstance = board.frameAlongX,
            apply = caster,
        )
        // Flat top strips between the two rounded edges.
        CubeNode(
            size = Size(TrayStage.RIM_WIDTH - 2f * r, r, 2f * (outer - r)),
            position = Position(side * mid, top - r / 2f, 0f),
            materialInstance = board.frameAlongZ,
            apply = caster,
        )
        CubeNode(
            size = Size(2f * (inner + r), r, TrayStage.RIM_WIDTH - 2f * r),
            position = Position(0f, top - r / 2f, side * mid),
            materialInstance = board.frameAlongX,
            apply = caster,
        )
        // Rounded top edges: the outer ones close into a loop through the corner spheres; the
        // inner ones cross at the inside corners.
        for ((edge, length) in listOf(outer - r to 2f * (outer - r), inner + r to 2f * (inner + r))) {
            CylinderNode(
                radius = r,
                height = length,
                position = Position(side * edge, top - r, 0f),
                rotation = Rotation(x = 90f),
                materialInstance = board.frameAlongY,
            )
            CylinderNode(
                radius = r,
                height = length,
                position = Position(0f, top - r, side * edge),
                rotation = Rotation(z = 90f),
                materialInstance = board.frameAlongY,
            )
        }
        for (other in listOf(-1f, 1f)) {
            val corner = outer - r
            SphereNode(
                radius = r,
                position = Position(side * corner, top - r, other * corner),
                materialInstance = board.frameAlongY,
            )
            CylinderNode(
                radius = r,
                height = blockHeight,
                position = Position(side * corner, blockY, other * corner),
                materialInstance = board.frameAlongY,
            )
        }
    }
}

/**
 * Who owns the finger currently on the table (#4180): a ball it picked up, the tray tilt, or
 * nobody — in which case the gesture belongs to the camera orbit. Decided once, on touch-down,
 * and kept until the finger lifts.
 */
private class TrayGrip {
    enum class Owner { None, Ball, Tilt }

    var owner: Owner = Owner.None

    /** Id of the finger that owns the grab; other fingers never move or release it. */
    var pointerId: Int? = null

    /** Height, in the tray's frame, of the plane a held ball slides along. */
    var planeY: Float = 0f

    /** Ball centre minus the point under the finger at grab time: the ball never jumps. */
    var offsetX: Float = 0f
    var offsetZ: Float = 0f

    /** Last pointer position of a tilt drag, in pixels. */
    var lastX: Float = 0f
    var lastY: Float = 0f

    /**
     * Whether the gesture can still be a tap: one finger, no further than the touch slop from
     * where it went down. A tap on the board drops a ball there.
     */
    var tapAlive: Boolean = false
    var downX: Float = 0f
    var downY: Float = 0f
    var downTime: Long = 0L

    fun beginTap(x: Float, y: Float, time: Long) {
        tapAlive = true
        downX = x
        downY = y
        downTime = time
    }

    val velocity = TrayBallDrag.ThrowVelocityTracker()
}

/**
 * The tray's opening shot for a visible area of [aspect]: the table itself fitted at
 * [PHYSICS_CAMERA_PITCH_DEGREES] of look-down — [PHYSICS_FRAME_WIDTH_FILL] of the width, centred in
 * the band between the title row and the controls (#4180). The SDK's [fitCameraToBounds] does the
 * fit; the scene declares its own bounds, because a board, its rails and thirty balls are not one
 * model to measure.
 */
private fun trayFraming(aspect: Float): CameraFit {
    val half = PHYSICS_TABLE_SIZE / 2f
    val low = PHYSICS_FLOOR - TrayStage.FIELD_THICKNESS - TrayStage.BODY_HEIGHT
    val high = PHYSICS_FLOOR + TrayStage.RIM_HEIGHT
    val pitch = Math.toRadians(PHYSICS_CAMERA_PITCH_DEGREES.toDouble())
    val fit = fitCameraToBounds(
        bounds = Aabb(
            center = Position(0f, (low + high) / 2f, 0f),
            halfExtent = Position(half, (high - low) / 2f, half),
        ),
        direction = Position(0f, -sin(pitch).toFloat(), -cos(pitch).toFloat()),
        verticalFovDegrees = verticalFovDegreesForFocalLength(PHYSICS_FOCAL_LENGTH_MM),
        aspect = aspect.toDouble(),
        widthFill = PHYSICS_FRAME_WIDTH_FILL,
        heightFill = PHYSICS_FRAME_HEIGHT_FILL,
    )
    return checkNotNull(fit) { "the tray has a volume to frame" }
}

/**
 * The stock orbit with the eye kept above the tray: its polar angle is clamped between
 * [PHYSICS_MIN_POLAR_DEGREES] and [PHYSICS_MAX_POLAR_DEGREES] from straight up and re-aimed at
 * the tray, so no drag can carry the camera under the floor and lose the balls from view.
 *
 * The orbit is built once, around [home]. A later [framing] — the same board fitted in another
 * visible area — is reached by carrying the orbit's eye over to it: same angles about the new
 * target, radius scaled by the two fits' distances. The user's orbit and zoom survive a re-fit.
 */
private class TrayCameraManipulator(
    private val home: CameraFit,
) : CameraGestureDetector.CameraManipulator {
    /** The fit in force. Written as a composition is applied, read by the frame loop — both on main. */
    var framing: CameraFit = home

    private val orbit = CameraGestureDetector.DefaultCameraManipulator(
        eyePosition = home.eye,
        targetPosition = home.target,
    )

    override fun setViewport(width: Int, height: Int) = orbit.setViewport(width, height)

    override fun getTransform(): Transform {
        val transform = orbit.getTransform()
        val orbitEye = transform.position
        val clamped = io.github.sceneview.demo.clampOrbitEyePitch(
            orbitEye, home.target, PHYSICS_MIN_POLAR_DEGREES, PHYSICS_MAX_POLAR_DEGREES,
        )
        val live = framing
        if (live == home && clamped == orbitEye) return transform
        val scale = live.distance / home.distance
        return Transform(
            dev.romainguy.kotlin.math.lookAt(
                eye = live.target + (clamped - home.target) * scale,
                target = live.target,
                up = dev.romainguy.kotlin.math.Float3(0f, 1f, 0f),
            )
        )
    }

    override fun grabBegin(x: Int, y: Int, strafe: Boolean) = orbit.grabBegin(x, y, strafe)
    override fun grabUpdate(x: Int, y: Int) = orbit.grabUpdate(x, y)
    override fun grabEnd() = orbit.grabEnd()
    override fun scrollBegin(x: Int, y: Int, separation: Float) = orbit.scrollBegin(x, y, separation)
    override fun scrollUpdate(x: Int, y: Int, prevSeparation: Float, currSeparation: Float) =
        orbit.scrollUpdate(x, y, prevSeparation, currSeparation)
    override fun scrollEnd() = orbit.scrollEnd()
    override fun update(deltaTime: Float) = orbit.update(deltaTime)
}

/** Gravity in the tilted tray's own frame, where the simulation keeps its floor flat. */
internal fun trayLocalGravity(pitchDegrees: Float, rollDegrees: Float): Position =
    TrayBallDrag.toTrayFrame(pitchDegrees, rollDegrees, Position(0f, PhysicsBody.GRAVITY, 0f))

/** Height the board's lowest corner reaches at this tilt: what the ground has to stay under. */
internal fun trayLowestPoint(pitchDegrees: Float, rollDegrees: Float): Float {
    val half = PHYSICS_TABLE_SIZE / 2f
    val bottom = PHYSICS_FLOOR - TrayStage.FIELD_THICKNESS - TrayStage.BODY_HEIGHT
    val pitch = Math.toRadians(pitchDegrees.toDouble())
    val roll = Math.toRadians(rollDegrees.toDouble())
    return listOf(-half, half).flatMap { x -> listOf(-half, half).map { z -> x to z } }.minOf { (x, z) ->
        // Same rotation as the pivot's: roll about Z, then pitch about X.
        val rolled = x * sin(roll) + bottom * cos(roll)
        (rolled * cos(pitch) - z * sin(pitch)).toFloat()
    }
}

/** Balls on the tray at once; past it a drop recycles the oldest, so Drop never goes dead. */
private const val PHYSICS_MAX_BODIES = 30
private const val PHYSICS_FLOOR = -0.5f
private const val PHYSICS_STEP_NANOS = 8_333_333L

/** Side of the square tray, rail to rail. */
private const val PHYSICS_TRAY_SIZE = 1.6f
private const val PHYSICS_RAIL_THICKNESS = 0.03f

/** Height a dropped ball starts from — inside the frame, so the fall itself is seen. */
private const val PHYSICS_DROP_HEIGHT = 0.2f

/** Extra height per five balls of one multi-ball drop, so a Drop 10 does not spawn overlapping. */
private const val PHYSICS_DROP_LAYER = 0.2f

/** Outer footprint of the table: the tray plus its rim on both sides (#4180). */
private const val PHYSICS_TABLE_SIZE = PHYSICS_TRAY_SIZE - PHYSICS_RAIL_THICKNESS + 2f * TrayStage.RIM_WIDTH

/**
 * Look-down of the opening frame. Steep (#4180): the more the board faces the eye, the more screen
 * each centimetre gets, so a ball follows the finger as precisely at the back as at the front.
 */
private const val PHYSICS_CAMERA_PITCH_DEGREES = 40f

/** Share of the viewport width the table spans in the opening shot. */
private const val PHYSICS_FRAME_WIDTH_FILL = 0.92f

/** Most of the viewport height the table may span — the binding axis in landscape. */
private const val PHYSICS_FRAME_HEIGHT_FILL = 0.84f

/** SceneView's stock lens, which the demo's camera keeps. */
private const val PHYSICS_FOCAL_LENGTH_MM = 28.0

/** The orbit's polar range: never straight down, never level with or under the tray. */
private const val PHYSICS_MIN_POLAR_DEGREES = 15f
private const val PHYSICS_MAX_POLAR_DEGREES = 78f

/**
 * Minimum closing speed, in m/s, for a contact to count as an impact, on the floor, on a rail or
 * between two balls. A ball that a slope presses against a rail is pushed into it on every step:
 * without this minimum each of those steps would count (#3621).
 */
private const val PHYSICS_IMPACT_SPEED = 0.2f

/** How long every body stays put before the screen goes on demand: the SDK's own settle window. */
private const val PHYSICS_SETTLE_NANOS = 500_000_000L

/** Squared displacement below which a body counts as not having moved: 0.1 mm. */
private const val MOTION_EPSILON_SQ = 1e-8f

private fun distanceSquared(a: Position, b: Position): Float {
    val dx = a.x - b.x
    val dy = a.y - b.y
    val dz = a.z - b.z
    return dx * dx + dy * dy + dz * dz
}

/** Longest press that still counts as a tap on the board (and drops a ball there). */
private const val PHYSICS_TAP_MILLIS = 350L

/** Key light, in lux: the studio HDR does the rest. */
private const val PHYSICS_KEY_LIGHT_LUX = 6_000f
private const val PHYSICS_SHADOW_MAP_SIZE = 2048
private const val PHYSICS_SHADOW_BULB_RADIUS = 0.08f

/** Fresnel at normal incidence of the non-metals: 4 %, Filament's default dielectric. */
private const val PHYSICS_DIELECTRIC_REFLECTANCE = 0.5f
private const val PHYSICS_GLASS_REFLECTANCE = 0.5f

/**
 * Height of the ground that receives the board's shadow. The board turns about the origin, so its
 * lowest corner swings down to −1.32 m when it is tipped [TrayMotion.MAX_TILT_DEGREES] both ways:
 * any higher, the corner would sink through its own shadow (`TrayTiltGravityTest` holds this).
 */
internal const val PHYSICS_STAGE_FLOOR_Y = -1.36f

/** Wide edge-less floating puddle under the tilted board (`core + fade < quad / 2` keeps border 0). */
private const val PHYSICS_STAGE_SHADOW_QUAD = 4.8f
private const val PHYSICS_STAGE_SHADOW_CORE_U = 0.28f
private const val PHYSICS_STAGE_SHADOW_CORE_V = 0.22f
private const val PHYSICS_STAGE_SHADOW_FADE = 1.65f
private const val SHADOW_INTENSITY_LIGHT = 0.18f
private const val SHADOW_INTENSITY_DARK = 0.22f

/** One fixed simulation step, in seconds. */
private const val PHYSICS_STEP_SECONDS = PHYSICS_STEP_NANOS / 1e9f

/**
 * Whether the bodies still move, which is what a [FrameRatePolicy.Continuous] declaration has to
 * rest on (#3718): it costs a frame per vsync for as long as it stands. A settle window, not a
 * single still frame: a ball at the top of its bounce is motionless for one frame and not finished.
 */
internal class MotionSettleTracker(private val settleNanos: Long = PHYSICS_SETTLE_NANOS) {

    private var lastMotionNanos: Long? = null

    /** True while something moved within the last [settleNanos]. Starts `true`: nothing seen yet. */
    var isMoving: Boolean = true
        private set

    fun update(frameTimeNanos: Long, moved: Boolean) {
        val since = lastMotionNanos
        if (moved || since == null) {
            lastMotionNanos = frameTimeNanos
            isMoving = true
            return
        }
        isMoving = frameTimeNanos - since < settleNanos
    }

    /** Re-arms the window: a replay, a new body or a tilt is motion that has not happened yet. */
    fun restart() {
        lastMotionNanos = null
        isMoving = true
    }
}

/**
 * The opening shot, and what Reset restores: a chrome cue ball rolling into a pyramid of rubber
 * balls with two glass marbles in it. Steel is four times the rubber's mass, so the pile scatters
 * instead of stopping it dead.
 */
private fun openingBalls(firstId: Int): List<TrayBall> {
    val r = BallKind.Rubber.radius
    val rowHeight = r * sqrt(3f)
    val baseX = 0.05f
    val pyramid = listOf(
        Position(baseX, PHYSICS_FLOOR + r, 0f),
        Position(baseX + 2f * r, PHYSICS_FLOOR + r, 0f),
        Position(baseX + 4f * r, PHYSICS_FLOOR + r, 0f),
        Position(baseX + r, PHYSICS_FLOOR + r + rowHeight, 0f),
        Position(baseX + 3f * r, PHYSICS_FLOOR + r + rowHeight, 0f),
        Position(baseX + 2f * r, PHYSICS_FLOOR + r + 2f * rowHeight, 0f),
    )
    val cue = TrayBall(
        id = firstId,
        kind = BallKind.Steel,
        start = Position(-0.65f, PHYSICS_FLOOR + 0.18f, 0f),
        velocity = Position(1.9f, 0.4f, 0f),
    )
    val kinds = listOf(
        BallKind.Rubber, BallKind.Brass, BallKind.Rubber,
        BallKind.Glass, BallKind.Brass,
        BallKind.Glass,
    )
    return listOf(cue) + pyramid.mapIndexed { i, p -> TrayBall(firstId + 1 + i, kinds[i], p, tint = i) }
}

/**
 * Where the [n]th drop falls from: a golden-angle spiral over the tray, so consecutive drops land
 * apart from each other and every one of them is seen hitting the floor.
 */
private fun dropPosition(n: Int): Position {
    val angle = n * 2.3999632f
    val spread = 0.1f + 0.4f * ((n * 0.618034f) % 1f)
    return Position(spread * cos(angle), PHYSICS_DROP_HEIGHT, spread * sin(angle))
}

/** A deterministic sphere-contact demonstration, deliberately local to this sample. */
private class DemoCollisionReplay {
    val bodies = sortedMapOf<Int, PhysicsBody>()
    private val kinds = mutableMapOf<Int, BallKind>()

    private val settle = MotionSettleTracker()
    private val previousPositions = mutableMapOf<Int, Position>()

    /**
     * Whether the simulation still has visible work. Read by the composable to decide between
     * [FrameRatePolicy.Continuous] and [FrameRatePolicy.OnDemand] — see [MotionSettleTracker].
     */
    val isMoving: Boolean get() = settle.isMoving

    /** Called when the population or the slope changes: the settle window starts over. */
    fun restartSettle() = settle.restart()

    /**
     * Gravity in the tray's frame, pushed onto every body at the top of each step. Held here
     * rather than on the bodies so a ball dropped mid-tilt starts under the same slope as the
     * ones already rolling.
     */
    var gravity: Position = Position(0f, PhysicsBody.GRAVITY, 0f)
    var collisions = 0
        private set
    private var previousFrame = 0L
    private var accumulatedNanos = 0L

    fun add(id: Int, kind: BallKind, body: PhysicsBody) {
        bodies[id] = body
        kinds[id] = kind
    }

    fun remove(id: Int) {
        bodies.remove(id)
        kinds.remove(id)
        if (id == heldId) heldId = null
    }

    // ── A ball in the hand (#4180) ───────────────────────────────────────────
    // The held ball is kinematic: each step puts it where the finger is and gives it the finger's
    // velocity, and it takes part in contacts with an infinite mass, so it shoves the balls it is
    // dragged through without ever being pushed off the finger.

    /** The ball the finger is holding, if any. */
    var heldId: Int? = null
        private set
    private var heldTarget: Position = Position(0f)
    private var heldVelocity: Position = Position(0f)

    /** Picks up ball [id], carried at [target] (tray frame) until [release]. */
    fun hold(id: Int, target: Position) {
        if (id !in bodies) return
        heldId = id
        heldVelocity = Position(0f)
        heldTarget = clampToTray(id, target)
    }

    /** Moves the held ball to [target], kept inside the rails, travelling at [velocity]. */
    fun moveHeld(target: Position, velocity: Position) {
        val id = heldId ?: return
        heldTarget = clampToTray(id, target)
        heldVelocity = velocity
    }

    /** Lets go of the held ball with [velocity]: it drops the hold lift and rolls on. */
    fun release(velocity: Position) {
        val id = heldId ?: return
        heldId = null
        bodies[id]?.velocity = velocity
    }

    private fun clampToTray(id: Int, p: Position): Position {
        val radius = bodies[id]?.radius ?: return p
        val bound = PHYSICS_TRAY_SIZE / 2f - PHYSICS_RAIL_THICKNESS / 2f - radius
        return Position(p.x.coerceIn(-bound, bound), p.y, p.z.coerceIn(-bound, bound))
    }

    /** Reset starts the impact count over along with the opening shot. */
    fun resetCounters() {
        collisions = 0
        accumulatedNanos = 0L
    }

    fun onFrame(nanos: Long, playing: Boolean) {
        val elapsed = if (previousFrame == 0L) 0L else (nanos - previousFrame).coerceIn(0L, 100_000_000L)
        previousFrame = nanos
        if (!playing) {
            settle.update(nanos, moved = false)
            return
        }
        accumulatedNanos += elapsed
        while (accumulatedNanos >= PHYSICS_STEP_NANOS) {
            step()
            accumulatedNanos -= PHYSICS_STEP_NANOS
        }
        // A held ball keeps the screen live even while the finger pauses: it can move again at
        // any moment, and the next touch event must not wait for an on-demand frame.
        settle.update(nanos, moved = takeMotionSinceLastFrame() || heldId != null)
    }

    /**
     * Whether any body ended this frame somewhere the eye could tell from where it started it.
     * The threshold is a tenth of a millimetre — three orders of magnitude under a sphere radius,
     * so it cannot hide motion, and above the float noise a resting contact keeps producing.
     */
    private fun takeMotionSinceLastFrame(): Boolean {
        var moved = false
        for ((index, body) in bodies) {
            val position = body.node.position
            val previous = previousPositions.put(index, position)
            if (moved) continue
            moved = previous == null || distanceSquared(previous, position) > MOTION_EPSILON_SQ
        }
        if (previousPositions.size != bodies.size) {
            previousPositions.keys.retainAll(bodies.keys)
            moved = true
        }
        return moved
    }

    private fun kindOf(id: Int): BallKind = kinds[id] ?: BallKind.Rubber

    private fun step() {
        for ((id, body) in bodies) {
            body.gravity = gravity
            if (id == heldId) {
                body.node.position = heldTarget
                body.velocity = heldVelocity
                continue
            }
            val before = body.velocity
            body.step(PHYSICS_STEP_NANOS, 0L)
            val p = body.node.position
            val v = body.velocity
            if (before.y < -PHYSICS_IMPACT_SPEED && v.y > 0f) collisions++
            // The rails hold at any height: a ball that bounces over the rail height is kept on
            // the board instead of leaving the frame for good. A hit bounces; a ball merely
            // pressed against a rail by the slope stops dead there instead of buzzing against it.
            val bound = PHYSICS_TRAY_SIZE / 2f - PHYSICS_RAIL_THICKNESS / 2f - body.radius
            var vx = v.x
            var vy = v.y
            var vz = v.z
            if (abs(p.x) > bound && p.x * vx > 0f) {
                vx = if (abs(vx) >= PHYSICS_IMPACT_SPEED) {
                    collisions++
                    -vx * body.restitution
                } else {
                    0f
                }
            }
            if (abs(p.z) > bound && p.z * vz > 0f) {
                vz = if (abs(vz) >= PHYSICS_IMPACT_SPEED) {
                    collisions++
                    -vz * body.restitution
                } else {
                    0f
                }
            }
            // On the board: a rebound too small to see is a ball sitting on the wood, and a ball
            // on the wood rolls — 5/7 of the slope's pull, minus its rolling resistance.
            if (TrayMotion.isRolling(p.y, vy, body.radius, PHYSICS_FLOOR)) {
                if (abs(vy) < PHYSICS_IMPACT_SPEED) vy = 0f
                val (rx, rz) = TrayMotion.roll(
                    vx, vz, gravity.x, gravity.y, gravity.z,
                    kindOf(id).rollingResistance, PHYSICS_STEP_SECONDS,
                )
                vx = rx
                vz = rz
            }
            if (abs(p.x) > bound || abs(p.z) > bound) {
                body.node.position = Position(p.x.coerceIn(-bound, bound), p.y, p.z.coerceIn(-bound, bound))
            }
            body.velocity = Position(vx, vy, vz)
        }
        // Stable id order, a fixed timestep and fixed initial velocities make the same opening
        // population produce the same sequence of impacts on every reset.
        for ((aId, a) in bodies) {
            for ((bId, b) in bodies) {
                if (bId > aId && resolvePair(a, kindOf(aId), aId == heldId, b, kindOf(bId), bId == heldId)) {
                    collisions++
                }
            }
        }
    }

    /**
     * Separates [a] and [b] if their spheres overlap and exchanges the mass-weighted impulse along
     * the contact normal: the lighter ball gives way and takes the larger share of the velocity
     * change. Returns `true` when the pair met hard enough to count as an impact.
     */
    private fun resolvePair(
        a: PhysicsBody,
        aKind: BallKind,
        aHeld: Boolean,
        b: PhysicsBody,
        bKind: BallKind,
        bHeld: Boolean,
    ): Boolean {
        val pa = a.node.position
        val pb = b.node.position
        val dx = pb.x - pa.x
        val dy = pb.y - pa.y
        val dz = pb.z - pa.z
        val distanceSquared = dx * dx + dy * dy + dz * dz
        val diameter = a.radius + b.radius
        if (distanceSquared >= diameter * diameter) return false
        val distance = sqrt(distanceSquared)
        val nx = if (distance > 0.00001f) dx / distance else 1f
        val ny = if (distance > 0.00001f) dy / distance else 0f
        val nz = if (distance > 0.00001f) dz / distance else 0f
        // A held ball has an infinite mass: it is where the finger puts it.
        val inverseA = if (aHeld) 0f else 1f / aKind.mass
        val inverseB = if (bHeld) 0f else 1f / bKind.mass
        val inverseSum = inverseA + inverseB
        val overlap = diameter - distance
        val shiftA = overlap * inverseA / inverseSum
        val shiftB = overlap * inverseB / inverseSum
        a.node.position = Position(
            pa.x - nx * shiftA,
            (pa.y - ny * shiftA).coerceAtLeast(PHYSICS_FLOOR + a.radius),
            pa.z - nz * shiftA,
        )
        b.node.position = Position(
            pb.x + nx * shiftB,
            (pb.y + ny * shiftB).coerceAtLeast(PHYSICS_FLOOR + b.radius),
            pb.z + nz * shiftB,
        )
        val va = a.velocity
        val vb = b.velocity
        val approach = (vb.x - va.x) * nx + (vb.y - va.y) * ny + (vb.z - va.z) * nz
        if (approach >= 0f) return false
        // A gentle push — balls resting against each other on a slope — does not bounce: a
        // bounce there would make a pile shiver forever.
        val restitution = if (approach > -PHYSICS_IMPACT_SPEED) 0f else minOf(aKind.restitution, bKind.restitution)
        val impulse = -(1f + restitution) * approach / inverseSum
        a.velocity = Position(
            va.x - impulse * inverseA * nx, va.y - impulse * inverseA * ny, va.z - impulse * inverseA * nz,
        )
        b.velocity = Position(
            vb.x + impulse * inverseB * nx, vb.y + impulse * inverseB * ny, vb.z + impulse * inverseB * nz,
        )
        return approach < -PHYSICS_IMPACT_SPEED
    }
}
