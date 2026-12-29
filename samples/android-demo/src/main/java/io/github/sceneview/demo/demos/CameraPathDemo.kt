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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import dev.romainguy.kotlin.math.length
import dev.romainguy.kotlin.math.normalize
import io.github.sceneview.FrameRatePolicy
import io.github.sceneview.SceneScope
import io.github.sceneview.SceneView
import io.github.sceneview.camera.CameraPathPlayer
import io.github.sceneview.camera.CameraPose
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
import io.github.sceneview.demo.ui.stageSliderColors
import io.github.sceneview.environment.rememberHDREnvironment
import io.github.sceneview.geometries.Geometry
import io.github.sceneview.geometries.Tube
import io.github.sceneview.geometries.UvCoordinate
import io.github.sceneview.material.setColor
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Transform
import io.github.sceneview.math.colorOf
import io.github.sceneview.math.toLinearSpace
import io.github.sceneview.node.MeshNode
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.Node
import io.github.sceneview.node.TubeNode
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
import io.github.sceneview.sample.ui.StudioSlider
import io.github.sceneview.texture.ImageTexture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A drone races up a sandstone gorge: it skims the river, dives under stone arches, shoots over the
 * rim, rolls, and drops back in, on a loop. By day under a golden-hour sky; in dark theme at dusk,
 * on its own headlight.
 *
 * The luminous racing gates are the keyframes and the line through them is the Catmull-Rom spline
 * ([CanyonFlight]). One [CameraPathPlayer] drives the drone, rotor blur, slipstream trails,
 * banked chase camera, and route from one playhead, so playback, scrubbing, and the paused QA
 * frame agree. The canyon is built in code ([buildCanyonSet]).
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
            shadowFar = 34f
            shadowBulbRadius = 0.07f
        }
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
    }
    val gateGeometry = remember(engine) { buildGateGeometry(engine) }
    val rotorDiscGeometry = remember(engine) { buildRotorDiscGeometry(engine) }
    val rotorBlurTexture = remember(engine) { paintRotorBlur().toTexture(engine) }
    val rotorBlurMaterial = remember(materialLoader, rotorBlurTexture) {
        materialLoader.createImageInstance(rotorBlurTexture)
    }
    val headlightBeamGeometry = remember(engine) { buildHeadlightBeamGeometry(engine) }
    val headlightBeamTexture = remember(engine) { paintHeadlightBeam().toTexture(engine) }
    val headlightBeamMaterial = remember(materialLoader, headlightBeamTexture) {
        materialLoader.createImageInstance(headlightBeamTexture)
    }
    DisposableEffect(
        engine, gateGeometry, rotorDiscGeometry, rotorBlurTexture, headlightBeamGeometry, headlightBeamTexture,
    ) {
        onDispose {
            engine.safeDestroyGeometry(gateGeometry)
            engine.safeDestroyGeometry(rotorDiscGeometry)
            engine.safeDestroyTexture(rotorBlurTexture)
            engine.safeDestroyGeometry(headlightBeamGeometry)
            engine.safeDestroyTexture(headlightBeamTexture)
        }
    }

    val route = remember(flight, materialLoader, gateGeometry) {
        CanyonRoute(flight, gateGeometry) {
            materialLoader.createUnlitColorInstance(Color(0xFF1D4ED8).copy(alpha = 0.5f))
        }
    }
    val trails = remember(flight, materialLoader) {
        WingtipTrails(flight) {
            materialLoader.createUnlitColorInstance(DAY_TRAIL)
        }
    }
    val rig = remember(instance) { FlightRig() }
    val player = rememberCameraPathPlayer(flight, autoPlay = false)
    fun animateDroneAndLens(seconds: Float, force: Boolean = false) {
        if (!force && seconds == rig.lastTime) return
        rig.lastTime = seconds
        val frame = flight.sample(seconds)
        cameraNode.focalLength = frame.focalLength
        rig.drone?.transform = frame.drone.transform()
        rig.spinPropellers(seconds)
        trails.update(seconds)
        route.update(seconds, dark)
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
    LaunchedEffect(player, rig, dark) {
        // Keep the drone, rotor blur, trails, gates, and lens in sync when paused or theme-toggled.
        snapshotFlow { if (player.isPlaying) null else player.seconds }
            .filterNotNull()
            .collect { animateDroneAndLens(it, force = true) }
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
            frameRatePolicy = if (!sceneReady) {
                FrameRatePolicy.Continuous()
            } else {
                FrameRatePolicy.OnDemand()
            },
            autoCenterContent = false,
            cameraNode = cameraNode,
            cameraPath = player,
            onAnimationFrame = if (player.isPlaying) { _ -> animateDroneAndLens(player.seconds) } else null,
            onFrame = { firstFrame.onFrame(it) },
        ) {
            canyon?.let { Canyon(it, dark) }
            route.Draw(this)
            trails.Draw(this)
            instance?.let {
                val tailLight = remember(materialLoader) { materialLoader.createUnlitColorInstance(TAIL_LIGHT) }
                val headLightLens = remember(materialLoader) { materialLoader.createUnlitColorInstance(HEADLIGHT_LENS) }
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
                    // Four subtle spinning rotor-blur discs matching the Mavic 3 motor hubs.
                    ROTOR_HUBS.forEachIndexed { index, hub ->
                        androidx.compose.runtime.key(index) {
                            MeshNode(
                                primitiveType = PrimitiveType.TRIANGLES,
                                vertexBuffer = rotorDiscGeometry.vertexBuffer,
                                indexBuffer = rotorDiscGeometry.indexBuffer,
                                boundingBox = rotorDiscGeometry.boundingBox,
                                materialInstance = rotorBlurMaterial,
                                apply = {
                                    position = hub
                                    isShadowCaster = false
                                    isShadowReceiver = false
                                    rig.attachRotorDisc(index, this)
                                },
                            )
                        }
                    }
                    if (dark) {
                        SphereNode(
                            radius = 0.008f,
                            stacks = 6,
                            slices = 8,
                            materialInstance = headLightLens,
                            position = Position(0f, 0.032f, -0.168f),
                            apply = { isShadowCaster = false },
                        )
                        MeshNode(
                            primitiveType = PrimitiveType.TRIANGLES,
                            vertexBuffer = headlightBeamGeometry.vertexBuffer,
                            indexBuffer = headlightBeamGeometry.indexBuffer,
                            boundingBox = headlightBeamGeometry.boundingBox,
                            materialInstance = headlightBeamMaterial,
                            apply = {
                                position = Position(0f, 0.032f, -0.172f)
                                isShadowCaster = false
                                isShadowReceiver = false
                            },
                        )
                        LightNode(
                            type = LightManager.Type.FOCUSED_SPOT,
                            direction = Direction(0f, -0.07f, -1f),
                            position = Position(y = 0.03f, z = -0.2f),
                            apply = {
                                color(1f, 0.94f, 0.82f)
                                intensityCandela(HEADLIGHT_CANDELA)
                                falloff(55f)
                                spotLightCone(0.18f, 0.60f)
                                castShadows(false)
                            },
                        )
                    }
                }
            }
        }
    }

    // Applied after SceneView's RenderQuality effect (#1078) so bloom and fog tweaks stick.
    LaunchedEffect(view, look, sky, dark) {
        sky?.indirectLight?.intensity = look.skyLux
        view.applyHaze(look)
        view.bloomOptions = view.bloomOptions.also {
            it.enabled = true
            it.threshold = true
            it.levels = 6
            it.resolution = 384
            it.strength = if (dark) 0.22f else 0.13f
            it.lensFlare = false
        }
        trails.setDark(dark)
        renderInvalidator.requestRender()
    }
}

/** The canyon's light: the sun, the sky, and the haze between the walls. Same scene, two hours. */
private class CanyonLook(
    val sunDirection: Direction,
    val sunColor: io.github.sceneview.math.Color,
    val sunLux: Float,
    val skyLux: Float,
    val haze: io.github.sceneview.math.Color,
    val hazeDensity: Float,
    val hazeHeightFalloff: Float,
    val inScatteringSize: Float,
)

private val DayLook = CanyonLook(
    sunDirection = Direction(-0.70f, -0.46f, 0.54f),
    sunColor = colorOf(1f, 0.91f, 0.77f),
    sunLux = 105_000f,
    skyLux = 22_000f,
    haze = colorOf(0.84f, 0.87f, 0.94f),
    hazeDensity = 0.0085f,
    hazeHeightFalloff = 0.032f,
    inScatteringSize = 0.06f,
)

private val DuskLook = CanyonLook(
    sunDirection = Direction(0.74f, -0.25f, -0.62f),
    sunColor = colorOf(0.95f, 0.56f, 0.40f),
    sunLux = 14_000f,
    skyLux = 11_000f,
    haze = colorOf(0.16f, 0.13f, 0.24f),
    hazeDensity = 0.013f,
    hazeHeightFalloff = 0.028f,
    inScatteringSize = 0.07f,
)

private fun View.applyHaze(look: CanyonLook) {
    fogOptions = fogOptions.also { fog ->
        fog.enabled = true
        fog.color[0] = look.haze.r
        fog.color[1] = look.haze.g
        fog.color[2] = look.haze.b
        fog.distance = 6f
        fog.density = look.hazeDensity
        fog.heightFalloff = look.hazeHeightFalloff
        fog.maximumOpacity = 0.62f
        // The sky has its own haze: fog stops short of it.
        fog.cutOffDistance = 200f
        fog.fogColorFromIbl = false
        fog.inScatteringStart = 10f
        fog.inScatteringSize = look.inScatteringSize
    }
}

private const val HEADLIGHT_CANDELA = 1_350_000f
private val TAIL_LIGHT = colorOf(9f, 0.4f, 0.14f)
private val HEADLIGHT_LENS = colorOf(7.5f, 6.4f, 4.4f)
private val DAY_TRAIL = colorOf(0.92f, 0.97f, 1f, 0.30f)
private val DUSK_TRAIL = colorOf(0.55f, 0.84f, 1f, 0.36f)
private val DUST_DAY = colorOf(1f, 0.92f, 0.78f, 0.44f)
private val DUST_DUSK = colorOf(0.72f, 0.84f, 1f, 0.36f)

/** Exact Mavic 3 motor hub coordinates in model-local space (`dji_mavic_3_v2.glb`). */
private val ROTOR_HUBS = listOf(
    Position(-0.130f, 0.056f, -0.085f),
    Position(0.130f, 0.056f, -0.085f),
    Position(-0.103f, 0.052f, 0.108f),
    Position(0.103f, 0.052f, 0.108f),
)

/** Rock, river, and sunlit air streaks: three draw calls, two procedural textures. */
@Composable
private fun SceneScope.Canyon(canyon: CanyonSet, dark: Boolean) {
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
        materialLoader.createTextureInstance(rock, metallic = 0f, roughness = 0.88f, reflectance = 0.35f)
    }
    CanyonPart(canyon.water, shadows = false) {
        materialLoader.createTextureInstance(water, metallic = 0f, roughness = 0.07f, reflectance = 0.72f)
    }
    val dustMaterial = remember(materialLoader, canyon.dust) {
        materialLoader.createUnlitColorInstance(if (dark) DUST_DUSK else DUST_DAY)
    }
    LaunchedEffect(dustMaterial, dark) {
        dustMaterial.setColor(if (dark) DUST_DUSK else DUST_DAY)
    }
    CanyonPart(canyon.dust, shadows = false, existingMaterial = dustMaterial)
}

@Composable
private fun SceneScope.CanyonPart(
    mesh: CanyonMesh,
    shadows: Boolean,
    existingMaterial: MaterialInstance? = null,
    createMaterial: (() -> MaterialInstance)? = null,
) {
    val geometry = remember(engine, mesh) {
        Geometry.Builder().vertices(mesh.vertices).indices(mesh.indices).build(engine)
    }
    val material = existingMaterial ?: remember(materialLoader, mesh) { requireNotNull(createMaterial)() }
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

private fun CanyonPixels.toTexture(engine: Engine): Texture {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
        // Unlit/transparent materials premultiply alpha in the shader, so keep RGB straight.
        isPremultiplied = false
        setPixels(argb, 0, width, 0, 0, width, height)
    }
    return ImageTexture.Builder().bitmap(bitmap).build(engine)
}

/**
 * Shared unit-radius racing gate geometry: a sleek outer ring plus four inner reticle arcs and
 * inward caliper ticks, rendered in a single draw call per gate.
 */
private fun buildGateGeometry(engine: Engine): Geometry {
    val vertices = ArrayList<Geometry.Vertex>()
    val indices = ArrayList<Int>()
    // Primary full 360-degree luminous ring.
    appendSweptRing(vertices, indices, radius = 1.0f, tubeRadius = 0.018f, segments = 64, startAngle = 0f, sweep = 2f * PI.toFloat(), closed = true)
    // Four precision inner bracket arcs and inward reticle ticks.
    for (quadrant in 0 until 4) {
        val centerAngle = quadrant * (PI.toFloat() * 0.5f)
        val arcHalf = 0.26f
        appendSweptRing(
            vertices, indices, radius = 0.90f, tubeRadius = 0.010f, segments = 6,
            startAngle = centerAngle - arcHalf, sweep = arcHalf * 2f, closed = false,
        )
        val radial = Position(cos(centerAngle), sin(centerAngle), 0f)
        appendSweptSegment(vertices, indices, radial * 0.90f, radial * 0.80f, tubeRadius = 0.008f)
    }
    return Geometry.Builder().vertices(vertices).indices(indices).build(engine)
}

private fun appendSweptRing(
    vertices: MutableList<Geometry.Vertex>,
    indices: MutableList<Int>,
    radius: Float,
    tubeRadius: Float,
    segments: Int,
    startAngle: Float,
    sweep: Float,
    closed: Boolean,
) {
    val radialSides = 6
    val ringCount = segments + 1
    val base = vertices.size
    for (i in 0 until ringCount) {
        val a = startAngle + sweep * (if (closed) (i % segments).toFloat() / segments else i.toFloat() / segments)
        val dir = Position(cos(a), sin(a), 0f)
        val center = dir * radius
        for (j in 0 until radialSides) {
            val phi = 2f * PI.toFloat() * j / radialSides
            val normal = dir * cos(phi) + Position(0f, 0f, sin(phi))
            vertices.add(Geometry.Vertex(center + normal * tubeRadius, normalize(normal)))
        }
    }
    for (i in 0 until segments) {
        for (j in 0 until radialSides) {
            val nextJ = (j + 1) % radialSides
            val a = base + i * radialSides + j
            val b = base + (i + 1) * radialSides + j
            val c = base + i * radialSides + nextJ
            val d = base + (i + 1) * radialSides + nextJ
            indices.addAll(listOf(a, b, c, c, b, d))
        }
    }
}

private fun appendSweptSegment(
    vertices: MutableList<Geometry.Vertex>,
    indices: MutableList<Int>,
    from: Position,
    to: Position,
    tubeRadius: Float,
) {
    val radialSides = 6
    val axis = normalize(to - from)
    val tangentA = normalize(cross(axis, Position(0f, 0f, 1f)))
    val tangentB = cross(axis, tangentA)
    val base = vertices.size
    for (end in listOf(from, to)) {
        for (j in 0 until radialSides) {
            val phi = 2f * PI.toFloat() * j / radialSides
            val normal = tangentA * cos(phi) + tangentB * sin(phi)
            vertices.add(Geometry.Vertex(end + normal * tubeRadius, normalize(normal)))
        }
    }
    for (j in 0 until radialSides) {
        val nextJ = (j + 1) % radialSides
        indices.addAll(listOf(base + j, base + radialSides + j, base + nextJ))
        indices.addAll(listOf(base + nextJ, base + radialSides + j, base + radialSides + nextJ))
    }
}

/** Double-sided circular rotor disc matching the Mavic 3 swept blade radius (9.6 cm). */
private fun buildRotorDiscGeometry(engine: Engine): Geometry {
    val r = 0.096f
    val vertices = listOf(
        Geometry.Vertex(Position(-r, 0f, -r), Position(0f, 1f, 0f), UvCoordinate(0f, 0f)),
        Geometry.Vertex(Position(r, 0f, -r), Position(0f, 1f, 0f), UvCoordinate(1f, 0f)),
        Geometry.Vertex(Position(r, 0f, r), Position(0f, 1f, 0f), UvCoordinate(1f, 1f)),
        Geometry.Vertex(Position(-r, 0f, r), Position(0f, 1f, 0f), UvCoordinate(0f, 1f)),
    )
    return Geometry.Builder().vertices(vertices).indices(listOf(0, 1, 2, 0, 2, 3)).build(engine)
}

/** Procedural translucent rotor motion-blur disc with faint tip-arc highlights. */
private fun paintRotorBlur(): CanyonPixels {
    val size = 128
    val pixels = IntArray(size * size)
    val half = (size - 1) * 0.5f
    for (row in 0 until size) {
        val dy = (row - half) / half
        for (col in 0 until size) {
            val dx = (col - half) / half
            val r = sqrt(dx * dx + dy * dy)
            val theta = atan2(dy, dx)
            val radial = canyonSmoothstep(0.16f, 0.30f, r) * (1f - canyonSmoothstep(0.84f, 0.98f, r))
            val tipBand = canyonSmoothstep(0.76f, 0.88f, r) * (1f - canyonSmoothstep(0.91f, 0.98f, r))
            val streak = 0.5f + 0.5f * cos(theta * 2f)
            val alpha = (radial * (0.12f + 0.12f * streak) + tipBand * (0.10f + 0.24f * streak)).coerceIn(0f, 0.42f)
            val lum = (210 + (45 * tipBand * streak).toInt()).coerceIn(0, 255)
            val a = (alpha * 255f).toInt().coerceIn(0, 255)
            pixels[row * size + col] = (a shl 24) or (lum shl 16) or (lum shl 8) or lum
        }
    }
    return CanyonPixels(size, size, pixels)
}

/** Crossed vertical/horizontal fan planes for a soft volumetric headlight cone in dusk mode. */
private fun buildHeadlightBeamGeometry(engine: Engine): Geometry {
    val length = 3.4f
    val nearHalf = 0.014f
    val farHalf = 0.72f
    val drop = -length * 0.07f
    val vertices = listOf(
        // Horizontal fan
        Geometry.Vertex(Position(-nearHalf, 0f, 0f), Position(0f, 1f, 0f), UvCoordinate(0f, 0f)),
        Geometry.Vertex(Position(nearHalf, 0f, 0f), Position(0f, 1f, 0f), UvCoordinate(0f, 1f)),
        Geometry.Vertex(Position(farHalf, drop, -length), Position(0f, 1f, 0f), UvCoordinate(1f, 1f)),
        Geometry.Vertex(Position(-farHalf, drop, -length), Position(0f, 1f, 0f), UvCoordinate(1f, 0f)),
        // Vertical fan
        Geometry.Vertex(Position(0f, -nearHalf, 0f), Position(1f, 0f, 0f), UvCoordinate(0f, 0f)),
        Geometry.Vertex(Position(0f, nearHalf, 0f), Position(1f, 0f, 0f), UvCoordinate(0f, 1f)),
        Geometry.Vertex(Position(0f, drop + farHalf, -length), Position(1f, 0f, 0f), UvCoordinate(1f, 1f)),
        Geometry.Vertex(Position(0f, drop - farHalf, -length), Position(1f, 0f, 0f), UvCoordinate(1f, 0f)),
    )
    val indices = listOf(0, 1, 2, 0, 2, 3, 4, 5, 6, 4, 6, 7)
    return Geometry.Builder().vertices(vertices).indices(indices).build(engine)
}

/** Smooth axial + Gaussian transverse falloff for the dusk headlight beam. */
private fun paintHeadlightBeam(): CanyonPixels {
    val width = 128
    val height = 64
    val pixels = IntArray(width * height)
    for (row in 0 until height) {
        val v = row / (height - 1f) * 2f - 1f
        val transverse = exp(-5.2f * v * v) * (1f - canyonSmoothstep(0.65f, 1f, kotlin.math.abs(v)))
        for (col in 0 until width) {
            val u = col / (width - 1f)
            val axial = canyonSmoothstep(0f, 0.08f, u) * (1f - u) * (1f - u)
            val alpha = (0.14f * axial * transverse).coerceIn(0f, 1f)
            val a = (alpha * 255f).toInt().coerceIn(0, 255)
            pixels[row * width + col] = (a shl 24) or (255 shl 16) or (238 shl 8) or 206
        }
    }
    return CanyonPixels(width, height, pixels)
}

/** Subtle dual slipstream ribbons trailing behind the Mavic's rear rotor tips. */
private class WingtipTrails(
    private val flight: CanyonFlight,
    createMaterial: () -> MaterialInstance,
) {
    private val material = createMaterial()
    private val leftPoints = MutableList(TRAIL_SAMPLES) { Position() }
    private val rightPoints = MutableList(TRAIL_SAMPLES) { Position() }
    private val radii = List(TRAIL_SAMPLES) { index ->
        val fade = index.toFloat() / (TRAIL_SAMPLES - 1)
        0.0002f + 0.0040f * fade * fade
    }
    private var leftNode: TubeNode? = null
    private var rightNode: TubeNode? = null
    private var isDark = false

    init {
        samplePoints(0f)
    }

    fun setDark(dark: Boolean) {
        if (isDark == dark && leftNode != null) return
        isDark = dark
        material.setColor(if (dark) DUSK_TRAIL else DAY_TRAIL)
    }

    fun update(seconds: Float) {
        samplePoints(seconds)
        leftNode?.updateGeometry(points = leftPoints, radii = radii, capStyle = Tube.CapStyle.None, capacity = TRAIL_SAMPLES)
        rightNode?.updateGeometry(points = rightPoints, radii = radii, capStyle = Tube.CapStyle.None, capacity = TRAIL_SAMPLES)
    }

    private fun samplePoints(seconds: Float) {
        for (i in 0 until TRAIL_SAMPLES) {
            val age = TRAIL_SPAN_SECONDS * (1f - i.toFloat() / (TRAIL_SAMPLES - 1))
            val (left, right) = flight.wingtipPositions(seconds - age)
            leftPoints[i] = left
            rightPoints[i] = right
        }
    }

    @Composable
    fun Draw(scope: SceneScope) = with(scope) {
        TubeNode(
            points = leftPoints.toList(),
            radii = radii,
            radialSegments = 4,
            closed = false,
            capStyle = Tube.CapStyle.None,
            capacity = TRAIL_SAMPLES,
            materialInstance = material,
            apply = {
                isShadowCaster = false
                isShadowReceiver = false
                leftNode = this
            },
        )
        TubeNode(
            points = rightPoints.toList(),
            radii = radii,
            radialSegments = 4,
            closed = false,
            capStyle = Tube.CapStyle.None,
            capacity = TRAIL_SAMPLES,
            materialInstance = material,
            apply = {
                isShadowCaster = false
                isShadowReceiver = false
                rightNode = this
            },
        )
    }

    private companion object {
        const val TRAIL_SAMPLES = 10
        const val TRAIL_SPAN_SECONDS = 0.075f
    }
}

/** The spline ahead of the drone. Each keyframe gate glows, turns gently, and dissolves before the lens. */
private class CanyonRoute(
    private val flight: CanyonFlight,
    private val gateGeometry: Geometry,
    createMaterial: () -> MaterialInstance,
) {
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
        val center = point + up * GATE_LIFT
        val baseRotation = CameraPose.lookingAt(center, center + forward, up).quaternion
        Gate(center, baseRotation, index, RouteLight(time, createMaterial()))
    }

    init { update(0f, dark = false) }

    fun update(seconds: Float, dark: Boolean) {
        sections.forEach { it.light.updateLine(flight.leadTime(seconds, it.light.time), dark) }
        gates.forEach { it.update(flight.leadTime(seconds, it.light.time), seconds, dark) }
    }

    @Composable
    fun Draw(scope: SceneScope) = with(scope) {
        sections.forEach { GlowLine(it) }
        gates.forEachIndexed { index, gate ->
            androidx.compose.runtime.key(index) {
                MeshNode(
                    primitiveType = PrimitiveType.TRIANGLES,
                    vertexBuffer = gateGeometry.vertexBuffer,
                    indexBuffer = gateGeometry.indexBuffer,
                    boundingBox = gateGeometry.boundingBox,
                    materialInstance = gate.light.material,
                    apply = {
                        position = gate.center
                        isShadowCaster = false
                        isShadowReceiver = false
                        gate.attach(this)
                    },
                )
            }
        }
    }

    @Composable
    private fun SceneScope.GlowLine(section: Section) = TubeNode(
        points = section.points,
        radius = 0.011f,
        radialSegments = 6,
        closed = false,
        capStyle = Tube.CapStyle.None,
        materialInstance = section.light.material,
        apply = {
            isShadowCaster = false
            isShadowReceiver = false
            section.light.attach(this)
        },
    )

    private class Section(val points: List<Position>, val light: RouteLight)

    private class Gate(
        val center: Position,
        private val baseRotation: Quaternion,
        private val index: Int,
        val light: RouteLight,
    ) {
        private var gateNode: Node? = null
        private var lastLead = 0f
        private var lastSeconds = 0f

        fun attach(node: Node) {
            gateNode = node
            light.attach(node)
            applyTransform(node, lastLead, lastSeconds)
        }

        fun update(lead: Float, seconds: Float, dark: Boolean) {
            lastLead = lead
            lastSeconds = seconds
            light.updateGate(lead, dark)
            val node = gateNode ?: return
            if (!node.isVisible) return
            applyTransform(node, lead, seconds)
        }

        private fun applyTransform(node: Node, lead: Float, seconds: Float) {
            val flare = canyonGateFlare(lead)
            val halfSpin = ((seconds * 0.35f + index * 0.52f) * PI).toFloat()
            val rotation = baseRotation * Quaternion(0f, 0f, sin(halfSpin), cos(halfSpin))
            val radius = CANYON_GATE_RADIUS * (1f + 0.055f * flare)
            node.transform = Transform(position = center, quaternion = rotation, scale = Scale(radius))
        }
    }

    /** One stretch of the route; [time] is when the drone is there. */
    private class RouteLight(val time: Float, val material: MaterialInstance) {
        private var node: Node? = null
        private var lastAlpha = Float.NaN
        private var lastTint = Float.NaN

        fun attach(node: Node) {
            this.node = node
            node.isVisible = lastAlpha > 0f
        }

        fun updateLine(lead: Float, dark: Boolean) = update(
            alpha = canyonSmoothstep(0.03f, 0.28f, lead) * (1f - canyonSmoothstep(2.2f, 3.6f, lead)),
            distance = canyonSmoothstep(0.25f, 2.4f, lead),
            flare = 0f,
            dark = dark,
        )

        // Fade smoothly before reaching the chase camera so no ring blocks the lens.
        fun updateGate(lead: Float, dark: Boolean) = update(
            alpha = canyonGateAlpha(lead),
            distance = canyonSmoothstep(0.35f, 2.6f, lead) * 0.7f,
            flare = canyonGateFlare(lead),
            dark = dark,
        )

        private fun update(alpha: Float, distance: Float, flare: Float, dark: Boolean) {
            val tint = distance - flare + (if (dark) 10f else 0f)
            if (alpha == lastAlpha && (alpha == 0f || tint == lastTint)) return
            lastAlpha = alpha
            lastTint = tint
            node?.isVisible = alpha > 0f
            if (alpha == 0f) return
            val base = SKY_CYAN * (1f - distance) + SAPPHIRE * distance
            val color = base * (1f - flare * 0.45f) + ICE_CYAN * (flare * 0.45f)
            // Linear, self-lit HDR values feed the bloom pass without blowing out into flat white.
            val radiance = (if (dark) 2.7f else 2.2f) * (1f + 0.35f * flare)
            material.setParameter("color", color.x * radiance, color.y * radiance, color.z * radiance, alpha)
        }
    }

    private companion object {
        const val SECTION_COUNT = 48
        const val GATE_LIFT = 0.18f
        val SAPPHIRE = colorOf(0xFF1D4ED8.toInt()).toLinearSpace()
        val SKY_CYAN = colorOf(0xFF38BDF8.toInt()).toLinearSpace()
        val ICE_CYAN = colorOf(0xFFBAE6FD.toInt()).toLinearSpace()
    }
}

/** The Mavic glTF has two named blade meshes per rotor, with origins at the blades' centers. */
private class FlightRig {
    var drone: ModelNode? = null
        private set
    var lastTime = Float.NaN
    private var propellers = emptyList<Propeller>()
    private val rotorDiscs = arrayOfNulls<Node>(4)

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

    fun attachRotorDisc(index: Int, node: Node) {
        rotorDiscs[index] = node
        val seconds = if (lastTime.isFinite()) lastTime else 0f
        applyRotorDiscTransform(index, node, seconds)
    }

    fun spinPropellers(seconds: Float) {
        val halfAngle = ((seconds * 17f) % 1f) * PI.toFloat()
        propellers.forEach { propeller ->
            val spin = Transform(quaternion = Quaternion(0f, propeller.direction * sin(halfAngle), 0f, cos(halfAngle)))
            propeller.blades.forEach { blade -> blade.node.transform = blade.toHub * spin * blade.fromHub }
        }
        rotorDiscs.forEachIndexed { index, disc ->
            if (disc != null) applyRotorDiscTransform(index, disc, seconds)
        }
    }

    private fun applyRotorDiscTransform(index: Int, disc: Node, seconds: Float) {
        val discHalfAngle = ((seconds * 7.5f) % 1f) * PI.toFloat()
        val dir = if (index == 0 || index == 3) 1f else -1f
        disc.transform = Transform(
            position = ROTOR_HUBS[index],
            quaternion = Quaternion(0f, dir * sin(discHalfAngle), 0f, cos(discHalfAngle)),
        )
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
    val sliderColors = stageSliderColors()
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
            StudioSlider(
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
