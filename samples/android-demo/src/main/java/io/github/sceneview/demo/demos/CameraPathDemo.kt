@file:OptIn(ExperimentalSceneViewApi::class)

package io.github.sceneview.demo.demos

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.sceneview.Aabb
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.FrameRatePolicy
import io.github.sceneview.SceneView
import io.github.sceneview.camera.CameraPathInterpolation
import io.github.sceneview.camera.CameraPathPlayer
import io.github.sceneview.camera.CameraPoseKeyframe
import io.github.sceneview.camera.CameraShot
import io.github.sceneview.camera.toPose
import io.github.sceneview.fitDistanceForBounds
import io.github.sceneview.node.ContactShadowContext
import com.google.android.filament.LightManager
import io.github.sceneview.camera.CameraPosePath
import io.github.sceneview.camera.applyPose
import io.github.sceneview.camera.rememberCameraPathPlayer
import io.github.sceneview.demo.DemoPreviewPlaceholder
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.StageSkyFog
import io.github.sceneview.demo.common.rememberModelDemoEnvironment
import io.github.sceneview.demo.common.rememberStageSkybox
import io.github.sceneview.demo.common.themedStageSky
import io.github.sceneview.demo.rememberFirstFrameState
import io.github.sceneview.demo.theme.LocalStageChrome
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.ui.GlassIconButton
import io.github.sceneview.demo.ui.GlassSurface
import io.github.sceneview.material.setColor
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.model.model
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.demo.common.rememberShowcaseModelInstance as rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberRenderInvalidator
import io.github.sceneview.rememberView
import io.github.sceneview.toAabb
import io.github.sceneview.verticalFovDegreesForFocalLength
import kotlinx.coroutines.flow.first
import java.util.Locale
import io.github.sceneview.model.restPoseBoundingBox

/**
 * **Camera path** — a keyframed camera move played round a hero subject, the way a product
 * film turns round what it sells.
 *
 * The subject is a mid-century lounge chair (Poly Haven, CC0): plywood shell, leather, a swivel base,
 * a silhouette that changes with every angle. It replaced the Khronos Toy Car on its red cloth
 * (2026 walkthrough: "2/10, the basic car"), and before it the Peugeot 2008 (trademark, #5247)
 * and the Khronos Fox.
 *
 * The move is [cinematicHeroPath]: a low three-quarter opening, a push in at hero height, a crane
 * up round the side, a high pass behind and a descent back to the opening — one seamless loop,
 * every distance derived from the subject's measured bounding box and the camera's real field of
 * view ([fitDistanceForBounds]). A [CameraPathPlayer] owns the playhead; the scene's `onFrame`
 * advances it by the time between frames and writes the pose to the camera. The timeline bar
 * plays, pauses and scrubs the same playhead, so a scrubbed frame and a played frame at the same
 * time are the same pose.
 *
 * Studio lighting: the studio HDR for ambient and reflections, a warm key from the front left, a
 * cool rim from behind, and a procedural contact shadow that seats the chair on the floor.
 *
 * The move waits for its subject. Until the chair is loaded and drawn
 * ([io.github.sceneview.demo.FirstFrameState.sceneReady]) the demo's loading cover stays up, the
 * playhead holds at `0` and the timeline is disabled; the clock starts from `0` once the subject
 * is on screen, so the first lap is never an empty stage.
 *
 * The camera manipulator is off (`cameraManipulator = null`): the path owns the camera, and a
 * manipulator would overwrite the scripted pose on the next frame.
 *
 * In QA mode the move starts paused at its first keyframe, so a capture is deterministic.
 */
@Composable
fun CameraPathDemo(onBack: () -> Unit) {
    if (LocalInspectionMode.current) {
        DemoPreviewPlaceholder(
            title = stringResource(R.string.demo_camera_path_title),
            onBack = onBack,
        )
        return
    }

    val engine = rememberEngine()
    val view = rememberView(engine)
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    val cameraNode = rememberCameraNode(engine)
    val instance = rememberModelInstance(modelLoader, CAMERA_PATH_SUBJECT_ASSET)
    val renderInvalidator = rememberRenderInvalidator()

    val sky = themedStageSky()
    val skybox = rememberStageSkybox(engine, sky, renderInvalidator::requestRender)
    StageSkyFog(view, sky, renderInvalidator::requestRender)
    val firstFrame = rememberFirstFrameState(engine)
    firstFrame.holdUntilModels(modelLoader, instancesLoaded = instance != null)
    val baseEnvironment = rememberModelDemoEnvironment(environmentLoader, firstFrame)
    val environment = remember(baseEnvironment, skybox) { baseEnvironment.copy(skybox = skybox) }

    val floorMaterial = remember(materialLoader) {
        materialLoader.createColorInstance(sky.floor, metallic = 0f, roughness = FLOOR_ROUGHNESS)
    }
    LaunchedEffect(floorMaterial, sky.floor) {
        floorMaterial.setColor(sky.floor)
        renderInvalidator.requestRender()
    }

    // The subject's world bounds: grounded on y = 0, centred on the vertical axis, and scaled so
    // its largest side is SUBJECT_UNITS — the glTF box scaled by that same factor.
    val bounds = remember(instance) {
        val extents = instance?.let { runCatching { it.model.restPoseBoundingBox.toAabb() }.getOrNull() }
            ?.takeUnless { it.isEmpty }?.extents
        val largest = extents?.let { maxOf(it.x, it.y, it.z) } ?: 0f
        val size = if (extents != null && largest > 0f) {
            extents * (SUBJECT_UNITS / largest)
        } else {
            Position(SUBJECT_UNITS * FALLBACK_DEPTH, SUBJECT_UNITS, SUBJECT_UNITS * FALLBACK_DEPTH)
        }
        Aabb(center = Position(0f, size.y / 2f, 0f), halfExtent = size / 2f)
    }
    // The 3D view's own aspect, not the screen's: the orbit is framed for the viewport the camera
    // renders into. Until the view is laid out, a phone-portrait guess.
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    val aspect = remember(viewSize) {
        if (viewSize.width > 0 && viewSize.height > 0) {
            viewSize.width.toDouble() / viewSize.height
        } else {
            FALLBACK_ASPECT
        }
    }
    // Remembered on its inputs: a timeline rebuilt on every composition would redo the spline.
    val path = remember(bounds, aspect) {
        cinematicHeroPath(
            bounds = bounds,
            // The default camera's 28 mm lens, the projection rememberCameraNode sets up.
            verticalFovDegrees = verticalFovDegreesForFocalLength(LENS_FOCAL_LENGTH_MM),
            aspect = aspect,
        )
    }
    // Not autoPlay: a player that starts on composition runs its clock while the subject is still
    // loading, and the first lap plays round an empty stage.
    val player = rememberCameraPathPlayer(path, autoPlay = false)
    // Place the camera before the first frame: `onFrame` only fires once a frame was presented.
    LaunchedEffect(path) { cameraNode.applyPose(player.pose) }
    // The clock starts from 0 once the subject is loaded and drawn. QA mode stays paused at the
    // first keyframe, so a capture is deterministic.
    val sceneReady by firstFrame.sceneReady
    LaunchedEffect(player) {
        snapshotFlow { firstFrame.sceneReady.value }.first { it }
        if (!DemoSettings.qaMode) player.restart()
    }

    DemoScaffold(
        title = stringResource(R.string.demo_camera_path_title),
        onBack = onBack,
        // The cover lifts on the subject, not on the first frame: the move is round it, and
        // lifting before it lands showed the camera circling an empty floor.
        firstFrameRendered = firstFrame.sceneReady,
        sceneReady = firstFrame.sceneReady,
        contentIssue = firstFrame.contentIssue,
        // Pressed before the subject is in, the ready effect still starts the clock again from 0.
        onReset = { player.restart() },
        themedStage = true,
        bottomOverlay = {
            CameraPathTimeline(
                player = player,
                enabled = sceneReady,
                modifier = Modifier
                    // The timeline goes with the dock: one small gutter above it.
                    .offset(y = (dockGap - SceneViewTokens.Space.sm).coerceAtLeast(0.dp))
                    .padding(horizontal = SceneViewTokens.Space.md)
                    .widthIn(max = SceneViewTokens.ArOverlay.maxWidth)
                    .fillMaxWidth()
                    .align(Alignment.CenterHorizontally),
            )
        },
    ) {
        SceneView(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { viewSize = it },
            engine = engine,
            view = view,
            modelLoader = modelLoader,
            materialLoader = materialLoader,
            environmentLoader = environmentLoader,
            environment = environment,
            renderInvalidator = renderInvalidator,
            // Every vsync: the path moves the camera on its own, with nothing the library sees.
            frameRatePolicy = FrameRatePolicy.Continuous(),
            // The orbit is computed from the subject's own bounds; re-centring would move it.
            autoCenterContent = false,
            cameraNode = cameraNode,
            // The path owns the camera; a manipulator would overwrite the scripted pose.
            cameraManipulator = null,
            onFrame = { frameTimeNanos ->
                cameraNode.applyPose(player.advanceFrame(frameTimeNanos))
                firstFrame.onFrame(frameTimeNanos)
            },
        ) {
            PlaneNode(
                size = Size(x = FLOOR_SIZE, y = 0f, z = FLOOR_SIZE),
                normal = Direction(y = 1f),
                materialInstance = floorMaterial,
            )
            // Studio rig. Neither light casts a shadow map: the contact shadow below grounds
            // the subject at every angle, with none of a shadow map's acne on a moving camera.
            LightNode(
                type = LightManager.Type.DIRECTIONAL,
                apply = {
                    intensity(KEY_LUX)
                    color(1.0f, 0.95f, 0.88f)
                    direction(-0.55f, -0.75f, -0.45f)
                    castShadows(false)
                },
            )
            LightNode(
                type = LightManager.Type.DIRECTIONAL,
                apply = {
                    intensity(RIM_LUX)
                    color(0.82f, 0.88f, 1.0f)
                    direction(0.35f, -0.35f, 0.85f)
                    castShadows(false)
                },
            )
            ContactShadow(
                size = Size(
                    x = bounds.halfExtent.x * 2f * SHADOW_SPREAD,
                    y = 0f,
                    z = bounds.halfExtent.z * 2f * SHADOW_SPREAD,
                ),
                context = ContactShadowContext.Floor,
                position = Position(y = SHADOW_LIFT),
            )
            instance?.let {
                ModelNode(
                    modelInstance = it,
                    scaleToUnits = SUBJECT_UNITS,
                    centerOrigin = Position(y = -1f),
                    autoAnimate = false,
                )
            }
        }
    }
}

/**
 * Play / pause, a scrubber and a clock, on one glass bar. Not [enabled] while the subject is
 * loading: the bar dims and takes no input.
 */
@Composable
private fun CameraPathTimeline(
    player: CameraPathPlayer,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val chrome = LocalStageChrome.current
    // Dragging pauses the move so the thumb and the camera stay under the finger; releasing
    // resumes it only when it was playing before the drag.
    var resumeAfterScrub by remember { mutableStateOf(false) }
    val duration = player.durationSeconds
    val playLabel = stringResource(
        if (player.isPlaying) R.string.camera_path_pause else R.string.camera_path_play,
    )
    val timelineLabel = stringResource(R.string.camera_path_timeline)
    GlassSurface(modifier = modifier) {
        Row(
            modifier = Modifier.padding(
                horizontal = SceneViewTokens.Space.xs,
                vertical = SceneViewTokens.Space.xs,
            ),
            horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassIconButton(
                icon = if (player.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = playLabel,
                onClick = { player.toggle() },
                enabled = enabled,
            )
            Slider(
                value = player.progress,
                onValueChange = { fraction ->
                    if (player.isPlaying) {
                        resumeAfterScrub = true
                        player.pause()
                    }
                    player.seekTo(fraction * duration)
                },
                onValueChangeFinished = {
                    if (resumeAfterScrub) player.play()
                    resumeAfterScrub = false
                },
                enabled = enabled && duration > 0f,
                colors = SliderDefaults.colors(
                    thumbColor = chrome.onGlass,
                    activeTrackColor = chrome.onGlass,
                    inactiveTrackColor = chrome.track,
                    disabledThumbColor = chrome.onGlassMuted,
                    disabledActiveTrackColor = chrome.onGlassMuted,
                    disabledInactiveTrackColor = chrome.track,
                ),
                modifier = Modifier
                    .weight(1f)
                    .semantics { contentDescription = timelineLabel },
            )
            Text(
                text = "${formatClock(player.seconds)} / ${formatClock(duration)}",
                style = SceneViewTokens.Type.caption.copy(fontFeatureSettings = TABULAR_FIGURES),
                color = if (enabled) chrome.onGlass else chrome.onGlassMuted,
                modifier = Modifier.padding(end = SceneViewTokens.Space.sm),
            )
        }
    }
}

/** `m:ss`, rounded down to the second. */
internal fun formatClock(seconds: Float): String {
    val whole = if (seconds.isFinite() && seconds > 0f) seconds.toInt() else 0
    return String.format(Locale.US, "%d:%02d", whole / SECONDS_PER_MINUTE, whole % SECONDS_PER_MINUTE)
}

/**
 * The move round [bounds]: five beats on one seamless, looping Catmull-Rom spline, always
 * looking at the subject's centre. Each beat is an azimuth, an elevation and a distance as a
 * multiple of the fitted distance — the one at which the whole box stays in frame at every
 * azimuth — so the push in is the only moment the subject fills more than the frame.
 *
 * Pure apart from the library's maths, so the loop's seam and its framing are unit-tested.
 */
internal fun cinematicHeroPath(
    bounds: Aabb,
    verticalFovDegrees: Double,
    aspect: Double,
    durationSeconds: Float = HERO_PATH_SECONDS,
): CameraPosePath {
    val fit = fitDistanceForBounds(
        bounds = bounds,
        verticalFovDegrees = verticalFovDegrees,
        aspect = aspect,
        elevationDegrees = HERO_FIT_ELEVATION_DEGREES,
    ).takeIf { it.isFinite() && it > 0f } ?: 1f
    // The spline runs through positions, so a wide arc between two beats would cut its chord and
    // swoop in on the subject: each authored segment is split into steps of at most
    // HERO_MAX_ARC_STEP_DEGREES, in equal time, so the camera stays on the orbit between beats.
    val segmentSeconds = durationSeconds / (HERO_BEATS.size - 1)
    val samples = buildList {
        HERO_BEATS.zipWithNext().forEachIndexed { segment, (from, to) ->
            val arc = kotlin.math.abs(to.azimuthDegrees - from.azimuthDegrees)
            val steps = kotlin.math.ceil(arc / HERO_MAX_ARC_STEP_DEGREES).toInt().coerceAtLeast(1)
            for (step in 0 until steps) {
                val f = step.toFloat() / steps
                add(lerpBeat(from, to, f) to segmentSeconds * (segment + f))
            }
        }
        add(HERO_BEATS.last() to durationSeconds)
    }
    val keyframes = samples.map { (beat, seconds) ->
        CameraPoseKeyframe(
            CameraShot(
                target = bounds.center,
                azimuthDegrees = beat.azimuthDegrees,
                elevationDegrees = beat.elevationDegrees,
                distance = fit * beat.distanceScale,
            ).toPose(),
            seconds,
        )
    }
    return CameraPosePath(
        keyframes = keyframes,
        interpolation = CameraPathInterpolation.CatmullRom,
        lookAt = bounds.center,
        loop = true,
    )
}

private fun lerpBeat(a: HeroBeat, b: HeroBeat, f: Float) = HeroBeat(
    azimuthDegrees = a.azimuthDegrees + (b.azimuthDegrees - a.azimuthDegrees) * f,
    elevationDegrees = a.elevationDegrees + (b.elevationDegrees - a.elevationDegrees) * f,
    distanceScale = a.distanceScale + (b.distanceScale - a.distanceScale) * f,
)

private const val HERO_MAX_ARC_STEP_DEGREES = 20f

/** One beat of [cinematicHeroPath]: where the camera is, round the subject. */
internal data class HeroBeat(val azimuthDegrees: Float, val elevationDegrees: Float, val distanceScale: Float)

/**
 * Low three-quarter opening → push in at hero height → crane up round the side → high pass
 * behind → back down to the opening. The last beat is the first one a full turn on, so the loop
 * has no seam.
 */
internal val HERO_BEATS = listOf(
    HeroBeat(azimuthDegrees = -35f, elevationDegrees = 8f, distanceScale = 1.05f),
    HeroBeat(azimuthDegrees = 25f, elevationDegrees = 4f, distanceScale = 0.86f),
    HeroBeat(azimuthDegrees = 110f, elevationDegrees = 24f, distanceScale = 1.0f),
    HeroBeat(azimuthDegrees = 200f, elevationDegrees = 34f, distanceScale = 1.15f),
    HeroBeat(azimuthDegrees = 325f, elevationDegrees = 8f, distanceScale = 1.05f),
)

/**
 * A mid-century lounge chair (Poly Haven, CC0): moulded plywood shell, leather cushions, swivel
 * base — the design piece a furniture brand shoots a product film round. No badge, no lettering,
 * no trademark. It replaced the Khronos Glam Velvet Sofa, a glTF conformance asset (2026-11-29
 * asset bar).
 */
internal const val CAMERA_PATH_SUBJECT_ASSET = "models/khronos_car_concept.glb"
private const val SUBJECT_UNITS = 1f
private const val FALLBACK_DEPTH = 0.6f
private const val FALLBACK_ASPECT = 0.47
private const val LENS_FOCAL_LENGTH_MM = 28.0
internal const val HERO_PATH_SECONDS = 20f
private const val HERO_FIT_ELEVATION_DEGREES = 20.0
private const val KEY_LUX = 70_000f
private const val RIM_LUX = 45_000f
private const val SHADOW_SPREAD = 1.5f
private const val SHADOW_LIFT = 0.002f
private const val FLOOR_SIZE = 40f
private const val FLOOR_ROUGHNESS = 0.62f
private const val SECONDS_PER_MINUTE = 60
private const val TABULAR_FIGURES = "tnum"
