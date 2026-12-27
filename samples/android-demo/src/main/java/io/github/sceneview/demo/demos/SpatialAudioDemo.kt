package io.github.sceneview.demo.demos

import android.view.MotionEvent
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import dev.romainguy.kotlin.math.cross
import dev.romainguy.kotlin.math.distance
import io.github.sceneview.SceneScope
import io.github.sceneview.SceneView
import io.github.sceneview.SurfaceType
import io.github.sceneview.audio.AudioController
import io.github.sceneview.audio.AudioFalloff
import io.github.sceneview.audio.SpatialAudioNode
import io.github.sceneview.audio.rememberAudioSource
import io.github.sceneview.audio.setSpatialAudioListenerPose
import io.github.sceneview.demo.DemoPreviewPlaceholder
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.DockItem
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demoSceneFrame
import io.github.sceneview.demo.demos.internal.FalloffMode
import io.github.sceneview.demo.demos.internal.SpatialAudioDragSession
import io.github.sceneview.demo.demos.internal.SpatialAudioStage
import io.github.sceneview.demo.demos.internal.formatMeasureLength
import io.github.sceneview.demo.isDemoCompactHeight
import io.github.sceneview.demo.isDemoSideLayout
import io.github.sceneview.demo.recenterDockItem
import io.github.sceneview.demo.rememberCameraRecenter
import io.github.sceneview.demo.rememberFirstFrameState
import io.github.sceneview.demo.theme.Atelier
import io.github.sceneview.demo.theme.LocalStageChrome
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.theme.demoAccent
import io.github.sceneview.demo.ui.overMediaEdge
import io.github.sceneview.material.setColor
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Size
import io.github.sceneview.node.ContactShadowContext
import io.github.sceneview.node.Node
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberCollisionSystem
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberView
import io.github.sceneview.sample.LifecycleAwareLaunchedEffect
import io.github.sceneview.sample.rememberMaterialInstance
import io.github.sceneview.sample.rememberUnlitMaterialInstance
import io.github.sceneview.utils.screenToRay
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Positional 3D audio with [SpatialAudioNode], [setSpatialAudioListenerPose] and [AudioFalloff].
 *
 * **What the scene shows:**
 *  * The **speaker is the sound source** — the looping bell is attached to it. Rings spread over the
 *    floor around it, so the emitter is unmistakable even with the sound off.
 *  * The **thin line on the floor is its path**. The speaker travels along it, or stays where the
 *    user drags it (`collisionSystem.hitTest` to grab it, `view.screenToRay` to follow the finger).
 *  * The **small figure with headphones is the listener — the user**. It stands in the middle and
 *    faces the way the camera looks. Each earphone lights up with what its ear receives, and so does
 *    the meter, so the pan can be seen without headphones.
 *
 * The listener is **not the camera**. A camera has to stand far enough back to show the speaker, and
 * from there everything is ahead of it: the bell would never leave the middle, less than 2 dB apart
 * between the ears. With the ears in the middle of the scene the bell goes *around* them. Turning the
 * scene, or dragging the speaker across it, takes the sound from one ear to the other, about 18 dB
 * apart at the sides. An app in the first person, or in AR, passes the pose of its camera instead.
 *
 * Two falloff curves are pickable ([FalloffMode]), far enough apart for the switch to be heard.
 *
 * Implementation notes:
 *  * The audio asset is `audio/bell.wav` (CC0, see `assets/audio/CREDITS.md`).
 *  * The source position is Compose state, ticked by a `withFrameNanos` loop: it moves in the
 *    recomposition domain rather than via `Node.onFrame` imperative writes, because the audio node
 *    reads its `position` parameter through a `SideEffect`.
 *  * The wave rings animate through `scale` and a per-frame alpha, never through `majorRadius`: a
 *    radius change rebuilds the torus geometry, a scale change is a transform push (#2653).
 *  * The listener pose is pushed every frame from the `SceneView`'s `onFrame` callback: the ears stay
 *    where they are and turn with the camera, even while the user orbits by touch.
 *  * A player outlives the screen being visible: `LifecycleStartEffect` pauses it when the app goes to
 *    the background and resumes it on the way back.
 *
 * The scene draws no background of its own: `isOpaque = false` on a [SurfaceType.TextureSurface] lets
 * the Compose gradient behind it show through, and a `ContactShadow` grounds the speaker.
 */
@Composable
fun SpatialAudioDemo(onBack: () -> Unit) {
    if (LocalInspectionMode.current) {
        DemoPreviewPlaceholder(title = stringResource(R.string.demo_spatial_audio_title), onBack = onBack)
        return
    }

    var falloffMode by rememberSaveable { mutableStateOf(FalloffMode.Inverse) }
    var audioEnabled by rememberSaveable { mutableStateOf(true) }
    var autoOrbit by rememberSaveable { mutableStateOf(true) }

    val qaMode = DemoSettings.qaMode
    val engine = rememberEngine()
    val view = rememberView(engine)
    val collisionSystem = rememberCollisionSystem(view)
    val firstFrame = rememberFirstFrameState(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    val recenter = rememberCameraRecenter()
    val audioSource = rememberAudioSource("audio/bell.wav")
    var audioController by remember { mutableStateOf<AudioController?>(null) }

    // Where the speaker stands, around the listener. A drag moves both; the orbit turns the angle and
    // brings the reach back to 1, the path itself.
    var pathAngleRad by rememberSaveable { mutableFloatStateOf(SpatialAudioStage.START_ANGLE_RAD) }
    var pathReach by rememberSaveable { mutableFloatStateOf(1f) }
    // Which way the listener faces: the way the camera looks. `onFrame` keeps it up to date.
    var listenerHeading by remember { mutableFloatStateOf(SpatialAudioStage.CAMERA_AZIMUTH_DEGREES) }
    var waveProgress by remember { mutableFloatStateOf(QA_WAVE_PROGRESS) }
    val dragSession = remember { SpatialAudioDragSession() }
    // Where the finger wants the speaker, until the speaker is there.
    var dragTarget by remember { mutableStateOf<Position?>(null) }

    // A `MediaPlayer` knows nothing of the screen: left alone, the loop rings on after Home or the
    // lock button. It plays only while the sound is on **and** the app is in front.
    LifecycleStartEffect(audioController, audioEnabled) {
        if (audioEnabled && !qaMode) audioController?.play()
        onStopOrDispose { audioController?.pause() }
    }

    LifecycleAwareLaunchedEffect(qaMode, autoOrbit, audioEnabled) {
        if (qaMode || (!autoOrbit && !audioEnabled)) return@LifecycleAwareLaunchedEffect
        var lastNanos = 0L
        withFrameNanos { lastNanos = it }
        while (true) {
            withFrameNanos { nowNanos ->
                val dtSec = (nowNanos - lastNanos).coerceAtLeast(0L) / NANOS_PER_SECOND
                lastNanos = nowNanos
                // A finger on the speaker holds it still, before it moves it.
                if (autoOrbit && !dragSession.holding) {
                    pathAngleRad = (pathAngleRad + dtSec * SpatialAudioStage.TAU * ORBIT_REV_PER_SEC) %
                        SpatialAudioStage.TAU
                    pathReach = SpatialAudioStage.easeToPath(pathReach, dtSec)
                }
                if (audioEnabled) {
                    waveProgress = (waveProgress + dtSec / WAVE_PERIOD_SEC) % 1f
                }
            }
        }
    }

    // A finger that crosses the listener is on the other side at once. The speaker goes round them, so
    // the bell is heard on its way from one ear to the other.
    LaunchedEffect(dragTarget != null) {
        if (dragTarget == null) return@LaunchedEffect
        var lastNanos = withFrameNanos { it }
        while (true) {
            withFrameNanos { nowNanos ->
                val target = dragTarget ?: return@withFrameNanos
                val dtSec = (nowNanos - lastNanos).coerceAtLeast(0L) / NANOS_PER_SECOND
                lastNanos = nowNanos
                val next = SpatialAudioStage.goRound(
                    from = SpatialAudioStage.pathPosition(pathAngleRad, pathReach),
                    to = target,
                    maxTurn = dtSec * SpatialAudioStage.TAU * DRAG_REV_PER_SEC,
                )
                val (angle, reach) = SpatialAudioStage.pathOf(next)
                pathAngleRad = angle
                pathReach = reach
                if (next == target && !dragSession.holding) dragTarget = null
            }
        }
    }

    val sourcePosition = SpatialAudioStage.pathPosition(pathAngleRad, pathReach)
    val latestSourcePosition by rememberUpdatedState(sourcePosition)

    val listenerDistance = distance(sourcePosition, SpatialAudioStage.EARS)
    // The very gain the audio backend applies, so the meter cannot drift from what the ears hear.
    val gain = AudioFalloff.gainFor(falloffMode.curve, listenerDistance)
    val (leftShare, rightShare) = if (audioEnabled) {
        SpatialAudioStage.earShares(sourcePosition, listenerHeading)
    } else {
        0f to 0f
    }
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val accentColor = MaterialTheme.demoAccent
    val compactHeight = isDemoCompactHeight()
    val beaconNodes = remember { mutableSetOf<Node>() }
    val touchSlop = LocalViewConfiguration.current.touchSlop

    val locale = LocalLocale.current.platformLocale
    val distanceText = formatMeasureLength(listenerDistance, locale)
    val readoutText = if (audioEnabled) {
        stringResource(R.string.demo_spatial_audio_readout, distanceText, (gain * 100f).roundToInt())
    } else {
        stringResource(R.string.demo_spatial_audio_readout_off, distanceText)
    }

    DemoScaffold(
        title = stringResource(R.string.demo_spatial_audio_title),
        onBack = onBack,
        firstFrameRendered = firstFrame.rendered,
        sceneReady = firstFrame.sceneReady,
        contentIssue = firstFrame.contentIssue,
        themedStage = true,
        peekHeader = if (compactHeight) null else readoutText,
        onResetSettings = {
            falloffMode = FalloffMode.Inverse
            audioEnabled = true
            autoOrbit = true
            dragTarget = null
            pathAngleRad = SpatialAudioStage.START_ANGLE_RAD
            pathReach = 1f
            recenter.recenter()
        },
        dock = listOf(
            DockItem(
                icon = if (audioEnabled) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                // The label is what a screen reader says: what a tap does, hence what is on.
                label = stringResource(
                    if (audioEnabled) R.string.demo_spatial_audio_turn_off else R.string.demo_spatial_audio_turn_on
                ),
                caption = stringResource(R.string.demo_spatial_audio_play),
                onClick = { audioEnabled = !audioEnabled },
                selected = audioEnabled,
            ),
            DockItem(
                icon = if (autoOrbit) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                label = stringResource(
                    if (autoOrbit) R.string.demo_spatial_audio_orbit_stop else R.string.demo_spatial_audio_orbit_start
                ),
                caption = stringResource(R.string.demo_spatial_audio_orbit),
                onClick = { autoOrbit = !autoOrbit },
                selected = autoOrbit,
            ),
            recenterDockItem(recenter),
        ),
        bottomOverlay = {
            SpatialAudioHudPill(
                // On a phone held sideways there is one row to spare, not two: the advice gives way to
                // the distance and the volume.
                label = if (compactHeight) readoutText else stringResource(R.string.demo_spatial_audio_hud_headphones),
                left = gain * leftShare,
                right = gain * rightShare,
                falloffMode = falloffMode,
                onSelectFalloff = { falloffMode = it },
            )
        },
        controls = {
            HintText(stringResource(R.string.demo_spatial_audio_hint))
            Spacer(modifier = Modifier.height(SceneViewTokens.Space.md))
            FalloffSelector(
                falloffMode = falloffMode,
                onSelect = { falloffMode = it },
            )
        },
    ) {
        val ground = LocalStageChrome.current.ground
        val studioBackdrop = remember(isDark, ground) {
            Brush.radialGradient(listOf(if (isDark) Atelier.InkSurfaceHigh else Color.White, ground))
        }
        val studioEnvironment = rememberEnvironment(environmentLoader, isOpaque = false)
        val cameraNode = rememberCameraNode(engine) { focalLength = SpatialAudioStage.FOCAL_LENGTH_MM }

        BoxWithConstraints(modifier = Modifier.fillMaxSize().background(studioBackdrop)) {
            val frame = demoSceneFrame()
            val orbitHome = remember(frame.restingAspect) {
                SpatialAudioStage.cameraHome(SpatialAudioStage.cameraDistance(frame.restingAspect))
            }
            val cameraManipulator = rememberCameraManipulator(
                orbitHomePosition = orbitHome,
                targetPosition = SpatialAudioStage.CAMERA_TARGET,
                key = recenter.generation,
            )

            /** The point under the finger, on the plane the speaker slides on. */
            fun stagePointUnder(event: MotionEvent): Position? =
                view.screenToRay(event.x, event.y)?.let {
                    SpatialAudioStage.projectRayToStageFloor(it.origin, it.direction)
                }

            SceneView(
                modifier = Modifier.fillMaxSize(),
                contentPadding = frame.contentPadding,
                engine = engine,
                view = view,
                collisionSystem = collisionSystem,
                materialLoader = materialLoader,
                environmentLoader = environmentLoader,
                environment = studioEnvironment,
                cameraNode = cameraNode,
                cameraManipulator = cameraManipulator,
                surfaceType = SurfaceType.TextureSurface,
                isOpaque = false,
                autoCenterContent = false,
                onTouchEvent = { event, _ ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            val hitBeacon = collisionSystem.hitTest(event).any { it.node in beaconNodes }
                            hitBeacon && dragSession.onDown(event.x, event.y)
                        }
                        MotionEvent.ACTION_MOVE -> {
                            if (!dragSession.holding) return@SceneView false
                            val under = stagePointUnder(event)
                            if (!dragSession.dragging && dragSession.isBeyondTap(event.x, event.y, touchSlop)) {
                                autoOrbit = false
                                dragSession.onStartDrag(latestSourcePosition, under)
                            }
                            if (dragSession.dragging) dragSession.follow(under)?.let { dragTarget = it }
                            true
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL ->
                            dragSession.letGo()
                        else -> false
                    }
                },
                onFrame = { nanos ->
                    firstFrame.onFrame(nanos)
                    val forward = cameraNode.forwardDirection
                    val up = cameraNode.upDirection
                    setSpatialAudioListenerPose(position = SpatialAudioStage.EARS, forward = forward, up = up)
                    // Read from the camera's right, which stays level however far down it looks.
                    val right = cross(forward, up)
                    val heading = Math.toDegrees(atan2(-right.z, right.x).toDouble()).toFloat()
                    if (abs(heading - listenerHeading) >= HEADING_EPSILON_DEGREES) listenerHeading = heading
                },
            ) {
                val outerRingMat = rememberMaterialInstance(
                    materialLoader = materialLoader,
                    color = if (isDark) TRACK_RING_DARK else TRACK_RING_LIGHT,
                    metallic = 0.25f,
                    roughness = 0.45f,
                )
                val innerRingMat = rememberUnlitMaterialInstance(
                    materialLoader = materialLoader,
                    color = if (isDark) INNER_RING_DARK else INNER_RING_LIGHT,
                )

                // The path of the speaker, on the floor plane (never casts a shadow).
                TorusNode(
                    majorRadius = SpatialAudioStage.PATH_HALF_Z,
                    minorRadius = 0.0040f,
                    majorSegments = 96,
                    minorSegments = 8,
                    materialInstance = outerRingMat,
                    position = Position(y = SpatialAudioStage.FLOOR_Y),
                    scale = Scale(x = SpatialAudioStage.PATH_HALF_X / SpatialAudioStage.PATH_HALF_Z, y = 1f, z = 1f),
                    apply = {
                        isTouchable = false
                        collisionShape = null
                        isShadowCaster = false
                        isShadowReceiver = false
                    },
                )
                TorusNode(
                    majorRadius = 0.10f,
                    minorRadius = 0.0024f,
                    majorSegments = 72,
                    minorSegments = 6,
                    materialInstance = innerRingMat,
                    position = Position(y = SpatialAudioStage.FLOOR_Y),
                    apply = {
                        isTouchable = false
                        collisionShape = null
                        isShadowCaster = false
                        isShadowReceiver = false
                    },
                )

                // Expanding acoustic wave rings radiating out around the speaker base.
                val waveMaterials = WAVE_PHASES.indices.map { index ->
                    key(index, isDark) {
                        rememberUnlitMaterialInstance(
                            materialLoader = materialLoader,
                            color = accentColor.copy(alpha = WAVE_ALPHA_MAX),
                        )
                    }
                }
                SideEffect {
                    val pulseFloor = if (audioEnabled) 1f else 0.3f
                    WAVE_PHASES.forEachIndexed { index, phase ->
                        val t = (waveProgress + phase) % 1f
                        waveMaterials[index].setColor(
                            accentColor.copy(alpha = (1f - t) * WAVE_ALPHA_MAX * pulseFloor)
                        )
                    }
                }
                WAVE_PHASES.forEachIndexed { index, phase ->
                    val t = (waveProgress + phase) % 1f
                    TorusNode(
                        majorRadius = WAVE_BASE_RADIUS,
                        minorRadius = 0.0048f,
                        majorSegments = 64,
                        minorSegments = 6,
                        materialInstance = waveMaterials[index],
                        position = Position(
                            x = sourcePosition.x,
                            y = SpatialAudioStage.FLOOR_Y + 0.004f,
                            z = sourcePosition.z,
                        ),
                        scale = Scale(WAVE_MIN_SCALE + (WAVE_MAX_SCALE - WAVE_MIN_SCALE) * t),
                        apply = {
                            isTouchable = false
                            collisionShape = null
                            isShadowCaster = false
                            isShadowReceiver = false
                        },
                    )
                }

                // Hero-scale Hi-Fi acoustic beacon with its own attached floor ContactShadow.
                AcousticBeacon(
                    position = sourcePosition,
                    accentColor = accentColor,
                    isDark = isDark,
                    beaconNodes = beaconNodes,
                )

                ListenerFigure(
                    headingDegrees = listenerHeading,
                    leftShare = leftShare,
                    rightShare = rightShare,
                    accentColor = accentColor,
                    isDark = isDark,
                )

                audioSource?.let { src ->
                    SpatialAudioNode(
                        source = src,
                        position = sourcePosition,
                        falloff = falloffMode.curve,
                        loop = true,
                        // Started by the lifecycle effect above, which also stops it.
                        autoPlay = false,
                        volume = 1f,
                        apply = { audioController = this },
                    )
                }
            }
        }
    }
}

@Composable
private fun SceneScope.AcousticBeacon(
    position: Position,
    accentColor: Color,
    isDark: Boolean,
    beaconNodes: MutableSet<Node>,
) {
    val materialLoader = this.materialLoader
    val plinthMat = rememberMaterialInstance(
        materialLoader = materialLoader,
        color = if (isDark) BEACON_PLINTH_DARK else BEACON_PLINTH_LIGHT,
        metallic = 0.72f,
        roughness = 0.26f,
    )
    val chassisMat = rememberMaterialInstance(
        materialLoader = materialLoader,
        color = if (isDark) BEACON_CHASSIS_DARK else BEACON_CHASSIS_LIGHT,
        metallic = if (isDark) 0.30f else 0.10f,
        roughness = 0.32f,
    )
    val tweeterMat = rememberMaterialInstance(
        materialLoader = materialLoader,
        color = if (isDark) BEACON_DOME_DARK else BEACON_DOME_LIGHT,
        metallic = 0.55f,
        roughness = 0.18f,
    )
    val glowRingMat = rememberMaterialInstance(
        materialLoader = materialLoader,
        color = accentColor,
        metallic = 0.15f,
        roughness = 0.18f,
    )

    // Everything below is measured from the floor.
    Node(position = position.copy(y = SpatialAudioStage.FLOOR_Y)) {
        // Grounding contact shadow attached directly to the speaker node so it moves with the
        // speaker on orbit and drag — never stuck in the empty middle of the ring.
        ContactShadow(
            size = Size(0.60f, 0f, 0.60f),
            context = ContactShadowContext.Floor,
            intensity = if (isDark) 0.44f else 0.62f,
        )
        // Brushed aluminium base plinth resting cleanly on the studio floor.
        CylinderNode(
            radius = 0.152f,
            height = 0.028f,
            materialInstance = plinthMat,
            position = Position(y = 0.014f),
            apply = { beaconNodes.add(this) },
        )
        // Main acoustic enclosure body.
        CylinderNode(
            radius = 0.140f,
            height = 0.188f,
            materialInstance = chassisMat,
            position = Position(y = 0.122f),
            apply = { beaconNodes.add(this) },
        )
        // Luminous acoustic accent collar separating cabinet and tweeter dome.
        TorusNode(
            majorRadius = 0.146f,
            minorRadius = 0.018f,
            majorSegments = 56,
            minorSegments = 12,
            materialInstance = glowRingMat,
            position = Position(y = 0.214f),
            apply = { beaconNodes.add(this) },
        )
        // Sculpted omnidirectional tweeter dome.
        SphereNode(
            radius = 0.132f,
            materialInstance = tweeterMat,
            position = Position(y = 0.226f),
            apply = { beaconNodes.add(this) },
        )
    }
}

/**
 * The listener: a figure with headphones, standing in the middle of the floor and turned the way the
 * camera looks. The earphone that hears the bell takes the accent color and swells.
 */
@Composable
private fun SceneScope.ListenerFigure(
    headingDegrees: Float,
    leftShare: Float,
    rightShare: Float,
    accentColor: Color,
    isDark: Boolean,
) {
    val materialLoader = this.materialLoader
    val bodyMat = rememberMaterialInstance(
        materialLoader = materialLoader,
        color = if (isDark) LISTENER_DARK else LISTENER_LIGHT,
        metallic = 0f,
        roughness = 0.42f,
    )
    val bandMat = rememberMaterialInstance(
        materialLoader = materialLoader,
        color = accentColor,
        metallic = 0.15f,
        roughness = 0.18f,
    )
    val quietColor = if (isDark) EARPHONE_QUIET_DARK else EARPHONE_QUIET_LIGHT
    val ears = listOf(-1f to leftShare, 1f to rightShare)
    val earMaterials = ears.map { (side, _) ->
        key(side, isDark) { rememberUnlitMaterialInstance(materialLoader = materialLoader, color = quietColor) }
    }
    SideEffect {
        ears.forEachIndexed { index, (_, share) ->
            earMaterials[index].setColor(lerp(quietColor, accentColor, share))
        }
    }

    // Only something to look at: a finger that lands on it turns the scene.
    val untouchable: Node.() -> Unit = {
        isTouchable = false
        collisionShape = null
    }
    Node(
        position = Position(y = SpatialAudioStage.FLOOR_Y),
        rotation = Rotation(y = headingDegrees),
    ) {
        ContactShadow(
            size = Size(0.24f, 0f, 0.24f),
            context = ContactShadowContext.Floor,
            intensity = if (isDark) 0.44f else 0.62f,
        )
        CylinderNode(
            radius = 0.056f,
            height = 0.014f,
            materialInstance = bodyMat,
            position = Position(y = 0.007f),
            apply = untouchable,
        )
        ConeNode(
            radius = 0.048f,
            height = 0.26f,
            materialInstance = bodyMat,
            position = Position(y = 0.014f + 0.13f),
            apply = untouchable,
        )
        SphereNode(
            radius = HEAD_RADIUS,
            materialInstance = bodyMat,
            position = Position(y = EAR_HEIGHT),
            apply = untouchable,
        )
        TubeNode(
            points = HEADBAND_POINTS,
            radius = 0.008f,
            radialSegments = 12,
            materialInstance = bandMat,
            position = Position(y = EAR_HEIGHT),
            apply = untouchable,
        )
        ears.forEachIndexed { index, (side, share) ->
            // A cylinder stands along Y; an earphone lies along X, against the head.
            CylinderNode(
                radius = 0.026f,
                height = 0.024f,
                materialInstance = earMaterials[index],
                position = Position(x = side * HEADBAND_RADIUS, y = EAR_HEIGHT),
                rotation = Rotation(z = 90f),
                scale = Scale(1f + EARPHONE_SWELL * share),
                apply = untouchable,
            )
        }
    }
}

@Composable
private fun SpatialAudioHudPill(
    label: String,
    left: Float,
    right: Float,
    falloffMode: FalloffMode,
    onSelectFalloff: (FalloffMode) -> Unit,
) {
    val chrome = LocalStageChrome.current
    // The side column scrolls. Let the volume wrap beside the curve switch without clipping it.
    val side = isDemoSideLayout()
    val shape = RoundedCornerShape(if (side) SceneViewTokens.Radius.lg else SceneViewTokens.Radius.full)
    Row(
        modifier = Modifier
            .widthIn(max = HUD_MAX_WIDTH)
            .overMediaEdge(shape, ring = chrome.edgeRing, halo = chrome.edgeHalo)
            .clip(shape)
            .background(chrome.glass)
            .padding(horizontal = SceneViewTokens.Space.md, vertical = SceneViewTokens.Space.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = chrome.onGlass,
                maxLines = if (side) Int.MAX_VALUE else 2,
                overflow = TextOverflow.Ellipsis,
            )
            // One bar per ear, filling from the middle outward: the side that hears the bell is the side
            // that grows. A screen reader has the distance and the volume in words. Left stays on the left
            // in every language: these are the sides of the scene.
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(
                    modifier = Modifier.fillMaxWidth().clearAndSetSemantics { },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs),
                ) {
                    EarLabel(stringResource(R.string.demo_spatial_audio_left))
                    EarMeter(level = left, modifier = Modifier.weight(1f).graphicsLayer { scaleX = -1f })
                    EarMeter(level = right, modifier = Modifier.weight(1f))
                    EarLabel(stringResource(R.string.demo_spatial_audio_right))
                }
            }
        }
        Spacer(modifier = Modifier.width(SceneViewTokens.Space.xs))
        // One chip that names the curve in use and switches to the other. It is a button with a
        // current value, not a box that is ticked for one curve and empty for the other.
        val falloffLabel = stringResource(R.string.demo_spatial_audio_falloff_label)
        val modeLabel = stringResource(falloffMode.label)
        FilterChip(
            selected = true,
            onClick = { onSelectFalloff(falloffMode.other) },
            label = { Text(text = modeLabel, modifier = Modifier.clearAndSetSemantics { }) },
            modifier = Modifier.semantics {
                role = Role.Button
                contentDescription = falloffLabel
                stateDescription = modeLabel
            },
        )
    }
}

@Composable
private fun EarLabel(text: String) {
    Text(text = text, style = MaterialTheme.typography.labelSmall, color = LocalStageChrome.current.onGlass)
}

@Composable
private fun EarMeter(level: Float, modifier: Modifier) {
    val chrome = LocalStageChrome.current
    LinearProgressIndicator(
        progress = { level.coerceIn(0f, 1f) },
        modifier = modifier.height(METER_HEIGHT),
        color = chrome.accent,
        trackColor = chrome.track,
        drawStopIndicator = {},
    )
}

@Composable
private fun FalloffSelector(falloffMode: FalloffMode, onSelect: (FalloffMode) -> Unit) {
    Text(
        stringResource(R.string.demo_spatial_audio_falloff_label),
        style = MaterialTheme.typography.labelLarge,
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
    ) {
        FalloffMode.entries.forEach { mode ->
            FilterChip(
                selected = falloffMode == mode,
                onClick = { onSelect(mode) },
                label = { Text(stringResource(mode.label)) },
            )
        }
    }
}

private const val NANOS_PER_SECOND = 1_000_000_000f
private const val ORBIT_REV_PER_SEC = 0.16f

/** Half a turn around the listener in a third of a second: a drag never waits, a crossing is heard. */
private const val DRAG_REV_PER_SEC = 1.5f
private const val WAVE_PERIOD_SEC = 1.8f
private const val WAVE_BASE_RADIUS = 0.17f
private const val WAVE_MIN_SCALE = 1.0f
private const val WAVE_MAX_SCALE = 2.15f
private const val WAVE_ALPHA_MAX = 0.78f
private const val QA_WAVE_PROGRESS = 0.28f
private const val HEADING_EPSILON_DEGREES = 0.1f

private const val EAR_HEIGHT = 0.30f
private const val HEAD_RADIUS = 0.054f
private const val HEADBAND_RADIUS = 0.062f
private const val EARPHONE_SWELL = 0.35f

/** Half a circle over the head, from the left ear to the right one. */
private val HEADBAND_POINTS = List(25) { step ->
    val angle = SpatialAudioStage.TAU / 2f * (1f - step / 24f)
    Position(x = HEADBAND_RADIUS * cos(angle), y = HEADBAND_RADIUS * sin(angle))
}
private val WAVE_PHASES = listOf(0f, 1f / 3f, 2f / 3f)
private val HUD_MAX_WIDTH = 340.dp
private val METER_HEIGHT = 4.dp

private val TRACK_RING_LIGHT = Color(0xFFB5C0D2)
private val TRACK_RING_DARK = Color(0xFF5D6F8E)
private val INNER_RING_LIGHT = Color(0xFFD5DCE9)
private val INNER_RING_DARK = Color(0xFF3E4D66)
private val BEACON_PLINTH_LIGHT = Color(0xFFC5CEDC)
private val BEACON_PLINTH_DARK = Color(0xFF495468)
private val BEACON_CHASSIS_LIGHT = Color(0xFFF4F7FC)
private val BEACON_CHASSIS_DARK = Color(0xFF2E3749)
private val BEACON_DOME_LIGHT = Color(0xFF1D2638)
private val BEACON_DOME_DARK = Color(0xFFD6E0F2)
private val LISTENER_LIGHT = Color(0xFFE3E9F3)
private val LISTENER_DARK = Color(0xFFD6E0F2)
private val EARPHONE_QUIET_LIGHT = Color(0xFFB5C0D2)
private val EARPHONE_QUIET_DARK = Color(0xFF3E4D66)

@Preview(name = "Spatial Audio (light)", showBackground = true)
@Composable
private fun SpatialAudioDemoPreviewLight() {
    SceneViewDemoTheme(darkTheme = false) { SpatialAudioDemo(onBack = {}) }
}

@Preview(
    name = "Spatial Audio (dark)",
    showBackground = true,
    uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun SpatialAudioDemoPreviewDark() {
    SceneViewDemoTheme(darkTheme = true) { SpatialAudioDemo(onBack = {}) }
}
