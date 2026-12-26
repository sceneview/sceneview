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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import io.github.sceneview.SceneScope
import io.github.sceneview.SceneView
import io.github.sceneview.SurfaceType
import io.github.sceneview.audio.AudioController
import io.github.sceneview.audio.AudioFalloff
import io.github.sceneview.audio.AudioListener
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
import io.github.sceneview.utils.forwardDirection
import io.github.sceneview.utils.screenToRay
import io.github.sceneview.utils.upDirection
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Positional 3D audio with [SpatialAudioNode], [setSpatialAudioListenerPose] and [AudioFalloff].
 *
 * **What the scene shows:**
 *  * The **speaker is the sound source** — the looping bell is attached to it. Rings spread over the
 *    floor around it, so the emitter is unmistakable even with the sound off.
 *  * The **thin circle on the floor is its path**. The speaker travels round it, or stays where the
 *    user drags it (`collisionSystem.hitTest` to grab it, `view.screenToRay` to follow the finger).
 *  * The **listener is the camera — the user**. It has no body in the scene, so a live readout reports
 *    the distance from it to the speaker and the resulting volume.
 *
 * The camera orbits the **center of the floor**, never the speaker: from there, going round the scene
 * moves the bell from one ear to the other. A camera aimed at the source would keep it dead ahead at
 * a constant distance, and nothing would be left to hear.
 *
 * Two falloff curves are pickable ([FalloffMode]), far enough apart where the screen opens for the
 * switch to be heard, and seen on the level meter without headphones.
 *
 * Implementation notes:
 *  * The audio asset is `audio/bell.wav` (CC0, see `assets/audio/CREDITS.md`).
 *  * The source position is Compose state, ticked by a `withFrameNanos` loop: it moves in the
 *    recomposition domain rather than via `Node.onFrame` imperative writes, because the audio node
 *    reads its `position` parameter through a `SideEffect`.
 *  * The wave rings animate through `scale` and a per-frame alpha, never through `majorRadius`: a
 *    radius change rebuilds the torus geometry, a scale change is a transform push (#2653).
 *  * The listener pose is pushed every frame from the `SceneView`'s `onFrame` callback, so pan and
 *    gain track the camera in real time, even while the user orbits by touch.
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

    // Where the speaker stands, around the center of the floor. A drag writes both; the orbit turns
    // the angle and brings the radius back to the circle.
    var orbitAngleRad by remember { mutableFloatStateOf(SpatialAudioStage.QA_ORBIT_ANGLE_RAD) }
    var orbitRadius by remember { mutableFloatStateOf(SpatialAudioStage.ORBIT_RADIUS) }
    var waveProgress by remember { mutableFloatStateOf(QA_WAVE_PROGRESS) }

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
                if (autoOrbit) {
                    orbitAngleRad = (orbitAngleRad + dtSec * SpatialAudioStage.TAU * ORBIT_REV_PER_SEC) %
                        SpatialAudioStage.TAU
                    orbitRadius = SpatialAudioStage.easeToOrbit(orbitRadius, dtSec)
                }
                if (audioEnabled) {
                    waveProgress = (waveProgress + dtSec / WAVE_PERIOD_SEC) % 1f
                }
            }
        }
    }

    val sourcePosition = SpatialAudioStage.orbitPosition(orbitAngleRad, orbitRadius)
    val latestSourcePosition by rememberUpdatedState(sourcePosition)

    var listenerDistanceMeters by remember { mutableFloatStateOf(INITIAL_DISTANCE_M) }
    // The very gain the audio backend applies, so the meter cannot drift from what the ears hear.
    val gain = AudioFalloff.gainFor(falloffMode.curve, listenerDistanceMeters)
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val accentColor = MaterialTheme.demoAccent
    val compactHeight = isDemoCompactHeight()
    val beaconNodes = remember { mutableSetOf<Node>() }
    val dragSession = remember { SpatialAudioDragSession() }
    val cameraPosScratch = remember { DoubleArray(3) }

    val locale = LocalLocale.current.platformLocale
    val readoutText = stringResource(
        R.string.demo_spatial_audio_readout,
        formatMeasureLength(listenerDistanceMeters, locale),
        (gain * 100f).roundToInt(),
    )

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
            orbitAngleRad = SpatialAudioStage.QA_ORBIT_ANGLE_RAD
            orbitRadius = SpatialAudioStage.ORBIT_RADIUS
            recenter.recenter()
        },
        dock = listOf(
            DockItem(
                icon = if (audioEnabled) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                label = stringResource(R.string.demo_spatial_audio_play),
                onClick = { audioEnabled = !audioEnabled },
                selected = audioEnabled,
            ),
            DockItem(
                icon = if (autoOrbit) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                label = stringResource(R.string.demo_spatial_audio_orbit),
                onClick = { autoOrbit = !autoOrbit },
                selected = autoOrbit,
            ),
            recenterDockItem(recenter),
        ),
        bottomOverlay = {
            SpatialAudioHudPill(
                // On a phone held sideways there is one row to spare, not two: the meter's own
                // caption gives way to the distance and the volume.
                label = if (compactHeight) readoutText else stringResource(R.string.demo_spatial_audio_hud_level),
                gain = gain,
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
                            if (hitBeacon) {
                                autoOrbit = false
                                dragSession.onStartDrag(latestSourcePosition, stagePointUnder(event))
                            } else {
                                false
                            }
                        }
                        MotionEvent.ACTION_MOVE -> {
                            if (!dragSession.canMove(event.pointerCount)) return@SceneView false
                            dragSession.follow(stagePointUnder(event))?.let { (angle, radius) ->
                                orbitAngleRad = angle
                                orbitRadius = radius
                            }
                            true
                        }
                        MotionEvent.ACTION_UP -> dragSession.onPrimaryUp()
                        MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL ->
                            dragSession.onSecondaryOrCancel()
                        else -> false
                    }
                },
                onFrame = { nanos ->
                    firstFrame.onFrame(nanos)
                    val camera = view.camera ?: return@SceneView
                    camera.getPosition(cameraPosScratch)
                    val camPos = Position(
                        cameraPosScratch[0].toFloat(),
                        cameraPosScratch[1].toFloat(),
                        cameraPosScratch[2].toFloat(),
                    )
                    val forward = camera.forwardDirection
                    val up = camera.upDirection
                    setSpatialAudioListenerPose(
                        position = camPos,
                        forward = Position(forward.x, forward.y, forward.z),
                        up = Position(up.x, up.y, up.z),
                    )
                    val emitter = latestSourcePosition
                    val dx = camPos.x - emitter.x
                    val dy = camPos.y - emitter.y
                    val dz = camPos.z - emitter.z
                    val distance = sqrt(dx * dx + dy * dy + dz * dz)
                    if (abs(distance - listenerDistanceMeters) >= READOUT_EPSILON_M) {
                        listenerDistanceMeters = distance
                    }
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

                // Studio acoustic orbit guide on the floor plane (never casts a shadow).
                TorusNode(
                    majorRadius = SpatialAudioStage.ORBIT_RADIUS,
                    minorRadius = 0.0040f,
                    majorSegments = 96,
                    minorSegments = 8,
                    materialInstance = outerRingMat,
                    position = Position(y = SpatialAudioStage.FLOOR_Y),
                    apply = {
                        isTouchable = false
                        collisionShape = null
                        isShadowCaster = false
                        isShadowReceiver = false
                    },
                )
                TorusNode(
                    majorRadius = 0.14f,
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

                AudioListener()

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

    Node(position = position) {
        // Grounding contact shadow attached directly to the speaker node so it moves with the
        // speaker on orbit and drag — never stuck in the empty middle of the ring.
        ContactShadow(
            size = Size(0.60f, 0f, 0.60f),
            context = ContactShadowContext.Floor,
            intensity = if (isDark) 0.44f else 0.62f,
            position = Position(y = SpatialAudioStage.FLOOR_Y - SpatialAudioStage.EMITTER_Y),
        )
        // Brushed aluminium base plinth resting cleanly on the studio floor.
        CylinderNode(
            radius = 0.152f,
            height = 0.028f,
            materialInstance = plinthMat,
            position = Position(y = SpatialAudioStage.FLOOR_Y + 0.014f),
            apply = { beaconNodes.add(this) },
        )
        // Main acoustic enclosure body.
        CylinderNode(
            radius = 0.140f,
            height = 0.188f,
            materialInstance = chassisMat,
            position = Position(y = SpatialAudioStage.FLOOR_Y + 0.122f),
            apply = { beaconNodes.add(this) },
        )
        // Luminous acoustic accent collar separating cabinet and tweeter dome.
        TorusNode(
            majorRadius = 0.146f,
            minorRadius = 0.018f,
            majorSegments = 56,
            minorSegments = 12,
            materialInstance = glowRingMat,
            position = Position(y = SpatialAudioStage.FLOOR_Y + 0.214f),
            apply = { beaconNodes.add(this) },
        )
        // Sculpted omnidirectional tweeter dome.
        SphereNode(
            radius = 0.132f,
            materialInstance = tweeterMat,
            position = Position(y = SpatialAudioStage.FLOOR_Y + 0.226f),
            apply = { beaconNodes.add(this) },
        )
    }
}

@Composable
private fun SpatialAudioHudPill(
    label: String,
    gain: Float,
    falloffMode: FalloffMode,
    onSelectFalloff: (FalloffMode) -> Unit,
) {
    val chrome = LocalStageChrome.current
    val shape = RoundedCornerShape(SceneViewTokens.Radius.full)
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
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            LinearProgressIndicator(
                progress = { gain.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(METER_HEIGHT)
                    .clearAndSetSemantics { },
                color = chrome.accent,
                trackColor = chrome.track,
            )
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
private const val ORBIT_REV_PER_SEC = 0.22f
private const val WAVE_PERIOD_SEC = 1.8f
private const val WAVE_BASE_RADIUS = 0.17f
private const val WAVE_MIN_SCALE = 1.0f
private const val WAVE_MAX_SCALE = 2.15f
private const val WAVE_ALPHA_MAX = 0.78f
private const val QA_WAVE_PROGRESS = 0.28f
private const val READOUT_EPSILON_M = 0.01f
private const val INITIAL_DISTANCE_M = 1.8f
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
