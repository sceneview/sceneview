package io.github.sceneview.compose

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.distance
import io.github.erkko68.filament.View
import io.github.erkko68.filament.compose.FilamentSceneScope
import io.github.erkko68.filament.compose.FilamentSceneView
import io.github.erkko68.filament.compose.FilamentViewState
import io.github.erkko68.filament.compose.OnFrame
import io.github.erkko68.filament.compose.rememberFilamentEngine
import io.github.erkko68.filament.compose.rememberFilamentViewState
import io.github.erkko68.filament.compose.scene.Direction
import io.github.erkko68.filament.compose.scene.DirectionalLight
import io.github.erkko68.filament.compose.scene.Environment
import io.github.erkko68.filament.compose.scene.GltfInstance
import io.github.erkko68.filament.compose.scene.IndirectLight
import io.github.erkko68.filament.compose.scene.LightIntensity
import io.github.erkko68.filament.compose.scene.LinearColor
import io.github.erkko68.filament.compose.scene.Position
import io.github.erkko68.filament.compose.scene.ShadowConfig
import io.github.erkko68.filament.compose.scene.Shadows
import io.github.erkko68.filament.compose.scene.Skybox
import io.github.erkko68.filament.compose.scene.SphericalHarmonics
import io.github.erkko68.filament.compose.scene.rememberCameraState as rememberFilamentCameraState
import io.github.erkko68.filament.compose.scene.rememberGltfAsset
import io.github.erkko68.filament.compose.scene.rememberHdrEnvironment
import io.github.erkko68.filament.utils.Float4
import io.github.erkko68.filament.utils.inverse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.github.erkko68.filament.compose.scene.CameraState as FilamentCameraState

/**
 * Desktop implementation: Filament through filament-kmp (offscreen readback → Skia).
 *
 * filament-kmp types stay `implementation`. Nothing in this file is public except the
 * [SceneViewer] actual, whose signature is the common expect.
 */
@Composable
public actual fun SceneViewer(
    model: ModelSource,
    modifier: Modifier,
    camera: CameraState,
    lighting: Lighting,
    environment: EnvironmentSource,
    onTap: ((ModelHit?) -> Unit)?,
    onFrame: ((frameTimeNanos: Long) -> Unit)?,
    onError: ((SceneViewerError) -> Unit)?,
) {
    val engine = rememberFilamentEngine()
    val viewState = rememberFilamentViewState()
    val filamentCamera = rememberFilamentCameraState()
    val currentOnError by rememberUpdatedState(onError)
    val currentOnTap = rememberUpdatedState(onTap)
    val scope = rememberCoroutineScope()

    applyOrbit(camera, filamentCamera)

    val gltf = rememberGltfAsset(
        key = model,
        engine = engine,
        onError = { report(model.loadDescription(), it, currentOnError) },
    ) { loadModelBytes(model) }

    FilamentSceneView(
        modifier = modifier.viewerInput(
            camera = camera,
            filamentCamera = filamentCamera,
            viewState = viewState,
            onTap = currentOnTap.value,
            dispatchTap = { hit ->
                // scope is Compose's main context (rememberCoroutineScope); no explicit
                // dispatcher, so desktop does not require kotlinx-coroutines-swing.
                scope.launch { currentOnTap.value?.invoke(hit) }
            },
        ),
        engine = engine,
        cameraState = filamentCamera,
        viewState = viewState,
        shadows = if (lighting.castShadows) Shadows.Pcf else null,
        transparent = !environment.isOpaque,
    ) {
        SceneEnvironment(source = environment, lighting = lighting, onError = currentOnError)
        DirectionalLight(
            direction = Direction(lighting.direction.x, lighting.direction.y, lighting.direction.z),
            intensity = LightIntensity.LuminousPower(lighting.intensity),
            shadow = if (lighting.castShadows) ShadowConfig() else null,
        )
        GltfInstance(asset = gltf)
        onFrame?.let { frame ->
            OnFrame { info -> frame(info.frameTimeNanos) }
        }
    }
}

/**
 * Background and image-based lighting of [source], declared as scene content. An HDR lights
 * the scene at [DEFAULT_IBL_INTENSITY] × [Lighting.ambientIntensity] and, when
 * [EnvironmentSource.Hdr.showSkybox], is also the background. Default is a solid background
 * lit by a neutral studio irradiance at the same intensity, as on Android: without it every face
 * turned away from the sun rendered pure black. Color is the flat background alone, with no
 * image-based lighting, as its contract says: the key light is the only light.
 */
@Composable
private fun FilamentSceneScope.SceneEnvironment(
    source: EnvironmentSource,
    lighting: Lighting,
    onError: ((SceneViewerError) -> Unit)?,
) {
    val ambient = DEFAULT_IBL_INTENSITY * lighting.ambientIntensity
    when (source) {
        is EnvironmentSource.Hdr -> {
            val hdr = rememberHdrEnvironment(
                key = source.path,
                onError = { report("loading HDR environment '${source.path}'", it, onError) },
            ) { desktopAssetBytes(source.path) }
            Environment(
                environment = hdr,
                intensity = ambient,
                skyboxEnabled = source.showSkybox,
            )
        }
        is EnvironmentSource.Color -> {
            Skybox(color = LinearColor(source.red, source.green, source.blue), alpha = source.alpha)
        }
        is EnvironmentSource.Default -> {
            Skybox(color = DEFAULT_BACKGROUND)
            // Diffuse only: soft fill for the shaded side, no reflection map to load.
            IndirectLight(
                reflections = null,
                irradiance = SphericalHarmonics.NeutralStudio,
                intensity = ambient,
            )
        }
    }
}

@Composable
private fun applyOrbit(camera: CameraState, filament: FilamentCameraState) {
    // Read here, not in the effect: these reads are what re-runs this composable on a camera change.
    val eye = camera.orbitEye()
    val target = camera.target
    SideEffect { filament.look(eye, target) }
}

private fun FilamentCameraState.look(eye: Float3, target: Float3) {
    this.eye = Position(eye.x, eye.y, eye.z)
    this.target = Position(target.x, target.y, target.z)
}

private fun Modifier.viewerInput(
    camera: CameraState,
    filamentCamera: FilamentCameraState,
    viewState: FilamentViewState,
    onTap: ((ModelHit?) -> Unit)?,
    dispatchTap: (ModelHit?) -> Unit,
): Modifier {
    var modifier = this
    if (camera.gesturesEnabled) {
        modifier = modifier
            .pointerInput(camera) {
                detectDragGestures { _, drag ->
                    camera.orbitBy(drag.x, drag.y)
                    filamentCamera.look(camera.orbitEye(), camera.target)
                }
            }
            .pointerInput(camera) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        val scroll = event.changes.firstOrNull()?.scrollDelta ?: continue
                        if (scroll.y != 0f) {
                            camera.distance *= 1f + scroll.y * SCROLL_ZOOM
                            filamentCamera.look(camera.orbitEye(), camera.target)
                        }
                    }
                }
            }
    }
    if (onTap != null) {
        modifier = modifier.pointerInput(viewState) {
            detectTapGestures { offset ->
                viewState.pick(offset.x.toInt(), offset.y.toInt()) { result ->
                    dispatchTap(modelHit(result, filamentCamera, viewState.view))
                }
            }
        }
    }
    return modifier
}

/**
 * World hit from Filament color-picking. [View.PickingQueryResult.fragCoords] are the
 * coords passed to `View.pick` (bottom-left origin, already flipped by [FilamentViewState.pick]);
 * [View.PickingQueryResult.depth] is window depth in `0..1`.
 */
private fun modelHit(
    result: View.PickingQueryResult,
    camera: FilamentCameraState,
    view: View?,
): ModelHit? {
    if (result.renderable == 0) return null
    val position = unprojectPick(result, camera, view) ?: camera.target.toMath()
    return ModelHit(position, distance(camera.eye.toMath(), position))
}

private fun unprojectPick(
    result: View.PickingQueryResult,
    camera: FilamentCameraState,
    view: View?,
): Float3? {
    val viewMatrix = camera.viewMatrix ?: return null
    val projection = camera.projectionMatrix ?: return null
    val viewport = view?.viewport?.takeIf { it.width > 0 && it.height > 0 } ?: return null

    val ndcX = 2f * result.fragCoords[0] / viewport.width - 1f
    val ndcY = 2f * result.fragCoords[1] / viewport.height - 1f
    val ndcZ = 2f * result.depth - 1f
    val worldH = inverse(projection * viewMatrix) * Float4(ndcX, ndcY, ndcZ, 1f)
    if (worldH.w == 0f) return null
    return Float3(worldH.x / worldH.w, worldH.y / worldH.w, worldH.z / worldH.w)
}

private fun Position.toMath() = Float3(x, y, z)

private suspend fun loadModelBytes(model: ModelSource): ByteArray = when (model) {
    is ModelSource.Asset -> withContext(Dispatchers.IO) { loadDesktopAsset(model.path) }
    is ModelSource.Bytes -> model.bytes
    is ModelSource.Url -> withContext(Dispatchers.IO) { fetchDesktopModelBytes(model.url) }
}

private fun report(what: String, cause: Throwable, onError: ((SceneViewerError) -> Unit)?) {
    System.err.println("SceneViewer failed $what: $cause")
    onError?.invoke(SceneViewerError(what, cause))
}

private const val SCROLL_ZOOM = 0.05f
private const val DEFAULT_IBL_INTENSITY = 30_000f
private val DEFAULT_BACKGROUND = LinearColor(0.08f, 0.10f, 0.14f)
