package io.github.sceneview.demo.demos

import android.view.MotionEvent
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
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
import io.github.sceneview.demo.demos.internal.SpatialAudioDragSession
import io.github.sceneview.demo.demos.internal.SpatialAudioStage
import io.github.sceneview.demo.demos.internal.formatMeasureLength
import io.github.sceneview.demo.fitOrbitRadius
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
import io.github.sceneview.sample.rememberMaterialInstance
import io.github.sceneview.sample.rememberUnlitMaterialInstance
import io.github.sceneview.utils.forwardDirection
import io.github.sceneview.utils.screenToRay
import io.github.sceneview.utils.upDirection
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Positional 3D audio on a studio stage ([SceneStage.Studio]) using [SpatialAudioNode],
 * [setSpatialAudioListenerPose], [AudioFalloff], and [CollisionSystem.hitTest].
 *
 * A crafted acoustic speaker beacon either glides around a brushed showroom track or stays
 * wherever the user drags it across the floor plane (`view.screenToRay`), radiating horizontal
 * wave rings across the studio ground shadow. The camera is always the listener: orbiting it
 * pans stereo balance and shifts attenuation volume in real time.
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

    var orbitAngleRad by remember { mutableFloatStateOf(SpatialAudioStage.QA_ORBIT_ANGLE_RAD) }
    var customPosition by remember { mutableStateOf<Position?>(null) }
    var waveProgress by remember { mutableFloatStateOf(QA_WAVE_PROGRESS) }
    // Camera target tracks the speaker itself so pinching in zooms directly into the sound source.
    var focusTarget by remember {
        val initial = SpatialAudioStage.orbitPosition(SpatialAudioStage.QA_ORBIT_ANGLE_RAD)
        mutableStateOf(Position(initial.x, SPEAKER_TARGET_Y, initial.z))
    }
    var preservedCameraEye by remember { mutableStateOf<Position?>(null) }
    var focusGeneration by remember { mutableIntStateOf(0) }

    LaunchedEffect(qaMode, autoOrbit, audioEnabled) {
        if (qaMode) return@LaunchedEffect
        var lastNanos = 0L
        withFrameNanos { lastNanos = it }
        while (true) {
            withFrameNanos { nowNanos ->
                val dtSec = (nowNanos - lastNanos).coerceAtLeast(0L) / NANOS_PER_SECOND
                lastNanos = nowNanos
                if (autoOrbit) {
                    orbitAngleRad = (orbitAngleRad + dtSec * TAU * ORBIT_REV_PER_SEC) % TAU
                }
                if (audioEnabled) {
                    waveProgress = (waveProgress + dtSec / WAVE_PERIOD_SEC) % 1f
                }
            }
        }
    }

    val sourcePosition = customPosition ?: SpatialAudioStage.orbitPosition(orbitAngleRad)
    val latestSourcePosition by rememberUpdatedState(sourcePosition)
    val activeFalloff = remember(falloffMode) {
        when (falloffMode) {
            FalloffMode.Inverse -> AudioFalloff.Inverse(refDistance = 1.35f, maxDistance = 6.5f)
            FalloffMode.Linear -> AudioFalloff.Linear(refDistance = 1.05f, maxDistance = 4.5f)
        }
    }

    var listenerDistanceMeters by remember { mutableFloatStateOf(INITIAL_DISTANCE_M) }
    val gain = AudioFalloff.gainFor(activeFalloff, listenerDistanceMeters)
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
            customPosition = null
            orbitAngleRad = SpatialAudioStage.QA_ORBIT_ANGLE_RAD
            val initial = SpatialAudioStage.orbitPosition(SpatialAudioStage.QA_ORBIT_ANGLE_RAD)
            focusTarget = Position(initial.x, SPEAKER_TARGET_Y, initial.z)
            preservedCameraEye = null
            focusGeneration++
            if (!qaMode) audioController?.play()
            recenter.recenter()
        },
        dock = listOf(
            DockItem(
                icon = if (audioEnabled) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                label = stringResource(R.string.demo_spatial_audio_play),
                onClick = {
                    val next = !audioEnabled
                    audioEnabled = next
                    if (next) audioController?.play() else audioController?.pause()
                },
                selected = audioEnabled,
            ),
            DockItem(
                icon = if (autoOrbit) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                label = stringResource(R.string.demo_spatial_audio_orbit),
                onClick = {
                    val next = !autoOrbit
                    if (next) {
                        // Resume smoothly from the speaker's current azimuth instead of snapping.
                        customPosition?.let { dragged ->
                            if (dragged.x != 0f || dragged.z != 0f) {
                                orbitAngleRad = ((atan2(dragged.z, dragged.x) % TAU) + TAU) % TAU
                            }
                        }
                        customPosition = null
                        focusTarget = Position(0f, SPEAKER_TARGET_Y, 0f)
                        preservedCameraEye = null
                        focusGeneration++
                    } else {
                        val pos = latestSourcePosition
                        focusTarget = Position(pos.x, SPEAKER_TARGET_Y, pos.z)
                        preservedCameraEye = null
                        focusGeneration++
                    }
                    autoOrbit = next
                },
                selected = autoOrbit,
            ),
            recenterDockItem(recenter),
        ),
        bottomOverlay = if (compactHeight) null else {
            {
                SpatialAudioHudPill(
                    gain = gain,
                    falloffMode = falloffMode,
                    onSelectFalloff = { falloffMode = it },
                )
            }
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
        val cameraNode = rememberCameraNode(engine) { focalLength = STUDIO_FOCAL_LENGTH_MM }

        BoxWithConstraints(modifier = Modifier.fillMaxSize().background(studioBackdrop)) {
            val frame = demoSceneFrame()
            val orbitDistance = remember(frame.restingAspect) {
                fitOrbitRadius(
                    extentX = STAGE_FRAMING_EXTENT_XZ,
                    extentY = STAGE_FRAMING_EXTENT_Y,
                    extentZ = STAGE_FRAMING_EXTENT_XZ,
                    aspect = frame.restingAspect,
                    elevationDegrees = CAMERA_ELEVATION_DEG,
                    fill = HERO_FILL,
                    focalLengthMm = STUDIO_FOCAL_LENGTH_MM,
                )
            }
            val orbitHome = remember(orbitDistance, focusTarget) {
                val az = Math.toRadians(CAMERA_AZIMUTH_DEG.toDouble())
                val el = Math.toRadians(CAMERA_ELEVATION_DEG.toDouble())
                Position(
                    x = focusTarget.x + (orbitDistance * sin(az) * cos(el)).toFloat(),
                    y = focusTarget.y + (orbitDistance * sin(el)).toFloat(),
                    z = focusTarget.z + (orbitDistance * cos(az) * cos(el)).toFloat(),
                )
            }
            val cameraManipulator = rememberCameraManipulator(
                orbitHomePosition = preservedCameraEye ?: orbitHome,
                targetPosition = focusTarget,
                key = Pair(recenter.generation, focusGeneration),
            )
            // Keep RecenterCoverageTest's canonical `key = recenter.generation` contract clear:
            // recentering resets any custom drag eye offset back to the home distance.
            LaunchedEffect(recenter.generation) {
                preservedCameraEye = null
                val pos = latestSourcePosition
                focusTarget = Position(pos.x, SPEAKER_TARGET_Y, pos.z)
            }

            fun refitCameraOnSpeaker(speakerPos: Position) {
                val camera = view.camera
                if (camera != null) {
                    camera.getPosition(cameraPosScratch)
                    preservedCameraEye = Position(
                        cameraPosScratch[0].toFloat(),
                        cameraPosScratch[1].toFloat(),
                        cameraPosScratch[2].toFloat(),
                    )
                }
                focusTarget = Position(speakerPos.x, SPEAKER_TARGET_Y, speakerPos.z)
                focusGeneration++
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
                                dragSession.onStartDrag()
                            } else {
                                false
                            }
                        }
                        MotionEvent.ACTION_MOVE -> {
                            if (!dragSession.canMove(event.pointerCount)) return@SceneView false
                            val ray = view.screenToRay(event.x, event.y)
                            val projected = ray?.let {
                                SpatialAudioStage.projectRayToStageFloor(
                                    rayOrigin = it.origin,
                                    rayDirection = it.direction,
                                    planeY = SpatialAudioStage.EMITTER_Y,
                                )
                            }
                            if (projected != null) customPosition = projected
                            true
                        }
                        MotionEvent.ACTION_UP -> {
                            val endedDrag = dragSession.onPrimaryUp()
                            if (endedDrag) refitCameraOnSpeaker(latestSourcePosition)
                            endedDrag
                        }
                        MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> {
                            val cancelledDrag = dragSession.onSecondaryOrCancel()
                            if (cancelledDrag) refitCameraOnSpeaker(latestSourcePosition)
                            cancelledDrag
                        }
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
                        falloff = activeFalloff,
                        loop = true,
                        autoPlay = audioEnabled && !qaMode,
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
                text = stringResource(R.string.demo_spatial_audio_hud_level),
                style = MaterialTheme.typography.labelSmall,
                color = chrome.onGlass,
                maxLines = 1,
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
        FilterChip(
            selected = falloffMode == FalloffMode.Inverse,
            onClick = {
                onSelectFalloff(
                    if (falloffMode == FalloffMode.Inverse) FalloffMode.Linear else FalloffMode.Inverse
                )
            },
            label = {
                Text(
                    text = stringResource(
                        if (falloffMode == FalloffMode.Inverse) R.string.demo_spatial_audio_inverse
                        else R.string.demo_spatial_audio_linear
                    ),
                )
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
        FilterChip(
            selected = falloffMode == FalloffMode.Inverse,
            onClick = { onSelect(FalloffMode.Inverse) },
            label = { Text(stringResource(R.string.demo_spatial_audio_inverse)) },
        )
        FilterChip(
            selected = falloffMode == FalloffMode.Linear,
            onClick = { onSelect(FalloffMode.Linear) },
            label = { Text(stringResource(R.string.demo_spatial_audio_linear)) },
        )
    }
}

private enum class FalloffMode { Inverse, Linear }

private const val TAU = 2f * PI.toFloat()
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
private const val STUDIO_FOCAL_LENGTH_MM = 37.0
private const val CAMERA_AZIMUTH_DEG = 24f
private const val CAMERA_ELEVATION_DEG = 22f
private const val HERO_FILL = 0.90f
private const val STAGE_FRAMING_EXTENT_XZ = 0.66f
private const val STAGE_FRAMING_EXTENT_Y = 0.44f
private const val SPEAKER_TARGET_Y = 0.04f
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
