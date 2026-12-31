@file:OptIn(io.github.sceneview.ExperimentalSceneViewApi::class)

package io.github.sceneview.demo.demos

import android.app.ActivityManager
import android.content.res.AssetManager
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.google.android.filament.Box
import com.google.android.filament.Engine
import com.google.android.filament.Material
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager.PrimitiveType
import com.google.android.filament.Texture
import com.google.android.filament.TextureSampler
import com.google.android.filament.View
import com.google.android.filament.utils.TextureType
import dev.romainguy.kotlin.math.Quaternion
import dev.romainguy.kotlin.math.cross
import dev.romainguy.kotlin.math.inverse
import dev.romainguy.kotlin.math.normalize
import io.github.sceneview.FrameRatePolicy
import io.github.sceneview.ModelLoadState
import io.github.sceneview.SceneScope
import io.github.sceneview.SceneView
import io.github.sceneview.camera.CameraPathPlayer
import io.github.sceneview.camera.rememberCameraPathPlayer
import io.github.sceneview.demo.DemoPreviewPlaceholder
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demos.internal.ArDebugFormat
import io.github.sceneview.demo.demos.internal.CANYON_ROTOR_HUBS
import io.github.sceneview.demo.demos.internal.CANYON_STRATA_METRES
import io.github.sceneview.demo.demos.internal.CanyonFilmEffect
import io.github.sceneview.demo.demos.internal.CanyonFlight
import io.github.sceneview.demo.demos.internal.CanyonFlightFrame
import io.github.sceneview.demo.demos.internal.CanyonGatePose
import io.github.sceneview.demo.demos.internal.CanyonMesh
import io.github.sceneview.demo.demos.internal.CanyonPixels
import io.github.sceneview.demo.demos.internal.CanyonQualityTier
import io.github.sceneview.demo.demos.internal.CanyonSet
import io.github.sceneview.demo.demos.internal.CanyonTerrain
import io.github.sceneview.demo.demos.internal.CanyonWaterReflection
import io.github.sceneview.demo.demos.internal.DemoSubjects
import io.github.sceneview.demo.demos.internal.buildCanyonSet
import io.github.sceneview.demo.demos.internal.canyonGateAlpha
import io.github.sceneview.demo.demos.internal.canyonGateFlare
import io.github.sceneview.demo.demos.internal.canyonGatePoses
import io.github.sceneview.demo.demos.internal.canyonGateTransform
import io.github.sceneview.demo.demos.internal.canyonMix
import io.github.sceneview.demo.demos.internal.canyonSmoothstep
import io.github.sceneview.demo.demos.internal.rememberCanyonSkyStage
import io.github.sceneview.demo.demos.internal.resolveCanyonCanFly
import io.github.sceneview.demo.demos.internal.resolveCanyonFilmAction
import io.github.sceneview.demo.demos.internal.resolveCanyonQualityTier
import io.github.sceneview.demo.rememberFirstFrameState
import io.github.sceneview.demo.theme.LocalStageChrome
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.ui.GlassSurface
import io.github.sceneview.demo.ui.stageSliderColors
import io.github.sceneview.environment.Environment
import io.github.sceneview.geometries.Geometry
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
import io.github.sceneview.rememberView
import io.github.sceneview.safeDestroyTexture
import io.github.sceneview.sample.ui.StudioSlider
import io.github.sceneview.texture.ImageTexture
import io.github.sceneview.utils.OpenGL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * A drone races up a sandstone gorge: it skims the river, weaves through glowing aerospace racing
 * gates, shoots over the rim, rolls, and drops back in, on a loop. By day under late-afternoon
 * desert sunlight; in dark theme at dusk, on its own searchlight.
 *
 * The glowing aerospace gates mark the keyframes along the cyclic Catmull-Rom spline
 * ([CanyonFlight]). One [CameraPathPlayer] drives the drone, rotor blur, banked chase camera,
 * planar water reflection, flowing ripples, and lighting from one playhead, so playback,
 * scrubbing, and the offline 60 fps film agree frame-for-frame.
 */
@Composable
fun CameraPathDemo(onBack: () -> Unit) {
    if (LocalInspectionMode.current) {
        DemoPreviewPlaceholder(title = stringResource(R.string.demo_camera_path_title), onBack = onBack)
        return
    }

    val context = LocalContext.current
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val engine = rememberEngine()
    val view = rememberView(engine)
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    val renderInvalidator = rememberRenderInvalidator()
    val firstFrame = rememberFirstFrameState(engine)
    val modelState = rememberModelLoadState(modelLoader, CAMERA_PATH_SUBJECT_ASSET)
    val instance = (modelState as? ModelLoadState.Ready)?.instance
    val droneFailed = modelState is ModelLoadState.Failed

    val isFilmCapture = DemoSettings.qaMode && LocalDemoFilm.current != null
    val isLowRam = remember(context) {
        context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true
    }
    val glRenderer by produceState<String?>(null) {
        value = withContext(Dispatchers.Default) { OpenGL.queryRenderer()?.renderer }
    }
    val tier = remember(glRenderer, isLowRam, isFilmCapture, DemoSettings.qaQuality) {
        resolveCanyonQualityTier(
            glRenderer = glRenderer,
            isLowRamDevice = isLowRam,
            isFilmCapture = isFilmCapture,
            qaQuality = DemoSettings.qaQuality,
            cpuCores = Runtime.getRuntime().availableProcessors(),
        )
    }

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
    DisposableEffect(sky) {
        val skybox = sky?.skybox
        skybox?.setLayerMask(CanyonWaterReflection.ALL_LAYERS, CanyonWaterReflection.MIRROR_LAYER or 0x1)
        onDispose {
            runCatching { skybox?.setLayerMask(CanyonWaterReflection.ALL_LAYERS, 0x1) }
        }
    }

    val fallback = rememberEnvironment(engine)
    val sun = rememberMainLightNode(engine) {
        lightDirection = look.sunDirection
        color = look.sunColor
        intensity = look.sunLux
        isShadowCaster = true
    }

    val flight = remember { CanyonFlight() }
    val stageData by produceState<CanyonStageData?>(null, flight, context) {
        value = withContext(Dispatchers.Default) {
            val bitmaps = loadCanyonBitmaps(context.assets)
            val set = buildCanyonSet(CanyonTerrain(), flight) { ensureActive() }
            CanyonStageData(set, bitmaps)
        }
    }
    val canyon = stageData?.set

    val opening = remember(flight) { flight.sample(0f) }
    val cameraNode = rememberCameraNode(engine) {
        near = 0.08f
        far = 180f
        focalLength = opening.focalLength
    }

    val canyonShaders = remember(materialLoader) { CanyonShaders(materialLoader) }
    val canyonMaterials = remember(engine, materialLoader, stageData, canyonShaders) {
        stageData?.let { CanyonMaterials(engine, materialLoader, canyonShaders, it.bitmaps) }
    }
    val waterReflection = remember(engine, view) { CanyonWaterReflection(engine, view) }
    DisposableEffect(waterReflection) {
        onDispose { waterReflection.destroy() }
    }

    val route = remember(flight, materialLoader, canyonShaders) {
        CanyonRoute(flight, materialLoader, canyonShaders.gate)
    }
    val rig = remember(instance) { FlightRig() }
    val player = rememberCameraPathPlayer(flight, autoPlay = false)
    val currentSkyDark by rememberUpdatedState(skyDark)
    val currentTier by rememberUpdatedState(tier)

    fun animateDroneAndLens(seconds: Float, force: Boolean = false) {
        if (!force && seconds == rig.lastTime) return
        rig.lastTime = seconds
        val frame = flight.sample(seconds)
        cameraNode.focalLength = frame.focalLength
        rig.drone?.transform = frame.drone.transform()
        rig.spinPropellers(seconds)
        route.update(seconds, currentSkyDark)
        canyonMaterials?.let { materials ->
            materials.updateFrame(seconds, frame, currentSkyDark)
            waterReflection.update(
                waterMaterial = materials.water,
                mainCamera = cameraNode.camera,
                cameraPose = frame.camera,
                focalLengthMm = frame.focalLength,
                near = cameraNode.near.toDouble(),
                far = cameraNode.far.toDouble(),
                tier = currentTier,
                overrideWidth = if (isFilmCapture) CANYON_FILM_WIDTH else null,
                overrideHeight = if (isFilmCapture) CANYON_FILM_HEIGHT else null,
            )
        }
        renderInvalidator.requestRender()
    }

    firstFrame.holdUntil(landed = stageData != null, what = "canyon")
    firstFrame.holdUntilModels(modelLoader, instancesLoaded = instance != null)
    val sceneReady by firstFrame.sceneReady
    val contentIssue by skyStage.contentIssue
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
    val canFly = resolveCanyonCanFly(sceneReady = sceneReady, hasDrone = instance != null)
    LaunchedEffect(player, canFly, DemoSettings.qaMode) {
        if (canFly && !DemoSettings.qaMode) player.play() else player.pause()
    }
    LaunchedEffect(player, rig, canyonMaterials, skyDark, tier) {
        // Keep the drone, rotor blur, gates, ripples, reflection, and lens synced when paused or toggled.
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
                if (!player.isPlaying && !waterReflection.hasValidReflection && tier.planarReflectionScale > 0f &&
                    view.viewport.width > 0
                ) {
                    animateDroneAndLens(player.seconds, force = true)
                }
            },
        ) {
            if (canyon != null && canyonMaterials != null) {
                Canyon(canyon, canyonMaterials, tier, skyDark)
                val gateGeometry = rememberGeometry(canyon.gate.vertices, canyon.gate.indices)
                route.Draw(this, gateGeometry)
                instance?.let {
                    val tailLight = rememberOwnedMaterial(materialLoader) {
                        materialLoader.createUnlitColorInstance(TAIL_LIGHT)
                    }
                    val rotorDiscGeometry = rememberGeometry(canyon.rotorDisc.vertices, canyon.rotorDisc.indices)
                    val rotorBlurMaterial = rememberTexturedMaterial(
                        engine = engine,
                        materialLoader = materialLoader,
                        pixels = canyon.rotorPixels,
                    ) { texture ->
                        materialLoader.createImageInstance(texture)
                    }
                    val beamGeometry = rememberGeometry(canyon.headlightBeam.vertices, canyon.headlightBeam.indices)
                    ModelNode(
                        modelInstance = it,
                        autoAnimate = false,
                        apply = {
                            rig.attach(this)
                            transform = opening.drone.transform()
                            isShadowCaster = tier == CanyonQualityTier.HIGH
                            renderableNodes.forEach { node ->
                                node.setLayerMask(
                                    CanyonWaterReflection.MIRROR_LAYER,
                                    CanyonWaterReflection.MIRROR_LAYER,
                                )
                            }
                        },
                    ) {
                        for (side in listOf(-1f, 1f)) {
                            SphereNode(
                                radius = 0.007f,
                                stacks = 6,
                                slices = 8,
                                materialInstance = tailLight,
                                position = Position(side * 0.103f, 0.035f, 0.152f),
                                apply = {
                                    isShadowCaster = false
                                    setLayerMask(
                                        CanyonWaterReflection.MIRROR_LAYER,
                                        CanyonWaterReflection.MIRROR_LAYER,
                                    )
                                },
                            )
                        }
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
                                        setLayerMask(
                                            CanyonWaterReflection.MIRROR_LAYER,
                                            CanyonWaterReflection.MIRROR_LAYER,
                                        )
                                        rig.attachRotorDisc(index, this)
                                    },
                                )
                            }
                        }
                        if (skyDark) {
                            val headLightLens = rememberOwnedMaterial(materialLoader) {
                                materialLoader.createUnlitColorInstance(HEADLIGHT_LENS)
                            }
                            SphereNode(
                                radius = 0.008f,
                                stacks = 6,
                                slices = 8,
                                materialInstance = headLightLens,
                                position = Position(0f, 0.032f, -0.168f),
                                apply = {
                                    isShadowCaster = false
                                    setLayerMask(
                                        CanyonWaterReflection.MIRROR_LAYER,
                                        CanyonWaterReflection.MIRROR_LAYER,
                                    )
                                },
                            )
                            GeometryNode(
                                geometry = beamGeometry,
                                materialInstance = canyonMaterials.beam,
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

    // Applied after SceneView's RenderQuality effect (#1078) so shadows, AO, bloom, and fog stick.
    LaunchedEffect(view, sun, look, sky, skyDark, tier, DemoSettings.qaMode, DemoSettings.qaQuality) {
        sun.lightDirection = look.sunDirection
        sun.color = look.sunColor
        sun.intensity = look.sunLux
        sun.updateShadowOptions {
            mapSize = tier.shadowMapSize
            shadowCascades = tier.shadowCascades
            if (tier.shadowCascades > 1) {
                setCascadeSplitPositions(0.24f, 0.50f, 0.75f)
            }
            shadowFar = tier.shadowFar
            constantBias = 0.0018f
            normalBias = 1.35f
        }
        sky?.indirectLight?.intensity = look.skyLux
        view.applyHaze(look, skyDark)
        waterReflection.syncFog(view)
        view.renderQuality = view.renderQuality.apply {
            hdrColorBuffer = if (tier.hdrMediumOrHigher) View.QualityLevel.MEDIUM else View.QualityLevel.LOW
        }
        view.ambientOcclusionOptions = view.ambientOcclusionOptions.also {
            it.enabled = tier.enableSsao
            if (tier.enableSsao) {
                it.quality = View.QualityLevel.LOW
                it.upsampling = View.QualityLevel.MEDIUM
                it.radius = 0.45f
                it.intensity = 0.85f
            }
        }
        view.shadowType = if (tier.useSoftDpcfShadows) View.ShadowType.DPCF else View.ShadowType.PCF
        view.bloomOptions = view.bloomOptions.also {
            it.enabled = true
            it.threshold = true
            it.levels = 4
            it.resolution = if (tier == CanyonQualityTier.HIGH) 256 else 192
            it.strength = if (skyDark) 0.14f else 0.09f
            it.lensFlare = false
        }
        if (DemoSettings.qaQuality == null) {
            view.dynamicResolutionOptions = view.dynamicResolutionOptions.apply {
                enabled = !DemoSettings.qaMode
                homogeneousScaling = true
                minScale = tier.dynamicResolutionMinScale
                maxScale = 1f
                quality = View.QualityLevel.MEDIUM
            }
        }
        renderInvalidator.requestRender()
    }
}

/** The canyon's light: sun angle, color, indirect sky, bounce, and distance haze. */
private class CanyonLook(
    val sunDirection: Direction,
    val sunColor: io.github.sceneview.math.Color,
    val sunLux: Float,
    val skyLux: Float,
    val haze: io.github.sceneview.math.Color,
    val hazeDensity: Float,
    val hazeHeightFalloff: Float,
    val inScatteringSize: Float,
    val inScatteringStart: Float,
    val bounceTint: io.github.sceneview.math.Color,
    val skyZenith: io.github.sceneview.math.Color,
    val cliffBounce: io.github.sceneview.math.Color,
)

private val DayLook = CanyonLook(
    sunDirection = Direction(-0.24f, -0.85f, 0.47f),
    sunColor = colorOf(1f, 0.88f, 0.70f),
    sunLux = 112_000f,
    skyLux = 24_000f,
    haze = colorOf(0.84f, 0.84f, 0.86f),
    hazeDensity = 0.0011f,
    hazeHeightFalloff = 0.024f,
    inScatteringSize = -1f,
    inScatteringStart = 0f,
    bounceTint = colorOf(0.85f, 0.46f, 0.24f),
    skyZenith = colorOf(0.22f, 0.56f, 0.90f),
    cliffBounce = colorOf(0.88f, 0.36f, 0.16f),
)

private val DuskLook = CanyonLook(
    sunDirection = Direction(0.52f, -0.58f, -0.63f),
    sunColor = colorOf(1.0f, 0.52f, 0.28f),
    sunLux = 14_500f,
    skyLux = 18_500f,
    haze = colorOf(0.22f, 0.12f, 0.22f),
    hazeDensity = 0.0024f,
    hazeHeightFalloff = 0.020f,
    inScatteringSize = -1f,
    inScatteringStart = 0f,
    bounceTint = colorOf(0.44f, 0.24f, 0.20f),
    skyZenith = colorOf(0.14f, 0.16f, 0.34f),
    cliffBounce = colorOf(0.26f, 0.11f, 0.09f),
)

private fun View.applyHaze(look: CanyonLook, dark: Boolean) {
    fogOptions = fogOptions.also { fog ->
        fog.enabled = true
        fog.color[0] = look.haze.r
        fog.color[1] = look.haze.g
        fog.color[2] = look.haze.b
        fog.distance = if (dark) 28f else 36f
        fog.density = look.hazeDensity
        fog.heightFalloff = look.hazeHeightFalloff
        fog.maximumOpacity = if (dark) 0.32f else 0.22f
        fog.cutOffDistance = 240f
        fog.fogColorFromIbl = false
        fog.inScatteringStart = look.inScatteringStart
        fog.inScatteringSize = look.inScatteringSize
    }
}

private const val CANYON_FILM_WIDTH = 1080
private const val CANYON_FILM_HEIGHT = 1350

private val TAIL_LIGHT = colorOf(9f, 0.4f, 0.14f)
private val HEADLIGHT_LENS = colorOf(7.5f, 6.4f, 4.4f)

private class CanyonBitmaps(
    val strata: Bitmap,
    val detail: Bitmap,
    val shore: Bitmap,
)

private class CanyonStageData(
    val set: CanyonSet,
    val bitmaps: CanyonBitmaps,
)

private fun loadCanyonBitmaps(assets: AssetManager): CanyonBitmaps = CanyonBitmaps(
    strata = ImageTexture.getBitmap(assets, "textures/canyon_rock_strata.png", TextureType.COLOR),
    detail = ImageTexture.getBitmap(assets, "textures/canyon_rock_detail.png", TextureType.COLOR),
    shore = ImageTexture.getBitmap(assets, "textures/canyon_shore_pebbles.png", TextureType.COLOR),
)

/** Uploads a Bitmap via raw direct ByteBuffer + PixelBufferDescriptor into linear RGBA8 (no sRGB, no TextureHelper). */
private fun uploadLinearRgba8(engine: Engine, bitmap: Bitmap): Texture {
    val buffer = ByteBuffer.allocateDirect(bitmap.byteCount)
    bitmap.copyPixelsToBuffer(buffer)
    buffer.rewind()
    return Texture.Builder()
        .width(bitmap.width)
        .height(bitmap.height)
        .levels(0xff)
        .sampler(Texture.Sampler.SAMPLER_2D)
        .format(Texture.InternalFormat.RGBA8)
        .usage(Texture.Usage.DEFAULT or Texture.Usage.GEN_MIPMAPPABLE)
        .build(engine).apply {
            setImage(
                engine,
                0,
                Texture.PixelBufferDescriptor(buffer, Texture.Format.RGBA, Texture.Type.UBYTE, 1),
            )
            generateMipmaps(engine)
        }
}

private class CanyonShaders(materialLoader: MaterialLoader) {
    val rock: Material = materialLoader.createMaterial("materials/canyon_rock.filamat")
    val water: Material = materialLoader.createMaterial("materials/canyon_water.filamat")
    val gate: Material = materialLoader.createMaterial("materials/canyon_gate.filamat")
    val foliage: Material = materialLoader.createMaterial("materials/canyon_foliage.filamat")
    val mote: Material = materialLoader.createMaterial("materials/canyon_mote.filamat")
    val beam: Material = materialLoader.createMaterial("materials/canyon_beam.filamat")
}

private class CanyonMaterials(
    private val engine: Engine,
    private val materialLoader: MaterialLoader,
    shaders: CanyonShaders,
    bitmaps: CanyonBitmaps,
) : RememberObserver {
    private val strataTex = ImageTexture.Builder().bitmap(bitmaps.strata, TextureType.COLOR).build(engine)
    private val detailTex = uploadLinearRgba8(engine, bitmaps.detail)
    private val shoreTex = uploadLinearRgba8(engine, bitmaps.shore)
    private val mirrorFallbackTex = Texture.Builder()
        .width(1).height(1).levels(1)
        .format(Texture.InternalFormat.RGBA8)
        .usage(Texture.Usage.DEFAULT)
        .build(engine).apply {
            val buf = ByteBuffer.allocateDirect(4)
            setImage(engine, 0, Texture.PixelBufferDescriptor(buf, Texture.Format.RGBA, Texture.Type.UBYTE))
        }

    private val strataSampler = TextureSampler(
        TextureSampler.MinFilter.LINEAR_MIPMAP_LINEAR,
        TextureSampler.MagFilter.LINEAR,
        TextureSampler.WrapMode.REPEAT,
        TextureSampler.WrapMode.CLAMP_TO_EDGE,
        TextureSampler.WrapMode.CLAMP_TO_EDGE,
    ).apply { anisotropy = 4f }

    private val repeatSampler = TextureSampler(
        TextureSampler.MinFilter.LINEAR_MIPMAP_LINEAR,
        TextureSampler.MagFilter.LINEAR,
        TextureSampler.WrapMode.REPEAT,
        TextureSampler.WrapMode.REPEAT,
        TextureSampler.WrapMode.CLAMP_TO_EDGE,
    ).apply { anisotropy = 4f }

    private val clampSampler = TextureSampler(
        TextureSampler.MinFilter.LINEAR,
        TextureSampler.MagFilter.LINEAR,
        TextureSampler.WrapMode.CLAMP_TO_EDGE,
    )

    val rock: MaterialInstance = materialLoader.createInstance(shaders.rock).apply {
        setParameter("strataTex", strataTex, strataSampler)
        setParameter("detailTex", detailTex, repeatSampler)
        setParameter("shoreTex", shoreTex, repeatSampler)
        setParameter("strataMetres", CANYON_STRATA_METRES)
        setParameter("daylight", 1f)
        setParameter("bounceTint", DayLook.bounceTint.r, DayLook.bounceTint.g, DayLook.bounceTint.b)
        setParameter("headlightPos", 0f, 1f, 0f)
        setParameter("headlightDir", 0f, 0f, -1f)
        setParameter("headlightStrength", 0f)
        setParameter("headlightColor", 1f, 0.72f, 0.34f)
    }

    val water: MaterialInstance = materialLoader.createInstance(shaders.water).apply {
        setParameter("time", 0f)
        setParameter("daylight", 1f)
        setParameter("shoreTex", shoreTex, repeatSampler)
        setParameter("reflection", mirrorFallbackTex, clampSampler)
        setParameter("reflectionMatrix", MaterialInstance.FloatElement.MAT4, FloatArray(16), 0, 1)
        setParameter("reflectionStrength", 0f)
        setParameter("reflectionTexel", 1f, 1f)
        setParameter("skyZenith", DayLook.skyZenith.r, DayLook.skyZenith.g, DayLook.skyZenith.b)
        setParameter("cliffBounce", DayLook.cliffBounce.r, DayLook.cliffBounce.g, DayLook.cliffBounce.b)
        setParameter("headlightPos", 0f, 1f, 0f)
        setParameter("headlightDir", 0f, 0f, -1f)
        setParameter("headlightStrength", 0f)
        setParameter("headlightColor", 1f, 0.72f, 0.34f)
    }

    val foliage: MaterialInstance = materialLoader.createInstance(shaders.foliage).apply {
        setParameter("time", 0f)
        setParameter("sunDir", -DayLook.sunDirection.x, -DayLook.sunDirection.y, -DayLook.sunDirection.z)
        setParameter("daylight", 1f)
    }

    val dust: MaterialInstance = materialLoader.createInstance(shaders.mote).apply {
        setParameter("time", 0f)
        setParameter("dustColor", 1.15f, 0.86f, 0.56f)
        setParameter("mistColor", 0.72f, 0.78f, 0.86f)
        setParameter("opacityScale", 1f)
    }

    val beam: MaterialInstance = materialLoader.createInstance(shaders.beam).apply {
        setParameter("beamColor", 1.0f, 0.88f, 0.68f)
        setParameter("strength", 0.055f)
    }

    private var lastDark: Boolean? = null

    fun updateFrame(seconds: Float, frame: CanyonFlightFrame, dark: Boolean) {
        val look = if (dark) DuskLook else DayLook
        val daylight = if (dark) 0.28f else 1.0f
        if (lastDark != dark) {
            lastDark = dark
            rock.setParameter("daylight", daylight)
            rock.setParameter("bounceTint", look.bounceTint.r, look.bounceTint.g, look.bounceTint.b)
            water.setParameter("daylight", daylight)
            water.setParameter("skyZenith", look.skyZenith.r, look.skyZenith.g, look.skyZenith.b)
            water.setParameter("cliffBounce", look.cliffBounce.r, look.cliffBounce.g, look.cliffBounce.b)
            foliage.setParameter("sunDir", -look.sunDirection.x, -look.sunDirection.y, -look.sunDirection.z)
            foliage.setParameter("daylight", daylight)
            if (dark) {
                dust.setParameter("dustColor", 0.90f, 0.62f, 0.52f)
                dust.setParameter("mistColor", 0.36f, 0.32f, 0.46f)
                dust.setParameter("opacityScale", 0.78f)
            } else {
                dust.setParameter("dustColor", 1.15f, 0.86f, 0.56f)
                dust.setParameter("mistColor", 0.74f, 0.80f, 0.88f)
                dust.setParameter("opacityScale", 1.0f)
            }
        }

        water.setParameter("time", seconds)
        foliage.setParameter("time", seconds)
        dust.setParameter("time", seconds)

        val headlightStrength = if (dark) 14.0f else 0f
        rock.setParameter("headlightStrength", headlightStrength)
        water.setParameter("headlightStrength", headlightStrength)
        if (dark) {
            val droneForward = frame.drone.forward
            val droneUp = cross(frame.drone.right, droneForward)
            val headPos = frame.drone.position + droneForward * 0.18f
            val headDir = normalize(droneForward - droneUp * 0.10f)
            rock.setParameter("headlightPos", headPos.x, headPos.y, headPos.z)
            rock.setParameter("headlightDir", headDir.x, headDir.y, headDir.z)
            water.setParameter("headlightPos", headPos.x, headPos.y, headPos.z)
            water.setParameter("headlightDir", headDir.x, headDir.y, headDir.z)
        }
    }

    override fun onRemembered() = Unit
    override fun onForgotten() = release()
    override fun onAbandoned() = runOnMainThread { release() }

    private fun release() {
        listOf(rock, water, foliage, dust, beam).forEach(materialLoader::destroyMaterialInstance)
        listOf(strataTex, detailTex, shoreTex, mirrorFallbackTex).forEach(engine::safeDestroyTexture)
    }
}

/** Canyon cliffs, riverbed, reflective river water, desert scrub, and atmospheric motes. */
@Composable
private fun SceneScope.Canyon(
    canyon: CanyonSet,
    materials: CanyonMaterials,
    tier: CanyonQualityTier,
    @Suppress("UNUSED_PARAMETER") dark: Boolean,
) {
    CanyonPart(
        mesh = canyon.rock,
        shadows = true,
        receiveShadows = true,
        mirrorLayer = true,
        materialInstance = materials.rock,
    )
    CanyonPart(
        mesh = canyon.riverbed,
        shadows = false,
        receiveShadows = true,
        mirrorLayer = false,
        materialInstance = materials.rock,
    )
    CanyonWaterPart(
        mesh = canyon.water,
        materialInstance = materials.water,
    )
    CanyonPart(
        mesh = canyon.foliage,
        shadows = tier == CanyonQualityTier.HIGH,
        receiveShadows = true,
        mirrorLayer = tier.reflectFoliage,
        materialInstance = materials.foliage,
    )
    CanyonPart(
        mesh = canyon.dust,
        shadows = false,
        receiveShadows = false,
        mirrorLayer = false,
        materialInstance = materials.dust,
    )
}

@Composable
private fun SceneScope.CanyonPart(
    mesh: CanyonMesh,
    shadows: Boolean,
    receiveShadows: Boolean,
    mirrorLayer: Boolean,
    materialInstance: MaterialInstance,
) {
    val geometry = rememberGeometry(mesh.vertices, mesh.indices)
    GeometryNode(
        geometry = geometry,
        materialInstance = materialInstance,
        apply = {
            isShadowCaster = shadows
            isShadowReceiver = receiveShadows
            if (mirrorLayer) {
                setLayerMask(CanyonWaterReflection.MIRROR_LAYER, CanyonWaterReflection.MIRROR_LAYER)
            }
        },
    )
}

@Composable
private fun SceneScope.CanyonWaterPart(
    mesh: CanyonMesh,
    materialInstance: MaterialInstance,
) {
    val geometry = rememberGeometry(mesh.vertices, mesh.indices)
    GeometryNode(
        geometry = geometry,
        materialInstance = materialInstance,
        apply = {
            isShadowCaster = false
            isShadowReceiver = true
            // Give the flat y=0 river a thin vertical bounding thickness for cascaded shadow safety (#2620).
            val bb = geometry.boundingBox
            val center = bb.center
            val half = bb.halfExtent
            axisAlignedBoundingBox = Box(center[0], 0f, center[2], half[0], max(half[1], 0.05f), half[2])
        },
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
        isPremultiplied = false
        setPixels(argb, 0, width, 0, 0, width, height)
    }
    return ImageTexture.Builder().bitmap(bitmap).build(engine)
}

/** The physical aerospace gates ahead of the drone: metallic frame, recessed LED ring, and seamless dissolve. */
private class CanyonRoute(
    private val flight: CanyonFlight,
    private val materialLoader: MaterialLoader,
    private val gateMaterial: Material,
) : RememberObserver {
    private val gates = canyonGatePoses(flight).map { pose ->
        Gate(pose, GateLight(pose.time, createGateMaterial()))
    }

    init { update(0f, dark = false) }

    private fun createGateMaterial(): MaterialInstance =
        materialLoader.createInstance(gateMaterial).apply {
            setParameter("opacity", 0f)
            setParameter("frameAlbedo", FRAME_ALBEDO.r, FRAME_ALBEDO.g, FRAME_ALBEDO.b)
            setParameter("ledColor", DAY_AZURE.r, DAY_AZURE.g, DAY_AZURE.b)
            setParameter("ledRadiance", 2.4f)
        }

    override fun onRemembered() = Unit
    override fun onForgotten() = release()
    override fun onAbandoned() = runOnMainThread { release() }

    private fun release() {
        gates.forEach { materialLoader.destroyMaterialInstance(it.light.material) }
    }

    fun update(seconds: Float, dark: Boolean) {
        gates.forEach { it.update(flight.leadTime(seconds, it.light.time), seconds, dark) }
    }

    @Composable
    fun Draw(scope: SceneScope, gateGeometry: Geometry) = with(scope) {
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
                        isShadowReceiver = true
                        setLayerMask(
                            CanyonWaterReflection.MIRROR_LAYER,
                            CanyonWaterReflection.MIRROR_LAYER,
                        )
                        gate.attach(this)
                    },
                )
            }
        }
    }

    private class Gate(
        val pose: CanyonGatePose,
        val light: GateLight,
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

    private class GateLight(val time: Float, val material: MaterialInstance) {
        private var node: Node? = null
        private var lastAlpha = Float.NaN
        private var lastTint = Float.NaN

        fun attach(node: Node) {
            this.node = node
            node.isVisible = lastAlpha > 0f
        }

        fun updateGate(lead: Float, dark: Boolean) {
            val alpha = canyonGateAlpha(lead)
            val distance = canyonSmoothstep(0.35f, 2.6f, lead) * 0.7f
            val flare = canyonGateFlare(lead)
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
            val flareMix = flare * (if (dark) 0.30f else 0.35f)
            val r = canyonMix(baseR, ICE_CYAN.r, flareMix)
            val g = canyonMix(baseG, ICE_CYAN.g, flareMix)
            val b = canyonMix(baseB, ICE_CYAN.b, flareMix)
            val radiance = if (dark) {
                5.60f + 4.00f * flare
            } else {
                5.00f + 3.60f * flare
            }
            material.setParameter("opacity", alpha)
            material.setParameter("ledColor", r, g, b)
            material.setParameter("ledRadiance", radiance)
        }
    }

    private companion object {
        val FRAME_ALBEDO = colorOf(0xFF5C6776.toInt()).toLinearSpace()
        val DAY_COBALT = colorOf(0xFF007FFF.toInt()).toLinearSpace()
        val DAY_AZURE = colorOf(0xFF00C8FF.toInt()).toLinearSpace()
        val DUSK_SAPPHIRE = colorOf(0xFF0EA5E9.toInt()).toLinearSpace()
        val DUSK_CYAN = colorOf(0xFF38BDF8.toInt()).toLinearSpace()
        val ICE_CYAN = colorOf(0xFFAEEBFF.toInt()).toLinearSpace()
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
