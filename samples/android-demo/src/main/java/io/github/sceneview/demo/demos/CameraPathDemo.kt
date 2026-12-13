@file:OptIn(io.github.sceneview.ExperimentalSceneViewApi::class)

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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager.PrimitiveType
import dev.romainguy.kotlin.math.Quaternion
import dev.romainguy.kotlin.math.inverse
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
import io.github.sceneview.demo.demos.internal.CanyonFlight
import io.github.sceneview.demo.demos.internal.CanyonMesh
import io.github.sceneview.demo.demos.internal.CanyonTerrain
import io.github.sceneview.demo.demos.internal.DemoSubjects
import io.github.sceneview.demo.demos.internal.buildCanyonMeshes
import io.github.sceneview.demo.demos.internal.canyonBandColors
import io.github.sceneview.demo.demos.internal.canyonSmoothstep
import io.github.sceneview.demo.rememberFirstFrameState
import io.github.sceneview.demo.theme.LocalStageChrome
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.ui.GlassIconButton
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
import io.github.sceneview.safeDestroyGeometry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * A drone races through a procedural sandstone canyon while a banked chase camera follows.
 * The cobalt guide connects the Catmull–Rom keyframes. [CameraPathPlayer] drives the drone,
 * camera and guide from one playhead, so playback, scrubbing and the paused QA frame agree.
 */
@Composable
fun CameraPathDemo(onBack: () -> Unit) {
    if (LocalInspectionMode.current) {
        DemoPreviewPlaceholder(title = stringResource(R.string.demo_camera_path_title), onBack = onBack)
        return
    }

    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    val instance = rememberModelInstance(modelLoader, CAMERA_PATH_SUBJECT_ASSET)
    val sunset = rememberHDREnvironment(environmentLoader, DemoSubjects.cameraPath.environmentPath())
    val fallback = rememberEnvironment(environmentLoader)
    val sun = rememberMainLightNode(engine) {
        lightDirection = Direction(-0.74f, -0.37f, 0.56f)
        color = colorOf(1f, 0.78f, 0.58f)
        intensity = 72_000f
        isShadowCaster = true
    }
    LaunchedEffect(sun) {
        sun.updateShadowOptions {
            mapSize = 1024
            shadowCascades = 1
            shadowFar = 45f
        }
    }

    val terrain = remember { CanyonTerrain() }
    val canyon by produceState<List<CanyonMesh>?>(null, terrain) {
        value = withContext(Dispatchers.Default) { buildCanyonMeshes(terrain) }
    }
    val flight = remember(terrain) { CanyonFlight(terrain) }
    val opening = remember(flight) { flight.sample(0f) }
    val cameraNode = rememberCameraNode(engine) {
        near = 0.08f
        far = 125f
        focalLength = opening.focalLength
        applyPose(opening.camera)
    }
    val route = remember(flight, materialLoader) {
        CanyonRoute(flight) { materialLoader.createUnlitColorInstance(Color(0xFF1346D1).copy(alpha = 0.5f)) }
    }
    val rig = remember(instance) { FlightRig() }
    val player = rememberCameraPathPlayer(flight, autoPlay = false)
    val renderInvalidator = rememberRenderInvalidator()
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
    firstFrame.holdUntil(landed = sunset != null)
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
            modelLoader = modelLoader,
            materialLoader = materialLoader,
            environmentLoader = environmentLoader,
            environment = sunset ?: fallback,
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
            canyon?.forEach { mesh ->
                key(mesh.band) { Sandstone(mesh) }
            }
            route.Draw(this)
            instance?.let {
                ModelNode(modelInstance = it, autoAnimate = false, apply = {
                    rig.attach(this)
                    transform = opening.drone.transform()
                    isShadowCaster = true
                })
            }
        }
    }
}

@Composable
private fun SceneScope.Sandstone(mesh: CanyonMesh) {
    val geometry = remember(engine, mesh) {
        Geometry.Builder().vertices(mesh.vertices).indices(mesh.indices).build(engine)
    }
    val material = remember(materialLoader, mesh.band) {
        materialLoader.createColorInstance(Color(canyonBandColors[mesh.band]), metallic = 0f, roughness = 0.94f)
    }
    DisposableEffect(engine, geometry) { onDispose { engine.safeDestroyGeometry(geometry) } }
    MeshNode(
        primitiveType = PrimitiveType.TRIANGLES,
        vertexBuffer = geometry.vertexBuffer,
        indexBuffer = geometry.indexBuffer,
        boundingBox = geometry.boundingBox,
        materialInstance = material,
        apply = { isShadowCaster = true },
    )
}

private class CanyonRoute(private val flight: CanyonFlight, createMaterial: () -> MaterialInstance) {
    private val sections = List(SECTION_COUNT) { index ->
        val start = flight.durationSeconds * index / SECTION_COUNT
        val end = flight.durationSeconds * (index + 1) / SECTION_COUNT
        Section(
            points = List(9) { flight.positionAt(start + (end - start) * it / 8) + GUIDE_OFFSET },
            light = RouteLight((start + end) / 2f, createMaterial()),
        )
    }
    private val markers = flight.keyframes.mapIndexed { index, point ->
        Marker(point + GUIDE_OFFSET, RouteLight(index * flight.keyframeSeconds, createMaterial()))
    }

    init { update(0f) }

    fun update(seconds: Float) {
        sections.forEach { it.light.update(flight.leadTime(seconds, it.light.time), marker = false) }
        markers.forEach { it.light.update(flight.leadTime(seconds, it.light.time), marker = true) }
    }

    @Composable
    fun Draw(scope: SceneScope) = with(scope) {
        sections.forEach { section ->
            TubeNode(
                points = section.points,
                radius = 0.033f,
                radialSegments = 6,
                capStyle = Tube.CapStyle.None,
                materialInstance = section.light.material,
                apply = {
                    isShadowCaster = false
                    isShadowReceiver = false
                    section.light.attach(this)
                },
            )
        }
        markers.forEach { marker ->
            SphereNode(
                position = marker.point,
                radius = 0.105f,
                stacks = 6,
                slices = 8,
                materialInstance = marker.light.material,
                apply = {
                    isShadowCaster = false
                    isShadowReceiver = false
                    marker.light.attach(this)
                },
            )
        }
    }

    private data class Section(val points: List<Position>, val light: RouteLight)
    private data class Marker(val point: Position, val light: RouteLight)

    private class RouteLight(val time: Float, val material: MaterialInstance) {
        private var node: Node? = null
        private var lastAlpha = -1f
        private var lastMist = -1f

        fun attach(node: Node) {
            this.node = node
            node.isVisible = lastAlpha > 0f
        }

        fun update(lead: Float, marker: Boolean) {
            val alpha = canyonSmoothstep(-0.85f, 0.15f, lead) * (1f - canyonSmoothstep(3f, 5f, lead))
            val mist = canyonSmoothstep(0.35f, 2.8f, lead)
            if (alpha == lastAlpha && (alpha == 0f || mist == lastMist)) return
            lastAlpha = alpha
            lastMist = mist
            node?.isVisible = alpha > 0f
            if (alpha == 0f) return
            val radiance = (if (marker) 2.7f else 2f) * (1f - mist * 0.4f)
            val color = COBALT * (1f - mist) + LIGHT_COBALT * mist
            // Linear, self-lit HDR values feed the existing bloom pass. The transparent
            // material premultiplies the alpha, so a passed stretch fades into the rock.
            material.setParameter("color", color.x * radiance, color.y * radiance, color.z * radiance, alpha)
        }
    }

    private companion object {
        const val SECTION_COUNT = 48
        val GUIDE_OFFSET = Position(y = -0.27f)
        val COBALT = colorOf(0xFF1346D1.toInt()).toLinearSpace()
        val LIGHT_COBALT = colorOf(0xFF7D9BFF.toInt()).toLinearSpace()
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
private const val SECONDS_PER_MINUTE = 60
private const val TABULAR_FIGURES = "tnum"

/**
 * Play / pause, a scrubber and a clock, on one glass bar. Not [enabled] while the scene is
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
                text = stringResource(R.string.ui_1_s_2_s, formatClock(player.seconds), formatClock(duration)),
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
