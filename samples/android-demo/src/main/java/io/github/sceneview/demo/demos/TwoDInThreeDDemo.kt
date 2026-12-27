package io.github.sceneview.demo.demos

import android.view.MotionEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.google.android.filament.MaterialInstance
import io.github.sceneview.SceneScope
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.components.PRIORITY_DEFAULT
import io.github.sceneview.components.PRIORITY_LAST
import io.github.sceneview.demo.DemoPreviewPlaceholder
import io.github.sceneview.demo.DemoPreviews
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.DockItem
import io.github.sceneview.demo.R
import io.github.sceneview.demo.SceneViewColors
import io.github.sceneview.demo.demoSceneFrame
import io.github.sceneview.demo.demoStudioBackdrop
import io.github.sceneview.demo.demos.internal.GalleryStandSpec
import io.github.sceneview.demo.demos.internal.MixerPart
import io.github.sceneview.demo.demos.internal.PanelsStageLayout
import io.github.sceneview.demo.demos.internal.StreamPhase
import io.github.sceneview.demo.demos.internal.fitInside
import io.github.sceneview.demo.demos.internal.videoTransport
import io.github.sceneview.demo.isDemoCompactHeight
import io.github.sceneview.demo.recenterDockItem
import io.github.sceneview.demo.rememberCameraRecenter
import io.github.sceneview.demo.rememberFirstFrameState
import io.github.sceneview.demo.theme.Atelier
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.material.setColor
import io.github.sceneview.material.setMetallic
import io.github.sceneview.material.setRoughness
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.ViewNode
import io.github.sceneview.rememberCollisionSystem
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberOnGestureListener
import io.github.sceneview.rememberRenderInvalidator
import io.github.sceneview.rememberView
import io.github.sceneview.rememberViewNodeManager
import io.github.sceneview.sample.LifecycleAwareLaunchedEffect

/**
 * Panels & Media showcase: live Compose UI ([ViewNode]), exhibition photography ([ImageNode]),
 * and streamed video ([VideoNode]) staged on [SceneStage.Studio] alongside a customizable glTF
 * product hero.
 */
@Composable
fun TwoDInThreeDDemo(onBack: () -> Unit) {
    val title = stringResource(R.string.demo_two_d_in_three_d_title)
    if (LocalInspectionMode.current) {
        DemoPreviewPlaceholder(title = title, onBack = onBack)
        return
    }
    val layout = PanelsStageLayout
    val qa = DemoSettings.qaMode
    val strip = isDemoCompactHeight()
    val showcase = layout.showcase(strip)
    val pedestalOrigin = layout.pedestalOrigin(strip)
    val standSpec = layout.standSpec(strip)

    var selectedPart by remember { mutableStateOf(MixerPart.Body) }
    var choices by remember { mutableStateOf<Map<MixerPart, Int>>(emptyMap()) }
    var alwaysOnTop by remember { mutableStateOf(true) }
    var faceCamera by remember { mutableStateOf(true) }
    var spinning by remember { mutableStateOf(false) }
    var yaw by remember { mutableFloatStateOf(0f) }
    var pulseRequest by remember { mutableIntStateOf(0) }
    val pulse = remember { Animatable(1f) }
    LaunchedEffect(pulseRequest) {
        pulse.snapTo(1f)
        if (pulseRequest > 0) {
            pulse.animateTo(layout.PULSE_SCALE, tween(SceneViewTokens.Duration.shortMillis))
            pulse.animateTo(1f, SceneViewTokens.Motion.spring())
        }
    }
    LifecycleAwareLaunchedEffect(spinning, qa) {
        if (!spinning || qa) return@LifecycleAwareLaunchedEffect
        var previous = 0L
        while (true) withFrameNanos { now ->
            if (previous != 0L) yaw = layout.nextTurntableYaw(yaw, now - previous)
            previous = now
        }
    }

    val engine = rememberEngine()
    val view = rememberView(engine)
    // Declare materialLoader and custom finishes BEFORE modelLoader / rememberModelInstance so
    // Compose disposes the model first and finishes never free while still bound to a renderable.
    val materials = rememberMaterialLoader(engine)
    val swatchColors = remember {
        listOf(PORCELAIN_SWATCH, SceneViewColors.Primary, TITANIUM_SWATCH, GOLD_SWATCH)
    }
    val finishes = remember(materials) {
        listOf(
            materials.createColorInstance(swatchColors[0], metallic = 0f, roughness = 0.16f, reflectance = 0.65f),
            materials.createColorInstance(swatchColors[1], metallic = 0.18f, roughness = 0.14f, reflectance = 0.72f),
            materials.createColorInstance(swatchColors[2], metallic = 0.92f, roughness = 0.32f),
            materials.createColorInstance(swatchColors[3], metallic = 0.94f, roughness = 0.18f),
        )
    }
    DisposableEffect(materials, finishes) {
        onDispose { finishes.forEach(materials::destroyMaterialInstance) }
    }

    val modelLoader = rememberModelLoader(engine)
    val environments = rememberEnvironmentLoader(engine)
    val collisions = rememberCollisionSystem(view)
    val manager = rememberViewNodeManager()
    val invalidator = rememberRenderInvalidator()
    val recenter = rememberCameraRecenter()
    val firstFrame = rememberFirstFrameState(engine)
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f

    val mixerInstance = rememberModelInstance(modelLoader, layout.SUBJECT_ASSET)
    firstFrame.holdUntilModels(modelLoader, instancesLoaded = mixerInstance != null)
    var mixerNode by remember { mutableStateOf<ModelNode?>(null) }

    val plinthMaterial = rememberStudioMaterial(
        materials, if (isDark) PLINTH_DARK else PLINTH_LIGHT, metallic = 0.04f, roughness = 0.52f,
        invalidator::requestRender,
    )
    val railMaterial = rememberStudioMaterial(
        materials, if (isDark) RAIL_DARK else RAIL_LIGHT, metallic = 0.76f, roughness = 0.26f,
        invalidator::requestRender,
    )
    val frameMaterial = rememberStudioMaterial(
        materials, if (isDark) FRAME_DARK else FRAME_LIGHT, metallic = 0.58f, roughness = 0.32f,
        invalidator::requestRender,
    )

    LaunchedEffect(mixerNode, choices, recenter.generation) {
        val node = mixerNode ?: return@LaunchedEffect
        if (node.isModelDestroyed) return@LaunchedEffect
        node.parts.forEach { part ->
            val finishIndex = choices[MixerPart.fromGltfName(part.name)]
            if (finishIndex != null) part.setMaterialInstance(finishes[finishIndex]) else part.reset()
        }
        invalidator.requestRender()
    }

    val galleryImageResId = requireNotNull(DemoPreviews.resourceFor("model-viewer", dark = isDark))
    val screenAspect = layout.SCREEN_SIZE.x / layout.SCREEN_SIZE.y
    val loadingStill = rememberVideoStatusStill(
        stringResource(R.string.demo_two_d_in_three_d_video_loading), null, screenAspect,
    )
    val unavailableStill = rememberVideoStatusStill(
        stringResource(R.string.demo_two_d_in_three_d_video_unavailable),
        stringResource(R.string.demo_two_d_in_three_d_video_unavailable_detail),
        screenAspect,
    )

    val video = rememberStreamedVideo(MEDIA_VIDEO_URL)
    val playback = rememberPanelsVideoController(qa, video, recenter.generation, invalidator::requestRender)
    val rendered = remember(firstFrame, video, playback) {
        derivedStateOf { firstFrame.rendered.value && playback.isFrameSettled(qa, video.phase) }
    }
    val ready = remember(firstFrame, rendered) {
        derivedStateOf { rendered.value && firstFrame.sceneReady.value }
    }
    val transport = videoTransport(playback.playing, video.phase == StreamPhase.Failed, qa, playback.seekFallback)

    // Preallocated scratch vectors keep camera-facing updates allocation-free on every render tick.
    val initialEye = remember(layout) { layout.studioPoint(0f, 1.0f, 2.75f) }
    val cameraScratch = remember { DoubleArray(3) }
    val cameraEye = remember { Position(initialEye.x, initialEye.y, initialEye.z) }
    val cardTarget = remember { Position(initialEye.x, initialEye.y, initialEye.z) }
    var cardNode by remember { mutableStateOf<ViewNode?>(null) }
    val cardCameraPosition: () -> Position = remember(view, strip) {
        {
            view.camera?.getPosition(cameraScratch)?.let { coords ->
                cameraEye.x = coords[0].toFloat()
                cameraEye.y = coords[1].toFloat()
                cameraEye.z = coords[2].toFloat()
            }
            layout.writeScreenParallelTarget(
                cardWorld = cardNode?.worldPosition ?: layout.cardAnchor(strip),
                cameraWorld = cameraEye,
                focus = layout.ARC_FOCUS,
                out = cardTarget,
            )
        }
    }

    val touchCapture = remember { arrayOfNulls<ViewNode>(1) }
    LaunchedEffect(cardNode, alwaysOnTop) {
        cardNode?.let {
            it.materialInstance.setDepthCulling(!alwaysOnTop)
            it.setPriority(if (alwaysOnTop) PRIORITY_LAST else PRIORITY_DEFAULT)
            it.requestRender()
        }
    }

    val density = LocalDensity.current
    val cardPadding = SceneViewTokens.Space.md - SceneViewTokens.Space.xs
    val swatchSize = SceneViewTokens.Layout.touchTarget + SceneViewTokens.Space.xs
    val cardWidth = layout.CARD_WIDTH_DP.dp
    val cardHeight = with(density) {
        MaterialTheme.typography.labelMedium.lineHeight.toDp() +
            MaterialTheme.typography.labelLarge.lineHeight.toDp()
    } + swatchSize * 2 + SceneViewTokens.Space.xs * 2 + SceneViewTokens.Space.sm * 3 + cardPadding * 2
    val cardScale = layout.cardScale(layout.VIEW_CARD_METERS.x, cardWidth.value, density.density)

    DemoScaffold(
        title = title,
        onBack = onBack,
        themedStage = true,
        firstFrameRendered = rendered,
        sceneReady = ready,
        dock = listOf(
            DockItem(
                icon = if (transport.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                label = stringResource(
                    if (transport.playing) R.string.demo_two_d_in_three_d_pause
                    else R.string.demo_two_d_in_three_d_play,
                ),
                onClick = playback::toggle,
                enabled = transport.enabled,
                selected = transport.playing,
            ),
            DockItem(
                icon = Icons.Filled.RotateRight,
                label = stringResource(R.string.demo_two_d_in_three_d_spin),
                onClick = { spinning = !spinning },
                selected = spinning,
                enabled = !qa,
            ),
            DockItem(
                icon = Icons.AutoMirrored.Outlined.Undo,
                label = stringResource(R.string.demo_two_d_in_three_d_reset),
                onClick = { choices = emptyMap() },
                enabled = choices.isNotEmpty(),
            ),
            recenterDockItem(recenter),
        ),
        controls = {
            Text(
                stringResource(R.string.demo_two_d_in_three_d_explainer),
                style = MaterialTheme.typography.bodyMedium,
            )
            SwitchRow(
                stringResource(R.string.demo_two_d_in_three_d_face_camera),
                faceCamera,
                Modifier.padding(top = SceneViewTokens.Space.md),
            ) { faceCamera = it }
            SwitchRow(
                stringResource(R.string.demo_two_d_in_three_d_always_on_top),
                alwaysOnTop,
                Modifier.padding(top = SceneViewTokens.Space.sm),
            ) { alwaysOnTop = it }
            Text(
                stringResource(R.string.demo_two_d_in_three_d_model_credit),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = SceneViewTokens.Space.md),
            )
            Text(
                stringResource(R.string.demo_two_d_in_three_d_video_credit),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = SceneViewTokens.Space.xs),
            )
        },
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val sceneFrame = demoSceneFrame()
            SceneView(
                modifier = Modifier.fillMaxSize().demoStudioBackdrop(sceneFrame.contentPadding),
                contentPadding = sceneFrame.contentPadding,
                framingPadding = layout.FRAMING_PADDING,
                engine = engine,
                view = view,
                modelLoader = modelLoader,
                materialLoader = materials,
                environmentLoader = environments,
                collisionSystem = collisions,
                viewNodeWindowManager = manager,
                renderInvalidator = invalidator,
                autoCenterContent = false,
                stage = SceneStage.Studio,
                onFrame = { nanos -> firstFrame.onFrame(nanos) },
                onTouchEvent = { event, nearest ->
                    // Drawing the card last is visual only: when occluded behind the mixer with
                    // `alwaysOnTop`, look up the card hit on DOWN, forward the stream, and hand
                    // back false as soon as ViewNode releases a drag or pinch (#4033).
                    val captured = touchCapture[0]
                    if (captured != null && event.actionMasked != MotionEvent.ACTION_DOWN) {
                        val cardHit = nearest?.takeIf { it.node === captured }
                            ?: if (alwaysOnTop) collisions.hitTest(event).firstOrNull { it.node === captured } else null
                        val handled = if (cardHit != null) captured.onTouchEvent(event, cardHit)
                        else captured.onCapturedTouchEvent(event)
                        if (!handled || event.actionMasked == MotionEvent.ACTION_UP ||
                            event.actionMasked == MotionEvent.ACTION_CANCEL
                        ) {
                            touchCapture[0] = null
                        }
                        handled
                    } else if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                        touchCapture[0]?.onCapturedTouchEvent(event)
                        touchCapture[0] = null
                        if (alwaysOnTop && nearest?.node !== cardNode) {
                            val occludedHit = collisions.hitTest(event).firstOrNull { it.node === cardNode }
                            val hitNode = occludedHit?.node as? ViewNode
                            if (hitNode != null && hitNode.onTouchEvent(event, occludedHit)) {
                                touchCapture[0] = hitNode
                                true
                            } else {
                                false
                            }
                        } else {
                            false
                        }
                    } else {
                        false
                    }
                },
                onGestureListener = rememberOnGestureListener(
                    onSingleTapConfirmed = { _, node ->
                        when (node?.name) {
                            VIDEO_PANEL_TAG -> if (video.phase == StreamPhase.Ready && !qa) playback.toggle()
                            IMAGE_PANEL_TAG, PEDESTAL_TAG -> pulseRequest++
                            else -> if (node == null) selectedPart = MixerPart.Body
                        }
                    },
                ),
            ) {
                key(recenter.generation) {
                    Node(apply = { isHittable = false }) {
                        StudioPedestal(pedestalOrigin, yaw, plinthMaterial, railMaterial)
                        GalleryStand(standSpec, railMaterial)
                    }

                    if (mixerInstance != null) {
                        Node(
                            position = Position(pedestalOrigin.x, layout.HERO_BASE_Y, pedestalOrigin.z),
                            rotation = Rotation(y = yaw),
                            apply = { isHittable = false },
                        ) {
                            ModelNode(
                                modelInstance = mixerInstance,
                                autoAnimate = false,
                                scaleToUnits = layout.HERO_SCALE_TO_UNITS,
                                centerOrigin = Position(y = -1f),
                                rotation = Rotation(y = layout.HERO_HOME_YAW_DEGREES),
                                scale = Scale(pulse.value),
                                onPartTap = { hit ->
                                    selectedPart = MixerPart.fromGltfName(hit.part.name)
                                    pulseRequest++
                                },
                                apply = { mixerNode = this },
                            )
                        }
                    }

                    showcase.forEachIndexed { index, exhibit ->
                        key(index) {
                            val panelTag = if (index == 0) IMAGE_PANEL_TAG else VIDEO_PANEL_TAG
                            Node(
                                position = exhibit.position,
                                rotation = Rotation(y = exhibit.yawDegrees),
                                apply = { isHittable = false },
                            ) {
                                CubeNode(
                                    size = layout.frameSize(exhibit.size),
                                    materialInstance = frameMaterial,
                                    apply = { name = panelTag },
                                )
                                val player = video.player
                                if (index == 0) {
                                    ImageNode(
                                        imageResId = galleryImageResId,
                                        size = exhibit.size,
                                        position = layout.CONTENT_OFFSET,
                                        apply = { name = IMAGE_PANEL_TAG },
                                    )
                                } else if (player != null && video.phase == StreamPhase.Ready) {
                                    VideoNode(
                                        player = player,
                                        position = layout.CONTENT_OFFSET,
                                        size = fitInside(exhibit.size, player.videoWidth, player.videoHeight),
                                        apply = { playback.attached = true; name = VIDEO_PANEL_TAG },
                                    )
                                } else {
                                    ImageNode(
                                        bitmap = if (video.phase == StreamPhase.Failed) unavailableStill else loadingStill,
                                        size = exhibit.size,
                                        position = layout.CONTENT_OFFSET,
                                        apply = { isHittable = false },
                                    )
                                }
                            }
                        }
                    }

                    // A ViewNode reads its cameraPositionProvider once: keyed on faceCamera, it is built again
                    // with or without one. Without, the card goes back to its resting angle.
                    key(faceCamera) {
                        ViewNode(
                            windowManager = manager,
                            // Keep unlit so Compose surfaces hold exact Material contrast under IBL.
                            unlit = true,
                            position = layout.cardAnchor(strip),
                            rotation = layout.cardRestingRotation(),
                            scale = Scale(cardScale),
                            cameraPositionProvider = if (faceCamera) cardCameraPosition else null,
                            apply = { cardNode = this },
                        ) {
                            SceneViewDemoTheme(darkTheme = isDark) {
                                FinishCard(
                                    selectedPart = selectedPart,
                                    currentChoice = choices[selectedPart],
                                    swatchColors = swatchColors,
                                    isDark = isDark,
                                    modifier = Modifier.size(cardWidth, cardHeight),
                                    onCyclePart = {
                                        val entries = MixerPart.entries
                                        selectedPart = entries[(selectedPart.ordinal + 1) % entries.size]
                                        pulseRequest++
                                    },
                                    onSelectFinish = { index ->
                                        choices = choices + (selectedPart to index)
                                        pulseRequest++
                                    },
                                )
                            }
                        }
                    }
                }
            }

            // Below SceneView, whose render quality would otherwise turn both back on.
            LaunchedEffect(view) {
                // Bloom would spread the bright card onto the mixer beside it.
                view.bloomOptions = view.bloomOptions.apply { enabled = false }
                // The stage grounds the mixer with its own soft shadow. The shadow map adds nothing
                // you can see here, and took over half the frame time on the emulator.
                view.setShadowingEnabled(false)
                invalidator.requestRender()
            }
        }
    }
}

@Composable
private fun SceneScope.StudioPedestal(
    origin: Position,
    yaw: Float,
    plinthMaterial: MaterialInstance,
    railMaterial: MaterialInstance,
) {
    val layout = PanelsStageLayout
    Node(position = origin, apply = { isHittable = false }) {
        CylinderNode(
            radius = layout.PEDESTAL_RADIUS,
            height = layout.PEDESTAL_HEIGHT,
            sideCount = 64,
            position = Position(y = layout.PEDESTAL_HEIGHT / 2f),
            materialInstance = plinthMaterial,
            apply = { name = PEDESTAL_TAG },
        )
        CylinderNode(
            radius = layout.RING_RADIUS,
            height = layout.RING_HEIGHT,
            sideCount = 64,
            position = Position(y = layout.PEDESTAL_HEIGHT + layout.RING_HEIGHT / 2f),
            materialInstance = railMaterial,
            apply = { isHittable = false },
        )
        CylinderNode(
            radius = layout.TURNTABLE_RADIUS,
            height = layout.TURNTABLE_HEIGHT,
            sideCount = 64,
            position = Position(y = layout.PEDESTAL_HEIGHT + layout.TURNTABLE_HEIGHT / 2f),
            rotation = Rotation(y = yaw),
            materialInstance = plinthMaterial,
            apply = { isHittable = false },
        )
    }
}

@Composable
private fun SceneScope.GalleryStand(
    stand: GalleryStandSpec,
    railMaterial: MaterialInstance,
) {
    val layout = PanelsStageLayout
    stand.posts.forEachIndexed { idx, post ->
        key(idx) {
            CylinderNode(
                radius = layout.STAND_FOOT_RADIUS,
                height = layout.STAND_FOOT_HEIGHT,
                sideCount = 32,
                position = Position(post.basePosition.x, layout.STAND_FOOT_HEIGHT / 2f, post.basePosition.z),
                materialInstance = railMaterial,
                apply = { isHittable = false },
            )
            CylinderNode(
                radius = layout.STAND_POST_RADIUS,
                height = post.height,
                sideCount = 24,
                position = Position(post.basePosition.x, post.height / 2f, post.basePosition.z),
                materialInstance = railMaterial,
                apply = { isHittable = false },
            )
        }
    }
    stand.railCenter?.let { center ->
        CubeNode(
            size = stand.railSize,
            position = center,
            rotation = Rotation(y = layout.STAGE_AZIMUTH_DEGREES),
            materialInstance = railMaterial,
            apply = { isHittable = false },
        )
    }
}

@Composable
private fun FinishCard(
    selectedPart: MixerPart,
    currentChoice: Int?,
    swatchColors: List<Color>,
    isDark: Boolean,
    modifier: Modifier = Modifier,
    onCyclePart: () -> Unit,
    onSelectFinish: (Int) -> Unit,
) {
    val cardPadding = SceneViewTokens.Space.md - SceneViewTokens.Space.xs
    val swatchSize = SceneViewTokens.Layout.touchTarget + SceneViewTokens.Space.xs
    val partNames = mapOf(
        MixerPart.Body to R.string.demo_two_d_in_three_d_part_body,
        MixerPart.Bowl to R.string.demo_two_d_in_three_d_part_bowl,
        MixerPart.Controls to R.string.demo_two_d_in_three_d_part_controls,
    )
    val finishNames = listOf(
        R.string.demo_two_d_in_three_d_porcelain,
        R.string.demo_two_d_in_three_d_cobalt,
        R.string.demo_two_d_in_three_d_titanium,
        R.string.demo_two_d_in_three_d_gold,
    )

    Card(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        border = BorderStroke(SceneViewTokens.Layout.hairlineWidth, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(cardPadding),
            verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
        ) {
            Text(
                text = stringResource(R.string.demo_two_d_in_three_d_subject_label),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val cycleLabel = stringResource(R.string.demo_two_d_in_three_d_cycle_part)
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.small)
                    .clickable(role = Role.Button, onClick = onCyclePart)
                    .semantics { contentDescription = cycleLabel },
            ) {
                Row(
                    modifier = Modifier.padding(
                        horizontal = (SceneViewTokens.Space.xs + SceneViewTokens.Space.sm) / 2,
                        vertical = SceneViewTokens.Space.xs,
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(SceneViewTokens.Space.sm)
                            .clip(CircleShape)
                            .background(if (isDark) SceneViewColors.TintLight else SceneViewColors.Primary),
                    )
                    Spacer(Modifier.width(SceneViewTokens.Space.xs))
                    Text(
                        text = stringResource(partNames.getValue(selectedPart)),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector = Icons.Outlined.Tune,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(SceneViewTokens.Space.md),
                    )
                }
            }
            finishNames.indices.chunked(2).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm, Alignment.CenterHorizontally),
                ) {
                    row.forEach { index ->
                        val label = stringResource(finishNames[index])
                        val chosen = currentChoice == index
                        Surface(
                            selected = chosen,
                            onClick = { onSelectFinish(index) },
                            modifier = Modifier.size(swatchSize).semantics { contentDescription = label },
                            shape = CircleShape,
                            color = swatchColors[index],
                            border = BorderStroke(
                                SceneViewTokens.Space.xs / 2,
                                if (chosen) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                            ),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (chosen) {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = null,
                                        tint = if (swatchColors[index].luminance() > 0.42f) Atelier.Ink else Color.White,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Allocates one PBR [MaterialInstance] per [materialLoader] and updates its color in place across
 * theme switches, avoiding destroying an instance while Filament nodes still reference it.
 */
@Composable
private fun rememberStudioMaterial(
    materialLoader: MaterialLoader,
    color: Color,
    metallic: Float,
    roughness: Float,
    onUpdated: () -> Unit,
): MaterialInstance {
    val instance = remember(materialLoader) { materialLoader.createColorInstance(color, metallic, roughness) }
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

private val PORCELAIN_SWATCH = Color(0xFFF3EFE8)
private val TITANIUM_SWATCH = Color(0xFFADB6C4)
private val GOLD_SWATCH = Color(0xFFE2AA3B)

private val PLINTH_LIGHT = Color(0xFFF4F5F8)
private val PLINTH_DARK = Color(0xFF283142)
private val RAIL_LIGHT = Color(0xFFD2D8E2)
private val RAIL_DARK = Color(0xFF47546E)
private val FRAME_LIGHT = Color(0xFFE3E8F0)
private val FRAME_DARK = Color(0xFF343E52)

private const val PEDESTAL_TAG = "studio_pedestal"
private const val IMAGE_PANEL_TAG = "studio_image_panel"
private const val VIDEO_PANEL_TAG = "studio_video_panel"
