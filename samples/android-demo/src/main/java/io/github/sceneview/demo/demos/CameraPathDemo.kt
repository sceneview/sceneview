@file:OptIn(io.github.sceneview.ExperimentalSceneViewApi::class)

package io.github.sceneview.demo.demos

import android.graphics.Bitmap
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
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.google.android.filament.Engine
import com.google.android.filament.LightManager
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager.PrimitiveType
import com.google.android.filament.Texture
import com.google.android.filament.View
import dev.romainguy.kotlin.math.Quaternion
import dev.romainguy.kotlin.math.cross
import dev.romainguy.kotlin.math.inverse
import dev.romainguy.kotlin.math.normalize
import io.github.sceneview.FrameRatePolicy
import io.github.sceneview.SceneScope
import io.github.sceneview.SceneView
import io.github.sceneview.camera.CameraPathPlayer
import io.github.sceneview.camera.CameraPose
import io.github.sceneview.camera.applyPose
import io.github.sceneview.camera.rememberCameraPathPlayer
import io.github.sceneview.demo.DemoPreviewPlaceholder
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demos.internal.ArDebugFormat
import io.github.sceneview.demo.demos.internal.CANYON_GATE_RADIUS
import io.github.sceneview.demo.demos.internal.CanyonFlight
import io.github.sceneview.demo.demos.internal.CanyonMesh
import io.github.sceneview.demo.demos.internal.CanyonPixels
import io.github.sceneview.demo.demos.internal.CanyonSet
import io.github.sceneview.demo.demos.internal.CanyonTerrain
import io.github.sceneview.demo.demos.internal.DemoSubjects
import io.github.sceneview.demo.demos.internal.buildCanyonSet
import io.github.sceneview.demo.demos.internal.canyonGateAlpha
import io.github.sceneview.demo.demos.internal.canyonGateFlare
import io.github.sceneview.demo.demos.internal.canyonSmoothstep
import io.github.sceneview.demo.rememberFirstFrameState
import io.github.sceneview.demo.theme.LocalStageChrome
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.ui.GlassSurface
import io.github.sceneview.environment.rememberHDREnvironment
import io.github.sceneview.geometries.Geometry
import io.github.sceneview.geometries.Tube
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.Transform
import io.github.sceneview.math.colorOf
import io.github.sceneview.math.toLinearSpace
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.Node
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberMainLightNode
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberRenderInvalidator
import io.github.sceneview.rememberView
import io.github.sceneview.safeDestroyGeometry
import io.github.sceneview.safeDestroyTexture
import io.github.sceneview.texture.ImageTexture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * A drone races up a sandstone gorge: it skims the river, dives under stone arches, shoots over the
 * rim, rolls, and drops back in, on a loop. By day under a blue sky; in dark theme at dusk, on its
 * own headlight.
 *
 * The luminous gates are the keyframes and the line through them is the Catmull–Rom spline
 * ([CanyonFlight]). One [CameraPathPlayer] drives the drone, the banked chase camera and the route
 * from one playhead, so playback, scrubbing and the paused QA frame agree. The canyon is built in
 * code ([buildCanyonSet]).
 */
@Composable
fun CameraPathDemo(onBack: () -> Unit) {
    if (LocalInspectionMode.current) {
        DemoPreviewPlaceholder(title = stringResource(R.string.demo_camera_path_title), onBack = onBack)
        return
    }

    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val look = if (dark) DuskLook else DayLook
    val engine = rememberEngine()
    val view = rememberView(engine)
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    val renderInvalidator = rememberRenderInvalidator()
    val instance = rememberModelInstance(modelLoader, CAMERA_PATH_SUBJECT_ASSET)
    val sky = rememberHDREnvironment(environmentLoader, DemoSubjects.cameraPath.environmentPath(dark))
    val fallback = rememberEnvironment(environmentLoader)
    val sun = rememberMainLightNode(engine) {
        lightDirection = look.sunDirection
        color = look.sunColor
        intensity = look.sunLux
        isShadowCaster = true
    }
    LaunchedEffect(sun) {
        sun.updateShadowOptions {
            mapSize = 1024
            shadowCascades = 1
            shadowFar = 40f
        }
    }
    LaunchedEffect(view, look, sky) {
        sky?.indirectLight?.intensity = look.skyLux
        view.applyHaze(look)
        renderInvalidator.requestRender()
    }

    val flight = remember { CanyonFlight() }
    val canyon by produceState<CanyonSet?>(null, flight) {
        value = withContext(Dispatchers.Default) { buildCanyonSet(CanyonTerrain(), flight) }
    }
    val opening = remember(flight) { flight.sample(0f) }
    val cameraNode = rememberCameraNode(engine) {
        near = 0.08f
        far = 140f
        focalLength = opening.focalLength
        applyPose(opening.camera)
    }
    val route = remember(flight, materialLoader) {
        CanyonRoute(flight) { materialLoader.createUnlitColorInstance(Color(0xFF1346D1).copy(alpha = 0.5f)) }
    }
    val rig = remember(instance) { FlightRig() }
    val player = rememberCameraPathPlayer(flight, autoPlay = false)
    fun applyFlightTime(seconds: Float, pose: CameraPose) {
        if (seconds == rig.lastTime) return
        rig.lastTime = seconds
        val frame = flight.sample(seconds)
        cameraNode.applyPose(pose)
        cameraNode.focalLength = frame.focalLength
        rig.drone?.transform = frame.drone.transform()
        rig.spinPropellers(seconds)
        route.update(seconds)
        renderInvalidator.requestRender()
    }

    val firstFrame = rememberFirstFrameState(engine)
    firstFrame.holdUntil(landed = sky != null)
    firstFrame.holdUntil(landed = canyon != null, what = "canyon")
    firstFrame.holdUntilModels(modelLoader, instancesLoaded = instance != null)
    val sceneReady by firstFrame.sceneReady
    LaunchedEffect(player) {
        snapshotFlow { firstFrame.sceneReady.value }.first { it }
        if (!DemoSettings.qaMode) player.restart()
    }
    LaunchedEffect(player, rig) {
        // A paused scrub can move the camera even when the render loop has parked.
        snapshotFlow { player.seconds.takeUnless { player.isPlaying } }
            .filterNotNull()
            .collect { seconds -> applyFlightTime(seconds, flight.poseAt(seconds)) }
    }

    DemoScaffold(
        title = stringResource(R.string.demo_camera_path_title),
        onBack = onBack,
        firstFrameRendered = firstFrame.sceneReady,
        sceneReady = firstFrame.sceneReady,
        contentIssue = firstFrame.contentIssue,
        onReset = { if (sceneReady) player.restart() },
        actionsMenu = true,
        themedStage = true,
        bottomOverlay = {
            CameraPathTimeline(
                player = player,
                enabled = sceneReady,
                modifier = Modifier
                    .offset(y = (dockGap - SceneViewTokens.Space.sm).coerceAtLeast(0.dp))
                    .padding(horizontal = SceneViewTokens.Space.md)
                    .widthIn(max = SceneViewTokens.ArOverlay.maxWidth)
                    .fillMaxWidth()
                    .align(Alignment.CenterHorizontally),
            )
        },
    ) {
        SceneView(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            view = view,
            modelLoader = modelLoader,
            materialLoader = materialLoader,
            environmentLoader = environmentLoader,
            environment = sky ?: fallback,
            mainLightNode = sun,
            fillLightNode = null,
            renderInvalidator = renderInvalidator,
            frameRatePolicy = if (player.isPlaying || !sceneReady) {
                FrameRatePolicy.Continuous()
            } else {
                FrameRatePolicy.OnDemand()
            },
            autoCenterContent = false,
            cameraNode = cameraNode,
            cameraManipulator = null,
            onFrame = { frameTimeNanos ->
                if (player.isPlaying) {
                    val pose = player.advanceFrame(frameTimeNanos)
                    applyFlightTime(player.seconds, pose)
                }
                firstFrame.onFrame(frameTimeNanos)
            },
        ) {
            canyon?.let { Canyon(it) }
            route.Draw(this)
            instance?.let {
                val tailLight = remember(materialLoader) { materialLoader.createUnlitColorInstance(TAIL_LIGHT) }
                ModelNode(
                    modelInstance = it,
                    autoAnimate = false,
                    apply = {
                        rig.attach(this)
                        transform = opening.drone.transform()
                        // 127k triangles: drawn once, not again into the shadow map.
                        isShadowCaster = false
                    },
                ) {
                    for (side in listOf(-1f, 1f)) {
                        SphereNode(
                            radius = 0.007f,
                            stacks = 6,
                            slices = 8,
                            materialInstance = tailLight,
                            position = Position(side * 0.103f, 0.035f, 0.152f),
                            apply = { isShadowCaster = false },
                        )
                    }
                    if (dark) {
                        LightNode(
                            type = LightManager.Type.FOCUSED_SPOT,
                            direction = Direction(0f, -0.08f, -1f),
                            position = Position(y = 0.03f, z = -0.2f),
                            apply = {
                                color(1f, 0.92f, 0.78f)
                                intensityCandela(HEADLIGHT_CANDELA)
                                falloff(45f)
                                spotLightCone(0.16f, 0.52f)
                                castShadows(false)
                            },
                        )
                    }
                }
            }
        }
    }
}

/** The canyon's light: the sun, the sky and the haze between the walls. Same scene, two hours. */
private class CanyonLook(
    val sunDirection: Direction,
    val sunColor: io.github.sceneview.math.Color,
    val sunLux: Float,
    val skyLux: Float,
    val haze: io.github.sceneview.math.Color,
    val hazeDensity: Float,
)

private val DayLook = CanyonLook(
    sunDirection = Direction(-0.55f, -0.72f, 0.42f),
    sunColor = colorOf(1f, 0.9f, 0.76f),
    sunLux = 95_000f,
    skyLux = 26_000f,
    haze = colorOf(0.9f, 0.86f, 0.9f),
    hazeDensity = 0.006f,
)

private val DuskLook = CanyonLook(
    sunDirection = Direction(0.5f, -0.7f, -0.5f),
    sunColor = colorOf(0.55f, 0.62f, 1f),
    sunLux = 9_000f,
    skyLux = 20_000f,
    haze = colorOf(0.24f, 0.12f, 0.2f),
    hazeDensity = 0.012f,
)

private fun View.applyHaze(look: CanyonLook) {
    fogOptions = fogOptions.also { fog ->
        fog.enabled = true
        fog.color[0] = look.haze.r
        fog.color[1] = look.haze.g
        fog.color[2] = look.haze.b
        fog.distance = 4f
        fog.density = look.hazeDensity
        fog.heightFalloff = 0f
        fog.maximumOpacity = 0.6f
        // The sky has its own haze: fog stops short of it.
        fog.cutOffDistance = 200f
        fog.fogColorFromIbl = false
        fog.inScatteringSize = -1f
    }
}

private const val HEADLIGHT_CANDELA = 900_000f
private val TAIL_LIGHT = colorOf(9f, 0.4f, 0.14f)

/** Rock, river and motes: three draw calls, their two textures painted in code. */
@Composable
private fun SceneScope.Canyon(canyon: CanyonSet) {
    val rock = remember(engine, canyon) { canyon.rockPixels.toTexture(engine) }
    val water = remember(engine, canyon) { canyon.waterPixels.toTexture(engine) }
    // Declared before the meshes, so it is disposed after them.
    DisposableEffect(engine, rock, water) {
        onDispose {
            engine.safeDestroyTexture(rock)
            engine.safeDestroyTexture(water)
        }
    }
    CanyonPart(canyon.rock, shadows = true) {
        materialLoader.createTextureInstance(rock, metallic = 0f, roughness = 0.92f)
    }
    CanyonPart(canyon.water, shadows = false) {
        materialLoader.createTextureInstance(water, metallic = 0f, roughness = 0.12f)
    }
    CanyonPart(canyon.dust, shadows = false) {
        materialLoader.createUnlitColorInstance(colorOf(1f, 0.82f, 0.6f))
    }
}

@Composable
private fun SceneScope.CanyonPart(mesh: CanyonMesh, shadows: Boolean, createMaterial: () -> MaterialInstance) {
    val geometry = remember(engine, mesh) {
        Geometry.Builder().vertices(mesh.vertices).indices(mesh.indices).build(engine)
    }
    val material = remember(materialLoader, mesh) { createMaterial() }
    DisposableEffect(engine, geometry) { onDispose { engine.safeDestroyGeometry(geometry) } }
    MeshNode(
        primitiveType = PrimitiveType.TRIANGLES,
        vertexBuffer = geometry.vertexBuffer,
        indexBuffer = geometry.indexBuffer,
        boundingBox = geometry.boundingBox,
        materialInstance = material,
        apply = { isShadowCaster = shadows },
    )
}

private fun CanyonPixels.toTexture(engine: Engine): Texture =
    ImageTexture.Builder()
        .bitmap(Bitmap.createBitmap(argb, width, height, Bitmap.Config.ARGB_8888))
        .build(engine)

/** The spline ahead of the drone, and one gate per keyframe that flares as it is flown through. */
private class CanyonRoute(private val flight: CanyonFlight, createMaterial: () -> MaterialInstance) {
    private val sections = List(SECTION_COUNT) { index ->
        val start = flight.durationSeconds * index / SECTION_COUNT
        val end = flight.durationSeconds * (index + 1) / SECTION_COUNT
        Section(
            points = List(9) { flight.positionAt(start + (end - start) * it / 8) },
            light = RouteLight((start + end) / 2f, createMaterial()),
        )
    }
    private val gates = flight.keyframes.mapIndexed { index, point ->
        val time = index * flight.keyframeSeconds
        val forward = flight.directionAt(time)
        val right = normalize(cross(forward, Position(y = 1f)))
        val up = cross(right, forward)
        // Raised a little: the drone and the camera above it both fly through.
        val ring = List(GATE_POINTS) {
            val turn = 2f * PI.toFloat() * it / GATE_POINTS
            point + up * GATE_LIFT + (right * cos(turn) + up * sin(turn)) * CANYON_GATE_RADIUS
        }
        Section(ring, RouteLight(time, createMaterial()))
    }

    init { update(0f) }

    fun update(seconds: Float) {
        sections.forEach { it.light.updateLine(flight.leadTime(seconds, it.light.time)) }
        gates.forEach { it.light.updateGate(flight.leadTime(seconds, it.light.time)) }
    }

    @Composable
    fun Draw(scope: SceneScope) = with(scope) {
        sections.forEach { Glow(it, radius = 0.018f, closed = false) }
        gates.forEach { Glow(it, radius = 0.034f, closed = true) }
    }

    @Composable
    private fun SceneScope.Glow(section: Section, radius: Float, closed: Boolean) = TubeNode(
        points = section.points,
        radius = radius,
        radialSegments = 6,
        closed = closed,
        capStyle = Tube.CapStyle.None,
        materialInstance = section.light.material,
        apply = {
            isShadowCaster = false
            isShadowReceiver = false
            section.light.attach(this)
        },
    )

    private class Section(val points: List<Position>, val light: RouteLight)

    /** One stretch of the route; [time] is when the drone is there. */
    private class RouteLight(val time: Float, val material: MaterialInstance) {
        private var node: Node? = null
        private var lastAlpha = Float.NaN
        private var lastTint = Float.NaN

        fun attach(node: Node) {
            this.node = node
            node.isVisible = lastAlpha > 0f
        }

        fun updateLine(lead: Float) = update(
            alpha = canyonSmoothstep(0.12f, 0.35f, lead) * (1f - canyonSmoothstep(2.2f, 3.6f, lead)),
            distance = canyonSmoothstep(0.3f, 2.4f, lead),
            flare = 0f,
        )

        // Fade out ahead of the camera so a gate never wraps round the lens at start or in flight.
        fun updateGate(lead: Float) = update(
            alpha = canyonGateAlpha(lead),
            distance = canyonSmoothstep(0.3f, 2.4f, lead) * 0.7f,
            flare = canyonGateFlare(lead),
        )

        private fun update(alpha: Float, distance: Float, flare: Float) {
            val tint = distance - flare
            if (alpha == lastAlpha && (alpha == 0f || tint == lastTint)) return
            lastAlpha = alpha
            lastTint = tint
            node?.isVisible = alpha > 0f
            if (alpha == 0f) return
            val base = COBALT * (1f - distance) + LIGHT_COBALT * distance
            val color = base * (1f - flare * 0.8f) + WHITE * (flare * 0.8f)
            // Linear, self-lit HDR values feed the existing bloom pass. The transparent
            // material premultiplies the alpha, so a distant stretch fades into the rock.
            val radiance = 2.4f * (1f + 0.6f * flare)
            material.setParameter("color", color.x * radiance, color.y * radiance, color.z * radiance, alpha)
        }
    }

    private companion object {
        const val SECTION_COUNT = 48
        // Smooth circular rings up close when the FPV camera flies through each gate.
        const val GATE_POINTS = 96
        const val GATE_LIFT = 0.18f
        val COBALT = colorOf(0xFF1346D1.toInt()).toLinearSpace()
        val LIGHT_COBALT = colorOf(0xFF7D9BFF.toInt()).toLinearSpace()
        val WHITE = colorOf(1f, 1f, 1f)
    }
}

/** The Mavic glTF has two named blade meshes per rotor, with origins at the blades' centres. */
private class FlightRig {
    var drone: ModelNode? = null
        private set
    var lastTime = Float.NaN
    private var propellers = emptyList<Propeller>()

    fun attach(model: ModelNode) {
        drone = model
        lastTime = Float.NaN
        val nodes = model.nodes.associateBy { it.name }
        propellers = listOf(
            "Object_88" to "Object_91", "Object_117" to "Object_120",
            "Object_152" to "Object_155", "Object_172" to "Object_178",
        ).mapIndexedNotNull { index, (first, second) ->
            val a = nodes[first] ?: return@mapIndexedNotNull null
            val b = nodes[second] ?: return@mapIndexedNotNull null
            val hub = (a.worldPosition + b.worldPosition) / 2f
            val aParent = a.parent ?: return@mapIndexedNotNull null
            val bParent = b.parent ?: return@mapIndexedNotNull null
            // Conjugate the hub rotation into each blade's original parent space once.
            // No reparenting or hierarchy reads are needed during the flight.
            val blades = listOf(a to aParent, b to bParent).map { (node, parent) ->
                val parentToWorld = parent.worldTransform
                Blade(
                    node,
                    inverse(parentToWorld) * Transform(position = hub),
                    Transform(position = hub * -1f) * parentToWorld * node.transform,
                )
            }
            Propeller(blades, if (index < 2) 1f else -1f)
        }
    }

    fun spinPropellers(seconds: Float) {
        val halfAngle = ((seconds * 17f) % 1f) * PI.toFloat()
        propellers.forEach { propeller ->
            val spin = Transform(quaternion = Quaternion(0f, propeller.direction * sin(halfAngle), 0f, cos(halfAngle)))
            propeller.blades.forEach { blade -> blade.node.transform = blade.toHub * spin * blade.fromHub }
        }
    }

    private data class Propeller(val blades: List<Blade>, val direction: Float)
    private data class Blade(val node: Node, val toHub: Transform, val fromHub: Transform)
}

internal val CAMERA_PATH_SUBJECT_ASSET = DemoSubjects.cameraPath.assetPath
private const val TABULAR_FIGURES = "tnum"

/**
 * Play / pause, a scrubber and a clock, on one glass bar. Not [enabled] while the scene is
 * loading: the bar dims and takes no input.
 */
@OptIn(ExperimentalMaterial3Api::class)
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
    val sliderColors = SliderDefaults.colors(
        thumbColor = chrome.accent,
        activeTrackColor = chrome.accent,
        inactiveTrackColor = chrome.track,
        disabledThumbColor = chrome.onGlassMuted,
        disabledActiveTrackColor = chrome.onGlassMuted,
        disabledInactiveTrackColor = chrome.track,
    )
    GlassSurface(modifier = modifier) {
        Row(
            modifier = Modifier.padding(
                start = SceneViewTokens.Space.xs,
                end = SceneViewTokens.Space.md,
                top = SceneViewTokens.Space.xs,
                bottom = SceneViewTokens.Space.xs,
            ),
            horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = { player.toggle() },
                enabled = enabled,
            ) {
                Icon(
                    imageVector = if (player.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = playLabel,
                    tint = if (enabled) chrome.onGlass else chrome.onGlassMuted,
                )
            }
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
                colors = sliderColors,
                track = { state ->
                    SliderDefaults.Track(
                        sliderState = state,
                        enabled = enabled && duration > 0f,
                        colors = sliderColors,
                        drawStopIndicator = {},
                    )
                },
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = SceneViewTokens.Space.xs)
                    .semantics { contentDescription = timelineLabel },
            )
            Text(
                text = stringResource(R.string.ui_1_s_2_s, ArDebugFormat.clock(player.seconds), ArDebugFormat.clock(duration)),
                style = SceneViewTokens.Type.caption.copy(fontFeatureSettings = TABULAR_FIGURES),
                color = if (enabled) chrome.onGlass else chrome.onGlassMuted,
            )
        }
    }
}
