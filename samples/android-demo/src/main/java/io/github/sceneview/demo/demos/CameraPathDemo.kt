@file:OptIn(io.github.sceneview.ExperimentalSceneViewApi::class)

package io.github.sceneview.demo.demos

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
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
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager.PrimitiveType
import com.google.android.filament.Texture
import com.google.android.filament.TextureSampler
import com.google.android.filament.View
import dev.romainguy.kotlin.math.Quaternion
import dev.romainguy.kotlin.math.inverse
import io.github.sceneview.FrameRatePolicy
import io.github.sceneview.ModelLoadState
import io.github.sceneview.SceneScope
import io.github.sceneview.SceneView
import io.github.sceneview.camera.CameraPathPlayer
import io.github.sceneview.camera.rememberCameraPathPlayer
import io.github.sceneview.demo.DemoPreviewPlaceholder
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.LocalCanyonQaObserver
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demos.internal.ArDebugFormat
import io.github.sceneview.demo.demos.internal.CANYON_ROTOR_HUBS
import io.github.sceneview.demo.demos.internal.CanyonFilmEffect
import io.github.sceneview.demo.demos.internal.CanyonFlight
import io.github.sceneview.demo.demos.internal.CanyonGatePose
import io.github.sceneview.demo.demos.internal.CanyonMesh
import io.github.sceneview.demo.demos.internal.CanyonPixels
import io.github.sceneview.demo.demos.internal.CanyonSet
import io.github.sceneview.demo.demos.internal.CanyonTerrain
import io.github.sceneview.demo.demos.internal.DemoSubjects
import io.github.sceneview.demo.demos.internal.buildCanyonSet
import io.github.sceneview.demo.demos.internal.canyonGateAlpha
import io.github.sceneview.demo.demos.internal.canyonGateFlare
import io.github.sceneview.demo.demos.internal.canyonGatePoses
import io.github.sceneview.demo.demos.internal.canyonGateTransform
import io.github.sceneview.demo.demos.internal.canyonHeadlightPoolSample
import io.github.sceneview.demo.demos.internal.canyonMix
import io.github.sceneview.demo.demos.internal.canyonSmoothstep
import io.github.sceneview.demo.demos.internal.rememberCanyonSkyStage
import io.github.sceneview.demo.demos.internal.resolveCanyonCanFly
import io.github.sceneview.demo.demos.internal.resolveCanyonFilmAction
import io.github.sceneview.demo.demos.internal.shouldAttachHeadlightPool
import io.github.sceneview.demo.rememberFirstFrameState
import io.github.sceneview.demo.theme.LocalStageChrome
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.ui.GlassSurface
import io.github.sceneview.demo.ui.stageSliderColors
import io.github.sceneview.environment.Environment
import io.github.sceneview.geometries.Geometry
import io.github.sceneview.geometries.Tube
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.material.setTexture
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.Transform
import io.github.sceneview.math.colorOf
import io.github.sceneview.math.toLinearSpace
import io.github.sceneview.node.MeshNode
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.Node
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberMainLightNode
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelLoadState
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberRenderInvalidator
import io.github.sceneview.rememberRenderer
import io.github.sceneview.rememberView
import io.github.sceneview.safeDestroyTexture
import io.github.sceneview.sample.ui.StudioSlider
import io.github.sceneview.texture.ImageTexture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * A drone races up a sandstone gorge: it skims the river, weaves through glowing racing gates,
 * shoots over the rim, rolls, and drops back in, on a loop. By day under a late-afternoon sky; in
 * dark theme at dusk, on its own headlight.
 *
 * The luminous racing gates are the keyframes and the line through them is the Catmull-Rom spline
 * ([CanyonFlight]). One [CameraPathPlayer] drives the drone, rotor blur, banked chase camera, and
 * route from one playhead, so playback, scrubbing, and the paused QA frame agree. The canyon is
 * built in code ([buildCanyonSet]).
 */
@Composable
fun CameraPathDemo(onBack: () -> Unit) {
    if (LocalInspectionMode.current) {
        DemoPreviewPlaceholder(title = stringResource(R.string.demo_camera_path_title), onBack = onBack)
        return
    }

    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val engine = rememberEngine()
    val renderer = rememberRenderer(engine)
    val view = rememberView(engine)
    val canyonQa = LocalCanyonQaObserver.current
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    val renderInvalidator = rememberRenderInvalidator()
    val firstFrame = rememberFirstFrameState(engine)
    val modelState = rememberModelLoadState(modelLoader, CAMERA_PATH_SUBJECT_ASSET)
    val instance = (modelState as? ModelLoadState.Ready)?.instance
    val droneFailed = modelState is ModelLoadState.Failed
    val skyStage = rememberCanyonSkyStage<Environment>(
        owner = environmentLoader,
        wantedDark = dark,
        lightFile = DemoSubjects.cameraPath.environmentPath(isDark = false),
        darkFile = DemoSubjects.cameraPath.environmentPath(isDark = true),
        firstFrame = firstFrame,
        droneFailed = droneFailed,
        release = environmentLoader::destroyEnvironment,
        load = { file -> environmentLoader.loadHDREnvironment(url = file) },
    )
    val sky = skyStage.sky
    val skyDark = skyStage.isDark
    val look = if (skyDark) DuskLook else DayLook
    LaunchedEffect(droneFailed, firstFrame) {
        if (droneFailed) firstFrame.reportContentFailed()
    }
    val fallback = rememberEnvironment(engine)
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
            shadowFar = 28f
            constantBias = 0.002f
            normalBias = 1.5f
        }
    }

    val flight = remember { CanyonFlight() }
    val canyon by produceState<CanyonSet?>(null, flight) {
        value = withContext(Dispatchers.Default) {
            buildCanyonSet(CanyonTerrain(), flight) { ensureActive() }
        }
    }
    val opening = remember(flight) { flight.sample(0f) }
    val cameraNode = rememberCameraNode(engine) {
        near = 0.08f
        far = 140f
        focalLength = opening.focalLength
    }
    val route = remember(flight, materialLoader) {
        CanyonRoute(flight, materialLoader)
    }
    val rig = remember(instance) { FlightRig() }
    val player = rememberCameraPathPlayer(flight, autoPlay = false)
    val currentSkyDark by rememberUpdatedState(skyDark)
    fun animateDroneAndLens(seconds: Float, force: Boolean = false) {
        if (!force && seconds == rig.lastTime) return
        rig.lastTime = seconds
        val frame = flight.sample(seconds)
        cameraNode.focalLength = frame.focalLength
        rig.drone?.transform = frame.drone.transform()
        rig.spinPropellers(seconds)
        rig.updateHeadlightPool(flight, seconds, currentSkyDark)
        route.update(seconds, currentSkyDark)
        renderInvalidator.requestRender()
    }

    firstFrame.holdUntil(landed = canyon != null, what = "canyon")
    firstFrame.holdUntilModels(modelLoader, instancesLoaded = instance != null)
    val sceneReady by firstFrame.sceneReady
    val contentIssue by skyStage.contentIssue
    LaunchedEffect(player, canyonQa) {
        canyonQa?.onPlayerAttached(player)
    }
    LaunchedEffect(canyon != null, sky != null, instance != null, skyDark, firstFrame.rendered.value, sceneReady, canyonQa) {
        canyonQa?.onMilestones(
            hasCanyon = canyon != null,
            hasSky = sky != null,
            hasDrone = instance != null,
            skyDark = skyDark,
            rendered = firstFrame.rendered.value,
            sceneReady = sceneReady,
        )
    }
    if (DemoSettings.qaMode) {
        LocalDemoFilm.current?.let { film ->
            CanyonFilmEffect(
                playerKey = player,
                action = resolveCanyonFilmAction(
                    sceneReady = sceneReady,
                    contentIssue = contentIssue,
                    hasSky = sky != null,
                    hasCanyon = canyon != null,
                    hasDrone = instance != null,
                ),
                onRecord = { film.record(engine, view, cameraNode, player, ::animateDroneAndLens) },
                onFail = { film.fail(it) },
            )
        }
    }
    // A failed load also releases Continuous rendering via sceneReady; only fly when the drone exists.
    val canFly = resolveCanyonCanFly(sceneReady = sceneReady, hasDrone = instance != null)
    LaunchedEffect(player, canFly, DemoSettings.qaMode) {
        if (canFly && !DemoSettings.qaMode) player.play() else player.pause()
    }
    LaunchedEffect(player, rig, canyon, skyDark) {
        // Keep the drone, rotor blur, gates, and lens in sync when paused, loaded, or theme-toggled.
        snapshotFlow { if (player.isPlaying) null else player.seconds }
            .filterNotNull()
            .collect { animateDroneAndLens(it, force = true) }
    }

    DemoScaffold(
        title = stringResource(R.string.demo_camera_path_title),
        onBack = onBack,
        firstFrameRendered = firstFrame.rendered,
        sceneReady = firstFrame.sceneReady,
        contentIssue = skyStage.contentIssue,
        onReset = if (canFly) player::restart else null,
        actionsMenu = true,
        themedStage = true,
        bottomOverlay = {
            CameraPathTimeline(
                player = player,
                enabled = canFly,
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
            renderer = renderer,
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
            onFrame = {
                firstFrame.onFrame(it)
                canyonQa?.onFrame(it, view, renderer, skyDark)
            },
        ) {
            canyon?.let { set ->
                Canyon(set, skyDark, renderInvalidator::requestRender)
                // GeometryNode runs apply once: attach only to the FlightRig owned by the loaded drone.
                if (shouldAttachHeadlightPool(skyDark = skyDark, hasDrone = instance != null)) {
                    val poolGeometry = rememberGeometry(set.headlightPool.vertices, set.headlightPool.indices)
                    val poolMaterial = rememberTexturedMaterial(
                        engine = engine,
                        materialLoader = materialLoader,
                        pixels = set.headlightPoolPixels,
                    ) { texture ->
                        materialLoader.createImageInstance(texture)
                    }
                    DisposableEffect(rig, poolGeometry) {
                        onDispose { rig.attachHeadlightPool(null, flight, currentSkyDark) }
                    }
                    GeometryNode(
                        geometry = poolGeometry,
                        materialInstance = poolMaterial,
                        apply = {
                            isShadowCaster = false
                            isShadowReceiver = false
                            rig.attachHeadlightPool(this, flight, currentSkyDark)
                        },
                    )
                }
                val gateGeometry = rememberGeometry(set.gate.vertices, set.gate.indices)
                route.Draw(this, gateGeometry)
                instance?.let {
                    val tailLight = rememberOwnedMaterial(materialLoader) {
                        materialLoader.createUnlitColorInstance(TAIL_LIGHT)
                    }
                    val rotorDiscGeometry = rememberGeometry(set.rotorDisc.vertices, set.rotorDisc.indices)
                    val rotorBlurMaterial = rememberTexturedMaterial(
                        engine = engine,
                        materialLoader = materialLoader,
                        pixels = set.rotorPixels,
                    ) { texture ->
                        materialLoader.createImageInstance(texture)
                    }
                    ModelNode(
                        modelInstance = it,
                        autoAnimate = false,
                        apply = {
                            rig.attach(this)
                            transform = opening.drone.transform()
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
                        CANYON_ROTOR_HUBS.forEachIndexed { index, hub ->
                            key(index) {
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
                        if (skyDark) {
                            val headLightLens = rememberOwnedMaterial(materialLoader) {
                                materialLoader.createUnlitColorInstance(HEADLIGHT_LENS)
                            }
                            val beamGeometry = rememberGeometry(set.headlightBeam.vertices, set.headlightBeam.indices)
                            val beamMaterial = rememberTexturedMaterial(
                                engine = engine,
                                materialLoader = materialLoader,
                                pixels = set.headlightBeamPixels,
                            ) { texture ->
                                materialLoader.createImageInstance(texture)
                            }
                            SphereNode(
                                radius = 0.008f,
                                stacks = 6,
                                slices = 8,
                                materialInstance = headLightLens,
                                position = Position(0f, 0.032f, -0.168f),
                                apply = { isShadowCaster = false },
                            )
                            GeometryNode(
                                geometry = beamGeometry,
                                materialInstance = beamMaterial,
                                position = Position(0f, 0.032f, -0.172f),
                                apply = {
                                    isShadowCaster = false
                                    isShadowReceiver = false
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    // Applied after SceneView's RenderQuality effect (#1078) so bloom, SSAO, and fog tweaks stick.
    LaunchedEffect(view, look, sky, skyDark, DemoSettings.qaMode, DemoSettings.qaQuality) {
        sky?.indirectLight?.intensity = look.skyLux
        view.applyHaze(look, skyDark)
        view.renderQuality = view.renderQuality.apply {
            hdrColorBuffer = View.QualityLevel.LOW
        }
        view.ambientOcclusionOptions = view.ambientOcclusionOptions.also {
            it.enabled = false
        }
        view.shadowType = View.ShadowType.PCF
        view.bloomOptions = view.bloomOptions.also {
            it.enabled = true
            it.threshold = true
            it.levels = 4
            it.resolution = 192
            it.strength = if (skyDark) 0.16f else 0.10f
            it.lensFlare = false
        }
        if (DemoSettings.qaQuality == null) {
            view.dynamicResolutionOptions = view.dynamicResolutionOptions.apply {
                enabled = !DemoSettings.qaMode
                homogeneousScaling = true
                minScale = 0.56f
                maxScale = 1f
                quality = View.QualityLevel.MEDIUM
            }
        }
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
)

private val DayLook = CanyonLook(
    sunDirection = Direction(-0.61f, -0.60f, 0.51f),
    sunColor = colorOf(1f, 0.91f, 0.78f),
    sunLux = 88_000f,
    skyLux = 24_000f,
    haze = colorOf(0.80f, 0.86f, 0.94f),
    hazeDensity = 0.0048f,
    hazeHeightFalloff = 0.055f,
)

private val DuskLook = CanyonLook(
    sunDirection = Direction(0.54f, -0.57f, -0.62f),
    sunColor = colorOf(0.98f, 0.65f, 0.52f),
    sunLux = 13_500f,
    skyLux = 20_000f,
    haze = colorOf(0.27f, 0.14f, 0.21f),
    hazeDensity = 0.0080f,
    hazeHeightFalloff = 0.025f,
)

private fun View.applyHaze(look: CanyonLook, dark: Boolean) {
    fogOptions = fogOptions.also { fog ->
        fog.enabled = true
        fog.color[0] = look.haze.r
        fog.color[1] = look.haze.g
        fog.color[2] = look.haze.b
        fog.distance = 6f
        fog.density = look.hazeDensity
        fog.heightFalloff = look.hazeHeightFalloff
        fog.maximumOpacity = if (dark) 0.48f else 0.52f
        // The sky has its own haze: fog stops short of it.
        fog.cutOffDistance = 200f
        fog.fogColorFromIbl = false
        fog.inScatteringSize = -1f
    }
}

private val TAIL_LIGHT = colorOf(9f, 0.4f, 0.14f)
private val HEADLIGHT_LENS = colorOf(7.5f, 6.4f, 4.4f)

/** Rock, river, and speed motes: three draw calls, two procedural textures. */
@Composable
private fun SceneScope.Canyon(
    canyon: CanyonSet,
    dark: Boolean,
    requestRender: () -> Unit,
) {
    val rockSampler = remember(engine) {
        TextureSampler(
            TextureSampler.MinFilter.LINEAR_MIPMAP_LINEAR,
            TextureSampler.MagFilter.LINEAR,
            TextureSampler.WrapMode.REPEAT,
            TextureSampler.WrapMode.CLAMP_TO_EDGE,
            TextureSampler.WrapMode.CLAMP_TO_EDGE,
        )
    }
    val rockMaterial = rememberTexturedMaterial(
        engine = engine,
        materialLoader = materialLoader,
        pixels = canyon.rockPixels,
    ) { rock ->
        materialLoader.createTextureInstance(rock, metallic = 0f, roughness = 0.91f, reflectance = 0.28f).apply {
            setTexture(rock, rockSampler)
        }
    }
    val waterMaterial = rememberTexturedMaterial(
        engine = engine,
        materialLoader = materialLoader,
        pixels = canyon.waterPixels,
    ) { water ->
        materialLoader.createTextureInstance(water, metallic = 0f, roughness = 0.07f, reflectance = 0.72f)
    }
    val dustMaterial = rememberOwnedMaterial(materialLoader) {
        materialLoader.createUnlitColorInstance(Color(1f, 1f, 1f, 0.5f))
    }
    LaunchedEffect(dustMaterial, dark) {
        // Send straight linear HDR radiance; transparent_unlit_colored.mat premultiplies by alpha once.
        if (dark) {
            dustMaterial.setParameter("color", 1.05f, 0.56f, 0.34f, 0.34f)
        } else {
            dustMaterial.setParameter("color", 1.45f, 0.82f, 0.16f, 0.62f)
        }
        requestRender()
    }
    CanyonPart(canyon.rock, shadows = true, materialInstance = rockMaterial)
    CanyonPart(canyon.water, shadows = false, materialInstance = waterMaterial)
    CanyonPart(canyon.dust, shadows = false, materialInstance = dustMaterial)
}

@Composable
private fun SceneScope.CanyonPart(
    mesh: CanyonMesh,
    shadows: Boolean,
    materialInstance: MaterialInstance,
) {
    val geometry = rememberGeometry(mesh.vertices, mesh.indices)
    GeometryNode(
        geometry = geometry,
        materialInstance = materialInstance,
        apply = { isShadowCaster = shadows },
    )
}

@Composable
private fun rememberOwnedMaterial(
    materialLoader: MaterialLoader,
    vararg keys: Any?,
    create: () -> MaterialInstance,
): MaterialInstance = remember(materialLoader, *keys) {
    OwnedMaterial(materialLoader, create())
}.material

@Composable
private fun rememberTexturedMaterial(
    engine: Engine,
    materialLoader: MaterialLoader,
    pixels: CanyonPixels,
    createMaterial: (Texture) -> MaterialInstance,
): MaterialInstance = remember(engine, materialLoader, pixels) {
    val texture = pixels.toTexture(engine)
    OwnedTexturedMaterial(engine, materialLoader, texture, createMaterial(texture))
}.material

private class OwnedMaterial(
    private val materialLoader: MaterialLoader,
    val material: MaterialInstance,
) : RememberObserver {
    override fun onRemembered() = Unit
    override fun onForgotten() = materialLoader.destroyMaterialInstance(material)
    override fun onAbandoned() = runOnMainThread { materialLoader.destroyMaterialInstance(material) }
}

private class OwnedTexturedMaterial(
    private val engine: Engine,
    private val materialLoader: MaterialLoader,
    private val texture: Texture,
    val material: MaterialInstance,
) : RememberObserver {
    override fun onRemembered() = Unit
    override fun onForgotten() = release()
    override fun onAbandoned() = runOnMainThread { release() }
    private fun release() {
        materialLoader.destroyMaterialInstance(material)
        engine.safeDestroyTexture(texture)
    }
}

private fun runOnMainThread(block: () -> Unit) {
    val main = Looper.getMainLooper()
    if (main == null || Looper.myLooper() == main) block() else Handler(main).post(block)
}

private fun CanyonPixels.toTexture(engine: Engine): Texture {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
        // Unlit/transparent materials premultiply alpha in the shader, so keep RGB straight.
        isPremultiplied = false
        setPixels(argb, 0, width, 0, 0, width, height)
    }
    return ImageTexture.Builder().bitmap(bitmap).build(engine)
}

/** The spline ahead of the drone. Each keyframe gate glows, turns seamlessly, and dissolves before the lens. */
private class CanyonRoute(
    private val flight: CanyonFlight,
    private val materialLoader: MaterialLoader,
) : RememberObserver {
    private val sections = List(SECTION_COUNT) { index ->
        val start = flight.durationSeconds * index / SECTION_COUNT
        val end = flight.durationSeconds * (index + 1) / SECTION_COUNT
        Section(
            points = List(8) { flight.positionAt(start + (end - start) * it / 7) },
            light = RouteLight((start + end) / 2f, createRouteMaterial()),
        )
    }
    private val gates = canyonGatePoses(flight).map { pose ->
        Gate(pose, RouteLight(pose.time, createRouteMaterial()))
    }

    init { update(0f, dark = false) }

    private fun createRouteMaterial(): MaterialInstance =
        materialLoader.createUnlitColorInstance(Color(0xFF1D4ED8).copy(alpha = 0.5f))

    override fun onRemembered() = Unit

    override fun onForgotten() = release()

    override fun onAbandoned() = runOnMainThread { release() }

    private fun release() {
        sections.forEach { materialLoader.destroyMaterialInstance(it.light.material) }
        gates.forEach { materialLoader.destroyMaterialInstance(it.light.material) }
    }

    fun update(seconds: Float, dark: Boolean) {
        sections.forEach { it.light.updateLine(flight.leadTime(seconds, it.light.time), dark) }
        gates.forEach { it.update(flight.leadTime(seconds, it.light.time), seconds, dark) }
    }

    @Composable
    fun Draw(scope: SceneScope, gateGeometry: Geometry) = with(scope) {
        sections.forEachIndexed { index, section ->
            key(index) { GlowLine(section) }
        }
        gates.forEachIndexed { index, gate ->
            key(index) {
                MeshNode(
                    primitiveType = PrimitiveType.TRIANGLES,
                    vertexBuffer = gateGeometry.vertexBuffer,
                    indexBuffer = gateGeometry.indexBuffer,
                    boundingBox = gateGeometry.boundingBox,
                    materialInstance = gate.light.material,
                    apply = {
                        position = gate.pose.center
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
        radius = 0.017f,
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
        val pose: CanyonGatePose,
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
            node.transform = canyonGateTransform(pose, lead, seconds)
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

        // Emerges smoothly ahead of the drone's nose instead of poking out under its belly.
        fun updateLine(lead: Float, dark: Boolean) = update(
            alpha = canyonSmoothstep(0.14f, 0.38f, lead) * (1f - canyonSmoothstep(2.2f, 3.6f, lead)),
            distance = canyonSmoothstep(0.28f, 2.4f, lead),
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
            val near = if (dark) DUSK_CYAN else DAY_COBALT
            val far = if (dark) DUSK_SAPPHIRE else DAY_AZURE
            val baseR = canyonMix(near.r, far.r, distance)
            val baseG = canyonMix(near.g, far.g, distance)
            val baseB = canyonMix(near.b, far.b, distance)
            val flareMix = flare * (if (dark) 0.55f else 0.80f)
            val r = canyonMix(baseR, ICE_CYAN.r, flareMix)
            val g = canyonMix(baseG, ICE_CYAN.g, flareMix)
            val b = canyonMix(baseB, ICE_CYAN.b, flareMix)
            // Keep daylight rings richly saturated in cobalt blue over pale sandstone, blazing
            // white-cyan as the drone passes through and feeds bloom.
            val radiance = if (dark) {
                2.45f * (1f + 0.50f * flare)
            } else {
                1.55f + 1.35f * flare
            }
            material.setParameter("color", r * radiance, g * radiance, b * radiance, alpha)
        }
    }

    private companion object {
        const val SECTION_COUNT = 48
        val DAY_COBALT = colorOf(0xFF1348D8.toInt()).toLinearSpace()
        val DAY_AZURE = colorOf(0xFF2563EB.toInt()).toLinearSpace()
        val DUSK_SAPPHIRE = colorOf(0xFF2563EB.toInt()).toLinearSpace()
        val DUSK_CYAN = colorOf(0xFF38BDF8.toInt()).toLinearSpace()
        val ICE_CYAN = colorOf(0xFFE6F6FF.toInt()).toLinearSpace()
    }
}

/** The Mavic glTF has two named blade meshes per rotor, with origins at the blades' centers. */
private class FlightRig {
    var drone: ModelNode? = null
        private set
    var lastTime = Float.NaN
    private var propellers = emptyList<Propeller>()
    private val rotorDiscs = arrayOfNulls<Node>(4)
    private var headlightPool: Node? = null

    fun attachHeadlightPool(node: Node?, flight: CanyonFlight, dark: Boolean) {
        headlightPool = node
        if (node != null) {
            val seconds = if (lastTime.isFinite()) lastTime else 0f
            updateHeadlightPool(flight, seconds, dark)
        }
    }

    fun updateHeadlightPool(flight: CanyonFlight, seconds: Float, dark: Boolean) {
        val node = headlightPool ?: return
        if (!dark) {
            node.isVisible = false
            return
        }
        val pool = canyonHeadlightPoolSample(flight, seconds)
        val visible = pool.presence > 0.01f
        node.isVisible = visible
        if (visible) node.transform = pool.transform()
    }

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
            position = CANYON_ROTOR_HUBS[index],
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
    val shownSecond = player.seconds.toInt().coerceAtLeast(0)
    val clockText = remember(shownSecond) { ArDebugFormat.clock(shownSecond.toFloat()) }
    val durationText = remember(duration) { ArDebugFormat.clock(duration) }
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
                text = stringResource(R.string.ui_1_s_2_s, clockText, durationText),
                style = SceneViewTokens.Type.caption.copy(fontFeatureSettings = TABULAR_FIGURES),
                color = if (enabled) chrome.onGlass else chrome.onGlassMuted,
            )
        }
    }
}
